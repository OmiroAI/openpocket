# Set up Open Pocket

Install the preview APK or build from source using the README. In Settings choose **Find Pocket** (or **Change recorder**), grant Nearby devices permission and select your idle recorder. For a new, unpaired recorder, choose **Pair new Pocket**. The phone creates and stores its binding key. For a recorder bound elsewhere, enter its existing 16-character hexadecimal key. Keep the app open to discover recordings. First-time pairing and discovery were verified on Pixel 7 Pro.

## Record and process on your phone

Choose a transcription provider in the setup guide. Use Whisper on the phone, connect a Whisper API, or keep audio only. In Settings you can also enable summaries and connect an agent to receive transcripts. See [standalone processing](architecture/standalone.md) for the provider choices and delivery workflow.

On the Record screen choose the phone microphone or Pocket. Pause, resume and save from the recording controls. Saving a phone recording or downloading a Pocket recording starts its configured processing. Open Library to read the transcript or share the audio.

Enable **Share approximate recording location with agent** in Settings to attach rounded coordinates to new recordings. The app samples location while open and matches a fix within two minutes of recording start. Older recordings and unavailable fixes have no location. Attached coordinates appear in Details and travel in the delivery metadata.
Use the Pocket controls on the Record screen to start, pause, resume or stop the selected recorder. The app waits for acknowledgment. Stopping triggers discovery.

Confirmed single and bulk deletions interrupt an active Pocket download. Other eligible downloads resume after deletion unless you paused them. To keep downloads paused while clearing storage, open the overflow menu on Record or Library and choose **Pause downloads**. During a transfer, **Pause after this recording** finishes the current file and holds the rest. **Stop downloads now** interrupts the current file. Discovery and deletion remain available while paused, including after reopening the app. Choose **Resume downloads** when ready. An interrupted file restarts from the beginning.

For a long accidental recording, open the Record or Library overflow menu and choose **Pause transcription queue**. The current audio chunk can finish, and Open Pocket keeps the transcript through the last saved chunk. **Pause summary queue** holds new summaries while active ones finish. Each queue stays paused across app restarts and has its own **Resume** action. You can also use the recording’s **Delete from this phone → Delete entire recording** action directly. It cancels that recording’s unfinished processing. If the original is still on Pocket, remove it separately using the recorder deletion action.

After you confirm **Delete original from Pocket**, the app shows the recording name while it waits for the recorder. **Deleted from Pocket** confirms success and tells you when a downloaded copy is still on the phone. **Deletion unconfirmed** shows the reason. You can also find the outcome in Transfer history.

For an unwanted recording, choose **Delete from phone and Pocket…** in its menu and confirm **Delete from both**. The app verifies removal from Pocket before removing the phone library entry and its contents. If the recorder cannot confirm removal, the phone keeps its copy. The separate phone-only and Pocket-only actions remain available.
