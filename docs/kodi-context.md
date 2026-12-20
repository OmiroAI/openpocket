# Kodi repository context

Read README.md and existing docs for architecture and product behavior.
Run `python .kodi/qa.py` for the declared offline documentation baseline. This
baseline does not prove Android behavior, radio compatibility, agent integration,
hardware behavior, or production readiness.

## Confirmed lessons

Kodi's repository QA runs from an exported source archive without `.git`. Checks
inside `.kodi/qa.py` must inspect the exported tree rather than call `git ls-files`.
Source: [onboarding PR #1](https://github.com/OmiroAI/openpocket/pull/1).
Verification: exact-commit independent QA on the configured QA host.

Add future lessons with source PR/comment URLs and verification. Keep this file
under 12,000 UTF-8 bytes. Never include credentials or raw logs.

## Agent handoff boundary

The owner replaced SFTP with a secure REST upload service that shares finalized
files with the agent and notifies it. Keep durable acceptance receipts separate
from agent processing status; retries must preserve delivery and job identity.
The service owns the jobs database; agent access is through its API.
Source: [PR #2 owner feedback](https://github.com/OmiroAI/openpocket/pull/2#discussion_r4597318079)
and the accompanying owner request for shared job/status access.
Verification: cross-document review of the proposed service contract; runtime
and agent integration verification remain pending implementation.

## Delivery and retention

For [integrated Android review](https://github.com/OmiroAI/openpocket/pull/11), exercise receipt-based retention with a disposable phone-only recording. A local transcript, pending agent route or failed delivery must retain the audio. Verify bulk cleanup and automatic retention against confirmed delivery time, and test retranscription after manually sending an existing transcript.

## Inline editing in Android dialogs

Recording details initially contain read-only views. When inserting text editors after showing an AlertDialog, clear the window flags that prevent IME input and verify the soft keyboard on tap. Building the APK alone cannot verify this interaction. [Recording details review](https://github.com/OmiroAI/openpocket/pull/20)

For recording tiles, review a transfer and a running summary together. Keep active work on the metadata line and announce icon-only download details to screen readers. Check both transport icons and the spacing after the duration in Recent and Library. [Recording tile review](https://github.com/OmiroAI/openpocket/pull/20)

A saved transcript can coexist with an unconfirmed Muse delivery. Verify the delivery reason and recovery actions inside the recording, including cancellation before a possible duplicate send. [Recording details review](https://github.com/OmiroAI/openpocket/pull/20)

For recorder changes, exercise inventory, acknowledged start/stop and single-file deletion against a fresh short test recording. Pocket can return a timestamp with the start acknowledgment and include PH entries in folder totals. Delete takes separate folder and timestamp fields. Verify the baseline after reconnecting before reporting device removal. [PR #30](https://github.com/OmiroAI/openpocket/pull/30)

For Bluetooth changes, test cancellation during connection setup and while a command is waiting for its reply. Bound the time for both close and worker exit, then reconnect and check the recorder inventory. A successful retry alone can hide a worker still blocked on the previous session. See the [hardware recovery tests](development.md) and [PR #32](https://github.com/OmiroAI/openpocket/pull/32).

When pairing or chat routing changes, check the architecture guide against the current setup headings and chat selection order. [Open Pocket PR #33](https://github.com/OmiroAI/openpocket/pull/33)

Full-width capture buttons looked crowded with three actions on the phone and
overly wide with two on Pocket. Keep both rows centered using the shared
[capture sizing](product/visual-design.md) and check both layouts alongside
the full-width phone waveform. Verified with simulated recording screens in
[PR #45](https://github.com/OmiroAI/openpocket/pull/45).

For Muse file delivery, a chat post acknowledgment confirms only the prompt. Verify that Muse requested the complete synthetic file and returned its final receipt. Exercise both a short note and multichunk UTF-8 text, and keep unrelated side-chat requests out of the active transfer. The pinned SDK dispatches commands asynchronously. When upgrading it, verify that the recording subscription opens before the prompt and that the receipt handler still runs inside the invocation’s timeout. Test an immediate read and a delayed reply before closing the session. See [PR #44](https://github.com/OmiroAI/openpocket/pull/44) and the [Muse setup and delivery guide](setup-muse.md).

For [Android shader build failures](https://github.com/OmiroAI/openpocket/pull/47), look for failed compiler launches before the missing Vulkan identifiers. The pinned host generator retained completed workers even with a concurrency cap. Keep shader generation synchronous and compare both generated shader files on a clean native build when updating the generator.

## Compressed recording length

[PR #52](https://github.com/OmiroAI/openpocket/pull/52) review found that an estimated MP3 frame count can exceed decodable audio. For iPhone imports, finish on the decoder’s zero-frame read and keep completed transcript sections. Propagate read errors. The macOS decoder check in `ios/build.sh` compares multi-section and single-section reads of the pinned Whisper MP3 sample.
