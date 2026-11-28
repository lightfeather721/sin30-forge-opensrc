#include "sin30°.h"

#include "module_hide.h"
#include "instrument_shim.h"
#include "jni_register.h"
#include "native_image.h"

#include <cstdint>
#include <vector>

namespace sin30::jvm {

namespace {
    // Signature of Agent_OnAttach exported by the JDK's instrument.dll.
    using Agent_OnAttach_t = jint (JNICALL*)(JavaVM* vm, char* options, void* reserved);

    bool find_instrument_dll(std::wstring& out_path) {
        // The JDK puts instrument.dll next to jvm.dll / java.dll. We locate
        // java.dll (loaded by the running JVM) and rewrite the filename.
        HMODULE javaDll = GetModuleHandleW(L"java.dll");
        if (!javaDll) {
            log::error("java.dll not loaded in current process");
            return false;
        }
        wchar_t path[MAX_PATH];
        DWORD n = GetModuleFileNameW(javaDll, path, MAX_PATH);
        if (n == 0 || n >= MAX_PATH) {
            log::error("GetModuleFileName(java.dll) failed: %lu", GetLastError());
            return false;
        }
        // Walk back to last backslash and append instrument.dll.
        wchar_t* slash = wcsrchr(path, L'\\');
        if (!slash) {
            log::error("Unexpected java.dll path: %ls", path);
            return false;
        }
        slash[1] = L'\0';
        out_path.assign(path);
        out_path.append(L"instrument.dll");
        return true;
    }

