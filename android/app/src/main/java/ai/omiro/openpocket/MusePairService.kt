package ai.omiro.openpocket

import android.app.*
import android.content.Intent
import android.net.LocalServerSocket
import android.net.LocalSocket
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.system.Os
import android.system.OsConstants
import dev.wobsoriano.muse.*
import dev.wobsoriano.muse.pairing.*
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.util.UUID
import javax.crypto.AEADBadTagException
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import kotlin.time.Duration.Companion.minutes

class MusePairService : Service() {
    companion object {
        const val PAIR = "pair"
        const val SEND = "send"
        @Volatile var active = false
            private set
    }
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val handler = Handler(Looper.getMainLooper())
    private val vault by lazy { MuseVault(this) }
    private val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()
    @Volatile private var server: LocalServerSocket? = null
    @Volatile private var peer: LocalSocket? = null
    @Volatile private var finished = false
    private fun status(message: String) {
        getSharedPreferences("muse-pair-screen", MODE_PRIVATE).edit().putString("status", message).apply()
    }
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int {
        if (active) return START_NOT_STICKY
        active = true
        val channel = "pairing"
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(channel, "Muse connection", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MusePairActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        startForeground(1, Notification.Builder(this, channel).setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("Open Pocket").setContentText("Connection in progress").setContentIntent(open).build())
        handler.postDelayed({ stopSelf() }, 6 * 60_000L)
        scope.launch {
            val send = intent?.action == SEND
            val result = try {
                if (!send) pair()
                val reply = sendMessage()
                if (reply == "Your Muse replied to the test.") {
                    getSharedPreferences("muse-pair-screen", MODE_PRIVATE).edit().putBoolean("verified", true).apply()
                    Store(this@MusePairService).use { ProviderBook(this@MusePairService,it).useVerifiedMuseIfUnset() }
                }
                reply
            } catch (cancelled: CancellationException) {
                currentCoroutineContext().ensureActive()
                if (send) "Timed out. Check your Muse conversation before retrying." else "Pairing interrupted. Reopen the helper and retry."
            } catch (_: AEADBadTagException) {
                "Saved credentials could not be opened."
            } catch (_: Exception) {
                if (send) "Delivery uncertain. Check your Muse conversation before retrying."
                else "Pairing did not finish. Check the desktop helper and retry."
            }
            finished = true
            status(result)
            stopSelf()
        }
        return START_NOT_STICKY
    }
    private suspend fun pair(): String {
        val initial = vault.load()
        require(initial.credentials == null)
        val sdk = requireNotNull(vault.read("sdk"))
        val id = initial.identity.takeIf { it.valid } ?: Identity.new().also { vault.save(State(identity = it)) }
        val listener = LocalServerSocket("ai.omiro.musepair.relay")
        server = listener
        status("Pair a new device in Muse. Select " + id.bleName + " in Muse.")
        // ADB terminates the local connection as shell (or root on an emulator).
        var socket = listener.accept()
        while (socket.peerCredentials.uid !in setOf(0, 2000)) {
            socket.close()
            socket = listener.accept()
        }
        peer = socket
        val out = DataOutputStream(socket.outputStream)
        val input = DataInputStream(socket.inputStream)
        out.writeUTF(id.bleName)
        out.flush()
        val mtu = java.util.concurrent.atomic.AtomicInteger(23)
        val transport = object : Transport {
            override fun mtu() = mtu.get()
            override fun disconnect() = synchronized(out) { out.writeShort(0); out.flush() }
            override fun send(packets: List<ByteArray>) = synchronized(out) {
                for (packet in packets) {
                    require(packet.size in 1..512)
                    out.writeShort(packet.size)
                    out.write(packet)
                }
                out.flush()
            }
        }
        val ctrl = Controller(SetupConfig(
            device = Device(id.nodeId, id.bleName, id.mac, "0.1"), transport = transport,
            sdkToken = sdk, window = 5.minutes,
            verify = { grant ->
                require(grant.apiUrlV2 in setOf("", "https://api.muse.ai"))
                require(grant.noiseHost in setOf("", "hatch.metaaivm.com"))
                TokenCheck(http).verify(grant)
            },
            save = { grant ->
                val creds = Credentials(grant.accessToken, grant.refreshToken, grant.tokenType, grant.username,
                    grant.apiUrl, grant.apiUrlV2, grant.noiseHost, System.currentTimeMillis() / 1000)
                vault.save(State(id, creds, sdkTokenReported = true))
            },
            progress = { status("Pairing " + id.bleName + " · " + it.state.toString()) }
        ))
        coroutineScope {
            val controller = async { ctrl.run() }
            val reader = launch(Dispatchers.IO) {
                try {
                    while (isActive) {
                        val size = input.readUnsignedShort()
                        if (size == 0) ctrl.onDisconnect() else {
                            require(size in 1..512)
                            mtu.set(input.readUnsignedShort().coerceIn(23, 517))
                            ctrl.onWrite(ByteArray(size).also(input::readFully))
                        }
                    }
                } catch (_: IOException) {
                    if (!controller.isCompleted) controller.cancel()
                }
            }
            try {
                controller.await()
                delay(1500) // Let the final BLE notification reach Muse before closing the relay.
                check(vault.load().credentials != null)
                synchronized(out) { out.writeShort(0xffff); out.flush() }
            } finally {
                closePeer()
                reader.cancel()
            }
        }
        check(vault.load().credentials != null)
        return "Paired. The desktop helper can close."
    }
    private suspend fun sendMessage(): String = coroutineScope {
        require(vault.load().credentials != null)
        val ready = CompletableDeferred<Unit>()
        val client = Client(Config(store = vault, displayName = "Open Pocket", version = "0.1",
            sdkToken = vault.read("sdk").orEmpty(), http = http,
            onState = { if (it.phase == Phase.Online) ready.complete(Unit) }))
        status("Verifying your Muse connection…")
        val link = launch { client.run() }
        try {
            withTimeout(60_000) { ready.await() }
            val marker = "POCKET-" + UUID.randomUUID().toString().take(8)
            status("Waiting for your Muse to reply…")
            val reply = withTimeout(120_000) {
                client.ask(AskInput.Text("Open Pocket connection test. Reply with this code: " + marker))
            }
            if (reply.text.contains(marker, ignoreCase = true)) "Your Muse replied to the test."
            else "Check your Muse conversation. The expected reply was not received."
        } finally { link.cancel() }
    }
    private fun closePeer() {
        peer?.let { socket ->
            runCatching { socket.shutdownInput() }
            runCatching { socket.shutdownOutput() }
            runCatching { socket.close() }
        }
    }
    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        closePeer()
        server?.let { runCatching { Os.shutdown(it.fileDescriptor, OsConstants.SHUT_RDWR) }; runCatching { it.close() } }
        active = false
        if (!finished) status("Connection stopped. Check Muse before repeating a send.")
        else getSharedPreferences("muse-pair-screen", MODE_PRIVATE).edit().putLong("updated", System.currentTimeMillis()).apply()
        super.onDestroy()
    }
}
