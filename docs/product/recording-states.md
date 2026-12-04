# Recording states in Open Pocket 0.5.0

This guide follows the released Android app (tag `v0.5.0`, commit `14e2b93`). It describes behavior traced in source. Device timing, radio behavior, and the appearance on a physical phone have not been verified here.

A recording can have audio on Pocket, a playable phone copy, a completed transcript, and a summary still in progress at the same time. The Library combines these facts into one primary status icon and sometimes a second summary icon. Tapping the card opens the transcript reader.

## 1. Full recording lifecycle in 0.5.0

**Follow the thick arrows** for a Pocket recording with automatic download, transcription, and AI summaries enabled. A phone recording takes the shortcut from capture to local audio. The transcript is usable as soon as it is saved. Summary and delivery can then proceed independently.

The diagram combines the facts the app keeps across the recording row, processing row, and active workers. Boxes describe observable states or milestones. Several can be true at once. Dotted arrows show optional work, errors, and user actions.

```mermaid
flowchart TD
    A([Start]) ==>|Press Record| B[Recording]
    B ==>|Stop and save on Pocket| C[Original on Pocket]
    C ==>|Sync discovers file| D[Download pending]
    D ==>|Start next file| E[Downloading]
    E ==>|Validate and save audio| F[Audio saved on phone]
    F ==>|Processing entry exists| G[Queued with local audio]
    G ==>|Worker starts| H[Transcribing]
    H ==>|Finish and save transcript| I([Transcript available])
    B -->|Save phone recording| F
    B -. Pause .-> P[Paused]
    P -. Resume .-> B
    P -. Save on Pocket .-> C
    P -. Save on phone .-> F
    B -. Discard phone capture .-> X([Discarded])
    P -. Discard phone capture .-> X
    D -. Storage check fails .-> DF[Download failed]
    E -. Transfer or validation fails .-> DF
    DF -. Retry download .-> D
    E -. Recover interrupted transfer .-> D
    H -. Fetch required model .-> M[Downloading model]
    M -. Model ready .-> H
    H -. Retryable error .-> TW[Waiting to retry transcription]
    TW -. Automatic retry .-> H
    H -. Retries exhausted .-> TF[Transcription needs attention]
    TF -. Retry processing .-> G
    I -. Transcribe again with audio .-> G
    I -. Review enabled .-> R[Ready for review]
    R -. Send to agent .-> V[Sending transcript]
    I -. Automatic or manual send .-> V
    V -. Success .-> OK[Transcript delivered]
    V -. Muse claims send .-> MU[Delivery pending]
    MU -. Success .-> OK
    MU -. Unknown outcome .-> U[Delivery uncertain]
    V -. Retryable failure .-> DW[Waiting to retry delivery]
    DW -. Automatic retry .-> V
    V -. Retries exhausted .-> DE[Delivery needs attention]
    DE -. Retry processing .-> V
    I -. Excerpts enabled .-> EX[On-device excerpts available]
    I ==>|Schedule AI summary| SQ[Summary queued]
    EX -. Generate AI summary .-> SQ
    SQ ==>|Worker starts| SW[Summarizing]
    SW ==>|Save result| SR[Summary ready]
    SW -. Temporary failure and retry .-> SQ
    SW -. Job records error .-> SE[Summary needs attention]
    SE -. Retry AI summary .-> SQ
    C -. Delete original and receive acknowledgement .-> PD[Pocket copy removed]
    F -. Delete audio only .-> AD[Phone audio removed]
    AD -. Download and transcribe if original remains .-> D
    F -. Delete entire Library entry .-> LD([Entry removed from phone])
    classDef main fill:#e7f3ef,stroke:#22634c,color:#102f25,stroke-width:3px
    class A,B,C,D,E,F,G,H,I,SQ,SW,SR main
```

**When transcription starts.** With a configured profile, inserting a recording creates its processing entry. For Pocket this can happen at discovery, **before download**. The worker starts transcription only once that recording also has local audio. Without a processing entry the recording can remain playable on the phone. During transcription the reader can show partial text. A rerun keeps the previous transcript while preparing a new draft.

**Transfer progress.** The batch processes files sequentially. “Downloading over Wi-Fi · 40%” measures the current file. The message omits its name and batch position. An eligible Wi-Fi attempt can fall back to Bluetooth. The recording menu has no mid-transfer Wi-Fi switch.

**Deletion can happen later.** The removal arrows attach to the copy they affect. A user can still delete audio after a transcript or summary is ready. The table below gives the exact scope, including deleting a Library entry with no local audio.

## 2. Proposed user-facing lifecycle

**Recording → Getting audio → Preparing transcript → Transcript ready → Summarizing → Summary ready.** With AI summaries off, the happy path ends at Transcript ready. The card answers “What can I do with this recording now?” The status detail names the active step. This is a proposal for discussion.

