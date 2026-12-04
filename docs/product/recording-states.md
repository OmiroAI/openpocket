# Recording states in Open Pocket 0.5.0

This guide follows the released Android app (tag `v0.5.0`, commit `14e2b93`). It describes behavior traced in source. Device timing, radio behavior, and the appearance on a physical phone have not been verified here.

A recording can have audio on Pocket, a playable phone copy, a completed transcript, and a summary still in progress at the same time. The Library combines these facts into one primary status icon and sometimes a second summary icon. Tapping the card opens the transcript reader.

## Capture and download

Each arrow names the user action or app event that changes the state. A batch runs the download path once per eligible recording.

```mermaid
flowchart TD
    Idle -->|Start on phone or Pocket| Recording
    Recording -->|Pause| Paused
    Paused -->|Resume| Recording
    Recording -->|Save or stop and save| Saved
    Paused -->|Save or stop and save| Saved
    Recording -->|Discard phone capture and confirm| Discarded
    Paused -->|Discard phone capture and confirm| Discarded
    Saved -->|Phone finishes saving| Local[Phone audio available]
    Saved -->|Pocket saves original| Original[Audio on Pocket]
    Original -->|Sync discovers file on idle recorder| Pending
    Pending -->|Sync starts next file| Downloading
    Downloading -->|Validate and save audio| Local
    Pending -->|Storage check fails| Failed[Download failed]
    Downloading -->|Transfer or validation fails| Failed
    Failed -->|Retry download or eligible automatic retry| Pending
    Downloading -->|Recover interrupted transfer on restart| Pending
```

**Progress scope.** “Download all new” requests a sync. The engine lists pending files and downloads them sequentially. “Downloading over Wi-Fi · 40%” and its Bluetooth equivalent measure bytes for the **current file**. The percentage carries neither a filename nor a batch position. When eligible, the app attempts Pocket Wi-Fi. If that attempt fails while the app is visible, it reports the fallback and reconnects over Bluetooth. The recording menu has no mid-transfer switch to Wi-Fi.

## Transcription and delivery

A database trigger can create a processing entry as soon as a Pocket file is discovered, if a processing profile is configured. The worker needs a local audio path to start transcription. A queue entry and a runnable transcription are therefore distinct facts.

```mermaid
flowchart TD
    Queue[Queued for transcription] -->|Local audio available and worker starts| Work[Transcribing]
    Work -->|Provider needs local model| Model[Downloading model]
    Model -->|Model ready| Work
    Work -->|Finish with no agent or complete a rerun| Text[Transcribed]
    Work -->|Finish with review enabled| Review[Transcribed · ready for review]
    Work -->|Finish with automatic delivery| Send[Sending transcript]
    Review -->|Send to agent| Send
    Text -->|Select available send action| Send
    Send -->|Provider confirms success| Delivered[Transcript delivered]
    Send -->|Muse send claimed| Muse[Delivery pending · check Muse]
    Muse -->|Send returns successfully| Delivered
    Muse -->|Outcome unknown| Uncertain[Delivery uncertain · check Muse]
    Work -->|Retryable failure| WaitT[Waiting to retry transcription]
    WaitT -->|Worker retries| Work
    Send -->|Retryable failure before confirmation| WaitD[Waiting to retry agent delivery]
    WaitD -->|Worker retries| Send
    Work -->|Retries exhausted| ErrorT[Transcription needs attention]
    Send -->|Retries exhausted| ErrorD[Agent delivery needs attention]
    ErrorT -->|Retry processing or choose provider| Queue
    ErrorD -->|Retry processing| Send
    Review -->|Transcribe again with local audio| Queue
    Text -->|Transcribe again with local audio| Queue
    Delivered -->|Transcribe again with local audio| Queue
```

The reader can show a partial transcript while the worker runs. A rerun builds a draft while retaining the previous transcript. The recording’s audio location is independent of whether an agent received its transcript.

## Summary

```mermaid
flowchart TD
    T[Eligible transcript] -->|Excerpts enabled without an AI summary profile| E[On-device excerpts available]
    T -->|AI summary job scheduled| Q[Summary queued]
    E -->|Generate AI summary with configured provider| Q
    Q -->|Worker starts job| S[Summarizing]
    S -->|Result saved| R[Summary ready]
    S -->|Job records an error| F[Summary needs attention]
    F -->|Retry AI summary or generate with current provider| Q
```

Summary has its own status. A summary failure can appear beside a successful transcript. On-device excerpts are extracted from the transcript and can be available without running an AI summary job.

