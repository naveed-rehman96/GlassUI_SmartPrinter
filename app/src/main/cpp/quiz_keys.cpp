#include <jni.h>

// OPENAI_API_KEY is supplied at build time from local.properties (see app/build.gradle.kts).
// Never write the key in this file.
extern "C" JNIEXPORT jstring JNICALL
Java_com_glassprint_scanner_app_NativeKeys_getOpenAiKey(
        JNIEnv* env,
        jobject /* this */) {
    return env->NewStringUTF(OPENAI_API_KEY);
}
