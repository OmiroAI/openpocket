# Standalone processing

The existing app already captures phone audio, downloads Pocket files, stores local recording metadata in SQLite, and protects credentials with Android Keystore. Previously the API accepted audio and a Python worker coordinated transcription and agent processing. The mobile workflow keeps the existing capture paths and moves chunk checkpoints, transcripts, provider selection and routing into the phone. The legacy audio API remains available for existing destinations.

## Configure providers

On first launch choose **Use this phone**, **Use a Whisper API**, or **Maybe later** to record without automatic transcription. The phone option downloads Base Q5 (57 MiB) immediately. Settings shows download progress, retry and offline readiness. Files come from a public Hugging Face revision pinned in the app. The downloader checks file length and SHA-256 before publishing the finished file in private storage.

**Settings → Transcription → Add provider** saves another named setup. For phone providers select a speech model and CPU or Vulkan GPU when available. CPU is the measured default for Pixel 7 Pro. For an API enter the full HTTPS transcription endpoint (for example `https://speech.example/v1/audio/transcriptions`), its model identifier and an optional bearer key. Any reachable compatible service works, including one reached over a private network. It receives mono 16 kHz WAV chunks via multipart POST with `file`, `model` and `response_format=json`. The response contains a `text` string.

Tap a provider's radio button to make it the default. **Transcribe new recordings** can be paused while keeping the default and other providers. For eligible local audio without a job, open recording details and choose **Transcribe with…**. **Names and common phrases** supplies optional app-wide spelling hints (up to 800 characters). Each local Whisper chunk receives them as its initial prompt. API providers receive the same UTF-8 text in the optional `prompt` field. Model support determines how strongly a hint influences spelling.

