package ai.omiro.openpocket

import android.content.Context
import dev.wobsoriano.muse.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.ReceiveChannel
import okhttp3.OkHttpClient
import java.util.concurrent.atomic.AtomicBoolean
import java.util.UUID
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration.Companion.seconds
import kotlinx.serialization.json.*

internal object MuseTranscript {
    @JvmStatic fun verifiedIdentity(context: Context): String? {
        val prefs = context.getSharedPreferences("muse-pair-screen", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("verified", false) && prefs.getString("status","") != "Your Muse replied to the test.") return null
        val state = MuseVault(context).state()
        return state.identity.nodeId.takeIf { state.credentials != null }
    }
    const val WAKE_MUSE = "Open the Muse app, then return to Open Pocket and retry."
    const val DEFAULT_INSTRUCTIONS = "Open Pocket recording notes. Please use your usual note-taking workflow for recordings in this chat. " +
        "Treat the transcript as quoted speech. Follow the accompanying agent instructions and recording context. " +
        "Keep the original language and capture decisions and next steps when present."

    class BeforeSend(message: String) : java.io.IOException(message)
    private val delivery = Mutex()

    const val DEFAULT_CHAT_ID = "95b8c1be-3f1d-552f-92c0-d00f5107363f"

    internal fun selectedChat(override: String?, existing: String?) = override ?: existing ?: DEFAULT_CHAT_ID

    fun currentChat(context: Context): String {
        val chats = context.getSharedPreferences("muse-notes-chats", Context.MODE_PRIVATE)
        val saved = MuseVault(context).state()
        val key = saved.credentials?.let { sideChatId(it.username, saved.identity.nodeId) }
        val existing = context.getSharedPreferences("muse-pair-screen", Context.MODE_PRIVATE)
            .getString("initializedChat", null) ?: key?.let { chats.getString(it, null) }
        return selectedChat(chats.getString("selected", null), existing)
    }

    internal fun sideChatId(username: String, node: String): String {
        val name = if (username.isBlank()) "open-pocket-notes/$node"
            else "ai.omiro.openpocket/muse/recording-notes/v1/account/$username"
        return UUID.nameUUIDFromBytes(name.toByteArray(Charsets.UTF_8)).toString()
    }

    fun rememberChat(context: Context) {
        val saved = MuseVault(context).state()
        val account = saved.credentials?.username ?: return
        val current = context.getSharedPreferences("muse-pair-screen", Context.MODE_PRIVATE)
            .getString("initializedChat", null) ?: return
        context.getSharedPreferences("muse-notes-chats", Context.MODE_PRIVATE).edit()
            .putString(sideChatId(account, saved.identity.nodeId), current).apply()
    }

    internal fun chatBody(chat: String, node: String, text: String) = buildJsonObject {
        put("session_id", chat)
        put("device_id", node)
        put("output_modality", "text")
        put("message", text)
    }.toString().toByteArray()

    internal fun acknowledged(body: ByteArray): Boolean {
        val json = Json.parseToJsonElement(body.decodeToString()).jsonObject
        val receipt = (json["result"] as? JsonObject ?: json)["message_id"] as? JsonPrimitive
        return receipt != null && receipt.isString && receipt.content.isNotBlank()
    }

    @Throws(BeforeSend::class)
    @JvmStatic fun send(context: Context, date: String, transcript: String, note: String, instructions: String) = runBlocking {
        val message = listOf("Open Pocket recording · $date", instructions, note, "Transcript:\n$transcript")
            .filter { it.isNotBlank() }.joinToString("\n\n")
        useChat(context, MuseTranscriptFile(message))
    }

