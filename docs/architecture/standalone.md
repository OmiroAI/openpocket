# Standalone processing

The existing app already captures phone audio, downloads Pocket files, stores local recording metadata in SQLite, and protects credentials with Android Keystore. Previously the API accepted audio and a Python worker coordinated transcription and agent processing. The mobile workflow keeps the existing capture paths and moves chunk checkpoints, transcripts, provider selection and routing into the phone. The legacy audio API remains available for existing destinations.

## Configure providers

In Settings choose **Configure providers**. Pick **On device** and a model or **Remote Whisper** and the full HTTPS transcription endpoint, model name and optional bearer token. Choose **Download model for offline use** to fetch a model before going offline. Otherwise On device downloads the quantized model to private storage on first use and verifies its SHA-256 before installation. Use a Tailscale HTTPS endpoint for private remote access. Remote Whisper receives mono 16 kHz WAV chunks as multipart requests with model and response format fields. The response must contain a text string.

Choose the transcript destination independently. **None** keeps the transcript on the phone. **Hermes** accepts a webhook route configured for GitHub-style HMAC signing. Enter its route secret and allow the event `recording.transcribed`. **Grok Bot** uses the POST URL and bearer key from a webhook-triggered routine. HTTP 200 confirms the run started. **Muse** and **Generic webhook** use the JSON contract below. Point Muse at a compatible transcript inbox or bridge. [Grok Bot routine triggers](https://docs.x.ai/grok-bot/skills-routines-and-automations) Selecting a preset alone does not connect a vendor account. Secrets and endpoint snapshots are encrypted locally. [Hermes webhook route configuration](https://hermes-agent.nousresearch.com/docs/user-guide/messaging/webhooks)

The receiver gets a JSON object with version, recording ID, creation time, duration in seconds, transcript, and optional approximate location. An HTTP 2xx acknowledges receipt. Deduplicate retries using the Idempotency-Key header. Audio stays on the phone when using local Whisper with a transcript receiver.

## Lifecycle

A SQLite trigger binds new recordings to the current provider profile at insertion. Subsequent settings changes apply to new recordings. Older local audio can be enrolled explicitly in Details. Legacy uploads already attempted retain their original destination. WorkManager runs unique background jobs, retries with backoff, and persists across process exits. The worker decodes audio incrementally, mixes to mono and resamples. Each completed 30-second chunk commits its transcript and cursor in a single update. Routing can retry without repeating inference. Details shows completed chunks, transcript text and retry actions. Android background quotas can delay work.

The reusable C++ entry points live in `core/whisper` and have no JNI or Android includes. The transcription provider contract uses ordinary PCM buffers and text. SQLite schema, chunk ordering, webhook payload and the pinned C++ inference library can be used independently of Android. Android adapters own MediaCodec, JNI, WorkManager, permissions, storage and Keystore. An iOS port needs audio decoding, scheduling, Keychain and UI adapters. The current Android Java implementation itself is not an iOS binary.

## Device acceptance

The isolated `-PstandaloneBench` debug build installs under its own application ID. On Pixel 7 Pro, its WorkManager job decoded an AAC copy of the public JFK fixture, ran the packaged Base model, checkpointed a chunk and stored a readable transcript in SQLite. The HTTP fixture also verified WAV multipart input, signed Hermes payload and recovery after an initial 503 with one transcription request. These checks use a local receiver. Verify each operator's endpoint and credentials separately.

To reproduce, build both debug APKs with `-PstandaloneBench`, install them, and stage the AAC fixture as `files/bench.m4a` in the isolated app sandbox. Optionally stage the checksum-verified Base model as `files/base-q5_1.bin` to skip downloading it. Run `adb shell am instrument -w -e mode standalone ai.omiro.openpocket.standalonebench.test/ai.omiro.openpocket.BenchInstrumentation`. For HTTP coverage, run `python3 tools/processing_fixture.py PORT` on loopback, use `adb reverse tcp:PORT tcp:PORT`, and add `-e fixturePort PORT`. Cleartext HTTP for this fixture is enabled only in the isolated debug build.
