# Open Pocket interaction and visual design

## Current Android workflow

The recording prototype is implemented with native Views. **Record** puts a Pocket / This phone selector above one microphone action and shows the three newest recordings from either source, including delivered and older entries. **See all** opens the full Library. Active recordings identify the device, including when paused, and expose a direct Pause or Resume action and a prominent Save action. When Pocket is active but its pause state is unknown, both Pause and Resume are available directly and the uncertainty is labeled. Pocket commands wait for the recorder's acknowledgement; controls are disabled while a command is pending. Center the capture buttons below the timer or full-width phone waveform. Use 28 dp icons above labels, 80 × 64 dp buttons and 16 dp gaps. Let buttons grow vertically for larger text and share the available width on narrow screens. **Library** opens to all recordings with one-tap filters for Needs attention and Delivered. Active processing shows a short verb beside its glyph and loader. **Settings** puts the default transcription provider first and keeps transcript routing independent.

New installations open a short setup dialog. One tap selects the offline default and starts the verified download. Choosing a Whisper API reveals its address, model, optional key, audio seconds per request (30 or 180 seconds) and [saved audio upload formats](../architecture/standalone.md#configure-providers). Maybe later leaves capture available. Existing installations retain their workflow. The visual palette and semantic status colors live in `android/app/src/main/res/values/theme.xml` so another palette can retain the same hierarchy and controls.

## Recording tiles

Recent recordings and Library share a two-line tile. More sits at the top trailing corner with a 48 dp touch target. The second line groups start time, duration (such as 12m 18s), audio location and processing status with centered dots and 4 dp of space on either side. Leave 6 dp below the title. Tap the row to open details. More exposes retry and deletion actions.

Queued work shows the step glyph and a muted clock. The running task appears last on the metadata line with a 16 dp purple step glyph and a 12 dp loader. Transcribing and Summarizing use a muted gray label. A file transfer shows a muted Bluetooth or Wi-Fi glyph. The separate download card carries the percentage for the current recording and the batch position. Untitled Pocket rows use date, start time and duration as their heading. The recording’s accessibility description includes the transport name and available progress. Completion uses the step glyph alone in Pocket purple. A failure keeps the step glyph and adds the shared amber warning. The transcript remains readable throughout. When delivery is configured, the AI summary waits for review and the delivery attempt to finish. Automatic retries retain the pending summary. A terminal delivery error releases the summary and remains visible for retry. Without a delivery destination, summarization starts after transcription. A later manual send waits for any summary already running on the same recording. The row announces its state and audio location to accessibility services.

Recording details show agent delivery issues above playback and the transcript. Show the recorded reason, retry the saved destination, or fix that recording’s destination and retry. When Muse has not acknowledged a send, ask the user to check the chat before resending. A pending Muse send offers no resend until its outcome is known. Older failures can lack a specific reason.

Recording details offer inline play, pause and resume when phone audio exists. Tap the name or context to edit in place; Save commits both fields and Cancel discards the draft. New transcriptions show elapsed audio-block start times at the job's selected 30- or 180-second intervals. Silent blocks are skipped. Existing untimed text uses sentence-based paragraphs. A rerun replaces the saved text and its timing together. Speaker identity is unavailable from these transcription results; sharing and agent delivery use the original plain text.

[MainActivity](../../android/app/src/main/java/ai/omiro/openpocket/MainActivity.java) owns the layout and actions. [TileStatus](../../android/app/src/main/java/ai/omiro/openpocket/TileStatus.java) maps recording and worker states to indicators. [SyncEngine](../../android/app/src/main/java/ai/omiro/openpocket/SyncEngine.java) supplies file-specific progress. [Recording presentation tests](../../android/app/src/test/java/ai/omiro/openpocket/RecordingPresentationTest.java) cover download precedence and concurrent processing states.

## Earlier design iterations

Open Pocket is a quiet utility for people who love the recorder and want their
own agent. The first interface pass made the branding, outlines and
buttons too dominant for repeated use. The owner requested a softer interface,
standard mobile bottom navigation, fewer steps and clearer feedback.

Retain a restrained blue accent, but prioritize recordings and transfer status:

- Background `#F7F8FA`, ink `#202631`, secondary text `#626A77`, accent `#3E5BC1`.
- Sentence-case system typography. Compact page titles replace promotional copy.
- White surfaces, subtle spacing and no heavy outlines or drop shadows.
- Blue marks actions and selection; delivery and errors also have text labels.
- Two persistent bottom destinations, Recordings and Settings: 24 dp vector icons,
  captions, a soft selected indicator and approximately 80 dp height. This follows
  the familiar icon-and-label navigation pattern, retaining the approved two-screen
  scope rather than adding destinations solely to meet a component guideline.
- At least 48 dp action targets, labeled inputs, selected navigation semantics,
  system/keyboard insets and scrollable details. No essential action is icon-only.

[Android navigation reference](https://developer.android.com/develop/ui/compose/components/navigation-bar).
The current app uses native Views; it does not introduce a Compose migration.

## Everyday flow

Recordings opens with connection/transfer status and an explicit reminder that
sync runs while the app is open. Progress is shown in place; routine percentage
updates do not rebuild the list. A compact agent-setup prompt explains why local
audio has not been delivered. It opens the Agent section of Settings directly.

Recordings are grouped by date, with time, duration and size. Playback is one tap
when a local copy exists; tapping a row opens details. Retry and destination
recovery actions appear where needed. History is always one tap in the top bar,
not at the bottom of a long list. Destructive actions remain in details with
explicit confirmation, including a stronger warning for undelivered originals.

Status copy distinguishes:

- Pending/download: audio is still being retrieved from Pocket.
- On phone: local copy exists; agent setup or delivery is pending.
- Delivered to agent: durable service acceptance, not completed transcription.
- Paused: a destination decision is needed; nothing is silently redirected.
- Failed: transfer error and an adjacent retry action.
- Local copy removed: delivery history remains; playback is unavailable here.

## Setup and settings

With a saved binding key, connecting from Recordings takes two in-app choices:
Connect Pocket, then select the device. Selection saves and connects immediately;
no extra Save action is required. Android permission/connection prompts remain
under system control. A permission result resumes the requested scan/action.

Settings presents recorder summary, agent and storage. Device address and key
are behind Device details; a saved key is acknowledged without displaying it.
Users without a provisioned key are directed to that form after selecting Pocket.
The Wi-Fi preference explains Bluetooth fallback and the observed Tailscale
limitation without suggesting the app changes VPN settings automatically.

A configured agent's form is collapsed behind Edit destination. An unconfigured
agent's form is open. Unsaved agent values survive tab switches within the
activity; secrets are not written to instance-state bundles or logs. Connection
checks and failures appear in the form. Changing destinations still asks for
confirmation and preserves existing queue assignments.

Storage describes the seven-day delivered-audio policy and offers explicit local
cleanup. It does not imply that undelivered audio can be automatically removed.

## Review and limits

Use the private-network preview of actual Pixel 7 Pro screens. Native frames are
1080 × 2340 pixels; the preview shows them at up to 360 CSS pixels wide with links
to the full-resolution image. Screenshots must not show credentials or audio
content. Keep artifacts outside Git in the dedicated preview directory.

Check populated Recordings, Settings, direct agent setup, tab switching with a
draft, and details scrolling. Hardware connectivity, VPN limitations and backend
acceptance retain their separate testing evidence. Large-font/TalkBack acceptance,
playback usability and long error states remain further review work; visual
inspection and a successful build do not establish those outcomes.

## Recording progress and batch actions

The Record screen groups downloads separately from recording controls. It identifies
the active recording and, for a batch, its position and total file count. The
current file's progress is distinct from that count; an unknown size remains
indeterminate. Recording tiles retain their individual transfer indicators.

Durations use explicit `hr`, `min`, and `sec` units and roll minutes into hours.
Status badges pair text with muted backgrounds: gray pending, blue transferring,
teal on phone, green delivered, amber destination paused, and red failed. Color is
never the only status indicator.

A standard top-bar overflow menu offers download new, upload ready, retry failed, delete delivered Pocket
originals, delete all listed Pocket originals, and remove delivered phone copies.
Deletion and cleanup sit in its “Manage recordings” submenu; the transfer card
contains no bulk-action button. Upload and retry act directly with a short notice.
Only destructive actions open a confirmation dialog. Confirmation snapshots the affected recordings. Uploads retain their assigned
destinations and exclude paused recordings. Deletion explicitly distinguishes
recorder originals from phone copies, counts unconfirmed deliveries, and excludes
recordings discovered after confirmation. It uses individual acknowledged deletions,
not a recorder reset. A failed deletion stops the batch and reports partial progress.
Leaving the foreground stops further actions; reopening does not resume a destructive
batch. The current file transfer finishes before a queued bulk action starts.

## Recorder capacity and transfer failures

Pocket storage is separate from download progress and phone storage. The connected Pocket card shows free space and a refresh action. Pocket settings show device-reported percentage full, used/total/free
space in decimal MB/GB, and the last-check time. Refresh while connected; invalidate after a confirmed
recorder deletion or failed capacity query. A disconnected cached value retains its
check time. Unknown or invalid capacity is shown as unavailable, never zero/fullness
estimated from the downloaded library.

Failure labels name the transfer stage and endpoints: “Download failed · Pocket →
phone” versus “Upload failed · phone → Example Agent”. A network failure after a successful
download instead says “Upload waiting · Example Agent unreachable” and explains that the
phone copy is safe, Tailscale/agent connectivity is needed, and foreground retries
are automatic. The retry button names download or upload. Details and new history
entries retain the same distinction. Download progress counts locally saved files
even while their uploads wait. These labels do not assert Tailscale caused every
network failure; the server or another part of the network may also be unavailable.

### Download controls

Record and Library share the active download card. Its menu offers pause after this recording, immediate stop and a confirmed switch to Wi-Fi during Bluetooth transfers. Switching restarts the current download. Resume stays visible while paused. The card closes when the queue finishes.
