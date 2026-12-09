package ai.omiro.openpocket

import android.content.Context
import dev.wobsoriano.muse.State
import kotlinx.serialization.json.Json

internal class MuseVault(context: Context) : dev.wobsoriano.muse.Store {
    private val secrets = SecureStore(context)
    fun read(slot: String): String? = secrets.get("muse-direct:" + slot)
    fun write(slot: String, value: String) = secrets.put("muse-direct:" + slot, value)
    fun discardSdkToken() = secrets.remove("muse-direct:sdk")
    fun discardImport() = secrets.remove("muse-direct:pending-import")
    fun disconnect() {
        discardImport()
        secrets.remove("muse-direct:grant")
        secrets.remove("muse-direct:sdk")
    }
    fun state(): State = read("grant")?.let { Json.decodeFromString<State>(it) } ?: State()
    override suspend fun load() = state()
    override suspend fun save(state: State) = write("grant", Json.encodeToString(State.serializer(), state))
}
