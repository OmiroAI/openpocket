package ai.omiro.openpocket

import dev.wobsoriano.muse.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlin.time.Duration.Companion.seconds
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
            if (chunk.getValue("eof").jsonPrimitive.boolean) {
                file.confirm(buildJsonObject { put("receipt", chunk.getValue("receipt")) })
                break
            }
            assertFalse(chunk.containsKey("receipt"))
        }
        assertEquals(text, bytes.toString("UTF-8"))
    }

    @Test fun rejectsOtherPathsGapsAndUnprovenReceipts() {
        val file = MuseTranscriptFile("fixture")
        assertFalse(file.ownsInvocation("file.read", request("/elsewhere", 0).toString()))
        for (args in listOf(request("/elsewhere", 0), request(file.path, -1), request(file.path, 4))) {
            assertTrue(runCatching { file.read(args) }.isFailure)
        }
        assertTrue(runCatching { file.confirm(buildJsonObject { put("receipt", "guess") }) }.isFailure)
    }

    @Test fun failedSubscriptionNeverPosts() = runBlocking {
        for (status in listOf(403, null)) {
            val inbound = Channel<Inbound>(1)
            if (status == null) inbound.close() else inbound.send(Inbound.Head(status))
            val error = runCatching {
                MuseTranscript.deliver(inbound, MuseTranscriptFile("note"), { fail("posted") }, {}, { 0 })
            }.exceptionOrNull()
            assertTrue(error is MuseTranscript.BeforeSend)
        }
    }

    @Test fun handlesEarlyReadAndWaitsForReceiptReplyToDrain() = runBlocking {
        withTimeout(3000) {
            val file = MuseTranscriptFile("synthetic")
            val inbound = Channel<Inbound>()
            val read = CompletableDeferred<JsonObject>()
            val posted = CompletableDeferred<Unit>()
            val draining = CompletableDeferred<Unit>()
            var queued = 1L
            val transfer = launch(start = CoroutineStart.UNDISPATCHED) {
                MuseTranscript.deliver(inbound, file, { prompt ->
                    assertEquals(file.prompt, prompt)
                    posted.complete(Unit)
                    read.await() // Muse invokes file.read before the POST response.
                }, { event ->
                    read.complete(file.read(Json.parseToJsonElement(event.str("params_json")).jsonObject))
                }, { draining.complete(Unit); queued })
            }
            assertFalse(posted.isCompleted)
            inbound.send(Inbound.Head(200))
            posted.await()
            val event = buildJsonObject {
                put("event", "client.invoke")
                putJsonObject("payload") {
                    put("invoke_id", "read-1")
                    put("command_id", "file.read")
                    put("params_json", request(file.path, 0).toString())
                }
            }
            inbound.send(Inbound.Chunk("$event\n".toByteArray(), DuplexSink()))
            val receipt = read.await().getValue("receipt")
            val args = buildJsonObject { put("receipt", receipt) }
            val send = CompletableDeferred<Unit>()
            val handled = CompletableDeferred<Unit>()
            // Mirror Session.invoke -> runCommand -> withTimeout -> handler.
            launch {
                val handler = file.commands.single { it.name == "file.received" }.handler!!
                val result = withTimeout(1000) { handler.handle(args.toString(), 1.seconds) }
                assertEquals(true, result!!.jsonObject["received"]!!.jsonPrimitive.boolean)
                handled.complete(Unit)
                send.await()
            }
            handled.await()
            yield()
            assertFalse(draining.isCompleted)
            assertTrue(transfer.isActive)
            send.complete(Unit)
            draining.await()
            assertTrue(transfer.isActive)
            queued = 0
            transfer.join()
        }
    }

    @Test fun cancelledReplyDoesNotConfirmDelivery() = runBlocking {
        val file = MuseTranscriptFile("note")
        val receipt = file.read(request(file.path, 0)).getValue("receipt")
        val args = buildJsonObject { put("receipt", receipt) }
        val invocation = launch(start = CoroutineStart.UNDISPATCHED) {
            val handler = file.commands.single { it.name == "file.received" }.handler!!
            withTimeout(1000) { handler.handle(args.toString(), 1.seconds) }
            awaitCancellation()
        }
        invocation.cancelAndJoin()
        val error = runCatching { withTimeout(1000) { file.awaitReply { 0 } } }.exceptionOrNull()
        assertTrue(error is IllegalStateException && error !is CancellationException)
    }
}
