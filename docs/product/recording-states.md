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
    classDef main fill:#F2E4FB,stroke:#701FA3,color:#201727,stroke-width:3px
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
    classDef main fill:#F2E4FB,stroke:#701FA3,color:#201727,stroke-width:3px
    class A,B,C,D,S,R main
```

### Recording card mockups

Each mockup measures 360 by 58 layout units. The metadata line sits 6 units below the title and groups start time, duration, storage icons and processing status with evenly spaced dots. Storage and step icons are 16 units. A running task appears last with its step glyph, small loader and muted gray verb. During a transfer, show the percentage and a gray transport glyph. More stays top right within a 48-unit touch target. Tap the tile for the transcript and playback. Tap the name or context in details to edit, then Save or Cancel. More exposes retry and deletion. Let long titles truncate and the row grow for larger system text.

![Morning walk — Waiting to download](../assets/recording-cards/queued.svg)
![Morning walk — Downloading over Bluetooth](../assets/recording-cards/downloading.svg)
![Morning walk — Downloading over Wi-Fi](../assets/recording-cards/downloading-wifi.svg)

![Morning walk — Transcribing](../assets/recording-cards/transcribing.svg)
![Morning walk — Transcription failed](../assets/recording-cards/transcription-failed.svg)
![Morning walk — Summarizing](../assets/recording-cards/summarizing.svg)

![Morning walk — Summary failed](../assets/recording-cards/summary-failed.svg)
![Morning walk — Summary ready](../assets/recording-cards/summary-ready.svg)

### Proposed recording card states

The state names in the table below are also the accessible names in the Library. On the compact row, only active processing uses a visible label. Details retain the full wording and actions.

| Phase | Appearance on a light row | Example |
| --- | --- | --- |
| **Queued** | Muted step glyph + clock. | Document + clock means waiting to transcribe. A scheduled retry returns here. |
| **Active** | Purple step glyph + small loader immediately beside it, followed by a muted verb or the transfer percentage and connection glyph. | “Transcribing” starts when the worker runs. Use a static open ring with reduced motion. |
| **Complete** | One static step glyph in Pocket purple, `#701FA3`. | A purple document means the transcript is readable. A purple summary glyph beside it means both are ready. |
| **Needs action** | Step glyph + amber warning triangle. | Open a document with a warning to see why transcription failed and retry. |

The colors come from the [Android theme](../../android/app/src/main/res/values/theme.xml): muted plum for waiting, Pocket purple for activity and confirmed results and amber for warnings. Phase remains identifiable without color: clock, loader, bare glyph or warning. Announce both the step and phase to screen readers.

| State | Icon | Explanation |
| --- | --- | --- |
| **Recording** | ![Recording](../assets/recording-status/recording.svg) | Capture is active. |
| **Paused** | ![Pause](../assets/recording-status/pause.svg) | Resume capture when ready. |
| **Waiting to download** | ![Download · queued](../assets/recording-status/download-queued.svg) | Show queue position if known. |
| **Downloading** | ![Download · active](../assets/recording-status/download-active.svg) | Show per-file progress and connection, using a percentage and a muted Bluetooth or Wi-Fi glyph. |
| **Audio ready** | ![Download · complete](../assets/recording-status/download-complete.svg) | The verified audio can be played. |
| **Download failed** | ![Download · attention](../assets/recording-status/download-attention.svg) | Explain the transfer issue and offer Retry download. |
| **Waiting to transcribe** | ![Transcription · queued](../assets/recording-status/doc-queued.svg) | Show after local audio is available. |
| **Transcribing** | ![Transcription · active](../assets/recording-status/doc-active.svg) | Show actual progress or “Downloading model” during model preparation. |
| **Transcript ready** | ![Transcription · complete](../assets/recording-status/doc-complete.svg) | Tap to read. During a rerun the previous transcript remains available. |
| **Transcription failed** | ![Transcription · attention](../assets/recording-status/doc-attention.svg) | Keep playback available and offer Retry transcription. |
| **Waiting to summarize** | ![Summary · queued](../assets/recording-status/summary-queued.svg) | The transcript is already readable. |
| **Summarizing** | ![Summary · active](../assets/recording-status/summary-active.svg) | Keep the transcript accessible while generating the summary. |
| **Summary ready** | ![Summary · complete](../assets/recording-status/summary-complete.svg) | Tap to read the saved summary. |
| **Summary failed** | ![Summary · attention](../assets/recording-status/summary-attention.svg) | Keep the transcript available and offer Retry summary. |
| **Ready to send** | ![Send](../assets/recording-status/send.svg) | Awaiting your review. Show the Send action; delivery enters the queue only after approval. |
| **Waiting to send** | ![Delivery · queued](../assets/recording-status/send-queued.svg) | Delivery has been scheduled automatically or after the user chose Send. |
| **Sending transcript** | ![Delivery · active](../assets/recording-status/send-active.svg) | The app is contacting the destination. |
| **Transcript delivered** | ![Delivery · complete](../assets/recording-status/send-complete.svg) | The destination confirmed delivery. |
| **Delivery failed** | ![Delivery · attention](../assets/recording-status/send-attention.svg) | Keep the saved work available and offer Retry delivery. |
| **Delivery uncertain** | ![Delivery · needs action](../assets/recording-status/send-attention.svg) | Check the destination before resending. |

When several stages coexist, show the first unfinished prerequisite. A failed download takes priority over an idle transcription entry. Once a transcript is readable, keep the completed document glyph visible beside the summary or delivery indicator. If agent delivery is configured, review and send the transcript before generating its AI summary. A terminal delivery failure releases the summary while preserving the delivery warning. With no agent, summarization can begin immediately.

### Audio location on the recording card

Keep audio location immediately after the duration, visible during and after processing. The proposed Pocket icon is a wide, filled audio cassette with two reels. The upright phone has a filled bezel and an open screen. Both icons share a vertical center at metadata size. The silhouettes stay distinct when both appear together. “Pocket” names the recorder explicitly, since the phone is also a device.

| State | Icon | Explanation |
| --- | --- | --- |
| **On Pocket only** | ![Cassette representing Pocket](../assets/recording-status/pocket.svg) | The original is on Pocket. A queued, partial, or failed download still has this location. |
| **On phone only** | ![Phone](../assets/recording-status/phone.svg) | Phone capture saved locally, or Pocket acknowledged deletion and the downloaded phone copy remains. |
| **On Pocket and phone** | ![Cassette representing Pocket](../assets/recording-status/pocket.svg) ![Phone](../assets/recording-status/phone.svg) | The app has confirmed the original and finished checking and saving the phone copy. |
| **Audio removed completely** | ![Removed](../assets/recording-status/removed.svg) | Both copies are confirmed absent. A retained transcript or summary can still be opened. If the user deletes the entire Library entry, show the result in the deletion confirmation. |

A disconnected Pocket leaves its last known location intact. If deletion is awaiting confirmation, say so. Expose the location label to screen readers and in details, including “last seen on Pocket” when relevant.

### Download progress on the recording card

The metadata line ends with the download glyph, loader, percentage and Bluetooth or Wi-Fi icon. Announce the connection name for screen readers. The percentage belongs to this file. Omit it until the size is known. Open the row for transfer details and Switch to Wi-Fi. Keep batch progress in Downloads. Once the phone copy is verified, update the location icons and show the next processing step. A failed transfer shows the download glyph and warning; tapping the row opens the reason and Retry download.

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