Choose the transcript destination independently. **None** keeps the transcript on the phone. **Hermes** accepts a webhook route configured for GitHub-style HMAC signing. Enter its route secret and allow the event `recording.transcribed`. **Grok Bot** uses the POST URL and bearer key from a webhook-triggered routine. HTTP 200 confirms the run started. **Muse** and **Generic webhook** use the JSON contract below. Choose Muse and copy its setup message to connect a compatible receiver. [Grok Bot routine triggers](https://docs.x.ai/grok-bot/skills-routines-and-automations) Selecting a preset alone does not connect a vendor account. Secrets and endpoint snapshots are encrypted locally. [Hermes webhook route configuration](https://hermes-agent.nousresearch.com/docs/user-guide/messaging/webhooks)

The receiver gets a JSON object with version, recording ID, creation time, duration in seconds, transcript, and optional approximate location. An HTTP 2xx acknowledges receipt. Deduplicate retries using the Idempotency-Key header. Audio stays on the phone when using local Whisper with a transcript receiver.

## Lifecycle

The saved provider list and default selection live in SQLite. Endpoint credentials, spelling hints and job configuration snapshots use Android Keystore-backed encryption. Existing single-provider installations retain their default and destination on upgrade. Editing or removing a provider preserves snapshots already assigned to jobs. A SQLite trigger binds new recordings to the current provider profile at insertion. Subsequent settings changes apply to new recordings. Older local audio can be enrolled explicitly in Details. Legacy uploads already attempted retain their original destination. WorkManager runs unique background jobs, retries with backoff, and persists across process exits. The worker decodes audio incrementally, mixes to mono and resamples. Each completed 30-second chunk commits its transcript and cursor in a single update. Routing can retry without repeating inference. Details shows completed chunks, transcript text and retry actions. Android background quotas can delay work.

The reusable C++ entry points live in `core/whisper` and have no JNI or Android includes. The transcription provider contract uses ordinary PCM buffers and text. SQLite schema, chunk ordering, webhook payload and the pinned C++ inference library can be used independently of Android. Android adapters own MediaCodec, JNI, WorkManager, permissions, storage and Keystore. An iOS port needs audio decoding, scheduling, Keychain and UI adapters. The current Android Java implementation itself is not an iOS binary.

## Device acceptance

The isolated `-PstandaloneBench` debug build installs under its own application ID. On Pixel 7 Pro, its WorkManager job decoded an AAC copy of the public JFK fixture, ran the packaged Base model, checkpointed a chunk and stored a readable transcript in SQLite. The HTTP fixture also verified WAV multipart input, signed Hermes payload and recovery after an initial 503 with one transcription request. These checks use a local receiver. Verify each operator's endpoint and credentials separately.

To reproduce, build both debug APKs with `-PstandaloneBench`, install them, and stage the AAC fixture as `files/bench.m4a` in the isolated app sandbox. Optionally stage the checksum-verified Base model as `files/base-q5_1.bin` to skip downloading it. Run `adb shell am instrument -w -e mode standalone ai.omiro.openpocket.standalonebench.test/ai.omiro.openpocket.BenchInstrumentation`. For HTTP coverage, run `python3 tools/processing_fixture.py PORT` on loopback, use `adb reverse tcp:PORT tcp:PORT`, and add `-e fixturePort PORT`. Cleartext HTTP for this fixture is enabled only in the isolated debug build.

## User-selectable model catalog

Settings reads the bundled `core/models/whisper.json` catalog and shows the runtime, model family, quantization and download size. Android includes Base Q5, Base Q8, Small Q5, Medium Q5, full Large V3 Q5 and Large V3 Turbo Q5. Both processors share the downloaded weights. The downloader and the recorder's background transcription worker use the same stable variant ID and pinned file digest. Existing profiles keep their IDs. Choose a different model for future recordings in **Settings → Transcription → Edit**.

## Proposed device-aware model downloads

The user chooses a model family once in Settings. Show the recommended model for this phone, download size, and where transcription will run before the user taps **Download**. After installation, show readiness offline and the execution path, for example **Encoder on Neural Engine · decoder on CPU** when verified. Keep remote Whisper and transcript destinations independent.

Ship a small, versioned catalog with the app. One family such as Large V3 Turbo can have multiple variants. Each entry identifies the runtime already included in the app, the files required together (including encoder or tokenizer assets where applicable), immutable Hugging Face revisions, sizes, SHA-256 digests, license, and supported hardware and OS/runtime versions. Use public, ungated files for account-free downloads. The phone contacts Hugging Face for the selected files. Audio stays local. The existing Android downloader already verifies new ggml downloads from a pinned revision. [Hugging Face download revisions](https://huggingface.co/docs/huggingface_hub/package_reference/file_download)

Share catalog and selection rules across platforms. Platform adapters report chipset, available runtime, memory and disk budget. Match a tested variant before downloading. Install the complete verified set atomically, load it and run a small known-input check. Recheck on an OS or runtime change. If the check fails, show the available CPU fallback and any additional download size. Keep the last working installation and queue checkpoint. Pin the model variant to each in-progress transcript so a settings change cannot mix variants across chunks.

| Target | Candidate path and evidence required |
|---|---|
| Pixel 7 Pro | Keep Base Q5 on CPU as the measured default. The [benchmark](../product/whisper-benchmark.md) covers 15-minute clips with CPU and hybrid Turbo. Base Q8 is an optional faster variant. |
| iPhone | Pair whisper.cpp weights with a compatible Core ML encoder. Verify Neural Engine placement and sustained performance on each supported device class. [whisper.cpp Core ML support](https://github.com/ggml-org/whisper.cpp#core-ml-support) |
| Samsung Android | Match the specific Snapdragon or Exynos chipset, runtime availability and tested model export. Maintain separate compatibility entries. [LiteRT NPU support](https://developers.google.com/edge/litert/next/npu) |
| Unlisted device | Offer the portable CPU model when the app supports its architecture and it has sufficient memory and storage. Identify it as the compatibility option. |

To recommend a variant, compare it with the CPU baseline from audio input through saved transcript on public speech, including a sustained 30–60 minute run. Record transcript quality, cold start, elapsed time, peak memory, energy and thermal throttling, along with which stages actually used the accelerator. Keep experimental variants out of automatic selection until the complete path has been verified.

## Agent instructions and recording context

Settings offers agent setup steps alongside the destination fields. Grok Bot uses a webhook routine. Choosing Muse shows **Copy setup message** directly above the connection fields. Paste the message into Muse, edit the suggested workflow if desired, then enter the connection address and any API key in Open Pocket. The copied message gives Muse the receiver requirements and asks it to walk the user through any service they need to connect.

**Agent instructions** apply to newly queued jobs. **Recording context** in Library is an optional note for one recording. Turn on **Review before sending** to hold each finished transcript until the user adds any context and taps **Send to agent** in Details. Automatic sending remains the default. The app keeps local notes editable after delivery and freezes the outgoing note when sending begins, so retries use the original content. Agent payloads omit blank fields and otherwise include `agent_instructions` and `recording_context`. Neither field goes to the transcription provider.

## Proposed local titles and descriptions

Offer an optional model download under **On this phone** to suggest an editable title and a one-sentence description from the finished transcript. Run it after Whisper releases its memory. The original transcript stays available if generation fails. Short recordings with little usable speech should retain the date-based title. Long recordings would need section summaries followed by a final pass.

A first candidate is the 4-bit Gemma 3 1B instruction model. The published LiteRT-LM CPU benchmark reports 529 MB of model weights and 1,009 MB peak resident memory on a Galaxy S24 Ultra. Measure the packaged download, latency, peak memory and factual accuracy on Pixel 7 Pro before shipping it. Compare generated titles with a transcript excerpt, including multilingual speech and long meetings. [Mobile model card and measurements](https://huggingface.co/litert-community/Gemma3-1B-IT)
