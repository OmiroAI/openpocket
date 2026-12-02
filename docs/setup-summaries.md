# Summaries

The first-run guide asks how to summarize finished transcripts after the transcription choice. In **Settings → Summaries**, choose one of the following.

| Choice | Where the transcript goes |
| --- | --- |
| Gemma 3 · on this phone | Downloads Gemma 3 1B IT (Q4_K_M, 769 MiB) once. Generates the title, category and description locally, including offline. |
| On-device excerpts (default until you choose a provider) | Open Pocket selects representative sentences on the phone. Works offline. |
| Codex | A private HTTPS bridge runs the Codex CLI using the host’s signed-in account. |
| OpenAI-compatible API | A hosted or self-hosted server generates the summary with the chat model you specify. |
| Off | New transcripts have no automatic summary. |

Summarization and agent delivery can run independently. Choosing a remote provider applies to transcripts that finish afterward. Old recordings can be summarized individually from **⋮ → Generate AI summary**. Jobs already queued keep their provider and credentials. Remote providers receive transcript text. Gemma processes it in app-private memory. AI providers generate a short topic title, a category (meeting, discussion, or note), and a one-sentence description of the whole recording. Open Pocket uses the generated title unless you have entered a name yourself. Capture time stays visible. The on-device excerpts option has no generative model. Open the recording to read it, or use **⋮ → Share summary**. For a failed request, check the URL, model and access key, then select **Retry AI summary**. Longer transcripts are summarized in sections before a final pass.

## Gemma 3 on this phone

Select **Gemma 3 · on this phone** in the guide or in **Settings → Summaries → Provider**. The provider row shows download progress and when the model is ready offline. Open Pocket checks the pinned file size and SHA-256 before using it. Captured recordings keep their original date, time and any manually entered name. For earlier completed transcripts, choose **Generate AI summary** from the recording menu.

[Gemma 3 1B IT model card and usage terms](https://huggingface.co/google/gemma-3-1b-it) · [Quantized model download](https://huggingface.co/ggml-org/gemma-3-1b-it-GGUF/tree/f9c28bcd85737ffc5aef028638d3341d49869c27)

## OpenAI-compatible server

Enter the server’s HTTPS API base, such as `https://speech.example/v1`, or its complete chat completions URL. Enter the model ID advertised by the server and a bearer API key if required. A Qwen model served through an OpenAI-compatible chat endpoint uses this same option. The model must support text chat completions with a system and user message. This account and its usage limits are independent of your transcription provider.

## Codex with a subscription

On a private host with the Codex CLI installed, sign in with `codex login`. The bridge calls the installed CLI. Verify that `codex exec --help` includes `--ignore-user-config` and `--ephemeral`. Use a dedicated, unprivileged OS account. From the repository root, set `SUMMARY_TOKEN` to a strong random access key and run:

```sh
python3 integrations/codex/summary_server.py
```

The bridge listens on loopback port 8779 by default. Set `SUMMARY_PORT` to select a different port. Connect your own private HTTPS proxy to the bridge’s `/summary` route. In the app, select **Codex**, enter that HTTPS URL and the bridge access key. The Codex account credentials stay on the host. Subscription availability and limits follow that account.

### Small open-weight models

For an OpenAI-compatible inference server, Qwen3-1.7B at Q4_K_M is a candidate for generating recording metadata. Use a non-thinking chat template and deterministic decoding for this short task. A limited Pixel 7 Pro CPU trial produced the expected categories for a voice note about a schedule, an informal exchange, a working meeting, and a personal idea. It used a model file of about 1.03 GiB. The comparison used a separately installed benchmark runtime.

LiquidAI’s 350M extraction model is smaller (about 219 MiB at Q4_K_M) and specializes in structured extraction. In the same schedule-note test it repeatedly chose one mentioned event as the subject. A JSON schema constrained the fields but did not correct the interpretation. The 350M instruction model also changed its category when the prompt examples changed. These tests cover a small English sample. Check other languages, noisy transcripts and long recordings before choosing a default.

[Extraction model card](https://huggingface.co/LiquidAI/LFM2-350M-Extract) · [350M instruction model](https://huggingface.co/LiquidAI/LFM2.5-350M) · [Qwen3-1.7B weights](https://huggingface.co/Qwen/Qwen3-1.7B) · [Quantized Qwen weights tested](https://huggingface.co/unsloth/Qwen3-1.7B-GGUF)

### Pixel 7 Pro model comparison

Eight short transcripts cover personal notes, informal exchanges and working meetings, including one Czech note. Seven inputs were synthetic. The same three examples and metadata instructions were used for each model. CPU inference used four threads in llama.cpp b12919, greedy decoding and a 150-token output limit. All models used Q4_K_M weights except SmolLM2, which used the publisher’s Q8_0 file. Only transcript text was processed. These figures exclude transcription, model loading and downloading.

| Model | File | Correct category visible | Valid JSON with all three fields | Median warm request |
| --- | ---: | ---: | ---: | ---: |
| Gemma 3 270M IT | 241 MiB | 2/8 | 6/8 | 0.5 s |
| SmolLM2 360M Instruct | 369 MiB | 2/8 | 7/8 | 0.9 s |
| Qwen3.5 0.8B | 508 MiB | 7/8 | 8/8 | 1.5 s |
| Gemma 3 1B IT | 769 MiB | 8/8 | 7/8 | 1.9 s |
| Qwen3 1.7B | 1,056 MiB | 6/8 | 8/8 | 2.3 s |

Category scoring reads the emitted label even when JSON is malformed. Format scoring requires a parseable object, an allowed category, and nonempty title and description. Warm latency is the median of the last three items in each four-item group. Qwen3 1.7B’s first four measurements are from the earlier run with the same prompt and inputs.

Gemma 3 1B classified the conversations most consistently. Qwen3.5 0.8B is a smaller candidate with reliable formatting in this trial. Both picked up an unrelated participant from a prompt example in one description. One Czech example is insufficient to select a multilingual default. The scores also do not establish performance on long recordings or battery drain.

[Gemma 3 1B](https://huggingface.co/google/gemma-3-1b-it) · [Gemma 3 270M](https://huggingface.co/google/gemma-3-270m-it) · [Qwen3.5 0.8B](https://huggingface.co/Qwen/Qwen3.5-0.8B) · [SmolLM2 360M](https://huggingface.co/HuggingFaceTB/SmolLM2-360M-Instruct)

In a second Gemma 3 1B run, requiring the three fields through llama.cpp’s JSON schema produced 8/8 parseable cards and 8/8 correct categories. The film description still borrowed a participant from an example. Structured decoding fixed the output format while leaving the factual error visible.