    // Reads the whole file so the PE can be mapped by hand instead of being
    // handed to the loader (which would publish a module entry for it).
    bool read_whole_file(const std::wstring& path, std::vector<std::uint8_t>& out,
                         std::wstring& error) {
        HANDLE file = CreateFileW(path.c_str(), GENERIC_READ,
                                  FILE_SHARE_READ | FILE_SHARE_WRITE | FILE_SHARE_DELETE,
                                  nullptr, OPEN_EXISTING, FILE_ATTRIBUTE_NORMAL, nullptr);
        if (file == INVALID_HANDLE_VALUE) {
            error = L"CreateFile failed (" + std::to_wstring(GetLastError()) + L")";
            return false;
        }
        LARGE_INTEGER size{};
        if (!GetFileSizeEx(file, &size) || size.QuadPart <= 0 ||
            size.QuadPart > static_cast<LONGLONG>(64u * 1024u * 1024u)) {
            error = L"GetFileSizeEx failed or the file is implausibly large";
            CloseHandle(file);
            return false;
        }
        out.resize(static_cast<std::size_t>(size.QuadPart));
        DWORD read = 0;
        const BOOL ok = ReadFile(file, out.data(), static_cast<DWORD>(out.size()), &read, nullptr);
        const DWORD last = ok ? ERROR_SUCCESS : GetLastError();
        CloseHandle(file);
        if (!ok || read != out.size()) {
            error = L"ReadFile failed (" + std::to_wstring(last) + L")";
            return false;
        }
        return true;
    }
}

JavaVM* find_vm() {
    // We are injected into a process that already loaded jvm.dll. We resolve
    // JNI_GetCreatedJavaVMs at runtime so the DLL does not have to link
    // against a specific JDK's jvm.lib at build time.
    HMODULE jvm_dll = GetModuleHandleW(L"jvm.dll");
    if (!jvm_dll) {
        log::error("jvm.dll is not loaded in the current process");
        return nullptr;
    }
    using JNI_GetCreatedJavaVMs_t = jint (JNICALL*)(JavaVM**, jsize, jsize*);
    auto fn = reinterpret_cast<JNI_GetCreatedJavaVMs_t>(
        GetProcAddress(jvm_dll, "JNI_GetCreatedJavaVMs"));
    if (!fn) {
        log::error("GetProcAddress(JNI_GetCreatedJavaVMs) failed: %lu", GetLastError());
        return nullptr;
    }
    JavaVM* vm = nullptr;
    jsize count = 0;
    jint rc = fn(&vm, 1, &count);
    if (rc != JNI_OK || count < 1 || !vm) {
        log::error("JNI_GetCreatedJavaVMs rc=%d count=%d", (int)rc, (int)count);
        return nullptr;
    }
    return vm;
}

JavaVM* wait_for_vm(unsigned timeout_ms) {
    // Early Mode maps us in while the process is still suspended, so jvm.dll and
    // the JavaVM it creates do not exist yet. Poll silently - find_vm() logs
    // every miss, which at a 100ms cadence would bury the log - and hand back
    // the same object so the rest of the bootstrap is unchanged.
    constexpr unsigned kStepMs = 100;
    for (unsigned waited = 0; waited <= timeout_ms; waited += kStepMs) {
        HMODULE jvm_dll = GetModuleHandleW(L"jvm.dll");
        if (jvm_dll) {
            using JNI_GetCreatedJavaVMs_t = jint (JNICALL*)(JavaVM**, jsize, jsize*);
            auto fn = reinterpret_cast<JNI_GetCreatedJavaVMs_t>(
                GetProcAddress(jvm_dll, "JNI_GetCreatedJavaVMs"));
            if (fn) {
                JavaVM* probe = nullptr;
                jsize count = 0;
                if (fn(&probe, 1, &count) == JNI_OK && count > 0) {
                    // The VM exists now, so let find_vm() do the real acquisition:
                    // one place resolves the VM, and its logging only fires on the
                    // path where it can actually succeed.
                    if (JavaVM* vm = find_vm()) {
                        return vm;
                    }
                }
            }
        }
        Sleep(kStepMs);
    }
    return nullptr;
}

jint attach_instrument(JavaVM* vm, const std::wstring& jar_path) {
    std::wstring instrument_path;
    if (!find_instrument_dll(instrument_path)) {
        return -1;
    }
    log::info("Attaching the JVM agent from %ls", instrument_path.c_str());

    // Map the JDK's instrument.dll ourselves instead of LoadLibraryW-ing it:
    // the loader would create an LDR_DATA_TABLE_ENTRY for it, and anything that
    // enumerates modules (task manager, Process Hacker, a scanner) would see a
    // stock JDK file this process has no business loading - even if we unlink
    // it a moment later. A hand mapping never enters those lists at all.
    HMODULE inst = nullptr;
    Agent_OnAttach_t fn = nullptr;
    bool mapped_by_hand = false;

    std::vector<std::uint8_t> image;
    std::wstring read_error;
    if (read_whole_file(instrument_path, image, read_error)) {
        std::wstring map_error;
        if (sin30::image::load(image.data(), image.size(), inst, map_error)) {
            fn = reinterpret_cast<Agent_OnAttach_t>(
                    sin30::image::export_address(inst, "Agent_OnAttach"));
            if (fn) {
                mapped_by_hand = true;
                log::info("Mapped %zu bytes of instrument.dll off the loader lists",
                          image.size());
            } else {
                log::error("the mapped instrument.dll has no Agent_OnAttach export");
            }
        } else {
            log::error("mapping instrument.dll failed: %ls", map_error.c_str());
        }
    } else {
        log::error("reading %ls failed: %ls", instrument_path.c_str(), read_error.c_str());
    }

    if (!fn) {
        // Mapping can only fail if the image is odd or the process is out of
        // address space; fall back to the loader so the payload still attaches.
        log::error("falling back to LoadLibraryW; the module entry is unlinked right after");
        inst = LoadLibraryW(instrument_path.c_str());
        if (!inst) {
            log::error("LoadLibrary instrument.dll failed: %lu", GetLastError());
            return -1;
        }
        fn = reinterpret_cast<Agent_OnAttach_t>(GetProcAddress(inst, "Agent_OnAttach"));
        if (!fn) {
            log::error("GetProcAddress(Agent_OnAttach) failed: %lu", GetLastError());
            return -1;
        }
    }

    if (mapped_by_hand) {
        // The VM resolves sun.instrument.InstrumentationImpl's native library
        // the first time that class is touched. Serve that request from our
        // image and bind the natives ourselves, so no loader entry ever exists.
        if (!sin30::instrument_shim::install(inst)) {
            log::error("the loader shim is unavailable; the VM may load its own instrument.dll");
        }
        JNIEnv* env = nullptr;
        bool attached_here = false;
        if (vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) == JNI_EDETACHED) {
            if (vm->AttachCurrentThreadAsDaemon(reinterpret_cast<void**>(&env), nullptr) == JNI_OK) {
                attached_here = true;
            }
        }
        if (env) {
            jclass impl = env->FindClass("sun/instrument/InstrumentationImpl");
            if (impl) {
                std::string register_error;
                const std::size_t bound = sin30::jni::register_exported_natives(
                        env, impl, inst, "Java_sun_instrument_InstrumentationImpl_",
                        register_error);
                if (bound > 0) {
                    log::info("Bound %zu InstrumentationImpl natives to the mapped image", bound);
                } else {
                    log::error("binding InstrumentationImpl natives failed: %s",
                               register_error.c_str());
                }
                env->DeleteLocalRef(impl);
            } else {
                env->ExceptionClear();
                log::error("sun/instrument/InstrumentationImpl is not reachable");
            }
            if (attached_here) {
                vm->DetachCurrentThread();
            }
        }
    }

    // OpenJDK's instrument.dll parses the options string using parseArgumentTail:
    // the tail starts with the jar path (system encoding), optionally followed
    // by '=' and additional agent args. We pass only the jar path.
    int needed = WideCharToMultiByte(CP_ACP, 0, jar_path.c_str(), -1,
                                      nullptr, 0, nullptr, nullptr);
    if (needed <= 0) {
        log::error("WideCharToMultiByte sizing failed: %lu", GetLastError());
        return -1;
    }
    std::vector<char> options(needed);
    WideCharToMultiByte(CP_ACP, 0, jar_path.c_str(), -1,
                         options.data(), needed, nullptr, nullptr);

    log::info("Calling Agent_OnAttach with options=%s", options.data());
    jint rc = fn(vm, options.data(), nullptr);
    log::info("Agent_OnAttach returned %d", (int)rc);

    // The JDK's instrument.dll is only needed to hand us Instrumentation; once
    // Agent_OnAttach has returned the JVM keeps the image and the registered
    // natives alive on its own. Never FreeLibrary it.
    if (mapped_by_hand) {
        log::info("instrument.dll stayed off the loader module list for its whole life");
    } else if (hide_module(inst)) {
        log::info("instrument.dll hidden from the loader module list");
    } else {
        log::error("could not hide instrument.dll from the loader module list");
    }
    return rc;
}

} // namespace sin30::jvm
