# Open Pocket for iPhone

Record with your iPhone or import one recording at a time from Pocket, transcribe offline and share text from Library. This experimental build targets iOS 17 or later. Android is the primary supported platform. The iPhone build uses automated tests with simulated hardware. Physical compatibility and acceleration are unverified. An Android release can be available before or without its experimental iPhone assets.

## Install and update

1. Check [GitHub Releases](https://github.com/OmiroAI/openpocket/releases) for a release with **open-pocket.ipa**. If there is no IPA yet, use the build instructions below or wait for the first iPhone release. Safari cannot install the unsigned file by itself.
2. Set up [SideStore](https://sidestore.io/) or [AltStore Classic](https://faq.altstore.io/altstore-classic/how-to-use-altstore) using its official instructions. Have a computer, a cable and an Apple Account available. Follow the installer’s prompts for device trust and Developer Mode. Open Pocket never needs your Apple password.
3. In the installer’s Sources screen, add the following address after the release includes the feed. Review the publisher and requested microphone and Bluetooth permissions before installing Open Pocket.

   `https://github.com/OmiroAI/openpocket/releases/latest/download/open-pocket.json`

4. Alternatively, download the IPA from the same release, check its SHA-256 against **SHA256SUMS-iphone** and select it with **+** in My Apps. The installer signs the app for your device.
5. Free personal signing expires after seven days. Enable background refresh and check My Apps before expiry. For AltStore Classic keep AltServer reachable. If signing expires, restore the installer using its official guide and refresh with the same account. Install updates over the existing app using the same signing identity. **Deleting the app can permanently lose recordings and pairing access.** Keep originals on Pocket and share any important transcripts before updating. Local data is excluded from iCloud backup.

## Your first recording

1. Download **Whisper Base Q5** (57 MiB) over an internet connection. Recordings stay local. In **Settings** you can optionally download **Gemma 3 1B IT** (769 MiB) and turn on summaries for new recordings. Check the [model terms](../THIRD_PARTY_NOTICES.md) first.
2. Tap **Start recording**, allow microphone access, then **Save**. For Pocket use **Find Pocket**, allow Bluetooth, select your idle recorder and choose a file. Pairing sends a new key on first use and sets the recorder clock. Use an unpaired test recorder. A recorder bound to a different installation may reject pairing. No original is deleted.
3. Keep the app in front for import and processing. Reconnect to restart an interrupted import. Pending processing restarts on return. If memory is tight or processing fails, switch to **Use CPU only** and retry from recording details.
4. In **Library**, play the recording, read the transcript or use **Share transcript**. Summaries cover consecutive sections of longer transcripts. Check generated text against the audio before relying on it.

This first build supports mono 16 kHz audio and Pocket transfers up to 100 MB. Wi-Fi transfer, cloud providers and automated agent delivery are Android features. No cloud fallback is used.

## Build and verify

On a Mac with Xcode, CMake, Ninja and Python 3, run `ios/build.sh` from the checkout. Find the unsigned package and feed in `ios/build/`. Local builds default to version 0.0.0. Only tagged release feeds have published download URLs. The [iPhone workflow](../.github/workflows/iphone.yml) runs the same build. To check the portable logic with Swift on Linux or macOS, run:

```sh
ios/Tests/mock.sh
swiftc ios/App/Recording.swift ios/Tests/main.swift -o /tmp/pocket-tests
/tmp/pocket-tests
```

The [mock suite](../ios/Tests/Flows.swift) exercises the production Library and Pocket state machine against fake audio, Bluetooth and model APIs in a temporary directory. macOS CI also checks MP3 decoding with AudioToolbox. These checks do not measure phone performance.

## Optional first-release field test

To report device compatibility, install with a free account and update in place. Verify audio, transcripts and pairing survive. Test interrupted Bluetooth imports with a disposable recording and compare the recorder inventory before and after. Use short and sustained non-sensitive recordings in airplane mode. Compare CPU and Metal requests on each phone. Record OS, model, transcription errors, missing summary details, elapsed time, peak memory and thermal state. Verify actual GPU use in Instruments. A Metal request alone does not establish hardware placement.
