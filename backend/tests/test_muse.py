import json
import socketserver
import threading
from pathlib import Path

from starlette.testclient import TestClient
from openpocket_backend.muse import create_bridge


def test_gadget_receipts(tmp_path):
    requests = []
    reply = {"ok": True}

    class Gadget(socketserver.StreamRequestHandler):
        def handle(self):
            requests.append(json.loads(self.rfile.readline()))
            self.wfile.write(json.dumps(reply).encode() + b"\n")

    path = tmp_path / "sdk.sock"
    key = "t" * 32
    db = tmp_path / "receipts.db"
    def client():
        return TestClient(create_bridge(db, path, key))

    body = {"recording_id": "1" * 64, "version": 1, "duration_seconds": 12,
            "created_at": "2000-01-01T12:00:00Z", "transcript": "Synthetic speech.",
            "location": "1.23,4.56", "recording_context": "Planning", "agent_instructions": "Extract decisions."}
    headers = {"idempotency-key": body["recording_id"], "authorization": "Bearer " + key}
    assert client().post("/transcripts", json=body).status_code == 401
    assert client().post("/transcripts", json=body, headers=headers).status_code == 503
    with socketserver.UnixStreamServer(str(path), Gadget) as sdk:
        worker = threading.Thread(target=sdk.serve_forever, daemon=True)
        worker.start()
        try:
            assert client().post("/transcripts", json=body, headers=headers).json()["status"] == "posted_to_muse"
            assert client().post("/transcripts", json=body, headers=headers).status_code == 200
            assert client().post("/transcripts", json=dict(body, transcript="changed"), headers=headers).status_code == 409
            assert len(requests) == 1 and requests[0].keys() == {"message"}
            assert all(value in requests[0]["message"] for value in ("Extract decisions.", "Synthetic speech.", "Planning", body["created_at"], body["location"]))
            assert b"Synthetic speech." not in Path(db).read_bytes()
            body["recording_id"] = headers["idempotency-key"] = "2" * 64
            reply.update(ok=False, sent="unknown")
            assert client().post("/transcripts", json=body, headers=headers).status_code == 409
            assert client().post("/transcripts", json=body, headers=headers).status_code == 409
            assert len(requests) == 2
        finally:
            sdk.shutdown()
            worker.join()
