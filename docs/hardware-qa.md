# Real-device evidence for Kodi review

An authorized tester can supplement the independent offline QA run with a physical-device observation. Use a disposable test installation and synthetic fixtures. The offline QA job runs without ADB, radios or access to user accounts.

For an Android candidate, build the app and its instrumentation APK from a clean checkout of the full PR head SHA. Record both APK SHA-256 digests, then install those exact files in the isolated test profile. Check the instrumentation target before starting. For candidates with the Android sharing fixture, run:

```sh
adb shell am instrument -w -e mode share \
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
