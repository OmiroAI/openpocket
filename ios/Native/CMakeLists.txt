cmake_minimum_required(VERSION 3.22)
project(PocketNative LANGUAGES C CXX)
include(FetchContent)
set(CMAKE_CXX_STANDARD 17)
# Objective-C class names live in a process-wide namespace, even in distinct frameworks.
add_compile_definitions(GGMLMetalClass=${ENGINE}MetalClass)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(CMAKE_BUILD_WITH_INSTALL_RPATH ON)
set(GGML_NATIVE OFF CACHE BOOL "")
set(GGML_OPENMP OFF CACHE BOOL "")
set(GGML_METAL_EMBED_LIBRARY ON CACHE BOOL "")
foreach(flag LLAMA_BUILD_COMMON LLAMA_BUILD_TOOLS LLAMA_BUILD_EXAMPLES LLAMA_BUILD_TESTS
        LLAMA_BUILD_SERVER LLAMA_BUILD_APP WHISPER_BUILD_TESTS WHISPER_BUILD_EXAMPLES WHISPER_BUILD_SERVER)
    set(${flag} OFF CACHE BOOL "")
endforeach()
# Build in separate trees. Each framework binds its own pinned ggml implementation.
if(ENGINE STREQUAL "SpeechEngine")
    FetchContent_Declare(speech URL https://codeload.github.com/ggml-org/whisper.cpp/tar.gz/a8d002cfd879315632a579e73f0148d06959de36
        URL_HASH SHA256=7b17da903114ed45d82f48c030e3be6a5a8a279f884b2f733706dbb4e832fb6b)
    FetchContent_MakeAvailable(speech)
    set(runtime whisper)
elseif(ENGINE STREQUAL "SummaryEngine")
    FetchContent_Declare(summary URL https://codeload.github.com/ggml-org/llama.cpp/tar.gz/refs/tags/b12919
        URL_HASH SHA256=c153695c430c2bfb25f400e9f88f1cc7693c7c1fb241f9917b1160b56e38dd6a)
    FetchContent_MakeAvailable(summary)
    set(runtime llama)
else()
    message(FATAL_ERROR "Select SpeechEngine or SummaryEngine")
endif()
add_library(${ENGINE} SHARED ${ENGINE}.cpp)
target_link_libraries(${ENGINE} PRIVATE ${runtime})
if(APPLE)
    set_target_properties(${ENGINE} PROPERTIES FRAMEWORK TRUE
        MACOSX_FRAMEWORK_IDENTIFIER ai.omiro.openpocket.${ENGINE}
        MACOSX_FRAMEWORK_BUNDLE_NAME ${ENGINE}
        MACOSX_FRAMEWORK_BUNDLE_VERSION 1 MACOSX_FRAMEWORK_SHORT_VERSION_STRING 1.0
        BUILD_WITH_INSTALL_RPATH TRUE INSTALL_NAME_DIR "@rpath"
        BUILD_WITH_INSTALL_NAME_DIR TRUE)
    target_link_options(${ENGINE} PRIVATE "LINKER:-exported_symbol,_op_*")
else()
    target_link_options(${ENGINE} PRIVATE "-Wl,--exclude-libs,ALL")
endif()
