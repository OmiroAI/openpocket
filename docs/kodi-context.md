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

## Muse setup copy

In the Android destination form, show one copyable setup request with an editable example workflow. Name the paired Linux gadget and Open Pocket bridge in the setup request. Verify the SDK contract separately from phone transport and from a live chat post. Mixing manual transcript sharing into automatic setup left users unsure which path to follow. Source: owner feedback on the Muse guide during local preview. Verify by selecting Muse, copying the request and pasting it into an empty field on a test device.

For [integrated Android review](https://github.com/OmiroAI/openpocket/pull/11), exercise receipt-based retention with a disposable phone-only recording. A local transcript, pending agent route or failed delivery must retain the audio. Verify bulk cleanup and automatic retention against confirmed delivery time, and test retranscription after manually sending an existing transcript.

## Inline editing in Android dialogs

Recording details initially contain read-only views. When inserting text editors after showing an AlertDialog, clear the window flags that prevent IME input and verify the soft keyboard on tap. Building the APK alone cannot verify this interaction. [Recording details review](https://github.com/OmiroAI/openpocket/pull/20)

For recording tiles, review a transfer and a running summary together. Keep active work on the metadata line and announce icon-only download details to screen readers. Check both transport icons and the spacing after the duration in Recent and Library. [Recording tile review](https://github.com/OmiroAI/openpocket/pull/20)

A saved transcript can coexist with an unconfirmed Muse delivery. Verify the delivery reason and recovery actions inside the recording, including cancellation before a possible duplicate send. [Recording details review](https://github.com/OmiroAI/openpocket/pull/20)
