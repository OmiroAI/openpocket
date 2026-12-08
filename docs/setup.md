# Set up Open Pocket

Install the preview APK or build from source using the README. In Settings choose **Find Pocket** (or **Change recorder**), grant Nearby devices permission and select your idle recorder. For a new, unpaired recorder, choose **Pair new Pocket**. The phone creates and stores its binding key. For a recorder bound elsewhere, enter its existing 16-character hexadecimal key. Keep the app open to discover recordings. First-time pairing and discovery were verified on Pixel 7 Pro.

## Record and process on your phone

Choose a transcription provider in the setup guide. Use Whisper on the phone, connect a Whisper API, or keep audio only. In Settings you can also enable summaries and connect an agent to receive transcripts. See [standalone processing](architecture/standalone.md) for the provider choices and delivery workflow.

On the Record screen choose the phone microphone or Pocket. Pause, resume and save from the recording controls. Saving a phone recording or downloading a Pocket recording starts its configured processing. Open Library to read the transcript or share the audio.

Enable **Share approximate recording location with agent** in Settings to attach rounded coordinates to new recordings. The app samples location while open and matches a fix within two minutes of recording start. Older recordings and unavailable fixes have no location. Attached coordinates appear in Details and travel in the delivery metadata.
Use the Pocket controls on the Record screen to start, pause, resume or stop the selected recorder. The app waits for acknowledgment. Stopping triggers discovery.

To clear Pocket storage without starting more downloads, open the overflow menu on Record or Library and choose **Pause downloads**. During a transfer, **Pause after this recording** finishes the current file and holds the rest. **Stop downloads now** interrupts the current file. Discovery and deletion remain available while paused, including after reopening the app. Choose **Resume downloads** when ready. An interrupted file restarts from the beginning.
