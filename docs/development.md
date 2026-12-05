# Development and integration setup

## Local checks

Android: Java 17, Android SDK platform/build tools 35, then
`cd android && ./gradlew assembleDebug testDebugUnitTest`. SDK location belongs
in ignored `android/local.properties`. Install the debug APK through authorized
ADB access. The explicit test APK contains private provisioning and bench modes;
none of those modes run in offline QA or ship in the release APK.

## Release signing

Preview APKs are downloadable CI artifacts. For a stable update identity, the
maintainer creates and backs up a release keystore outside the checkout. Configure
the protected GitHub environment android-release with ANDROID_KEYSTORE_BASE64,
ANDROID_STORE_PASSWORD, ANDROID_KEY_PASSWORD and ANDROID_KEY_ALIAS. Require a
release reviewer, increment versionCode and versionName, then tag a reviewed main
commit with a v-prefixed version. The release workflow signs and verifies the APK
and automatically publishes a GitHub release containing the APK and SHA256SUMS.
