// flac_jni.cpp

// the jni half of mochy's own flac decoder (playback/audio/flac/NativeFlac.kt): handles go back and forth, buffers are direct

#include <jni.h>

#include "flac_frames.h"

namespace {

mochy::flac::Decoder *decoderOf(jlong handle) { return reinterpret_cast<mochy::flac::Decoder *>(handle); }

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_mochyy_mochymusic_playback_audio_flac_NativeFlac_open(JNIEnv *env, jobject, jbyteArray header, jintArray info) {
    if (header == nullptr || info == nullptr || env->GetArrayLength(info) < 5) return 0;
    const jsize size = env->GetArrayLength(header);
    jbyte *bytes = env->GetByteArrayElements(header, nullptr);
    if (bytes == nullptr) return 0;
    mochy::flac::Info found;
    mochy::flac::Decoder *decoder = mochy::flac::open(reinterpret_cast<const uint8_t *>(bytes), static_cast<size_t>(size), &found);
    env->ReleaseByteArrayElements(header, bytes, JNI_ABORT);
    if (decoder == nullptr) return 0;
    const jint values[] = {static_cast<jint>(found.sampleRate), static_cast<jint>(found.channels), static_cast<jint>(found.bits),
                           static_cast<jint>(found.maxBlock), static_cast<jint>(found.maxFrame)};
    env->SetIntArrayRegion(info, 0, 5, values);
    return reinterpret_cast<jlong>(decoder);
}

JNIEXPORT jint JNICALL
Java_com_mochyy_mochymusic_playback_audio_flac_NativeFlac_decode(JNIEnv *env, jobject, jlong handle, jobject input, jint offset, jint length,
                                                                 jobject output, jint capacity) {
    if (handle == 0) return -2;
    auto *in = static_cast<uint8_t *>(env->GetDirectBufferAddress(input));
    auto *out = static_cast<uint8_t *>(env->GetDirectBufferAddress(output));
    // never reads or writes past either buffer, whatever kotlin asked for
    if (in == nullptr || out == nullptr || offset < 0 || length < 0 || capacity < 0 ||
        static_cast<jlong>(offset) + length > env->GetDirectBufferCapacity(input) || capacity > env->GetDirectBufferCapacity(output)) {
        return -2;
    }
    return static_cast<jint>(mochy::flac::decode(decoderOf(handle), in + offset, static_cast<size_t>(length), out, static_cast<size_t>(capacity)));
}

JNIEXPORT void JNICALL
Java_com_mochyy_mochymusic_playback_audio_flac_NativeFlac_flush(JNIEnv *, jobject, jlong handle) {
    if (handle != 0) mochy::flac::flush(decoderOf(handle));
}

JNIEXPORT void JNICALL
Java_com_mochyy_mochymusic_playback_audio_flac_NativeFlac_close(JNIEnv *, jobject, jlong handle) {
    if (handle != 0) mochy::flac::close(decoderOf(handle));
}

}  // extern "C"
