#include <jni.h>
#include <pthread.h>
#include <array>
#include <string>

static JavaVM* gVm = nullptr;

template<size_t N>
constexpr auto encryptString(const char (&str)[N], char key) {
    std::array<char, N> encrypted{};
    for (size_t i = 0; i < N; i++) {
        encrypted[i] = str[i] ^ key;
    }
    return encrypted;
}

template<size_t N>
static std::string decryptString(const std::array<char, N>& encrypted, char key) {
    std::string result(N - 1, '\0');
    for (size_t i = 0; i < N - 1; i++) {
        result[i] = encrypted[i] ^ key;
    }
    return result;
}

#define ENC(str) encryptString(str, 0x47)
#define DEC(arr) decryptString(arr, 0x47).c_str()

__attribute__((visibility("hidden")))
static JavaVM* getVm() { return gVm; }

__attribute__((visibility("default")))
JNIEXPORT jint JNI_OnLoad(JavaVM* vm, void* reserved) {
    gVm = vm;

    auto fn = [](void*) -> void* {
        constexpr auto c1 = ENC("dalvik/system/VMRuntime");
        constexpr auto c2 = ENC("getRuntime");
        constexpr auto c3 = ENC("()Ldalvik/system/VMRuntime;");
        constexpr auto c4 = ENC("setHiddenApiExemptions");
        constexpr auto c5 = ENC("([Ljava/lang/String;)V");
        constexpr auto c6 = ENC("java/lang/String");
        constexpr auto c7 = ENC("Landroid/bluetooth/BluetoothSocket;");
        constexpr auto c8 = ENC("Landroid/bluetooth/BluetoothDevice;");

        JNIEnv* env;
        if (getVm()->AttachCurrentThread(&env, nullptr) != JNI_OK || !env) {
            return nullptr;
        }

        auto clearException = [&]() {
            if (env->ExceptionCheck()) env->ExceptionClear();
        };
        auto releaseRef = [&](jobject ref) {
            if (ref) env->DeleteLocalRef(ref);
            clearException();
        };

        jclass vmRuntime = env->FindClass(DEC(c1));
        if (!vmRuntime) { clearException(); getVm()->DetachCurrentThread(); return nullptr; }
        jclass stringClass = env->FindClass(DEC(c6));
        if (!stringClass) { releaseRef(vmRuntime); getVm()->DetachCurrentThread(); return nullptr; }

        jmethodID getRuntime = env->GetStaticMethodID(vmRuntime, DEC(c2), DEC(c3));
        if (!getRuntime || env->ExceptionCheck()) {
            releaseRef(stringClass);
            releaseRef(vmRuntime);
            getVm()->DetachCurrentThread();
            return nullptr;
        }
        jmethodID setExemptions = env->GetMethodID(vmRuntime, DEC(c4), DEC(c5));
        if (!setExemptions || env->ExceptionCheck()) {
            releaseRef(stringClass);
            releaseRef(vmRuntime);
            getVm()->DetachCurrentThread();
            return nullptr;
        }

        jobject runtime = env->CallStaticObjectMethod(vmRuntime, getRuntime);
        if (!runtime || env->ExceptionCheck()) {
            releaseRef(runtime);
            releaseRef(stringClass);
            releaseRef(vmRuntime);
            getVm()->DetachCurrentThread();
            return nullptr;
        }

        jobjectArray prefixes = env->NewObjectArray(2, stringClass, nullptr);
        if (!prefixes || env->ExceptionCheck()) {
            releaseRef(runtime);
            releaseRef(stringClass);
            releaseRef(vmRuntime);
            getVm()->DetachCurrentThread();
            return nullptr;
        }

        jstring prefix1 = env->NewStringUTF(DEC(c7));
        jstring prefix2 = prefix1 && !env->ExceptionCheck() ? env->NewStringUTF(DEC(c8)) : nullptr;
        if (!prefix1 || !prefix2 || env->ExceptionCheck()) {
            releaseRef(prefix2);
            releaseRef(prefix1);
            releaseRef(prefixes);
            releaseRef(runtime);
            releaseRef(stringClass);
            releaseRef(vmRuntime);
            getVm()->DetachCurrentThread();
            return nullptr;
        }

        env->SetObjectArrayElement(prefixes, 0, prefix1);
        if (!env->ExceptionCheck()) env->SetObjectArrayElement(prefixes, 1, prefix2);
        if (!env->ExceptionCheck()) {
            env->CallVoidMethod(runtime, setExemptions, prefixes);
        }

        releaseRef(prefix2);
        releaseRef(prefix1);
        releaseRef(prefixes);
        releaseRef(runtime);
        releaseRef(stringClass);
        releaseRef(vmRuntime);
        getVm()->DetachCurrentThread();
        return nullptr;
    };

    pthread_t t;
    pthread_create(&t, nullptr, fn, nullptr);
    pthread_join(t, nullptr);
    return JNI_VERSION_1_6;
}