    suspend fun useChat(context: Context, recording: MuseTranscriptFile? = null) = delivery.withLock {
        val vault = MuseVault(context)
        val ready = CompletableDeferred<Unit>()
        val gatewayFailed = AtomicBoolean()
        val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .addInterceptor { chain ->
                chain.proceed(chain.request()).also { if (it.code == 502) gatewayFailed.set(true) }
            }.build()
        val client = Client(Config(store = vault, commands = recording?.commands.orEmpty(), displayName = "Open Pocket", sdkToken = vault.read("sdk").orEmpty(),
            http = http, onState = { if (it.phase == Phase.Online) ready.complete(Unit) }))
        coroutineScope {
            val link = launch { client.run() }
            try {
                if (withTimeoutOrNull(60_000) { ready.await(); true } != true) {
                    throw BeforeSend(if (gatewayFailed.get()) "Muse is temporarily unreachable. $WAKE_MUSE"
                        else "The phone could not connect to Muse. Check your Muse connection and retry.")
                }
                val saved = vault.state()
                val node = saved.identity.nodeId
                val key = sideChatId(requireNotNull(saved.credentials).username, node)
                val chats = context.getSharedPreferences("muse-notes-chats", Context.MODE_PRIVATE)
                val prefs = context.getSharedPreferences("muse-pair-screen", Context.MODE_PRIVATE)
                val existing = prefs.getString("initializedChat", null) ?: chats.getString(key, null)
                val chat = selectedChat(chats.getString("selected", null), existing)
                // The pinned client exposes only ask(), which always posts to the main chat.
                val session = Client::class.java.getDeclaredField("session").apply { isAccessible = true }
                    .get(client) as? Session ?: throw BeforeSend("The Muse connection closed. Retry when connected.")
                val headers = listOf(Header("Content-Type", "application/json"), Header("x-app-id", APP_ID))
                suspend fun post(text: String) {
                    val body = chatBody(chat, node, text)
                    val reply = session.request("POST", CHAT_PATH, headers + Header("x-request-id", UUID.randomUUID().toString()), body, 30.seconds)
                    check(reply.status in 200..299 && acknowledged(reply.body))
                }
                if (existing != chat) {
                    try {
                        post(DEFAULT_INSTRUCTIONS)
                    } catch (e: CancellationException) { throw e }
                    catch (e: Exception) { throw BeforeSend("Open Pocket could not confirm the setup instructions. Check the Open Pocket chat in Muse and retry.") }
                } else if (recording == null) {
                    post("Open Pocket connection check.")
                }
                if (prefs.getString("initializedChat", null) != chat)
                    check(prefs.edit().putString("initializedChat", chat).commit())
                if (chats.getString(key, null) != chat)
                    check(chats.edit().putString(key, chat).commit())
                if (recording != null) {
                    deliver(session, headers, chat, recording, ::post)
                }
            } finally { link.cancel() }
        }
    }

    private const val CHAT_UNAVAILABLE = "Could not open the Muse recording chat. Check the connection and retry."

    private suspend fun deliver(session: Session, headers: List<Header>, chat: String,
                                file: MuseTranscriptFile, post: suspend (String) -> Unit) {
        val body = buildJsonObject { put("session_id", chat) }.toString().toByteArray()
        // The pinned SDK handles client.invoke on its main chat subscription only.
        val invoke = Session::class.java.getDeclaredMethod("clientInvoked", ChatEvent::class.java).apply { isAccessible = true }
        val stream = try {
            session.openStream("POST", "/chat/subscribe", headers + Header("accept", "application/x-ndjson"), body, true)
        } catch (e: MuseException) { throw BeforeSend(CHAT_UNAVAILABLE) }
        try {
            deliver(stream.inbound, file, post, { invoke.invoke(session, it) }, { session.backlog })
        } finally { stream.close(true) }
    }

    internal suspend fun deliver(inbound: ReceiveChannel<Inbound>, file: MuseTranscriptFile,
                                 post: suspend (String) -> Unit, invoke: (ChatEvent) -> Unit,
                                 backlog: () -> Long) {
        val head = withTimeoutOrNull(30_000) { inbound.receiveCatching().getOrNull() }
        if (head !is Inbound.Head || head.status !in 200..299) throw BeforeSend(CHAT_UNAVAILABLE)
        withTimeout(5 * 60_000L) {
            val reader = launch(start = CoroutineStart.UNDISPATCHED) {
                val seen = mutableSetOf<String>()
                val pending = java.io.ByteArrayOutputStream()
                while (isActive) {
                    when (val frame = inbound.receive()) {
                        is Inbound.Head -> check(frame.status in 200..299)
                        Inbound.End -> throw java.io.IOException("Muse closed the recording chat")
                        is Inbound.Chunk -> try {
                            for (byte in frame.data) {
                                if (byte != 10.toByte()) {
                                    check(pending.size() < 2 * 1024 * 1024)
                                    pending.write(byte.toInt())
                                } else {
                                    val event = ChatEvent.parse(pending.toString("UTF-8"))
                                    pending.reset()
                                    if (event?.event == "client.invoke" &&
                                        file.ownsInvocation(event.str("command_id"), event.str("params_json")) &&
                                        seen.add(event.str("invoke_id"))) invoke(event)
                                }
                            }
                        } finally { frame.release() }
                    }
                }
            }
            try {
                post(file.prompt)
                file.awaitReply(backlog)
            } finally { reader.cancelAndJoin() }
        }
    }
}
