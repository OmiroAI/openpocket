package ai.omiro.openpocket

import java.io.ByteArrayOutputStream
import java.util.Base64
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class MuseTranscriptFileTest {
    private fun request(path: String, offset: Int) = buildJsonObject {
        put("path", path); put("offset", offset)
    }

    @Test fun completeUtf8FileRequiresFinalReceipt() {
        val text = "東京 café 🎙".repeat(2400)
        val file = MuseTranscriptFile(text)
        val bytes = ByteArrayOutputStream()
        var offset = 0
        while (true) {
            val chunk = file.read(request(file.path, offset))
            bytes.write(Base64.getDecoder().decode(chunk.getValue("data_b64").jsonPrimitive.content))
            offset = chunk.getValue("next_offset").jsonPrimitive.int
            assertFalse(file.confirmed.isCompleted)
            if (chunk.getValue("eof").jsonPrimitive.boolean) {
                file.confirm(buildJsonObject { put("receipt", chunk.getValue("receipt")) })
                break
            }
            assertFalse(chunk.containsKey("receipt"))
        }
        assertEquals(text, bytes.toString("UTF-8"))
        assertTrue(file.confirmed.isCompleted)
    }

    @Test fun rejectsOtherPathsGapsAndUnprovenReceipts() {
        val file = MuseTranscriptFile("fixture")
        assertFalse(file.ownsInvocation("file.read", request("/elsewhere", 0).toString()))
        for (args in listOf(request("/elsewhere", 0), request(file.path, -1), request(file.path, 4))) {
            assertTrue(runCatching { file.read(args) }.isFailure)
        }
        assertTrue(runCatching { file.confirm(buildJsonObject { put("receipt", "guess") }) }.isFailure)
        assertFalse(file.confirmed.isCompleted)
    }
}
