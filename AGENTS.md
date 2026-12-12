# Working on Open Pocket

These instructions are for contributors developing Open Pocket. Instructions for an agent receiving transcripts belong in the relevant integration guide.

## Product intent

People can record on their phone or Pocket, transcribe locally or with a provider they choose, and send notes to their own agent. Keep phone-only recording usable without a paired recorder. Preserve the user's choice of what leaves the phone and where it goes.

## Making changes

- Read the [README](README.md), [documentation index](docs/README.md) and [reviewed lessons](docs/kodi-context.md). Implement only documented product requirements. Check the relevant code and tests before editing. Flag conflicts between older proposals and current behavior.
- Work on a task branch, preserve uncommitted work and keep commits focused. Fix the underlying cause with the simplest sound change. Reuse existing components and leave unrelated refactoring out of the patch.
- Keep product decisions, protocol observations and integration contracts in `docs/`. Update the relevant guide in the same PR when behavior changes. Explain what users can do today and distinguish planned support. Start with [standalone processing](docs/architecture/standalone.md) for workflow ownership and [visual design](docs/product/visual-design.md) for Android UI.
- When adding or updating dependencies or models, check the resolved Android runtime, native libraries inside archives and model terms. Update [third-party notices](THIRD_PARTY_NOTICES.md) and the bundled license texts in the same PR. Flag unresolved distribution or source requirements before release. Run the [license checks](docs/development.md#third-party-notices).

## Protect recordings and user choices

- Treat recorder responses, filenames and remote provider or agent data as untrusted. Validate transfers before marking audio available. An incomplete recorder listing cannot establish that a recording is gone.
- Track audio location, transcription, summary and agent delivery separately. A transcript alone does not confirm delivery. Respect the selected deletion scope. For **Delete from both**, confirm removal from Pocket before deleting the phone copy.
- Keep the UI responsive during device operations. Check how cancellation, disconnection and retries affect pending work. Give users a clear recovery action when a step fails.
- Follow the [local data and credential rules](docs/security.md). Keep real audio, transcripts, binding keys, tokens, private endpoints, device and infrastructure identifiers, private configuration and agent routing out of Git, logs, screenshots and PRs. Keep operational records private. Use synthetic examples and inspect every outgoing commit, including generated assets, before publishing.

## Verification and review

- Run `python3 .kodi/qa.py` from the repository root for documentation, local links and exported media checks. For Android changes, follow the [build setup](README.md#contribute) and run `./android/gradlew -p android assembleDebug testDebugUnitTest`. Cover affected behavior and failure cases with focused regression tests.
- Keep offline QA independent of physical devices, live agents and production services. Report simulated results separately from hardware observations. The [recorder protocol](docs/protocol/recorder.md) documents observed behavior that may vary by firmware.
- For authorized hardware checks, use a [disposable test installation](docs/hardware-qa.md) and the [bench procedures](docs/development.md#local-checks). For connection changes, interrupt the operation, reconnect and verify the inventory. For deletion tests, record the baseline, create and identify a new test recording, delete only that recording and verify the baseline again.
- Review the final diff. Include manual test steps, results, limitations and pending checks in the PR. In the Kodi workspace, follow `WORKFLOW.md`. Each candidate commit needs independent QA, review by a different model family, required GitHub checks and human approval. Leave protected merges to the coordinator.
