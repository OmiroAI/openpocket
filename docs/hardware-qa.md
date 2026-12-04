# Real-device evidence for Kodi review

An authorized tester can supplement the independent offline QA run with a physical-device observation. Use a disposable test installation and synthetic fixtures. The offline QA job runs without ADB, radios or access to user accounts.

From a clean checkout of the full PR head, initialize the SDK submodule and build the standalone bench variant and its test APK together. Run these commands from the repository root.

```sh
git submodule update --init android/vendor/portal-muse
./android/gradlew -p android -PstandaloneBench assembleDebug assembleDebugAndroidTest
app=android/app/build/outputs/apk/debug/app-debug.apk
tests=android/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
sha256sum "$app" "$tests"
```

Set `TEST_USER` to the numeric Android user ID of the disposable test profile. Install both hashed APKs in that profile. Confirm that each package lookup prints an APK path for that profile, then run the synthetic sharing fixture with its bench runner.

```sh
adb install --user "${TEST_USER:?Set the disposable profile ID}" -r "$app"
adb install --user "$TEST_USER" -r "$tests"
adb shell pm path --user "$TEST_USER" ai.omiro.openpocket.standalonebench
adb shell pm path --user "$TEST_USER" ai.omiro.openpocket.standalonebench.test
adb shell am instrument --user "$TEST_USER" -w -e mode share \
  ai.omiro.openpocket.standalonebench.test/ai.omiro.openpocket.BenchInstrumentation
```

Check for the fixture's explicit PASS result. This covers reopening audio-only setup, granting read access to synthetic audio, and sharing short and long transcripts. It does not exercise recorder connectivity or delivery to an agent.

Include the following short attestation in the candidate's author report for Kodi review. Keep the full test record private. Record each result as pass, fail or untested.

| Field | What to report |
|---|---|
| Build | Tested Git SHA and both APK digests |
| Environment | Commercial device model and Android API level |
| Case | Fixture name and behavior exercised |
| Observation | Result and any limitation relevant to that behavior |

If build provenance is unknown, label the observation exploratory and repeat on the candidate build for exact-commit evidence. A new candidate SHA requires fresh evidence to claim a test on that revision. Publish only the fields above. Exclude device serials, addresses, account and destination names, credentials, recordings, transcripts, screenshots and raw logs.
