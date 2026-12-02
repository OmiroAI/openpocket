# Summaries

The first-run guide asks how to summarize finished transcripts after the transcription choice. In **Settings → Transcription → Summaries**, choose one of the following.

| Choice | Where the transcript goes |
| --- | --- |
| On-device excerpts (default) | Open Pocket selects representative sentences on the phone. Works offline. |
| Codex | A private HTTPS bridge runs the Codex CLI using the host’s signed-in account. |
| OpenAI-compatible API | A hosted or self-hosted server generates the summary with the chat model you specify. |
| Off | New transcripts have no automatic summary. |

Summarization and agent delivery can run independently. Choosing a remote provider applies to transcripts that finish afterward. Old recordings can be summarized individually from **⋮ → Generate AI summary**. Jobs already queued keep their provider and credentials. The app sends transcript text to the summary provider. It stores the generated summary alongside the transcript on the phone. Open the recording to read it, or use **⋮ → Share summary**. For a failed request, check the URL, model and access key, then select **Retry AI summary**. Longer transcripts are summarized in sections before a final pass.

## OpenAI-compatible server

Enter the server’s HTTPS API base, such as `https://speech.example/v1`, or its complete chat completions URL. Enter the model ID advertised by the server and a bearer API key if required. A Qwen model served through an OpenAI-compatible chat endpoint uses this same option. The model must support text chat completions with a system and user message. This account and its usage limits are independent of your transcription provider.

## Codex with a subscription

On a private host with the Codex CLI installed, sign in with `codex login`. The bridge calls the installed CLI. Verify that `codex exec --help` includes `--ignore-user-config` and `--ephemeral`. Use a dedicated, unprivileged OS account. From the repository root, set `SUMMARY_TOKEN` to a strong random access key and run:

```sh
python3 integrations/codex/summary_server.py
```

The bridge listens on loopback port 8779 by default. Set `SUMMARY_PORT` to select a different port. Connect your own private HTTPS proxy to the bridge’s `/summary` route. In the app, select **Codex**, enter that HTTPS URL and the bridge access key. The Codex account credentials stay on the host. Subscription availability and limits follow that account.
