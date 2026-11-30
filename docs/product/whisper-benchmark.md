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

With a persistent session and 120 non-overlapping 30-second windows, the measured difference for this one layer sums to about 5.4 seconds per hour of input before setup and handoff costs. Full-transcript quality, energy and sustained end-to-end speed for a hybrid Turbo pipeline remain unmeasured. The app uses the CPU model in the table above.
