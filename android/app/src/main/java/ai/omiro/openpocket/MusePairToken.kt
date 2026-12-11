package ai.omiro.openpocket

import dev.wobsoriano.muse.State
import dev.wobsoriano.muse.pairing.TokenCheck
import java.util.Base64
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

internal object MusePairToken {
    const val MAX_LENGTH = 65536
    fun decode(token: String): State {
        require(token.length <= MAX_LENGTH && token.startsWith("musepair1."))
        val bytes = Base64.getUrlDecoder().decode(token.substringAfter('.'))
        val state = Json.decodeFromString<State>(bytes.toString(Charsets.UTF_8))
        val grant = requireNotNull(state.credentials)
        require(state.identity.valid && grant.tokenType == "device")
        require(grant.accessToken.isNotBlank() && grant.refreshToken.isNotBlank())
        require(grant.apiUrl.isEmpty() && grant.apiUrlV2.isEmpty() && grant.noiseHost.isEmpty())
        return state.copy(sdkTokenReported = true)
    }

    suspend fun verify(state: State, http: OkHttpClient) {
        val c = requireNotNull(state.credentials)
        TokenCheck(http).verify(dev.wobsoriano.muse.pairing.Result(c.accessToken, c.refreshToken,
            c.tokenType, c.username, "", "", ""))
    }
}
