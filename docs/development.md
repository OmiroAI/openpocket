# Development and integration setup

## Local checks

Android: Java 17, Android SDK platform/build tools 35, then
`cd android && ./gradlew assembleDebug testDebugUnitTest`. SDK location belongs
in ignored `android/local.properties`. Install the debug APK through authorized
ADB access. The explicit test APK contains private provisioning and bench modes;
none of those modes run in offline QA or ship in the release APK.

Run instrumentation mode `concurrent-delete` on the isolated `standaloneBench`
installation. It forces full deletion, audio-only deletion and delivered-copy
cleanup to overlap with Library reads or Pocket inventory reconciliation. Each
case checks a time limit, resulting library membership, audio files and storage
flags. The recorder inventory in these six cases is synthetic.

The physical instrumentation modes use the same private `bench-input.json`
(address and binding, fields `device` and `binding`) as the existing device
bench. Stage it in the test installation’s private files for each invocation.
The runner removes the input after use.

| Mode | Exercise |
| --- | --- |
| `ble-recovery` | Read-only. Close a connection during setup, authentication, idle, battery, storage and inventory requests. Bound both the close and worker completion times. Reconnect and compare the final inventory. |
| `ble-fixture-recovery` | Creates one short recording. Pause and resume it, check busy-state rejection, interrupt its Bluetooth audio download, reconnect and verify playable audio. Delete the identified fixture and check the baseline again on a fresh connection. |
| `wifi` | Existing transfer bench for the Bluetooth-to-Wi-Fi handoff. Requires an environment that permits direct local Wi-Fi and may require Android approval. |

For changes that cross the recorder connection, also exercise the affected
operation on hardware, interrupt it in flight, reconnect and verify the inventory.
For destructive checks, capture a baseline and identify a newly created fixture
before deleting it. Report physical-radio results separately from database and
synthetic fault-injection tests.

## SenseVoice Android build

The [Sherpa module](../android/sherpa/build.gradle) extracts the offline Kotlin bindings and native sources from the same [SHA-256 verified archive](../android/gradle/verification-metadata.xml). Its [CMake build](../android/sherpa/CMakeLists.txt) compiles sherpa-onnx v1.12.14 with `SHERPA_ONNX_ENABLE_TTS=OFF` and links ONNX Runtime 1.17.1. The first build needs network access for the sources and runtime. Whisper builds separately. Its [host shader generator](../core/whisper/limit-shader-compilers.cmake) runs one compiler at a time to bound memory use. Use a fresh native build directory when verifying changes to the generator.

After assembling the APK, run `python3 tools/check_sherpa.py android/app/build/outputs/apk/debug/app-debug.apk` from the repository root. Repeat with the release APK before distribution. The check looks for offline recognizer entry points, ONNX Runtime and known TTS markers in packaged libraries. Also inspect the Sherpa CMake cache and link inputs when changing dependencies. Verify [offline transcription](architecture/standalone.md) with SenseVoice Small and a Whisper model on the isolated bench installation.

## Third-party notices

Check the [dependency inventory](../THIRD_PARTY_NOTICES.md) against `./android/gradlew -p android :app:dependencies --configuration releaseRuntimeClasspath`, the pinned CMake sources and the actual APK. Inspect native libraries embedded in AARs too. Model downloads have separate terms.

Keep license files in the [app](../android/app/src/main/assets/licenses/Attributions.txt) or [Gemma](../android/gemma/src/main/assets/licenses/llama-cpp.txt) module’s `src/main/assets/licenses/` directory. Register each file in [LicenseDialog](../android/app/src/main/java/ai/omiro/openpocket/LicenseDialog.java). On the [isolated bench installation](hardware-qa.md), run [BenchInstrumentation](../android/app/src/androidTest/java/ai/omiro/openpocket/BenchInstrumentation.java) with `-e mode licenses` to check that each packaged notice appears once and opens offline. In **Settings → Open-source licenses**, check scrolling in the ONNX Runtime third-party notices.

## Release signing

Preview APKs are downloadable CI artifacts. For a stable update identity, the
maintainer creates and backs up a release keystore outside the checkout. Configure
the protected GitHub environment android-release with ANDROID_KEYSTORE_BASE64,
ANDROID_STORE_PASSWORD, ANDROID_KEY_PASSWORD and ANDROID_KEY_ALIAS. Require a
release reviewer, then push a new stable tag such as `v0.6.2` on a reviewed main
commit. Choose a version higher than the latest published version. Tag builds derive
the Android version name and increasing version code from major, minor and patch
(for example, 0.6.2 produces 6002). Routine releases need no version edit,
version-only PR or Kodi submission. The release workflow signs and verifies the APK
and publishes the APK with SHA256SUMS independently of iPhone CI. The
experimental [iPhone build](iphone.md) runs on macOS without Android signing
credentials. Once both jobs succeed, a separate job attaches the unsigned IPA,
update source, icon and SHA256SUMS-iphone. A failed iPhone build leaves the
Android release available.
