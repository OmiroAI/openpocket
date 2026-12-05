package ai.omiro.openpocket

import android.content.Context
import dev.wobsoriano.muse.*
import kotlinx.coroutines.*
import okhttp3.OkHttpClient

internal object MuseTranscript {
    @JvmStatic fun verifiedIdentity(context: Context): String? {
        val prefs = context.getSharedPreferences("muse-pair-screen", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("verified", false) && prefs.getString("status","") != "Your Muse replied to the test.") return null
        val state = MuseVault(context).state()
        return state.identity.nodeId.takeIf { state.credentials != null }
    }
    class ConnectionTimeout : java.io.IOException()

    @Throws(ConnectionTimeout::class)
    @JvmStatic fun send(context: Context, date: String, transcript: String, note: String, instructions: String) = runBlocking {
        val vault = MuseVault(context)
        val ready = CompletableDeferred<Unit>()
        val client = Client(Config(store = vault, displayName = "Open Pocket", sdkToken = vault.read("sdk").orEmpty(),
            http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build(),
            onState = { if (it.phase == Phase.Online) ready.complete(Unit) }))
        val link = launch { client.run() }
        try {
            withTimeoutOrNull(60_000) { ready.await() } ?: throw ConnectionTimeout()
            val message = listOf("Open Pocket recording · $date", instructions, note, transcript).filter { it.isNotBlank() }.joinToString("\n\n")
            withTimeout(180_000) { client.ask(AskInput.Text(message)) }
            Unit
        } finally { link.cancel() }
    }
}
