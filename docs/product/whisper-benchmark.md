# Pixel 7 Pro model benchmark

**Start with Base Q5_1.** It finished this 11-second English clip in 2.82 seconds and used about 241 MiB at peak. All three returned the same words on that clip. On a separate 83-word read-speech reference, Small made four word errors, Base five, and Large V3 Turbo six. Small is an option when a user's own recordings demonstrate an accuracy benefit. Large V3 Turbo took longer than the recording itself and reached Android's light thermal status.

| Quantized multilingual model | Wall time, median (range), s | Real-time factor | Peak RSS, MiB | Word error rate | Estimated device drain, mAh per clip | Battery temperature before → after three runs | Highest observed thermal status |
|---|---:|---:|---:|---:|---:|---:|---|
| Base Q5_1 | 2.82 (2.79–2.89) | 0.26 | 241 | 0% | 1.16 | 29.1 → 29.1 °C | None |
| Small Q5_1 | 9.79 (9.47–9.95) | 0.89 | 480 | 0% | 3.70 | 29.1 → 29.1 °C | None |
| Large V3 Turbo Q5_0 | 61.82 (53.78–66.49) | 5.62 | 950 | 0% | 17.07 | 29.1 → 31.7 °C | Light |

## Method and limits

The device was an unplugged Pixel 7 Pro with wireless ADB. The input was the public 11-second JFK sample shipped with whisper.cpp v1.7.6. No personal recordings were used. The CPU-only arm64 release CLI used four threads, English, greedy decoding, beam size one, and a fresh process for each run. Use the model names above with the upstream ggml binaries. Measure each run with Android toybox `/system/bin/time -v` to include model initialization and collect maximum resident set size. Compare normalized words against the spoken reference, ignoring case and punctuation. Query battery temperature and Android thermal status before and after each run.

Energy came from a separate fourth run per model. Sample battery current and monotonic time about every 0.35 seconds until the process exits and integrate discharge current over the interval. These are whole-device estimates including idle draw, wireless debugging and sampling overhead. The fuel gauge updates less frequently than individual samples. Models ran in the order shown with no cooling interval. Thermal carryover and the single energy run limit comparisons. Timing and memory describe the optimized CLI; the app also decodes and resamples, uses automatic language selection, and checkpoints chunks.

