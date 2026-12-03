# Set up Open Pocket

Install the preview APK or build from source using the README. In Settings choose **Find Pocket** (or **Change recorder**), grant Nearby devices permission and select your idle recorder. For a new, unpaired recorder, choose **Pair new Pocket**. The phone creates and stores its binding key. For a recorder bound elsewhere, enter its existing 16-character hexadecimal key. Keep the app open to discover recordings. First-time pairing and discovery were verified on Pixel 7 Pro.

## Record and process on your phone

Choose a transcription provider in the setup guide. Use Whisper on the phone, connect a Whisper API, or keep audio only. In Settings you can also enable summaries and connect an agent to receive transcripts. See [standalone processing](architecture/standalone.md) for the provider choices and delivery workflow.

On the Record screen choose the phone microphone or Pocket. Pause, resume and save from the recording controls. Saving a phone recording or downloading a Pocket recording starts its configured processing. Open Library to read the transcript or share the audio.

## Optional server for legacy audio API clients

The standalone Android app sends transcripts directly to its configured agent. The following service accepts audio from clients that implement the legacy upload API.

On a Linux host with Docker Compose and Tailscale, choose a private directory outside the checkout and run:

```sh
umask 077
mkdir -p data tls
sudo chown 10000:10000 data
printf 'OPENPOCKET_UPLOAD_TOKEN=%s\nOPENPOCKET_AGENT_TOKEN=%s\n' \
  "$(openssl rand -hex 32)" "$(openssl rand -hex 32)" > backend.env
```

Issue a trusted certificate for your own full MagicDNS hostname using `tailscale cert --cert-file tls/server.crt --key-file tls/server.key YOUR_HOSTNAME`. Keep the key private. Create a private Compose environment file with absolute paths:

```dotenv
OPENPOCKET_BIND_IP=YOUR_HOST_TAILSCALE_IPV4
OPENPOCKET_HTTPS_PORT=8448
OPENPOCKET_DATA_DIR=/absolute/private/data
OPENPOCKET_ENV_FILE=/absolute/private/backend.env
OPENPOCKET_TLS_DIR=/absolute/private/tls
```

From the checkout run `docker compose --env-file /absolute/private/compose.env -f deploy/compose.yaml up -d --build`. Configure the API client with the HTTPS address and upload token. Keep the agent token on trusted server-side consumers. Plan certificate renewal and backups before relying on the service.

See [development and integration](development.md) for agent setup and [worker setup](worker.md) for optional server-side transcription.

Enable **Share approximate recording location with agent** in Settings to attach rounded coordinates to new recordings. The app samples location while open and matches a fix within two minutes of recording start. Older recordings and unavailable fixes have no location. Attached coordinates appear in Details and travel in the delivery metadata.
Use the Pocket controls on the Record screen to start, pause, resume or stop the selected recorder. The app waits for acknowledgment. Stopping triggers discovery.
