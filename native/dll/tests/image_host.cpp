// ============================================================================
// sin30 - test host for the in-process JNIC image mapping
//
// This DLL mirrors what the payload DLL does for the JNIC runtime (map the
// image from memory, run JNI_OnLoad, then call the image's
// Java_cn_sky_jnic_JNICLoader_registerNatives) so the memory path can be
// exercised inside a real JVM without shipping a Minecraft install.
//
//   Java_sin30test_ImageHost_map(JNIEnv*, jclass, jbyteArray image,
//                                jclass owner, jclass target)
// ============================================================================
#include "jni_register.h"
#include "native_image.h"
#include "MinHook.h"

#include <windows.h>
#include <psapi.h>
#include <jni.h>

#include <cstdint>
#include <mutex>
#include <string>
#include <vector>

namespace {

std::mutex g_mutex;
HMODULE g_module = nullptr;
bool g_attempted = false;

using JnicRegisterNativesFn = void(JNICALL*)(JNIEnv*, jclass, jclass);
using JniOnLoadFn = jint(JNICALL*)(JavaVM*, void*);

}  // namespace

extern "C" __declspec(dllexport) jboolean JNICALL
Java_sin30test_ImageHost_nativeModuleListed(JNIEnv* env, jclass, jstring name) {
    if (!env || !name) return JNI_FALSE;
    const jsize length = env->GetStringLength(name);
    const jchar* chars = env->GetStringChars(name, nullptr);
    if (!chars) return JNI_FALSE;
    std::wstring wide(reinterpret_cast<const wchar_t*>(chars), static_cast<std::size_t>(length));
    env->ReleaseStringChars(name, chars);
    return ::GetModuleHandleW(wide.c_str()) ? JNI_TRUE : JNI_FALSE;
}

