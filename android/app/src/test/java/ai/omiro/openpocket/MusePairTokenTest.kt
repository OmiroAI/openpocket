package ai.omiro.openpocket

import java.util.Base64
import org.junit.Assert.*
import org.junit.Test

class MusePairTokenTest {
    private val credentials = """"access_token":"sample","refresh_token":"refresh","token_type":"device" """
    private fun token(c: String) = "musepair1." + Base64.getUrlEncoder().withoutPadding().encodeToString(
        """{"identity":{"mac":"02:00:00:00:00:01"},"credentials":{$c}}""".toByteArray())

    @Test fun preservesDesktopNodeIdentity() {
        assertEquals("homelink-000001", MusePairToken.decode(token(credentials)).identity.nodeId)
    }

    @Test fun rejectsIncompleteGrantAndCustomServer() {
        for (bad in listOf(token(""), token(credentials + ""","api_url_v2":"https://example.org" """),
            "musepair2.AA", "musepair1." + "a".repeat(65536))) {
            assertTrue(runCatching { MusePairToken.decode(bad) }.isFailure)
        }
    }
}
