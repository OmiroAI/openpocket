#include "engine.h"
#include "whisper.h"

whisper_context *pocket::open_model(const char *path, bool gpu) {
    auto params = whisper_context_default_params();
    params.use_gpu = gpu;
    return whisper_init_from_file_with_params(path, params);
}

bool pocket::transcribe(whisper_context *context, const float *pcm, int length, std::string &text, const char *prompt) {
    auto params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.language = "auto";
    params.n_threads = 4;
    params.no_context = true;
    params.initial_prompt = prompt;
    params.print_progress = params.print_realtime = params.print_timestamps = false;
    if (whisper_full(context, params, pcm, length) != 0) return false;
    text.clear();
    for (int i = 0; i < whisper_full_n_segments(context); ++i)
        text += whisper_full_get_segment_text(context, i);
    return true;
}

void pocket::close_model(whisper_context *context) { whisper_free(context); }