A second accuracy test concatenated the first four utterances of the clean validation split of the public [LibriSpeech ASR dummy dataset](https://huggingface.co/datasets/hf-internal-testing/librispeech_asr_dummy) in stored row order. Against 83 reference words, Base scored 6.0% WER, Small 4.8%, and Large V3 Turbo 7.2%. Scoring lowercased text, removed punctuation except internal apostrophes and divided word-level edit distance by reference length. These small English samples cannot establish accuracy on meetings, other languages, names, noise or overlapping speakers. Treat the recommendation as the starting point for this phone.

## Large V3 Turbo TPU feasibility on Pixel 7 Pro

The [30-second LiteRT INT8 export](https://huggingface.co/litert-community/whisper-large-v3-turbo/tree/4e3af6a1597a54b6e47d2899cf4f6c39932b0b7e) required CPU fallback when its complete encoder was submitted to the named Android NNAPI accelerator `google-edgetpu` with full delegation required.

For a narrower test, run the original encoder through the input to its second convolution on the public JFK fixture. Rebuild that convolution using the export's weights, bias and stride, calibrate INT8 activations on that input, and replay the same quantized tensor on both processors. With one warmup and five timed runs, median latency was 51.02 ms with four CPU threads using XNNPACK and 6.35 ms with the TPU. The delegate executed the single operation in full. All 1,920,000 output bytes matched. TPU session initialization took 481 ms versus 20 ms on CPU.

With a persistent session and 120 non-overlapping 30-second windows, the measured difference for this one layer sums to about 5.4 seconds per hour of input before setup and handoff costs. The Android app uses the CPU model. A subsequent experimental runner exercised the hybrid path through full transcripts, as described below.

## Choosing a model on Pixel 7 and Pixel 9

Only the Pixel 7 Pro has device measurements here. The regular Pixel 7 shares its Tensor G2 and has 8 GB RAM versus the Pro's 12 GB. Start with the same Base CPU model. Thermal limits and available memory still merit a separate sustained test. Pixel 9 uses Tensor G4 and has 12 GB RAM. Base is a conservative starting point and Small is a candidate when accuracy matters more. Chip specifications alone do not establish Whisper speed, battery drain, or support for a particular accelerated graph. [Google Pixel hardware specifications](https://support.google.com/pixelphone/answer/7158570?hl=en)

To compare model choices, select a variant under **Settings → Configure providers**. Base Q5 and Base Q8 allow a comparison at fixed model size in parameters. Their model files occupy 57 and 78 MiB respectively. Selecting a model affects future jobs. The optional remote provider and transcript destination have separate settings.

## Sustained transcription on Pixel 7 Pro

The private evaluation uses anonymous, checksum-matched 15-minute excerpts from different long recordings. The reference for each excerpt is the original GPU Large V3 Turbo transcript for the same 14,400,000 samples. The reference is machine-generated. The agreement metric is word edit distance divided by reference word count after Unicode normalization, case folding and punctuation removal. A closer match can include the same mistakes.

The benchmark times model initialization, language detection, mel computation, encoder, decoder and transcript write on an unplugged phone. Source audio is converted to mono 16 kHz PCM before timing. The experimental arm64 CLI uses four threads, greedy decoding, automatic language detection and disabled timestamps over a continuous 15-minute input. The Android app separately checkpoints 30-second chunks, starts each without prior text context and uses the library’s normal timestamp-token policy. The hybrid path replaces the second encoder convolution with an INT8 operation explicitly bound to the Pixel TPU on every encoder pass. The CPU runs the remaining layers. The CPU comparison uses the same executable and original ggml model. Keep private audio, references, sample traces and per-recording results outside the repository.

Report RTF as wall seconds divided by audio seconds, peak resident memory in MiB, whole-phone battery current integrated over monotonic time, displayed battery percentage change, peak battery temperature and Android thermal status. Single sequential runs measure a phone that warms up during use. Starting temperature, wireless debugging, adaptive CPU frequency and recording content affect these figures.

Each row covers the same two 15-minute clips. Elapsed time, RTF and charge are means per clip. Word disagreement pools edits across both references. Memory and temperature are the highest observed. Battery drop is the displayed percentage-point change per run.

| Variant | Mean elapsed | RTF | Word disagreement | Mean charge (mAh) | Battery drop (pp) | Peak RSS (MiB) | Peak battery (°C) |
|---|---:|---:|---:|---:|---:|---:|---:|
| Base Q5 CPU | 3m 24s | 0.23 | 58.6% | 36.6 | 1 | 417 | 37.4 |
| Base Q8 CPU | 2m 41s | 0.18 | 63.5% | 28.4 | 1 | 438 | 37.4 |
| Small Q5 CPU | 10m 23s | 0.69 | 56.6% | 107.3 | 2 | 657 | 37.5 |
| Large V3 Turbo Q5 CPU | 42m 19s | 2.82 | 58.1% | 445.1 | 9–11 | 1145 | 37.6 |
| Large V3 Turbo hybrid | 40m 58s | 2.73 | 55.3% | 458.8 | 10–11 | 1186 | 37.8 |

Base Q5 remains the recommended balance on Pixel 7 Pro. Base Q8 saved about 43 seconds and 8 mAh per 15-minute clip, with 4.9 percentage points more disagreement. Small Q5 improved pooled agreement by 2.0 points and took about three times as long as Base Q5. Clip B favored Small and clip A favored hybrid Turbo. Hybrid Turbo averaged 81 seconds faster than CPU Turbo but used 14 mAh more. The energy difference changed direction between clips. Each hybrid transcript used 31 TPU convolution invocations including language detection.

All ten valid runs reached Android’s Light thermal status. Each model ran once per clip. The hybrid run on clip A started at 29.5 °C and the other runs started near 37 °C. These runs cannot isolate small causal differences between CPU and hybrid. An overlapping CPU trial was discarded and repeated with exclusive execution. Current-integral estimates were cross-checked against changes in the battery charge counter.

At the observed rates, an hour of similar audio would take roughly 14 minutes with Base Q5 or 2 hours 44 minutes with hybrid Turbo. These are linear estimates from the 15-minute excerpts.

## Can Large V3 Turbo run entirely on the Pixel 7 Pro TPU?

The tested LiteRT export failed strict TPU-only execution for both encoder and decoder. To isolate the cause, extract the first encoder transformer block (operators 12 through 56 inclusive) from the pinned export above and retain its original tensor shapes. Target the named NNAPI device with `--nnapi_accelerator_name=google-edgetpu --use_nnapi=true --disable_nnapi_cpu=true --use_xnnpack=false --require_full_delegation=true`. The original block, which mixes floating-point activations and quantized weights, required fallback.

Two integer conversions used block input activations from the public speech fixtures. With per-channel INT8 weights, Android rejected the dense projection's weight operand at model validation. Its fully connected operation expected signed asymmetric INT8 weights in that position. With per-tensor weights the delegate selected 38 of the block's 45 nodes across six partitions, then failed while compiling the delegated graph. The 38 count measures selection before compilation and establishes no throughput.

Isolated INT8 mean reduction and GELU activation operations required fallback at the tested shapes. The attention score matrix multiplication failed device compilation. Integer addition, squared difference and reciprocal square root executed under strict delegation. These results locate incompatibilities in this export and runtime. They do not establish an accelerator memory limit. Google's newer Tensor SDK lists G5 and G6 as compiler targets. The Pixel 7 Pro uses G2. [Google Tensor SDK supported SoCs](https://developers.google.com/edge/litert/next/tensor-sdk#supported_socs)

## Vulkan GPU on Pixel 7 Pro

The Mali-G710 completed transcription with the same ggml models as the CPU. In a separate Base run on the public JFK clip, the Vulkan profiler recorded encoder matrix multiplications and decoder matrix-vector operations, softmax, layer normalization and GELU. This checks that the transformer workload reached the GPU. [whisper.cpp v1.7.6 Vulkan backend](https://github.com/ggml-org/whisper.cpp/blob/v1.7.6/README.md#vulkan-gpu-support)

The table uses the 33.055-second, 83-word LibriSpeech sample described above. Each cell represents one fresh CLI process on the unplugged phone. Times include loading, two encoder passes and decoding. RTF is elapsed time divided by audio duration. Peak RSS measures process memory and may omit driver allocations.

| Model | CPU elapsed (RTF) | Vulkan elapsed (RTF) | Peak RSS, CPU / GPU | Word errors, CPU / GPU |
|---|---:|---:|---:|---:|
| Base Q5_1 | 8.39 s (0.25) | 12.74 s (0.39) | 266 / 694 MiB | 5 / 5 |
| Base F16 | 10.09 s (0.31) | 19.86 s (0.60) | 351 / 756 MiB | 6 / 6 |
| Large V3 Turbo Q5_0 | 102.54 s (3.10) | 149.32 s (4.52) | 975 / 1,982 MiB | 6 / 6 |

CPU and GPU produced identical normalized words within each row. Large V3 Turbo spent 143.80 seconds in the encoder on GPU versus 99.93 on CPU. Even excluding initialization and decoding, the GPU encoder took longer on this device.

To reproduce, cross-compile the pinned whisper.cpp v1.7.6 CLI as an arm64 release with NDK 27.2.12479018, Android API 33, `GGML_VULKAN=ON`, `GGML_CPU_ARM_ARCH=armv8.2-a+dotprod` and `GGML_OPENMP=OFF`. Use Vulkan-Headers v1.4.304 and host `glslc` from shaderc 2026.1. Confirm the runtime reports `Mali-G710` and `int dot: 1`. With the NDK-bundled shader compiler, the runtime reported `int dot: 0` and GPU times were 23.09 seconds for Base Q5 and 419.99 seconds for Turbo Q5.

Run `whisper-cli -m MODEL -f AUDIO -l en -t 4 -bs 1 -bo 1 -nt` for Vulkan, then add `-ng` to select CPU. Flash attention is off for the table. Set the environment variable `GGML_VK_PERF_LOGGER=1` on a separate CLI invocation to inspect GPU operator timings without affecting the comparison.

A later Base Q5 run with flash attention (`-fa`) used less peak process memory on both backends, at 175 MiB on CPU and 603 MiB on Vulkan. Times were 9.92 and 14.34 seconds respectively. Both returned the same words as before. The phone was warmer for this pair.

Keep Base Q5 on CPU as the Pixel 7 Pro default. A separate paired 15-minute Base Q5 run also favored CPU for elapsed time, whole-device charge and peak process memory. Vulkan can reuse the same model file across compatible Android GPUs. Select a default for another GPU from measurements on that device. For a future iOS implementation, whisper.cpp also supports Metal. [Upstream platform support](https://github.com/ggml-org/whisper.cpp/blob/v1.7.6/README.md#whispercpp)

### Does the GPU gain ground with larger models?

The size comparison uses the same 33.055-second public audio, tuned Vulkan build and decoding options as above. Small, Medium and full Large V3 each ran on CPU and GPU using identical weights within each pair. Full Large V3 has 32 decoder layers compared with Turbo's four. Verify the Medium and full Large V3 Q5_0 downloads against the SHA-256 digests in the pinned upstream file listing. [Model files](https://huggingface.co/ggerganov/whisper.cpp/tree/5359861c739e955e79d9a303bcbc70fb988958b1) · [OpenAI model architecture](https://huggingface.co/openai/whisper-large-v3-turbo)

Each cell below gives **CPU / Vulkan**. Encoder time covers both passes. Charge integrates whole-phone discharge current over the run. Fuel-gauge sampling makes the shortest runs especially sensitive to rounding and background activity.

| Model | Wall time (s) | RTF | Encoder (s) | Peak RSS (MiB) | Charge (mAh) | Word errors out of 83 |
|---|---:|---:|---:|---:|---:|---:|
| Small Q5_1 | 20.91 / 33.13 | 0.63 / 1.00 | 16.23 / 27.31 | 505 / 1,085 | 12.6 / 8.7 | 4 / 4 |
| Medium Q5_0 | 67.98 / 94.29 | 2.06 / 2.85 | 59.92 / 84.13 | 1,025 / 1,850 | 22.9 / 26.9 | 2 / 2 |
| Full Large V3 Q5_0 | 162.01 / 189.25 | 4.90 / 5.73 | 149.44 / 168.91 | 1,739 / 2,750 | 34.3 / 52.9 | 5 / 5 |

Full Large V3 ran twice per backend. Its row reports means for time and charge, and the highest peak RSS. In run order, CPU took 157.51 s, GPU 186.58 s, GPU 191.92 s and CPU 166.52 s. The first pair reached Android's Light thermal status and the second reached Moderate. Peak battery temperature was 38.1 °C on the last CPU run. Battery Saver was off during all four. Small and Medium ran once per backend.

GPU elapsed time exceeded CPU by 58% on Small, 39% on Medium and 17% on full Large V3. The full model narrowed the gap, though its encoder still took about 19 seconds longer on GPU and the complete run used 54% more charge. Each model produced identical normalized words across backends. Medium made the fewest errors on this sample. The accuracy ranking and thermal behavior on hour-long recordings need separate measurements.