namespace {

// The JVM asks the loader for "instrument.dll" itself once an agent attaches
// (its own native-library bookkeeping). Serving that request from the image we
// already mapped keeps the loader lists clean.
HMODULE g_instrument_base = nullptr;

struct NativeUnicodeString {
    USHORT Length;
    USHORT MaximumLength;
    const wchar_t* Buffer;
};

using LdrLoadDllFn = LONG(NTAPI*)(const wchar_t*, ULONG*, NativeUnicodeString*, HMODULE*);
LdrLoadDllFn g_real_ldr_load_dll = nullptr;

LONG NTAPI hidden_ldr_load_dll(const wchar_t* search_path, ULONG* flags,
                               NativeUnicodeString* name, HMODULE* base) {
    if (name && name->Buffer && g_instrument_base) {
        const std::wstring requested(name->Buffer, name->Length / sizeof(wchar_t));
        const std::size_t slash = requested.find_last_of(L"\\/");
        const std::wstring leaf = slash == std::wstring::npos ? requested : requested.substr(slash + 1);
        static const std::wstring kTarget = L"instrument.dll";
        if (leaf.size() == kTarget.size() &&
            ::_wcsnicmp(leaf.c_str(), kTarget.c_str(), kTarget.size()) == 0) {
            if (base) *base = g_instrument_base;
            fprintf(stderr, "[image-host] loader request for %ls served from the mapped image\n",
                    leaf.c_str());
            return 0;
        }
    }
    return g_real_ldr_load_dll(search_path, flags, name, base);
}

bool install_loader_shim(HMODULE mapped) {
    g_instrument_base = mapped;
    static bool initialised = false;
    if (!initialised) {
        if (MH_Initialize() != MH_OK && MH_Initialize() != MH_ERROR_ALREADY_INITIALIZED) {
            return false;
        }
        initialised = true;
    }
    HMODULE ntdll = ::GetModuleHandleW(L"ntdll.dll");
    auto* target = ntdll ? ::GetProcAddress(ntdll, "LdrLoadDll") : nullptr;
    if (!target) return false;
    if (MH_CreateHook(reinterpret_cast<void*>(target),
                      reinterpret_cast<void*>(&hidden_ldr_load_dll),
                      reinterpret_cast<void**>(&g_real_ldr_load_dll)) != MH_OK) {
        return false;
    }
    return MH_EnableHook(reinterpret_cast<void*>(target)) == MH_OK;
}

std::wstring to_wide(JNIEnv* env, jstring text) {
    if (!text) return std::wstring();
    const jsize length = env->GetStringLength(text);
    const jchar* chars = env->GetStringChars(text, nullptr);
    if (!chars) return std::wstring();
    std::wstring wide(reinterpret_cast<const wchar_t*>(chars), static_cast<std::size_t>(length));
    env->ReleaseStringChars(text, chars);
    return wide;
}

// Loader notifications let the probe name every image that enters the loader
// lists while the agent attaches, without hooking anything.
struct LdrNotificationString {
    USHORT Length;
    USHORT MaximumLength;
    const wchar_t* Buffer;
};

struct LdrDllNotificationData {
    ULONG Flags;
    const LdrNotificationString* FullDllName;
    const LdrNotificationString* BaseDllName;
    PVOID DllBase;
    ULONG SizeOfImage;
};

using LdrDllNotificationFn = VOID(CALLBACK*)(ULONG, const LdrDllNotificationData*, PVOID);
using LdrRegisterNotificationFn = LONG(NTAPI*)(ULONG, LdrDllNotificationFn, PVOID, PVOID*);
using LdrUnregisterNotificationFn = LONG(NTAPI*)(PVOID);

std::uintptr_t g_notification_cookie = 0;

VOID CALLBACK on_dll_notification(ULONG reason, const LdrDllNotificationData* data, PVOID) {
    if (!data || !data->BaseDllName) return;
    const wchar_t* name = reinterpret_cast<const wchar_t*>(data->BaseDllName->Buffer);
    const int length = static_cast<int>(data->BaseDllName->Length / sizeof(wchar_t));
    fprintf(stderr, "[dllnotif] reason=%lu %.*ls\n", reason, length, name);
}

bool install_load_tracing() {
    HMODULE ntdll = ::GetModuleHandleW(L"ntdll.dll");
    if (!ntdll) return false;
    const auto register_fn = reinterpret_cast<LdrRegisterNotificationFn>(
            ::GetProcAddress(ntdll, "LdrRegisterDllNotification"));
    if (!register_fn) return false;
    VOID* cookie = nullptr;
    if (register_fn(0, &on_dll_notification, nullptr, &cookie) < 0 || !cookie) return false;
    g_notification_cookie = reinterpret_cast<std::uintptr_t>(cookie);
    return true;
}

void remove_load_tracing() {
    if (!g_notification_cookie) return;
    HMODULE ntdll = ::GetModuleHandleW(L"ntdll.dll");
    const auto unregister_fn = ntdll
            ? reinterpret_cast<LdrUnregisterNotificationFn>(::GetProcAddress(ntdll, "LdrUnregisterDllNotification"))
            : nullptr;
    if (unregister_fn) {
        unregister_fn(reinterpret_cast<VOID*>(g_notification_cookie));
    }
    g_notification_cookie = 0;
}

bool read_file(const std::wstring& path, std::vector<std::uint8_t>& out, std::wstring& error) {
    HANDLE file = ::CreateFileW(path.c_str(), GENERIC_READ,
                                FILE_SHARE_READ | FILE_SHARE_WRITE | FILE_SHARE_DELETE,
                                nullptr, OPEN_EXISTING, FILE_ATTRIBUTE_NORMAL, nullptr);
    if (file == INVALID_HANDLE_VALUE) {
        error = L"CreateFile failed";
        return false;
    }
    LARGE_INTEGER size{};
    if (!::GetFileSizeEx(file, &size) || size.QuadPart <= 0) {
        error = L"GetFileSizeEx failed";
        ::CloseHandle(file);
        return false;
    }
    out.resize(static_cast<std::size_t>(size.QuadPart));
    DWORD read = 0;
    const BOOL ok = ::ReadFile(file, out.data(), static_cast<DWORD>(out.size()), &read, nullptr);
    ::CloseHandle(file);
    if (!ok || read != out.size()) {
        error = L"ReadFile failed";
        return false;
    }
    return true;
}

}  // namespace

