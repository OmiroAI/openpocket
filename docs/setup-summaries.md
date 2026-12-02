# Summaries

The first-run guide asks how to summarize finished transcripts after the transcription choice. In **Settings → Summaries**, choose one of the following.

| Choice | Where the transcript goes |
| --- | --- |
| On-device excerpts (default) | Open Pocket selects representative sentences on the phone. Works offline. |
| Codex | A private HTTPS bridge runs the Codex CLI using the host’s signed-in account. |
| OpenAI-compatible API | A hosted or self-hosted server generates the summary with the chat model you specify. |
| Off | New transcripts have no automatic summary. |

Summarization and agent delivery can run independently. Choosing a remote provider applies to transcripts that finish afterward. Old recordings can be summarized individually from **⋮ → Generate AI summary**. Jobs already queued keep their provider and credentials. The app sends transcript text to the summary provider. AI providers generate a short topic title, a category (meeting, discussion, or note), and a one-sentence description of the whole recording. Open Pocket uses the generated title unless you have entered a name yourself. Capture time stays visible. The on-device excerpts option has no generative model. Open the recording to read it, or use **⋮ → Share summary**. For a failed request, check the URL, model and access key, then select **Retry AI summary**. Longer transcripts are summarized in sections before a final pass.

## OpenAI-compatible server

Enter the server’s HTTPS API base, such as `https://speech.example/v1`, or its complete chat completions URL. Enter the model ID advertised by the server and a bearer API key if required. A Qwen model served through an OpenAI-compatible chat endpoint uses this same option. The model must support text chat completions with a system and user message. This account and its usage limits are independent of your transcription provider.

## Codex with a subscription

On a private host with the Codex CLI installed, sign in with `codex login`. The bridge calls the installed CLI. Verify that `codex exec --help` includes `--ignore-user-config` and `--ephemeral`. Use a dedicated, unprivileged OS account. From the repository root, set `SUMMARY_TOKEN` to a strong random access key and run:

```sh
python3 integrations/codex/summary_server.py
```

The bridge listens on loopback port 8779 by default. Set `SUMMARY_PORT` to select a different port. Connect your own private HTTPS proxy to the bridge’s `/summary` route. In the app, select **Codex**, enter that HTTPS URL and the bridge access key. The Codex account credentials stay on the host. Subscription availability and limits follow that account.

### Small open-weight models

For an OpenAI-compatible inference server, Qwen3-1.7B at Q4_K_M is a candidate for generating recording metadata. Use a non-thinking chat template and deterministic decoding for this short task. A limited Pixel 7 Pro CPU trial produced the expected categories for a voice note about a schedule, an informal exchange, a working meeting, and a personal idea. It used a model file of about 1.03 GiB. The runtime was installed separately for testing.

LiquidAI’s 350M extraction model is smaller (about 219 MiB at Q4_K_M) and specializes in structured extraction. In the same schedule-note test it repeatedly chose one mentioned event as the subject. A JSON schema constrained the fields but did not correct the interpretation. The 350M instruction model also changed its category when the prompt examples changed. These tests cover a small English sample. Check other languages, noisy transcripts and long recordings before choosing a default.

[Extraction model card](https://huggingface.co/LiquidAI/LFM2-350M-Extract) · [350M instruction model](https://huggingface.co/LiquidAI/LFM2.5-350M) · [Qwen3-1.7B weights](https://huggingface.co/Qwen/Qwen3-1.7B) · [Quantized Qwen weights tested](https://huggingface.co/unsloth/Qwen3-1.7B-GGUF)
