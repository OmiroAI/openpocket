#pragma once
#include <string>
struct whisper_context;
namespace pocket {
whisper_context *open_model(const char *path, bool gpu = false);
bool transcribe(whisper_context *context, const float *pcm, int length, std::string &text, const char *prompt = nullptr);
void close_model(whisper_context *context);
}