extern "C" __declspec(dllexport) jboolean JNICALL
Java_sin30test_ImageHost_nativeMapOnly(JNIEnv* env, jclass, jstring path) {
    const std::wstring wide_path = to_wide(env, path);
    std::vector<std::uint8_t> bytes;
    std::wstring error;
    if (!read_file(wide_path, bytes, error)) {
        fprintf(stderr, "[image-host] read failed: %ls\n", error.c_str());
        return JNI_FALSE;
    }
    HMODULE mapped = nullptr;
    if (!sin30::image::load(bytes.data(), bytes.size(), mapped, error)) {
        fprintf(stderr, "[image-host] mapping failed: %ls\n", error.c_str());
        return JNI_FALSE;
    }
    fprintf(stderr, "[image-host] mapped only %ld bytes at %p\n",
            static_cast<long>(bytes.size()), mapped);
    return JNI_TRUE;
}

// Maps a PE from disk by hand (so it never becomes a loaded module) and calls
// its exported Agent_OnAttach. Used to prove the JVM agent can be attached
// without the loader ever publishing instrument.dll.
extern "C" __declspec(dllexport) jint JNICALL
Java_sin30test_ImageHost_nativeAttachAgent(JNIEnv* env, jclass, jstring path, jstring options) {
    if (!env || !path) return -1;

    const std::wstring wide_path = to_wide(env, path);
    const std::wstring wide_options = to_wide(env, options);

    std::vector<std::uint8_t> bytes;
    std::wstring error;
    if (!read_file(wide_path, bytes, error)) {
        fprintf(stderr, "[image-host] read failed: %ls\n", error.c_str());
        return -1;
    }

    HMODULE mapped = nullptr;
    if (!sin30::image::load(bytes.data(), bytes.size(), mapped, error)) {
        fprintf(stderr, "[image-host] mapping failed: %ls\n", error.c_str());
        return -1;
    }

    using AgentOnAttachFn = jint(JNICALL*)(JavaVM*, char*, void*);
    const auto on_attach = reinterpret_cast<AgentOnAttachFn>(
            sin30::image::export_address(mapped, "Agent_OnAttach"));
    if (!on_attach) {
        fprintf(stderr, "[image-host] Agent_OnAttach not exported\n");
        return -1;
    }

    JavaVM* vm = nullptr;
    if (env->GetJavaVM(&vm) != JNI_OK || !vm) return -1;

    const int needed = ::WideCharToMultiByte(CP_ACP, 0, wide_options.c_str(), -1,
                                             nullptr, 0, nullptr, nullptr);
    std::vector<char> narrow(static_cast<std::size_t>(needed > 0 ? needed : 1), '\0');
    if (needed > 0) {
        ::WideCharToMultiByte(CP_ACP, 0, wide_options.c_str(), -1, narrow.data(), needed,
                              nullptr, nullptr);
    }

    fprintf(stderr, "[image-host] mapped %ld bytes at %p; calling Agent_OnAttach\n",
            static_cast<long>(bytes.size()), mapped);
    if (!install_loader_shim(mapped)) {
        fprintf(stderr, "[image-host] loader shim unavailable; the JVM may load its own copy\n");
    }
    const bool tracing = install_load_tracing();
    if (jclass instrumentation = env->FindClass("sun/instrument/InstrumentationImpl")) {
        std::string register_error;
        const std::size_t bound = sin30::jni::register_exported_natives(
                env, instrumentation, mapped, "Java_sun_instrument_InstrumentationImpl_",
                register_error);
        fprintf(stderr, "[image-host] bound %zu natives%s%s\n", bound,
                register_error.empty() ? "" : " (", register_error.c_str());
    } else {
        env->ExceptionClear();
        fprintf(stderr, "[image-host] InstrumentationImpl is not reachable\n");
    }
    const jint rc = on_attach(vm, narrow.data(), nullptr);
    remove_load_tracing();
    if (!tracing) fprintf(stderr, "[image-host] load tracing unavailable\n");
    fprintf(stderr, "[image-host] Agent_OnAttach returned %d\n", static_cast<int>(rc));
    {
        HMODULE found = ::GetModuleHandleW(L"instrument.dll");
        DWORD needed = 0;
        HMODULE modules[512];
        ::EnumProcessModules(::GetCurrentProcess(), modules, sizeof(modules), &needed);
        const unsigned count = needed / sizeof(HMODULE);
        int listed = -1;
        for (unsigned i = 0; i < count; ++i) {
            wchar_t path[MAX_PATH]{};
            ::GetModuleFileNameW(modules[i], path, MAX_PATH);
            if (::wcsstr(path, L"instrument.dll") || ::wcsstr(path, L"jvm.dll")) {
                fprintf(stderr, "[image-host] module[%u] %ls at %p\n", i, path,
                        static_cast<void*>(modules[i]));
            }
            if (::wcsstr(path, L"instrument.dll")) listed = static_cast<int>(i);
        }
        fprintf(stderr, "[image-host] mapped=%p GetModuleHandle(instrument)=%p same=%d "
                        "listed_index=%d list_count=%u\n",
                static_cast<void*>(mapped), static_cast<void*>(found), found == mapped ? 1 : 0,
                listed, count);
    }
    return rc;
}

