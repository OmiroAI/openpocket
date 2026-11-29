# Open Pocket

Use the Pocket recorder you love without a subscription. Keep audio and transcripts on your Android phone. Choose whether to send finished transcripts to your agent.

![Capture audio → save on Android → transcribe → optional agent](docs/assets/workflow.svg)

1. **Record** with Pocket or the phone microphone. Keep the app open while importing audio from Pocket.
2. **Choose transcription** in Settings → Configure providers. Start with on-device Base Q5. The first recording downloads the model. You can also use a private Whisper service over Tailscale.
3. **Read the transcript** in recording details. Processing continues in the background. Choose **None** for local-only use or configure a transcript destination separately. Existing installations can continue delivering audio to the legacy upload service.

The development preview targets arm64 Android 13+ and has been tested on Pixel 7 Pro. [Provider setup and architecture](docs/architecture/standalone.md) · [Pixel benchmark](docs/product/whisper-benchmark.md)

### Try the Android build

Open [APK builds](https://github.com/OmiroAI/openpocket/actions/workflows/build.yml), select a successful run for the revision you want, and download **open-pocket-debug-apk** under **Artifacts**. Sign in to GitHub to download. Unzip the archive and verify it with `sha256sum -c SHA256SUMS` before sideloading the APK. CI preview builds use temporary debug signing keys. Android may reject an update from a different signing key. Uninstalling erases app-private recordings and settings.

For local development, run `./android/gradlew -p android assembleDebug testDebugUnitTest` with JDK 17 and Android SDK 35.

### Set up your own destination

Start with the [setup guide](docs/setup.md). Read the [release checklist](docs/product/release-readiness.md) for current verification limits, or browse the [technical documentation](docs/README.md) for protocol and integration details.

[MIT License](LICENSE)
