#include <jni.h>
#include <string>
#include "whisper.h"

extern "C" JNIEXPORT jlong JNICALL
Java_ai_omiro_openpocket_LocalWhisper_open(JNIEnv *env, jclass, jstring path) {
    const char *name = env->GetStringUTFChars(path, nullptr);
    auto params = whisper_context_default_params();
    params.use_gpu = false;
    auto *context = whisper_init_from_file_with_params(name, params);
    env->ReleaseStringUTFChars(path, name);
    return reinterpret_cast<jlong>(context);
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_ai_omiro_openpocket_LocalWhisper_decode(JNIEnv *env, jclass, jlong handle, jfloatArray pcm, jint length) {
    auto *context = reinterpret_cast<whisper_context *>(handle);
    auto params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.language = "auto";
    params.n_threads = 4;
    params.no_context = true;
    params.print_progress = params.print_realtime = params.print_timestamps = false;
    jfloat *samples = env->GetFloatArrayElements(pcm, nullptr);
    int result = whisper_full(context, params, samples, length);
    env->ReleaseFloatArrayElements(pcm, samples, JNI_ABORT);
    if (result != 0) return nullptr;
    std::string text;
    for (int i = 0; i < whisper_full_n_segments(context); ++i)
        text += whisper_full_get_segment_text(context, i);
    auto bytes = env->NewByteArray(text.size());
    env->SetByteArrayRegion(bytes, 0, text.size(), reinterpret_cast<const jbyte *>(text.data()));
    return bytes;
}

extern "C" JNIEXPORT void JNICALL
Java_ai_omiro_openpocket_LocalWhisper_close(JNIEnv *, jclass, jlong handle) {
    whisper_free(reinterpret_cast<whisper_context *>(handle));
}