extern "C" __declspec(dllexport) jboolean JNICALL
Java_sin30test_ImageHost_nativeMapImage(JNIEnv* env, jclass, jbyteArray image, jclass owner,
                                        jclass target) {
    if (!env || !image || !owner || !target) return JNI_FALSE;

    const jsize length = env->GetArrayLength(image);
    if (length <= 0) return JNI_FALSE;
    std::vector<std::uint8_t> bytes(static_cast<std::size_t>(length));
    env->GetByteArrayRegion(image, 0, length, reinterpret_cast<jbyte*>(bytes.data()));
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        return JNI_FALSE;
    }

    std::lock_guard<std::mutex> guard(g_mutex);
    if (!g_module && !g_attempted) {
        g_attempted = true;
        HMODULE mapped = nullptr;
        std::wstring error;
        if (!sin30::image::load(bytes.data(), bytes.size(), mapped, error)) {
            fprintf(stderr, "[image-host] load failed: %ls\n", error.c_str());
            return JNI_FALSE;
        }
        JavaVM* vm = nullptr;
        if (env->GetJavaVM(&vm) != JNI_OK || !vm) return JNI_FALSE;
        const auto on_load = reinterpret_cast<JniOnLoadFn>(
                sin30::image::export_address(mapped, "JNI_OnLoad"));
        if (on_load) {
            const jint version = on_load(vm, nullptr);
            fprintf(stderr, "[image-host] JNI_OnLoad returned 0x%x\n", version);
            if (version == 0) return JNI_FALSE;
        }
        g_module = mapped;
        fprintf(stderr, "[image-host] mapped %ld bytes at %p\n",
                static_cast<long>(bytes.size()), mapped);
    }
    if (!g_module) return JNI_FALSE;

    const auto register_natives = reinterpret_cast<JnicRegisterNativesFn>(
            sin30::image::export_address(
                    g_module, "Java_cn_sky_jnic_JNICLoader_registerNatives"));
    if (!register_natives) return JNI_FALSE;
    register_natives(env, owner, target);
    if (env->ExceptionCheck()) {
        env->ExceptionDescribe();
        env->ExceptionClear();
        return JNI_FALSE;
    }
    return JNI_TRUE;
}
