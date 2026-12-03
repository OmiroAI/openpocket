# Open Pocket

Use the Pocket recorder you love without a subscription. Keep audio and transcripts on your Android phone. Choose whether to send finished transcripts to your agent.

![Capture audio → save on Android → transcribe → optional agent](docs/assets/workflow.svg)

1. **Choose where speech becomes text.** On first open, tap **Use this phone** to download a verified 57 MiB model from Hugging Face. It works offline after that. Or choose **Use a Whisper API** to send audio to your own or a hosted speech service.
2. **Record.** Pick **Pocket** or **This phone** on the Record tab. Open the app to import Pocket recordings. Transcription continues in the background.
3. **Read or send.** Open a recording in Library to read its transcript. In Settings, you can teach the transcriber names and phrases, switch default providers, or send finished text to an agent.

The development preview targets arm64 Android 13+ and has been tested on Pixel 7 Pro. [Provider setup and architecture](docs/architecture/standalone.md) · [Pixel benchmark](docs/product/whisper-benchmark.md)

### Try the Android build

Open [APK builds](https://github.com/OmiroAI/openpocket/actions/workflows/build.yml), select a successful run for the revision you want, and download **open-pocket-debug-apk** under **Artifacts**. Sign in to GitHub to download. Unzip the archive and verify it with `sha256sum -c SHA256SUMS` before sideloading the APK. CI preview builds use temporary debug signing keys. Android may reject an update from a different signing key. Uninstalling erases app-private recordings and settings.

For local development, initialize the pinned Muse dependency with `git submodule update --init android/vendor/portal-muse`, then run `./android/gradlew -p android assembleDebug testDebugUnitTest` with JDK 17, Android SDK 35, a host C++ compiler and `glslc` on PATH for Vulkan shaders.

### Set up your own destination

Start with the [setup guide](docs/setup.md). Read the [release checklist](docs/product/release-readiness.md) for current verification limits, or browse the [technical documentation](docs/README.md) for protocol and integration details.

[MIT License](LICENSE)
