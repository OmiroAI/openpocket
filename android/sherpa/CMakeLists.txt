cmake_minimum_required(VERSION 3.22)
project(pocket_sherpa LANGUAGES C CXX)
include(FetchContent)

# Match the ONNX Runtime used by upstream's arm64 Android build.
FetchContent_Declare(ort
    URL https://github.com/csukuangfj/onnxruntime-libs/releases/download/v1.17.1/onnxruntime-android-1.17.1.zip
    URL_HASH SHA256=e42407f98a593b832ca0e7275166a20184a925e484fe94a4196f0ef84bac32a8)
FetchContent_MakeAvailable(ort)
set(ENV{SHERPA_ONNXRUNTIME_INCLUDE_DIR} "${ort_SOURCE_DIR}/headers")
set(ENV{SHERPA_ONNXRUNTIME_LIB_DIR} "${ort_SOURCE_DIR}/jni/${ANDROID_ABI}")

set(SHERPA_ONNX_ENABLE_JNI ON CACHE BOOL "")
set(SHERPA_ONNX_ENABLE_TTS OFF CACHE BOOL "" FORCE)
set(SHERPA_ONNX_ENABLE_SPEAKER_DIARIZATION OFF CACHE BOOL "")
set(SHERPA_ONNX_ENABLE_BINARY OFF CACHE BOOL "")
set(SHERPA_ONNX_ENABLE_C_API OFF CACHE BOOL "")
set(SHERPA_ONNX_ENABLE_WEBSOCKET OFF CACHE BOOL "")
set(SHERPA_ONNX_ENABLE_PORTAUDIO OFF CACHE BOOL "")
add_compile_options($<$<CONFIG:Debug>:-O2>)
add_subdirectory(build/upstream/sherpa-onnx-1.12.14 sherpa)
