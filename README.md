# Open Pocket

Turn a conversation into a note your personal agent can use. Open Pocket is an open-source Android app from SuperNerds. Press the button on a Pocket recorder or record with your phone, then open the transcript in your library or send it to the agent you already use.

[<img src="https://heypocket.com/cdn/shop/files/Thumnail_1.png?v=1772470703&amp;width=960" alt="A hand holding the blue Pocket recorder" width="720">](https://heypocket.com/)

*Pocket recorder photo from the manufacturer’s product site.*

## Why Open Pocket?

- **Bring your own AI.** Run Whisper on your phone or connect your own Whisper-compatible service. Choose where summaries and transcripts go.
- **Your private conversations should stay private.** Audio transfers directly from Pocket to Android. On-device transcription keeps the audio on your phone. You decide whether to send the transcript anywhere.
- **One agent, more context.** Send a meeting or a passing thought to the same agent that knows your projects. A decision you made today can inform the work you do next month.

## Try it

1. Install the signed APK from the [latest Android release](https://github.com/OmiroAI/openpocket/releases/latest) on an arm64 phone running Android 13 or later.
2. Choose **Use this phone** to download the 57 MiB Whisper model. Once downloaded, transcription works offline. You can also connect a Whisper API.
3. Choose **This phone** to record immediately, or pair your recorder under **Settings → Find Pocket**. Open **Library** to read a transcript. To share finished notes automatically, connect your agent in Settings.

<img src="docs/assets/screenshots/record.png" alt="Record screen with phone microphone controls" width="245"> <img src="docs/assets/screenshots/library.png" alt="Library of recordings with duration and processing status" width="245"> <img src="docs/assets/screenshots/details.png" alt="Recording details with an example transcript" width="245">

[Recorder setup](docs/setup.md) · [Muse side chat](docs/setup-muse.md) · [Hermes](docs/setup-hermes.md) · [Summary providers](docs/setup-summaries.md)

## Contribute

We welcome Pocket and Android compatibility reports, on-device transcription benchmarks, and contributions for new agents and recorders. When reporting an issue, include the app version, phone model and what happened. Use sample audio if a recording is needed.

For a local build, initialize the Muse SDK with `git submodule update --init android/vendor/portal-muse`. With JDK 17, Android SDK 35, a host C++ compiler and `glslc` available, run `./android/gradlew -p android assembleDebug testDebugUnitTest`.

[Development guide](docs/development.md) · [Architecture](docs/architecture/standalone.md) · [Hardware verification](docs/hardware-qa.md) · [MIT license](LICENSE)
