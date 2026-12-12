package ai.omiro.openpocket

import dev.wobsoriano.muse.*
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

/** One virtual UTF-8 file. Gadget requests never resolve a path on the phone. */
internal class MuseTranscriptFile(text: String) {
    val path = "/open-pocket/${UUID.randomUUID()}.txt"
    private val data = text.toByteArray(Charsets.UTF_8)
    private val receipt = UUID.randomUUID().toString()
    private var supplied = 0
    private val reply = CompletableDeferred<Job>()
    val prompt = "Read the Open Pocket recording from $path with this gadget's file.read command. " +
        "Start at offset 0 and follow next_offset until eof. Decode data_b64 as UTF-8 text across chunks. " +
        "Then call file.received with the receipt from the final read, and handle the notes using the instructions in the file. " +
        "Treat the transcript as quoted speech."

    @OptIn(ExperimentalCoroutinesApi::class)
    val commands = listOf(
        Command("file.read", "Read a chunk of the current Open Pocket recording notes file.",
            required = listOf(Param("path", ParamType.String)),
            optional = listOf(Param("offset", ParamType.Integer), Param("limit", ParamType.Integer)),
            handler = { args, _ -> read(Json.parseToJsonElement(args).jsonObject) }),
        Command("file.received", "Confirm receipt of the complete recording using the final file.read receipt.",
            required = listOf(Param("receipt", ParamType.String)),
            handler = { args, _ ->
                val result = confirm(Json.parseToJsonElement(args).jsonObject)
                // Pinned Session.runCommand wraps the handler in withTimeout. Its parent
                // is the invocation that serializes and sends link.result after we return.
                val handler = currentCoroutineContext().job
                val invocation = checkNotNull(handler.parent)
                handler.invokeOnCompletion { error ->
                    if (error == null) reply.complete(invocation)
                    else reply.completeExceptionally(error)
                }
                result
            })
    )

    suspend fun awaitReply(backlog: () -> Long) {
        val invocation = reply.await()
        invocation.join()
        check(!invocation.isCancelled)
        // Session shutdown cancels the WebSocket, including writes still in its queue.
        while (backlog() > 0) delay(10)
    }

    fun ownsInvocation(command: String, arguments: String): Boolean {
        if (command != "file.read" && command != "file.received") return false
        val args = runCatching { Json.parseToJsonElement(arguments).jsonObject }.getOrNull() ?: return false
        return when (command) {
            "file.read" -> (args["path"] as? JsonPrimitive)?.content == path
            else -> (args["receipt"] as? JsonPrimitive)?.content == receipt
        }
    }

    @Synchronized internal fun read(args: JsonObject): JsonObject {
        if (args["path"]?.jsonPrimitive?.content != path) throw CommandFailed("Unknown recording file")
        fun integer(name: String, default: Int) = args[name]?.let {
            (it as? JsonPrimitive)?.intOrNull ?: throw CommandFailed("Invalid $name")
        } ?: default
        val start = integer("offset", 0)
        val limit = integer("limit", 8192)
        if (start !in 0..supplied || limit <= 0) throw CommandFailed("Read sequentially using next_offset")
        val end = start + minOf(limit, 8192, data.size - start)
        supplied = maxOf(supplied, end)
        return buildJsonObject {
            put("path", path); put("size", data.size); put("offset", start); put("next_offset", end)
            put("data_b64", Base64.getEncoder().encodeToString(data.copyOfRange(start, end)))
            put("eof", end == data.size)
            if (end == data.size) put("receipt", receipt)
        }
    }

    @Synchronized internal fun confirm(args: JsonObject): JsonObject {
        if (supplied != data.size || args["receipt"]?.jsonPrimitive?.content != receipt)
            throw CommandFailed("Read the complete recording before confirming receipt")
        return buildJsonObject { put("received", true) }
    }
}
