#include <jni.h>
#include "piemu/board.hpp"

extern "C" JNIEXPORT jstring JNICALL
Java_com_nenegames_piemu_MainActivity_nativeBackendStatus(JNIEnv* env, jobject /* thiz */) {
    const std::string status = piemu::backend_status();
    return env->NewStringUTF(status.c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_nenegames_piemu_MainActivity_nativeBoardInfo(JNIEnv* env, jobject /* thiz */) {
    const std::string info = piemu::board_info();
    return env->NewStringUTF(info.c_str());
}
