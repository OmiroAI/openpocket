# Open Pocket

Turn a conversation into a note your personal agent can use. Open Pocket is an open-source Android app from SuperNerds. Press the button on a Pocket recorder or record with your phone, then open the transcript in your library or send it to the agent you already use.

<p align="center">
  <a href="https://heypocket.com/">
  <img src="https://heypocket.com/cdn/shop/files/le-picker-straight-v6-burgundy-device.webp?width=640" alt="Pocket recorder in burgundy" width="280">
  <img src="https://heypocket.com/cdn/shop/files/le-picker-straight-v6-starlight-device.webp?width=640" alt="Pocket recorder in starlight" width="280">
  <img src="https://heypocket.com/cdn/shop/files/le-picker-straight-v6-olive-device.webp?width=640" alt="Pocket recorder in olive" width="280">
  </a>
</p>

## Why Open Pocket?

- **Bring your own AI.** Run Whisper on your phone or connect your own Whisper-compatible service. Choose where summaries and transcripts go.
- **Your private conversations should stay private.** Audio transfers directly from Pocket to your phone. On-device transcription keeps the audio on your phone. You decide whether to send the transcript anywhere.
- **One agent, more context.** Send a meeting or a passing thought to the same agent that knows your projects. A decision you made today can inform the work you do next month.

## How it works

<p align="center">
  <img src="docs/assets/workflow.svg" width="900" alt="Record on Pocket or phone, save on your phone, transcribe with Whisper, optionally summarize, and send the transcript to Hermes or Muse. Grok Bot automatic delivery is pending verification.">
</p>

Pocket transfers recordings directly to your phone over Bluetooth or Wi-Fi. Recording with the phone microphone skips the transfer. Whisper can run on the phone or on a server you choose. Once the transcript is ready, you can read it in Library. You can enable summaries and agent delivery independently.

> **No rooting required.** Open Pocket pairs with your recorder over Bluetooth without rooting it or changing its firmware. [Learn how pairing works](docs/setup.md).

## Agents and models

| What you want to do | On your phone | With a service you choose |
| --- | --- | --- |
| Transcribe audio | SenseVoice Small (228 MiB), Whisper Base Q5 (57 MiB), Base Q8 (78 MiB), Small Q5 (181 MiB), Medium Q5 (514 MiB), Large V3 Q5 (1,031 MiB), or Large V3 Turbo Q5 (547 MiB) | Hosted Whisper via a compatible audio transcription API |
| Summarize a transcript | Gemma 3 1B IT (769 MiB) | Qwen or OpenAI GPT models via a compatible chat API. To use an eligible ChatGPT subscription, connect the Codex bridge. |
| Send notes to an agent | Manually share to Muse, Grokbot, Telegram, etc. with **Share transcript**. | Automatically send to Hermes via a signed webhook, or Muse via a dedicated Open Pocket side chat |

**Pending verification:** Grok Bot has a routine webhook option in Settings. End-to-end delivery is pending confirmation.

## Try it

1. Install the signed APK from the [latest Android release](https://github.com/OmiroAI/openpocket/releases/latest) on an arm64 phone running Android 13 or later.
2. Choose **Use this phone** and pick a model. Whisper Base Q5 is the 57 MiB default. SenseVoice Small supports Mandarin, Cantonese, English, Japanese and Korean. Once downloaded, transcription works offline. You can also [host transcription locally on your computer](docs/host-transcription.md) or connect a hosted Whisper API.
3. Choose **This phone** to record immediately, or pair your recorder under **Settings → Find Pocket**. Open **Library** to read a transcript. To share finished notes automatically, connect your agent in Settings.

<p align="center">
  <a href="docs/assets/screenshots/pocket-recording.png"><img src="docs/assets/screenshots/pocket-recording.png" alt="Recording on Pocket with a timer and centered Pause and Save buttons" width="32%"></a>
  <a href="docs/assets/screenshots/record.png"><img src="docs/assets/screenshots/record.png" alt="Phone recording in progress with elapsed time, waveform, and discard, pause, and save controls" width="32%"></a>
</p>

<p align="center">
  <a href="docs/assets/screenshots/pocket.png"><img src="docs/assets/screenshots/pocket.png" alt="Downloading the second of five Pocket recordings over Bluetooth, 64% complete" width="32%"></a>
  <a href="docs/assets/screenshots/library.png"><img src="docs/assets/screenshots/library.png" alt="Library of recordings with duration and processing status" width="32%"></a>
  <a href="docs/assets/screenshots/details.png"><img src="docs/assets/screenshots/details.png" alt="Recording details with an example transcript" width="32%"></a>
</p>

[Recorder setup](docs/setup.md) · [Muse side chat](docs/setup-muse.md) · [Hermes](docs/setup-hermes.md) · [Summary providers](docs/setup-summaries.md)

## Contribute

We’re especially looking for people to help with two projects.

- **Support more recorders.** Add support for another recording device and test pairing, recording and audio transfer on the hardware.
- **Bring Open Pocket to iPhone.** Help build the iOS app or test recording, transfers and transcription on your iPhone as builds become available.

We also welcome new agent integrations, on-device transcription benchmarks and [compatibility reports](https://github.com/OmiroAI/openpocket/issues). When reporting an issue, include the app version, phone model and what happened. Use sample audio if a recording is needed.

For a local build, initialize the Muse SDK with `git submodule update --init android/vendor/portal-muse`. With JDK 17, Android SDK 35, a host C++ compiler and `glslc` available, run `./android/gradlew -p android assembleDebug testDebugUnitTest`.

[Development guide](docs/development.md) · [Architecture](docs/architecture/standalone.md) · [Hardware verification](docs/hardware-qa.md) · [MIT license](LICENSE)
