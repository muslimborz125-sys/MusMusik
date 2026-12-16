#include <jni.h>
#include <chromaprint.h>

#include <cstdint>
#include <vector>

extern "C" {

/**
 * Feeds decoded 16-bit mono PCM into the real native Chromaprint library.
 * Chromaprint internally resamples the input to 11025 Hz using the same
 * av_resample implementation as fpcalc, computes the fingerprint and returns
 * the compressed URL-safe Base64 string accepted by the AcoustID API.
 */
JNIEXPORT jstring JNICALL
Java_com_musmusik_app_NativeChromaprint_fingerprintPcm(
        JNIEnv *env,
        jobject,
        jshortArray pcm,
        jint sampleRate,
        jint channels
) {
    if (pcm == nullptr || sampleRate <= 1000 || channels < 1 || channels > 2) {
        return nullptr;
    }
    const jsize length = env->GetArrayLength(pcm);
    if (length <= 0) {
        return nullptr;
    }

    std::vector<int16_t> samples;
    try {
        samples.resize(static_cast<size_t>(length));
    } catch (...) {
        return nullptr;
    }
    env->GetShortArrayRegion(pcm, 0, length, reinterpret_cast<jshort *>(samples.data()));
    if (env->ExceptionCheck()) {
        return nullptr;
    }

    jstring result = nullptr;
    ChromaprintContext *ctx = chromaprint_new(CHROMAPRINT_ALGORITHM_TEST2);
    if (ctx != nullptr) {
        bool ok = chromaprint_start(ctx, sampleRate, channels) == 1;
        if (ok) {
            ok = chromaprint_feed(ctx, samples.data(), length) == 1;
        }
        if (ok) {
            ok = chromaprint_finish(ctx) == 1;
        }
        if (ok) {
            char *fp = nullptr;
            if (chromaprint_get_fingerprint(ctx, &fp) == 1 && fp != nullptr) {
                result = env->NewStringUTF(fp);
                chromaprint_dealloc(fp);
            }
        }
        chromaprint_free(ctx);
    }
    return result;
}

JNIEXPORT jstring JNICALL
Java_com_musmusik_app_NativeChromaprint_nativeVersion(JNIEnv *env, jobject) {
    const char *version = chromaprint_get_version();
    return version != nullptr ? env->NewStringUTF(version) : nullptr;
}

} // extern "C"