```mermaid
flowchart TD
    A([Recording]) ==>|Save on Pocket| B[Getting audio]
    B ==>|Download finishes and transcription is enabled| C[Preparing transcript]
    C ==>|Transcript saved| D([Ready · Transcript ready])
    D ==>|AI summary starts| S[Ready · Summarizing]
    S ==>|Summary saved| R([Ready · Summary ready])
    S -. Summary fails .-> SF[Ready · Summary failed]
    SF -. Retry summary .-> S
    A -->|Save on phone with transcription enabled| C
    A -. Save phone audio only .-> Audio([Ready · Audio ready])
    B -. Download finishes without transcription .-> Audio
    B -. Download needs intervention .-> E[Download failed]
    C -. Transcription needs intervention .-> T[Transcription failed]
    E -. Retry download .-> B
    T -. Retry transcription .-> C
    D -. Remove Library entry .-> X([Removed])
    classDef main fill:#e7f3ef,stroke:#22634c,color:#102f25,stroke-width:3px
    class A,B,C,D,S,R main
```

### Proposed recording card states

Read each row as it would appear on one recording. The icon identifies the step. The adjacent text distinguishes waiting, working, and ready. For a failure, keep the attempted step’s icon and add **one shared warning triangle** immediately beside it. An automatic retry keeps the step icon with “Waiting to retry”; add the warning when the user needs to act.

| State | Icon | Explanation |
| --- | --- | --- |
| **Recording** | ![Recording](../assets/recording-status/recording.svg) | Capture is active. |
| **Paused** | ![Pause](../assets/recording-status/pause.svg) | Capture can resume. |
| **Waiting to download** | ![Download](../assets/recording-status/download.svg) ![Queued](../assets/recording-status/time.svg) | The clock marks this file as queued. Show its queue position when known. |
| **Downloading** | ![Download](../assets/recording-status/download.svg) | When this file starts transferring, remove the clock and show a live progress bar and the connection, for example “40% · Bluetooth”. Use indeterminate progress until the total is known. |
| **Audio ready** | ![Play](../assets/recording-status/play.svg) | Audio is on the phone and available for playback. |
| **Preparing transcript** | ![Document](../assets/recording-status/doc.svg) | Show what is happening under the label, such as “Waiting”, “Downloading model”, or “Transcribing”. Audio remains playable. |
| **Transcript ready** | ![Document](../assets/recording-status/doc.svg) | Tap to read. During a rerun, keep the saved transcript accessible and show “Updating transcript”. |
| **Summarizing** | ![Summary](../assets/recording-status/summary.svg) | The transcript is readable while the summary is queued or running. |
| **Summary ready** | ![Summary](../assets/recording-status/summary.svg) | Tap to read the saved summary. |
| **Ready to send / Sending transcript** | ![Send](../assets/recording-status/send.svg) | Offer Send when review is required. Show “Sending transcript” once delivery starts. |
| **Transcript delivered** | ![Delivery](../assets/recording-status/delivery.svg) | The destination confirmed delivery. |
| **Download failed** | ![Download](../assets/recording-status/download.svg) ![Warning](../assets/recording-status/issue.svg) | Open the reason and offer Retry download. Suppress downstream transcription queue status. |
| **Transcription failed** | ![Document](../assets/recording-status/doc.svg) ![Warning](../assets/recording-status/issue.svg) | Open the reason and offer Retry transcription. Keep playback available. |
| **Summary failed** | ![Summary](../assets/recording-status/summary.svg) ![Warning](../assets/recording-status/issue.svg) | Show the reason and Retry summary alongside the readable transcript. |
| **Delivery failed** | ![Send](../assets/recording-status/send.svg) ![Warning](../assets/recording-status/issue.svg) | Show the reason and Retry delivery. The transcript and any finished summary remain available. |
| **Delivery uncertain** | ![Send](../assets/recording-status/send.svg) ![Warning](../assets/recording-status/issue.svg) | Ask the user to check the destination before resending. The warning signals an unresolved outcome. |

### Audio location on the recording card

Give audio location its own line, visible during and after processing. The proposed Pocket icon is a wide, filled audio cassette with two reels. The phone is a tall, outlined screen. The silhouettes stay distinct when both appear together. “Pocket” names the recorder explicitly, since the phone is also a device.

| State | Icon | Explanation |
| --- | --- | --- |
| **On Pocket only** | ![Cassette representing Pocket](../assets/recording-status/pocket.svg) | The original is on Pocket. A queued, partial, or failed download still has this location. |
| **On phone only** | ![Phone](../assets/recording-status/phone.svg) | Phone capture saved locally, or Pocket acknowledged deletion and the downloaded phone copy remains. |
| **On Pocket and phone** | ![Cassette representing Pocket](../assets/recording-status/pocket.svg) ![Phone](../assets/recording-status/phone.svg) | The app has confirmed the original and finished checking and saving the phone copy. |
| **Audio removed completely** | ![Removed](../assets/recording-status/removed.svg) | Both copies are confirmed absent. A retained transcript or summary can still be opened. If the user deletes the entire Library entry, show the result in the deletion confirmation. |