## Where the audio remains

| Action | Pocket original | Phone audio and Library |
| --- | --- | --- |
| Download completes | Remains on Pocket | Play becomes available. |
| More → Delete original from Pocket… → Delete | The app waits for the recorder’s deletion acknowledgement, marks the original absent and emits “Deleted from Pocket”. On error it emits “Deletion failed” with a reason. | Phone audio and transcript remain if present. The completion message is a sync status update. The Library has no persistent device-deletion badge. |
| Delete audio only | Unchanged | Removes the phone audio and keeps the entry and any saved transcript. Play disappears. If transcription still needed audio, its stage becomes “Audio removed”. |
| Download and transcribe | Requires a known Pocket original | Requeues an eligible entry without local audio for download and processing. |
| Delete entire recording | Leaves the Pocket original if present | Removes the local audio, processing data and Library entry. The app remembers the dismissed Pocket ID to suppress rediscovery. Active delivery can block deletion. |

The source name (“Pocket recording” or “Phone recording” when untitled) describes capture origin. Play indicates a stored local audio path. Neither gives a complete inventory of both copies.

## What the Library icons mean

The primary and summary indicators expose their labels through tooltips and accessibility descriptions. The ordinary card displays glyphs alongside duration and action buttons.

| Glyph | Meaning in 0.5.0 |
| --- | --- |
| Warning triangle | Download failed, or the processing status contains “needs attention”. The same shape covers download, transcription and agent delivery errors. |
| Clock | Default when a processing entry exists and no more specific glyph matches. Can accompany **Pending** or **Downloading**, as well as queued, waiting, model download or uncertain delivery states. |
| Vertical waveform | Generic recording when no processing entry or more specific icon applies. Active transcription uses a second, visually similar waveform. |
| Text in a square | Status starts with “Transcribed”, including “ready for review”. |
| Double check | “Transcript delivered”. Also used with a spinning ring while sending. |
| Lines with sparkle | Summary indicator. Clock overlay means queued, spinning ring means summarizing, warning overlay means summary needs attention. The plain glyph covers both AI summary ready and on-device excerpts available. |
| Spinning ring | Work is active. It can represent recording download, transcription (including model preparation), sending, or summarization depending on the underlying glyph. |
| Play, pencil, trash, overflow | Actions for playback, editing, deletion and more options. Play appears when the recording has a local audio path. |

**Why a failed download can look queued.** A discovered file can already have a transcription entry. If its transfer fails, the Library checks the missing local path and failed transfer state and gives the card a warning triangle labeled “Download failed · Pocket → phone”. Tap that same card with no transcript and the reader asks only for the processing status. An inactive transcription entry yields “Queued for transcription”. With no processing entry, the reader instead says “No transcript yet”. The overflow menu offers “Retry download” for the failed transfer. This explains how the two surfaces can disagree for one recording.

## Implementation and verification references

- [MainActivity](../../android/app/src/main/java/ai/omiro/openpocket/MainActivity.java) owns capture controls, card labels, glyph selection, transcript reader and deletion choices. [Drawable resources](../../android/app/src/main/res/drawable) contain the glyphs.
- [SyncEngine](../../android/app/src/main/java/ai/omiro/openpocket/SyncEngine.java), [PocketBleClient](../../android/app/src/main/java/ai/omiro/openpocket/PocketBleClient.java) and [Store](../../android/app/src/main/java/ai/omiro/openpocket/Store.java) own transfers, recorder acknowledgements and stored copy/processing state. See [Wi-Fi transfer](../architecture/wifi-transfer.md) and [sync workflow](../protocol/sync-workflow.md).
- [ProcessingWorker](../../android/app/src/main/java/ai/omiro/openpocket/ProcessingWorker.java), [SummaryWorker](../../android/app/src/main/java/ai/omiro/openpocket/SummaryWorker.java) and [ProcessingSettings](../../android/app/src/main/java/ai/omiro/openpocket/ProcessingSettings.java) own processing, retries and per-recording actions. See [standalone processing](../architecture/standalone.md).
- Focused checks include [recording presentation](../../android/app/src/test/java/ai/omiro/openpocket/RecordingPresentationTest.java), [Wi-Fi transfer](../../android/app/src/test/java/ai/omiro/openpocket/WifiTransferTest.java) and [local excerpts](../../android/app/src/test/java/ai/omiro/openpocket/LocalSummaryTest.java).
