#pragma once
#ifdef __cplusplus
extern "C" {
#endif
void op_speech_cancel(int cancel);
void *op_speech_open(const char *path, int gpu);
char *op_transcribe(void *handle, const float *samples, int length);
void op_speech_close(void *handle);
void op_summary_cancel(int cancel);
void *op_summary_open(const char *path, int gpu);
char *op_summarize(void *handle, const char *input);
void op_summary_close(void *handle);
#ifdef __cplusplus
}
#endif
