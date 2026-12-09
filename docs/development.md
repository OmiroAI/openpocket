# Development and integration setup

## Local checks

Android: Java 17, Android SDK platform/build tools 35, then
`cd android && ./gradlew assembleDebug testDebugUnitTest`. SDK location belongs
in ignored `android/local.properties`. Install the debug APK through authorized
ADB access. The explicit test APK contains private provisioning and bench modes;
none of those modes run in offline QA or ship in the release APK.

The Android instrumentation mode `concurrent-delete` exercises deletion while
the Library reads the same store. Run it on the isolated `standaloneBench`
installation. It creates a temporary library of synthetic recordings.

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
and automatically publishes a GitHub release containing the APK and SHA256SUMS.
