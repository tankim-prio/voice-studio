// JNI bridge between Mp3Encoder.kt and LAME. One encoder per handle; not shared between threads.
#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include "lame.h"

typedef struct {
    lame_t lame;
    unsigned char *out;
    int outSize;
} Encoder;

static void set_tag(JNIEnv *env, lame_t lame, jstring value, void (*setter)(lame_t, const char *)) {
    if (value == NULL) return;
    const char *s = (*env)->GetStringUTFChars(env, value, NULL);
    if (s != NULL) {
        setter(lame, s);
        (*env)->ReleaseStringUTFChars(env, value, s);
    }
}

JNIEXPORT jlong JNICALL
Java_io_github_tankimprio_audioproduction_audio_Mp3Encoder_nativeInit(JNIEnv *env, jclass clazz, jint sampleRate, jint channels,
                                                                       jint bitrate, jstring title, jstring artist, jstring album) {
    lame_t lame = lame_init();
    if (lame == NULL) return 0;
    lame_set_in_samplerate(lame, sampleRate);
    lame_set_out_samplerate(lame, sampleRate);
    lame_set_num_channels(lame, channels);
    lame_set_mode(lame, channels == 1 ? MONO : JOINT_STEREO);
    lame_set_brate(lame, bitrate);
    lame_set_quality(lame, 2);
    id3tag_init(lame);
    id3tag_v2_only(lame);
    set_tag(env, lame, title, id3tag_set_title);
    set_tag(env, lame, artist, id3tag_set_artist);
    set_tag(env, lame, album, id3tag_set_album);
    if (lame_init_params(lame) < 0) {
        lame_close(lame);
        return 0;
    }
    Encoder *e = (Encoder *) calloc(1, sizeof(Encoder));
    e->lame = lame;
    return (jlong) (intptr_t) e;
}

static jbyteArray to_java(JNIEnv *env, Encoder *e, int n) {
    if (n < 0) n = 0;
    jbyteArray result = (*env)->NewByteArray(env, n);
    if (result != NULL && n > 0) (*env)->SetByteArrayRegion(env, result, 0, n, (const jbyte *) e->out);
    return result;
}

static void ensure(Encoder *e, int size) {
    if (e->outSize < size) {
        free(e->out);
        e->out = (unsigned char *) malloc((size_t) size);
        e->outSize = e->out ? size : 0;
    }
}

JNIEXPORT jbyteArray JNICALL
Java_io_github_tankimprio_audioproduction_audio_Mp3Encoder_nativeEncode(JNIEnv *env, jclass clazz, jlong handle, jfloatArray left,
                                                                         jfloatArray right, jint frames) {
    Encoder *e = (Encoder *) (intptr_t) handle;
    if (e == NULL || frames <= 0) return (*env)->NewByteArray(env, 0);
    int size = (int) (1.25 * frames) + 7200;
    ensure(e, size);
    if (e->out == NULL) return (*env)->NewByteArray(env, 0);
    jfloat *l = (*env)->GetFloatArrayElements(env, left, NULL);
    jfloat *r = (*env)->GetFloatArrayElements(env, right, NULL);
    int n = lame_encode_buffer_ieee_float(e->lame, l, r, frames, e->out, size);
    (*env)->ReleaseFloatArrayElements(env, left, l, JNI_ABORT);
    (*env)->ReleaseFloatArrayElements(env, right, r, JNI_ABORT);
    return to_java(env, e, n);
}

JNIEXPORT jbyteArray JNICALL
Java_io_github_tankimprio_audioproduction_audio_Mp3Encoder_nativeFlush(JNIEnv *env, jclass clazz, jlong handle) {
    Encoder *e = (Encoder *) (intptr_t) handle;
    if (e == NULL) return (*env)->NewByteArray(env, 0);
    ensure(e, 7200 * 2);
    if (e->out == NULL) return (*env)->NewByteArray(env, 0);
    int n = lame_encode_flush(e->lame, e->out, e->outSize);
    return to_java(env, e, n);
}

JNIEXPORT void JNICALL
Java_io_github_tankimprio_audioproduction_audio_Mp3Encoder_nativeClose(JNIEnv *env, jclass clazz, jlong handle) {
    Encoder *e = (Encoder *) (intptr_t) handle;
    if (e == NULL) return;
    lame_close(e->lame);
    free(e->out);
    free(e);
}
