#include "Engines.h"
#include "whisper.h"
#include <cstring>
#include <string>

void *op_speech_open(const char *path, int gpu) {
    auto options = whisper_context_default_params();
    options.use_gpu = gpu;
    return whisper_init_from_file_with_params(path, options);
}

char *op_transcribe(void *handle, const float *samples, int length) {
    auto *ctx = static_cast<whisper_context *>(handle);
    auto p = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    p.language = "auto";
    p.no_context = true;
    p.print_progress = p.print_realtime = p.print_timestamps = false;
    if (whisper_full(ctx, p, samples, length)) return nullptr;
    std::string text;
    for (int i = 0; i < whisper_full_n_segments(ctx); ++i)
        text += whisper_full_get_segment_text(ctx, i);
    return strdup(text.c_str());
}

void op_speech_close(void *handle) {
    whisper_free(static_cast<whisper_context *>(handle));
}
