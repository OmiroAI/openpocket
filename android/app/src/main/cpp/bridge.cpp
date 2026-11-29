#include <jni.h>
#include <string>
#include "engine.h"

extern "C" JNIEXPORT jlong JNICALL
Java_ai_omiro_openpocket_LocalWhisper_open(JNIEnv *env, jclass, jstring path) {
    const char *name = env->GetStringUTFChars(path, nullptr);
    auto *context = pocket::open_model(name);
    env->ReleaseStringUTFChars(path, name);
    return reinterpret_cast<jlong>(context);
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_ai_omiro_openpocket_LocalWhisper_decode(JNIEnv *env, jclass, jlong handle, jfloatArray pcm, jint length) {
    auto *context = reinterpret_cast<whisper_context *>(handle);
    jfloat *samples = env->GetFloatArrayElements(pcm, nullptr);
    if (!samples) return nullptr;
    std::string text;
    bool ok = pocket::transcribe(context, samples, length, text);
    env->ReleaseFloatArrayElements(pcm, samples, JNI_ABORT);
    if (!ok) return nullptr;
    auto bytes = env->NewByteArray(text.size());
    env->SetByteArrayRegion(bytes, 0, text.size(), reinterpret_cast<const jbyte *>(text.data()));
    return bytes;
}

extern "C" JNIEXPORT void JNICALL
Java_ai_omiro_openpocket_LocalWhisper_close(JNIEnv *, jclass, jlong handle) {
    pocket::close_model(reinterpret_cast<whisper_context *>(handle));
}
