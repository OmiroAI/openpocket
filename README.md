# Open Pocket

Turn a conversation into a note your personal agent can use. Open Pocket is an open-source mobile app. Press the button on a Pocket recorder or record with your phone, transcribe using an on-device model (**Whisper, SenseVoice**), a self-hosted model or a cloud API, then open the transcript in your library or share it with your personal AI agent (**Hermes, Muse, Grok Bot**, or your own).

[**Download for Android**](https://github.com/OmiroAI/openpocket/releases/latest) (Android 13 or later, 64-bit ARM) · [Experimental iPhone guide](docs/iphone.md)

<p align="center">
  <a href="docs/assets/open-pocket.png">
    <img src="docs/assets/open-pocket.png" alt="Open Pocket running on a phone alongside a Pocket recorder" width="900">
  </a>
</p>

*Open Pocket is an independent, unofficial open-source project. It is not affiliated with, endorsed by, or sponsored by Pocket or its manufacturer.*

## Why Open Pocket?

- **Bring your own AI.** Choose your own transcription and summarization models, run them on your phone or connect your own AI infrastructure. No required subscription or cloud service.
- **Your private conversations should stay private.** Audio transfers directly from Pocket to your phone. On-device transcription keeps the audio on your phone. You decide what gets shared and with whom.
- **One agent, more context.** Send a meeting, a conversation or a passing thought to the same agent that already knows your projects. A decision you made today can inform the work you do next month.

## How it works

<p align="center">
  <img src="docs/assets/workflow.svg" width="900" alt="Record, transfer, transcribe, optionally summarize and send to your personal AI agent">
</p>

Pocket transfers recordings directly to your phone over Bluetooth or supported Wi-Fi connections. Recording with the phone microphone skips the transfer. Transcription can run on your phone, on your own server or through a compatible cloud API. Once the transcript is ready, you can read it in Library. Summarization and agent delivery are independently configurable.

**No rooting or firmware modification required.** Open Pocket communicates with the recorder through existing device interfaces [documented by this project](docs/protocol/recorder.md). [Learn how pairing works](docs/setup.md).

## Models and integrations

| Capability | On your phone | With a service you choose |
| --- | --- | --- |
| Transcription | Whisper, SenseVoice Small | OpenAI-compatible audio transcription API |
| Summarization | Local excerpts, Gemma 3 1B IT | Qwen, GPT or other compatible chat models |
| Agent delivery | Manual sharing | Hermes, Muse, Grok Bot (experimental), compatible webhooks |

### On-device transcription

| Model | Download size |
| --- | ---: |
| Whisper Base Q5 (default) | 57 MiB |
| Whisper Base Q8 | 78 MiB |
| Whisper Small Q5 | 181 MiB |
| Whisper Medium Q5 | 514 MiB |
| Whisper Large V3 Q5 | 1,031 MiB |
| Whisper Large V3 Turbo Q5 | 547 MiB |
| SenseVoice Small | 228 MiB |

Choose a model based on your language, phone performance and available storage. Whisper supports a wide range of languages, while SenseVoice Small supports Mandarin, Cantonese, English, Japanese and Korean. Once downloaded, on-device transcription works offline.

You can also [host transcription on your own computer](docs/host-transcription.md) or connect a compatible cloud API.

### Personal AI agents

| Agent | Integration |
| --- | --- |
| **Hermes** | Automatic delivery through a signed webhook. [Setup](docs/setup-hermes.md) |
| **Muse** | Automatic delivery to a dedicated Open Pocket side chat. [Setup](docs/setup-muse.md) |
| **Grok Bot** | Manual sharing or experimental automatic delivery through a routine webhook. |
| **Your own agent** | Compatible webhook receiver or manual sharing. |

Grok Bot automatic delivery and MOSS speaker-aware transcription are pending end-to-end verification.

[Host transcription](docs/host-transcription.md) · [Configure summary providers](docs/setup-summaries.md)

## Try it

1. **Install** the signed APK from the [latest Android release](https://github.com/OmiroAI/openpocket/releases/latest). Requires an arm64 phone running Android 13 or later.
2. **Choose your model.** Select **Use this phone** and download an on-device model, or connect your own transcription service.
3. **Start recording.** Select **This phone** or pair your recorder under **Settings → Find Pocket**. Open **Library** to read your transcripts, or connect your agent in Settings for automatic delivery.

| Recording | Pocket transfer | Transcript |
| --- | --- | --- |
| ![Phone recording in progress](docs/assets/screenshots/record.png) | ![Downloading recordings from Pocket](docs/assets/screenshots/pocket.png) | ![Recording details and transcript](docs/assets/screenshots/details.png) |

[Recorder setup](docs/setup.md) · [Muse setup](docs/setup-muse.md) · [Hermes setup](docs/setup-hermes.md)

## Privacy and data ownership

Open Pocket started within the SuperNerds community as an experiment in personal AI. We wanted to give our agents more context from everyday conversations without giving up control over our data. We believe users should be able to choose where their data is stored, how it is processed and which AI systems have access to it.

- **On-device.** Recordings and transcripts can stay entirely on your phone.
- **Self-hosted.** Process recordings using AI models running on your own infrastructure.
- **Cloud.** Optionally connect external transcription, summarization and agent services.

No external AI service is required. If you connect one, data is shared according to the features you enable, and the provider's own terms and fees may apply. Please respect the privacy of other participants and obtain recording consent where required.

## Contribute

Open Pocket is a community project from SuperNerds. We would particularly appreciate help in the following areas.

- **Support more recorders.** Add support for other recording devices and test pairing, recording and audio transfers on real hardware.
- **Test the experimental iPhone app.** Help verify sideloading, pairing and on-device inference.
- **Expand on-device AI.** Integrate new models, improve performance and benchmark different phones.
- **Connect more agents.** Add integrations with other personal AI agents and knowledge management tools.

We also welcome bug fixes, documentation improvements and [compatibility reports](https://github.com/OmiroAI/openpocket/issues). When reporting an issue, include the app version, phone model and recorder firmware version where relevant. Please use non-sensitive sample audio.

### Build locally

Initialize the Muse SDK with the following command.

```bash
git submodule update --init android/vendor/portal-muse
```

With JDK 17, Android SDK 35, a host C++ compiler and `glslc` available, run the build and unit tests.

```bash
./android/gradlew -p android assembleDebug testDebugUnitTest
```

[Development guide](docs/development.md) · [Architecture](docs/architecture/standalone.md) · [Recorder protocol](docs/protocol/recorder.md) · [Hardware verification](docs/hardware-qa.md)

## Independence and license

Open Pocket is released under the [MIT license](LICENSE). It uses existing device interfaces without modifying the recorder's hardware or firmware. Transcription, summarization and agent integrations are implemented independently of the manufacturer's cloud services.

Third-party product names are used to identify compatibility. All trademarks belong to their respective owners. Third-party libraries, SDKs and AI models are subject to their respective licenses and terms. See [Third-party notices](THIRD_PARTY_NOTICES.md) or open **Settings → Open-source licenses** in the app.

Compatibility may vary across devices and firmware versions. Users are responsible for complying with applicable laws and third-party terms.
