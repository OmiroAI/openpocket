# Third-party notices

Open Pocket’s own code is licensed under the [MIT license](LICENSE). The components below retain their respective licenses. In the Android app, open **Settings → Open-source licenses** to read [software credits](android/app/src/main/assets/licenses/Attributions.txt) and bundled license texts offline.

## Android app

The [app build](android/app/build.gradle) includes the following libraries directly or through its runtime dependencies. Components marked Apache 2.0 share a [copy of the Apache License](android/app/src/main/assets/licenses/PortalMuse-LICENSE.txt).

| Component | Version or source revision | License and notices |
| --- | --- | --- |
| [AndroidX](https://developer.android.com/jetpack/androidx) | Core 1.9.0, WorkManager 2.9.1, Lifecycle 2.5.1, Room 2.5.0, SQLite 2.3.0 | Apache 2.0, Android Open Source Project |
| [AndroidX support libraries](https://android.googlesource.com/platform/frameworks/support/) | Annotation and Annotation Experimental 1.3.0, Arch Core 2.1.0, Collection and Concurrent Futures 1.0.0, Startup 1.1.1, Tracing 1.0.0, VersionedParcelable 1.1.1 | Apache 2.0 |
| [Kotlin](https://github.com/JetBrains/kotlin), [coroutines](https://github.com/Kotlin/kotlinx.coroutines), [serialization](https://github.com/Kotlin/kotlinx.serialization), [JetBrains annotations](https://github.com/JetBrains/java-annotations) | Standard library 2.2.10, JDK 7/8 compatibility artifacts 1.9.10, coroutines and serialization 1.9.0, annotations 23.0.0 | Apache 2.0 |
| [Guava ListenableFuture](https://github.com/google/guava) | 1.0 | Apache 2.0 |
| [OkHttp](https://github.com/square/okhttp) and [Okio](https://github.com/square/okio) | 4.12.0 and 3.6.0 | Apache 2.0 |
| [Public Suffix List](https://publicsuffix.org/list/public_suffix_list.dat) | Compiled list distributed with [OkHttp 4.12.0](https://github.com/square/okhttp/tree/parent-4.12.0/okhttp/src/main/resources/okhttp3/internal/publicsuffix) | [Notice and MPL 2.0](android/app/src/main/assets/licenses/Public-Suffix-List.txt) |
| [Bouncy Castle](https://www.bouncycastle.org/) | bcprov-jdk18on 1.82 | [Bouncy Castle license](android/app/src/main/assets/licenses/BouncyCastle.txt) |
| [Portal Muse Android module](https://github.com/wobsoriano/portal-muse/tree/07418566feb806f717875a534a61d37af8eacd57/android/muse) | 07418566 | Apache 2.0. Modified Kotlin port of [Meta’s Muse Gadget SDK](https://github.com/facebookincubator/muse-gadget-sdk), copyright Meta Platforms, Inc. and affiliates. See also the [hey-muse MIT notice](android/app/src/main/assets/licenses/hey-muse.txt) for the intermediate Go port. |

## Native inference

| Component | Version or source revision | License and notices |
| --- | --- | --- |
| [whisper.cpp](https://github.com/ggml-org/whisper.cpp/tree/a8d002cfd879315632a579e73f0148d06959de36) and its ggml code | a8d002cf | [MIT](android/app/src/main/assets/licenses/whisper.cpp.txt). Open Pocket [limits the number of shader compilers](core/whisper/limit-shader-compilers.cmake) during the build. |
| [llama.cpp](https://github.com/ggml-org/llama.cpp/tree/b12919) and its ggml code | b12919 | [MIT](android/gemma/src/main/assets/licenses/llama-cpp.txt). Also includes the [JSON for Modern C++ notice](android/gemma/src/main/assets/licenses/jsonhpp.txt). |
| [Vulkan-Headers](https://github.com/KhronosGroup/Vulkan-Headers/blob/v1.4.304/LICENSE.md) | 1.4.304 | Apache 2.0 for the headers used. Copyright 2015–2023 The Khronos Group Inc. |
| [Android NDK](https://developer.android.com/ndk) | 27.2.12479018 | [LLVM and toolchain notices](android/app/src/main/assets/licenses/NDK-toolchain.txt) |
| [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx/releases/tag/v1.12.14) | 1.12.14 Android AAR | Apache 2.0 for sherpa-onnx. [Additional native notices](android/app/src/main/assets/licenses/sherpa-onnx.txt) |
| [ONNX Runtime](https://github.com/microsoft/onnxruntime/tree/v1.17.1) | 1.17.1, inside the AAR | [MIT](android/app/src/main/assets/licenses/ONNX-Runtime.txt) and [Microsoft’s third-party notices](android/app/src/main/assets/licenses/ONNX-ThirdPartyNotices.txt) |
| [eSpeak NG fork](https://github.com/csukuangfj/espeak-ng/tree/f6fed6c58b5e0998b8e68c6610125e2d07d595a7) | f6fed6c5, [pinned by sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx/blob/v1.12.14/cmake/espeak-ng-for-piper.cmake) | [GNU GPL v3](android/app/src/main/assets/licenses/GPL-3.0.txt) and [component notices](android/app/src/main/assets/licenses/sherpa-onnx.txt) |

**Before distributing an APK**, review the eSpeak NG inclusion. The pinned Android archive contains compiled eSpeak NG code in its JNI library even though Open Pocket uses sherpa-onnx for recognition. Check the applicable licensing and corresponding-source requirements for the combined binary, or use a verified build without that component. The license files alone do not resolve this question.

The [sherpa-onnx build recipes](https://github.com/k2-fsa/sherpa-onnx/tree/v1.12.14/cmake) identify further dependencies. The bundled notices cover kaldi-decoder, kaldi-native-fbank, kaldifst, OpenFst, KISS FFT, simple-sentencepiece, cppinyin, Darts-clone, cppjieba, limonp, hclust-cpp, Piper Phonemize, uni-algo and Unicode data.

## Optional model downloads

The APK includes model download information. It fetches the weights separately when you choose a model. See the [model attributions and terms](android/app/src/main/assets/licenses/Models.txt).

| Model and author | Download source | Terms |
| --- | --- | --- |
| Whisper by OpenAI | [Converted weights](https://huggingface.co/ggerganov/whisper.cpp/tree/5359861c739e955e79d9a303bcbc70fb988958b1) listed in the [model catalog](core/models/whisper.json) | [MIT](https://github.com/openai/whisper/blob/main/LICENSE) |
| SenseVoiceSmall by FunAudioLLM, Alibaba Group | [ONNX conversion and tokens](https://huggingface.co/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17/tree/2365baeacb507f821a0c8120fcee3d484dba7a07) | The [original model card](https://huggingface.co/FunAudioLLM/SenseVoiceSmall) points to the [FunASR Model Open Source License Agreement](https://github.com/modelscope/FunASR/blob/main/MODEL_LICENSE). Check the conversion’s terms before redistributing weights. |
| Gemma 3 1B IT by Google | [Q4_K_M GGUF](https://huggingface.co/ggml-org/gemma-3-1b-it-GGUF/tree/f9c28bcd85737ffc5aef028638d3341d49869c27) | [Gemma Terms of Use](https://ai.google.dev/gemma/terms) and [Prohibited Use Policy](https://ai.google.dev/gemma/prohibited_use_policy) |

## Development tools

The repository includes the [Gradle 8.11.1 wrapper](https://github.com/gradle/gradle/tree/v8.11.1/gradle/wrapper) under Apache 2.0. [JUnit 4.13.2](https://github.com/junit-team/junit4/blob/r4.13.2/LICENSE-junit.txt) is a test dependency. Neither is part of the Android runtime.
