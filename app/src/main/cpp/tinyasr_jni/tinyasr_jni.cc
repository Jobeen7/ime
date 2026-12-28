// tinyasr JNI bridge: thin wrappers over the C API in tinyasr.h
// (upstream dkaraush/tinyasr @ 39021c5372df3d311c9968583c60331e03ab097b,
// GPL-3.0-or-later; prebuilt arm64 static library in prebuilt/).
// Handles cross JNI as jlong pointers; 0 means invalid. Every object
// is non-thread-safe upstream: the Kotlin side serializes all calls
// under its audio lock.
#include <jni.h>
#include <android/log.h>

#include "tinyasr.h"

namespace {
constexpr const char* kTag = "TinyAsrJNI";
}

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_jobeen_ime_base_speech_TinyAsrJNI_loadModel(
    JNIEnv* env, jobject /*thiz*/, jstring asr_path, jstring vad_path) {
  const char* asr = env->GetStringUTFChars(asr_path, nullptr);
  const char* vad = env->GetStringUTFChars(vad_path, nullptr);
  char err[512] = {0};
  tinyasr_models* models = nullptr;
  if (asr != nullptr && vad != nullptr) {
    models = tinyasr_load_file(asr, vad, err, sizeof(err));
  }
  if (asr != nullptr) env->ReleaseStringUTFChars(asr_path, asr);
  if (vad != nullptr) env->ReleaseStringUTFChars(vad_path, vad);
  if (models == nullptr) {
    __android_log_print(ANDROID_LOG_ERROR, kTag, "tinyasr_load_file failed: %s", err);
    return 0;
  }
  return reinterpret_cast<jlong>(models);
}

JNIEXPORT void JNICALL
Java_com_jobeen_ime_base_speech_TinyAsrJNI_setThreads(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong model, jint threads) {
  if (model == 0) return;
  tinyasr_set_threads(reinterpret_cast<tinyasr_models*>(model),
                      threads > 0 ? static_cast<uint32_t>(threads) : 1);
}

JNIEXPORT jlong JNICALL
Java_com_jobeen_ime_base_speech_TinyAsrJNI_newSession(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong model) {
  if (model == 0) return 0;
  char err[512] = {0};
  // One language per recognition (API v10): Chinese model, greedy
  // (beam=1) for lowest latency, full CPU (low_cpu=0).
  tinyasr_session* session = tinyasr_session_new(
      reinterpret_cast<const tinyasr_models*>(model), "zh-Hans",
      nullptr, 1, 0, err, sizeof(err));
  if (session == nullptr) {
    __android_log_print(ANDROID_LOG_ERROR, kTag, "tinyasr_session_new failed: %s", err);
    return 0;
  }
  return reinterpret_cast<jlong>(session);
}

JNIEXPORT jstring JNICALL
Java_com_jobeen_ime_base_speech_TinyAsrJNI_pushAudio(
    JNIEnv* env, jobject /*thiz*/, jlong session, jfloatArray pcm) {
  if (session == 0 || pcm == nullptr) return nullptr;
  const jsize n = env->GetArrayLength(pcm);
  jfloat* data = env->GetFloatArrayElements(pcm, nullptr);
  if (data == nullptr) return nullptr;
  const char* events = tinyasr_session_push(
      reinterpret_cast<tinyasr_session*>(session), data,
      static_cast<size_t>(n));
  // Returned string is owned by the session and valid until its next
  // call: copy it into a Java string before releasing the array.
  jstring result = events != nullptr ? env->NewStringUTF(events) : nullptr;
  env->ReleaseFloatArrayElements(pcm, data, JNI_ABORT);
  return result;
}

JNIEXPORT jstring JNICALL
Java_com_jobeen_ime_base_speech_TinyAsrJNI_finishSession(
    JNIEnv* env, jobject /*thiz*/, jlong session) {
  if (session == 0) return nullptr;
  const char* events = tinyasr_session_finish(
      reinterpret_cast<tinyasr_session*>(session));
  return events != nullptr ? env->NewStringUTF(events) : nullptr;
}

JNIEXPORT void JNICALL
Java_com_jobeen_ime_base_speech_TinyAsrJNI_freeSession(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong session) {
  if (session == 0) return;
  tinyasr_session_free(reinterpret_cast<tinyasr_session*>(session));
}

JNIEXPORT void JNICALL
Java_com_jobeen_ime_base_speech_TinyAsrJNI_freeModel(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong model) {
  if (model == 0) return;
  tinyasr_free(reinterpret_cast<tinyasr_models*>(model));
}

}  // extern "C"