A disconnected Pocket leaves its last known location intact. If deletion is awaiting confirmation, say so. Pair each icon with its label so the user can distinguish “last seen on Pocket” from “deleted from Pocket”.

### Download progress on the recording card

Show progress on the active recording. The card already identifies the file, so its percentage has one clear meaning. For example:

> **Morning walk**<br>
> ↓ Downloading · 40% · Bluetooth<br>
> **Audio location** · On Pocket only

Use a determinate progress bar when the total is known. Other queued cards can say **Waiting to download**. For a batch, put **2 of 5 recordings downloaded** in the Downloads section. After the file is verified, remove its transfer bar, update the location to **On Pocket and phone**, and show the next processing step. On failure, replace the bar with **Download failed** and a retry action on that recording.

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

![Released recording icons, labeled from Warning through More](../assets/recording-icons.svg)

The shapes above come from the released Android drawables. The spinning ring is a runtime overlay. The primary and summary indicators expose their labels through tooltips and accessibility descriptions. The ordinary card displays glyphs alongside duration and action buttons.

| Glyph | Meaning in 0.5.0 |
| --- | --- |
| ![Warning](../assets/recording-status/issue.svg) Warning triangle | Download failed, or the processing status contains “needs attention”. The same shape covers download, transcription and agent delivery errors. |
| ![Time](../assets/recording-status/time.svg) Clock | Default when a processing entry exists and no more specific glyph matches. Can accompany **Pending** or **Downloading**, as well as queued, waiting, model download or uncertain delivery states. |
| ![Recording](../assets/recording-status/recording.svg) ![Transcribing](../assets/recording-status/transcribing.svg) Vertical waveform | Generic recording when no processing entry or more specific icon applies. Active transcription uses a second, visually similar waveform. |
| ![Document](../assets/recording-status/doc.svg) Text in a square | Status starts with “Transcribed”, including “ready for review”. |
| ![Delivery](../assets/recording-status/delivery.svg) Double check | “Transcript delivered”. Also used with a spinning ring while sending. |
| ![Summary](../assets/recording-status/summary.svg) Lines with sparkle | Summary indicator. Clock overlay means queued, spinning ring means summarizing, warning overlay means summary needs attention. The plain glyph covers both AI summary ready and on-device excerpts available. |
| Spinning ring | Work is active. It can represent recording download, transcription (including model preparation), sending, or summarization depending on the underlying glyph. |
| ![Play](../assets/recording-status/play.svg) ![Edit](../assets/recording-status/edit.svg) ![Trash](../assets/recording-status/trash.svg) ![More](../assets/recording-status/more.svg) Play, pencil, trash, overflow | Actions for playback, editing, deletion and more options. Play appears when the recording has a local audio path. |

**Why a failed download can look queued.** A discovered file can already have a transcription entry. If its transfer fails, the Library checks the missing local path and failed transfer state and gives the card a warning triangle labeled “Download failed · Pocket → phone”. Tap that same card with no transcript and the reader asks only for the processing status. An inactive transcription entry yields “Queued for transcription”. With no processing entry, the reader instead says “No transcript yet”. The overflow menu offers “Retry download” for the failed transfer. This explains how the two surfaces can disagree for one recording.

## Implementation and verification references

- [MainActivity](../../android/app/src/main/java/ai/omiro/openpocket/MainActivity.java) owns capture controls, card labels, glyph selection, transcript reader and deletion choices. [Drawable resources](../../android/app/src/main/res/drawable) contain the glyphs.
- [SyncEngine](../../android/app/src/main/java/ai/omiro/openpocket/SyncEngine.java), [PocketBleClient](../../android/app/src/main/java/ai/omiro/openpocket/PocketBleClient.java) and [Store](../../android/app/src/main/java/ai/omiro/openpocket/Store.java) own transfers, recorder acknowledgements and stored copy/processing state. See [Wi-Fi transfer](../architecture/wifi-transfer.md) and [sync workflow](../protocol/sync-workflow.md).
- [ProcessingWorker](../../android/app/src/main/java/ai/omiro/openpocket/ProcessingWorker.java), [SummaryWorker](../../android/app/src/main/java/ai/omiro/openpocket/SummaryWorker.java) and [ProcessingSettings](../../android/app/src/main/java/ai/omiro/openpocket/ProcessingSettings.java) own processing, retries and per-recording actions. See [standalone processing](../architecture/standalone.md).
- Focused checks include [recording presentation](../../android/app/src/test/java/ai/omiro/openpocket/RecordingPresentationTest.java), [Wi-Fi transfer](../../android/app/src/test/java/ai/omiro/openpocket/WifiTransferTest.java) and [local excerpts](../../android/app/src/test/java/ai/omiro/openpocket/LocalSummaryTest.java).
