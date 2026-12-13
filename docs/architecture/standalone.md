# Standalone processing

The existing app already captures phone audio, downloads Pocket files, stores local recording metadata in SQLite, and protects credentials with Android Keystore. Previously the API accepted audio and a Python worker coordinated transcription and agent processing. The mobile workflow keeps the existing capture paths and moves chunk checkpoints, transcripts, provider selection and routing into the phone. Android keeps legacy delivery records locally and sends new transcripts through its configured agent integration.

## Record and Library

[MainActivity](../../android/app/src/main/java/ai/omiro/openpocket/MainActivity.java) shares capture controls and the download card across recording sources. [Store](../../android/app/src/main/java/ai/omiro/openpocket/Store.java) selects the newest three rows for Record. [SyncEngine](../../android/app/src/main/java/ai/omiro/openpocket/SyncEngine.java) limits automatic reconnection and reports batch progress. See the [visual design](../product/visual-design.md), [sync workflow](../protocol/sync-workflow.md) and [recent recordings bench](../../android/app/src/androidTest/java/ai/omiro/openpocket/BenchInstrumentation.java).

### Recording times

[Protocol](../../android/app/src/main/java/ai/omiro/openpocket/Protocol.java) interprets [Pocket filenames](../protocol/recorder.md#binding-and-clock) as UTC. Phone capture already supplies an absolute start time. Store sorts both sources by epoch milliseconds. Schema 15 rebuilds existing Pocket start times from valid filenames, including entries whose original has been deleted. Phone timestamps, recording IDs and delivery history stay unchanged.

The app groups and displays recordings in the phone’s current time zone, using the offset applicable when each recording began. Transcript exports use local time. New Muse messages include the local offset and webhook timestamps remain UTC. See [ProtocolTest](../../android/app/src/test/java/ai/omiro/openpocket/ProtocolTest.java) and the [capture-times upgrade check](../../android/app/src/androidTest/java/ai/omiro/openpocket/BenchInstrumentation.java).

## Phone recording

While recording on this phone, the waveform shows recent microphone levels. Pause freezes the waveform and timer. Save finishes the recording. The trash icon opens a confirmation; discarding removes the current audio before a Library entry or transcription job is created.

## Configure providers

On first launch choose **Use this phone**, **Use a Whisper API**, or **Keep audio only** to record without automatic transcription. The phone option opens the model picker with Whisper Base Q5 (57 MiB) selected. Save the selection to download it. Settings shows download progress, retry and offline readiness. Files come from a public Hugging Face revision pinned in the app. The downloader checks file length and SHA-256 before publishing the finished file in private storage.

**Settings → Transcription → Add provider** saves another named setup. For phone providers select a speech model and CPU or Vulkan GPU when available. CPU is the measured default for Pixel 7 Pro. For an API enter the full HTTPS transcription endpoint (for example `https://speech.example/v1/audio/transcriptions`), its model identifier and an optional bearer key. Any reachable compatible service works, including one reached over a private network. It receives mono 16 kHz WAV chunks via multipart POST with `file`, `model` and `response_format=json`. The response contains a `text` string. A LiteLLM endpoint can route this request to MOSS-Transcribe-Diarize 0.9B when it returns the model’s compact timestamped speaker text in that field. Recognized turns are saved on separate lines with their start and end times; unrecognized text is retained as returned. Library and the shared transcript file use the saved text. Each 30-second request has its own speaker labels and relative timestamps, so matching labels across chunks do not establish the same person. The chunk heading gives its recording start time. A live LiteLLM/MOSS two-speaker check remains unverified; offline checks do not establish service compatibility.

Tap a provider's radio button to make it the default. **Transcribe new recordings** can be paused while keeping the default and other providers. Queued jobs finish when automatic transcription is switched off. For eligible local audio without a job, open the recording’s **⋮** menu and choose **Transcribe with…**. **Names and common phrases** supplies optional app-wide spelling hints (up to 800 characters). Each local Whisper chunk receives them as its initial prompt. API providers receive the same UTF-8 text in the optional `prompt` field. Model support determines how strongly a hint influences spelling.

Tap a recording during transcription to see the percentage of audio processed, the processed and total durations, and text from completed audio chunks. Leave the details open to watch progress. Each checkpoint covers up to 30 seconds of audio. The final transcript appears when processing completes.

Choose a summary provider during first-run setup or in Settings → Summaries. Options include on-device Gemma 3, on-device excerpts, Codex, a custom OpenAI-compatible model, and Off. [Summary setup and sharing](../setup-summaries.md)

From a recording’s **⋮** menu, choose **Share audio** or **Share transcript**, then select an app in the Android Sharesheet. Audio requires a downloaded or phone-recorded file. Transcripts share as UTF-8 text files containing the recording title, date, full transcript, and any saved context and summary. The filename includes the date and title. Sharing works independently of the transcription and agent settings.

Choose the transcript destination independently. **None** keeps the transcript on the phone. **Hermes** accepts a signed webhook created by the agent through the Open Pocket skill. Android checks the returned delivery ID and accepts either a new admission or a confirmed duplicate. The agent processes the transcript after admission. **Grok Bot** accepts a routine's POST address and bearer key directly from the phone. HTTP 200 means the bot started the routine. **Paired Muse** uses [MuseTranscript](../../android/app/src/main/java/ai/omiro/openpocket/MuseTranscript.kt) to select the recording chat (explicit override, then the chat remembered for the Muse username, then the default), send note-handling instructions, subscribe before posting the recording prompt, and publish one [read-only transcript file](../../android/app/src/main/java/ai/omiro/openpocket/MuseTranscriptFile.kt) per transfer. Muse must return the receipt from the final chunk after sequential reads. Open Pocket waits for the SDK to finish the receipt command and drain the WebSocket write queue before closing the session. [File delivery tests](../../android/app/src/test/java/ai/omiro/openpocket/MuseTranscriptFileTest.kt). [Pairing and recovery](../setup-muse.md) [Side-chat contract tests](../../android/app/src/test/java/ai/omiro/openpocket/MuseTranscriptTest.kt). **Generic webhook** accepts a compatible user-supplied receiver. Destination credentials and queued job settings are encrypted locally. [Grok Bot routines](https://docs.grok.com/grok-bot/skills-routines-and-automations) · [Muse setup](../setup-muse.md) · [Hermes webhook setup](https://hermes-agent.nousresearch.com/docs/user-guide/messaging/webhooks)

The receiver gets a JSON object with version, recording ID, creation time, duration in seconds, transcript, and optional approximate location. An HTTP 2xx acknowledges receipt. Deduplicate retries using the Idempotency-Key header. Audio stays on the phone when using local Whisper with a transcript receiver.

## Lifecycle

The saved provider list and default selection live in SQLite. Endpoint credentials, spelling hints and job configuration snapshots use Android Keystore-backed encryption. Existing single-provider installations retain their default and destination on upgrade. Editing or removing a provider preserves snapshots already assigned to jobs. A SQLite trigger binds new recordings to the current provider profile at insertion. Subsequent settings changes apply to new recordings. Older local audio can be enrolled explicitly in Details. Legacy uploads already attempted retain their original destination. WorkManager runs unique background jobs, retries with backoff, and persists across process exits. The worker decodes audio incrementally, mixes to mono and resamples. Each completed 30-second chunk commits its transcript and cursor in a single update. Routing can retry without repeating inference. Details shows completed chunks, transcript text and retry actions. Android background quotas can delay work.

The reusable C++ entry points live in `core/whisper` and have no JNI or Android includes. The transcription provider contract uses ordinary PCM buffers and text. SQLite schema, chunk ordering, webhook payload and the pinned C++ inference library can be used independently of Android. Android adapters own MediaCodec, JNI, WorkManager, permissions, storage and Keystore. An iOS port needs audio decoding, scheduling, Keychain and UI adapters. The current Android Java implementation itself is not an iOS binary.

## Device acceptance

The isolated `-PstandaloneBench` debug build installs under its own application ID. On Pixel 7 Pro, its WorkManager job decoded an AAC copy of the public JFK fixture, ran the packaged Base model, checkpointed a chunk and stored a readable transcript in SQLite. The HTTP fixture also verified WAV multipart input, signed Hermes payload and recovery after an initial 503 with one transcription request. These checks use a local receiver. Verify each operator's endpoint and credentials separately.

To reproduce, build both debug APKs with `-PstandaloneBench`, install them, and stage the AAC fixture as `files/bench.m4a` in the isolated app sandbox. Optionally stage the checksum-verified Base model as `files/base-q5_1.bin` to skip downloading it. Run `adb shell am instrument -w -e mode standalone ai.omiro.openpocket.standalonebench.test/ai.omiro.openpocket.BenchInstrumentation`. For HTTP coverage, run `python3 tools/processing_fixture.py PORT` on loopback, use `adb reverse tcp:PORT tcp:PORT`, and add `-e fixturePort PORT`. Cleartext HTTP for this fixture is enabled only in the isolated debug build.

## User-selectable model catalog

Settings reads the bundled `core/models/whisper.json` catalog and shows the runtime, model family, quantization and download size. Android includes Base Q5, Base Q8, Small Q5, Medium Q5, full Large V3 Q5 and Large V3 Turbo Q5. Both processors share the downloaded weights. The downloader and the recorder's background transcription worker use the same stable variant ID and pinned file digest. Existing profiles keep their IDs. Choose a different model for future recordings in **Settings → Transcription → Edit**.

SenseVoice Small is a CPU option for Mandarin, Cantonese, English, Japanese and Korean. Settings shows the language limits before download. Both Pocket imports and phone recordings use the model ID saved with the processing job. For SenseVoice, [LocalSenseVoice](../../android/app/src/main/java/ai/omiro/openpocket/LocalSenseVoice.java) verifies the quantized ONNX model and its token table and uses the [Sherpa Android build](../development.md#sensevoice-android-build) to decode the same mono 16 kHz chunks as Whisper. Spelling prompts and Vulkan are Whisper options. For offline acceptance, run the standalone background bench with `-e model sensevoice-small-int8` after installing the model in the bench app and disconnecting networking.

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

Settings offers a copyable setup request for each supported agent. You can edit the workflow in the agent's chat. For Grok Bot, open the routine on desktop and copy **POST to** and **key**. Each setup offers a synthetic test before saving.

For Hermes, install the current [Open Pocket skill](../../integrations/hermes/open-pocket/SKILL.md) on the gateway host. Copy the request into the owner's Hermes chat. The skill creates a new HMAC route and returns an encrypted setup reply. Tap **Paste setup reply**, review the HTTPS address, then test and save. The public device key in the request expires after 30 minutes and each new request replaces the previous key. The phone holds the private key in Android Keystore. The reply binds the route's HTTPS address to its signing secret. Manual entry remains available for existing routes. In a test, Hermes accepts a signed recording event, Muse acknowledges a chat post, and Grok Bot starts a routine. Check the relevant chat for the resulting work.

**Agent instructions** apply to newly queued jobs. **Recording context** in Library is an optional note for one recording. Turn on **Review before sending** to hold each finished transcript until the user adds any context and taps **Send to agent** in Details. Automatic sending remains the default. The app keeps local notes editable after delivery and freezes the outgoing note when sending begins, so retries use the original content. Agent payloads omit blank fields and otherwise include `agent_instructions` and `recording_context`. Neither field goes to the transcription provider.

## Proposed local titles and descriptions

Offer an optional model download under **On this phone** to suggest an editable title and a one-sentence description from the finished transcript. Run it after Whisper releases its memory. The original transcript stays available if generation fails. Short recordings with little usable speech should retain the date-based title. Long recordings would need section summaries followed by a final pass.

A first candidate is the 4-bit Gemma 3 1B instruction model. The published LiteRT-LM CPU benchmark reports 529 MB of model weights and 1,009 MB peak resident memory on a Galaxy S24 Ultra. Measure the packaged download, latency, peak memory and factual accuracy on Pixel 7 Pro before shipping it. Compare generated titles with a transcript excerpt, including multilingual speech and long meetings. [Mobile model card and measurements](https://huggingface.co/litert-community/Gemma3-1B-IT)


### Switching apps during capture or download

Start phone recording while Open Pocket is visible. You can switch apps or lock the screen while recording. The recording notification offers Pause, Resume and Stop and save. Grant notification permission to use these controls from the notification drawer. Reopen Record for the same controls.

Once a Pocket download starts, its current batch can finish over Bluetooth or Wi-Fi while the screen is off or another app is open. Approve Android’s Wi-Fi connection request when prompted. The transfer notification shows progress and offers Cancel. Opening Open Pocket starts discovery again. Explicitly force-stopping the app interrupts active sessions.

For device verification, switch apps during a recording, pause and resume from the notification, lock the screen, then stop and play the saved file. Repeat with a batch of recorder downloads and check that each file plays and the transfer notification clears. Check cancellation during transfer and verify that returning to Record restores the controls.

The Record and Library overflow menus pause transcription and summary queues independently. ProcessingWorker checks the saved transcription pause before opening the model and between audio chunks. SummaryWorker checks the summary pause before accepting work. Both queues retain their provider snapshots and resume eligible recordings. Transcript delivery runs independently. A full library deletion cancels the recording’s summary job as well as unfinished transcription.
