"""Loopback bench receiver. Run with an unused port and adb reverse that port."""
import hashlib
import hmac
import json
import sys
from http.server import BaseHTTPRequestHandler, HTTPServer


class Receiver(BaseHTTPRequestHandler):
    deliveries = set()
    transcriptions = 0

    def do_POST(self):
        body = self.rfile.read(int(self.headers["Content-Length"]))
        if self.path == "/whisper":
            assert b"RIFF" in body and b"audio/wav" in body and b'name="model"' in body
            assert 'name="prompt"\r\n\r\nLake Wānaka\r\n'.encode() in body
            assert b"List decisions" not in body and b"Trail planning" not in body
            Receiver.transcriptions += 1
            self.send_response(200)
            self.end_headers()
            self.wfile.write(b'{"text":"A public country fixture."}')
        elif self.path == "/agent":
            expected = hmac.new(b"fixture-secret", body, hashlib.sha256).hexdigest()
            assert self.headers["X-Hub-Signature-256"] == "sha256=" + expected
            receipt = json.loads(body)
            assert self.headers["Idempotency-Key"] == receipt["recording_id"]
            assert receipt["transcript"] == "A public country fixture."
            assert receipt["agent_instructions"] == "List decisions"
            assert receipt["recording_context"] == "Trail planning"
            first = receipt["recording_id"] not in self.deliveries
            self.deliveries.add(receipt["recording_id"])
            assert Receiver.transcriptions == 1, "Routing retried inference"
            self.send_response(503 if first else 200)
            self.end_headers()
            if not first:
                self.wfile.write(json.dumps({"status": "accepted", "delivery_id": receipt["recording_id"]}).encode())
                print("Verified WAV, transcript, signature and retry without retranscription.", flush=True)
        else:
            self.send_error(404)


if __name__ == "__main__":
    HTTPServer(("127.0.0.1", int(sys.argv[1])), Receiver).serve_forever()
