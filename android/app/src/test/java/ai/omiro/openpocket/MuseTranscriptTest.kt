package ai.omiro.openpocket

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class MuseTranscriptTest {
    @Test fun setupAndNotesUseSameSideChatAcrossRestarts() {
        val chat = MuseTranscript.sideChatId("example-user", "paired-device")
        assertEquals(chat, MuseTranscript.sideChatId("example-user", "new-pairing"))
        assertNotEquals(chat, MuseTranscript.sideChatId("other-user", "paired-device"))
        assertNotEquals(MuseTranscript.sideChatId("", "first"), MuseTranscript.sideChatId("", "second"))
        for (text in listOf(MuseTranscript.DEFAULT_INSTRUCTIONS, "Synthetic note")) {
            val body = MuseTranscript.chatBody(MuseTranscript.sideChatId("example-user", "paired-device"), "paired-device", text)
            val json = Json.parseToJsonElement(body.decodeToString()).jsonObject
            assertEquals(chat, json["session_id"]?.jsonPrimitive?.content)
            assertEquals(text, json["message"]?.jsonPrimitive?.content)
        }
    }

    @Test fun defaultAndExplicitChatSelection() {
        assertEquals(MuseTranscript.DEFAULT_CHAT_ID, MuseTranscript.selectedChat(null, null))
        assertEquals("previous", MuseTranscript.selectedChat(null, "previous"))
        assertEquals("selected", MuseTranscript.selectedChat("selected", "previous"))
    }

    @Test fun deliveryRequiresAMessageId() {
        for (receipt in listOf("""{"message_id":"one"}""", """{"result":{"message_id":"two"}}"""))
            assertTrue(MuseTranscript.acknowledged(receipt.toByteArray()))
        for (receipt in listOf("{}", """{"message_id":null}""", """{"message_id":" "}"""))
            assertFalse(MuseTranscript.acknowledged(receipt.toByteArray()))
    }
}
