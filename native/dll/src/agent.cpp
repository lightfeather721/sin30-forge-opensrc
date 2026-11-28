// ============================================================================
// sin30 - native agent entry points (the single Java entry of the payload)
//
// Injection chain (keep in sync with AGENTS.md / CLAUDE.md):
//
//   sin30°.exe -> stage sin30°.dll
//              -> LoadLibraryW | manual map + remote thread | manual map +
//                 hijacked ntdll thread        (the DLL entry, three options)
//              -> Sin30Attach                  (loader-side entry / DllMain worker)
//              -> Agent_OnAttach(vm, ..)       (JVMTI entry, this file)
//              -> GameLoaderBridge.load        (defines the payload on the game loader)
//              -> ClientInit.start
//              -> Bootstrap.init()             (SRG mapping)
//              -> Sin30Client.registerPatches() -> retransform
//
// Agent_OnAttach performs only the cheap, VM-visible work (JVMTI capabilities
// and the idempotence gates) and hands the long part - waiting for the game
// class loader, attaching the JDK instrument agent so that
// java.lang.instrument.Instrumentation exists, defining the payload - to a
// worker thread. It returns JNI_OK once that worker is running, which is what a
// JVMTI agent is expected to do: the attach call must not block the attaching
// thread for the 30s the game may still need to reach its class loader.
//
// DllMain also funnels into the same attach, so a DLL that lands in the process
// through any loader (LoadLibraryW, manual mapping, a JVMTI agent path) still
// boots through exactly one code path.
// ============================================================================
#include "sin30°.h"
#include "hwid/hardware_bridge.h"
#ifdef SIN30_JNIC_BRIDGE
#include "native_image.h"
#endif

#include <atomic>
#include <cstdint>
#include <mutex>
#include <vector>

namespace sin30::agent {

namespace {

std::atomic<bool> g_attach_started{false};
// Set by Agent_OnLoad before it touches the VM: a -agentpath launch loads this
// image from the JVM's own agent loader, and the DllMain worker must then stay
// out of the way (a GetEnv from an unregistered thread during VM init faults
// inside jvm.dll with 0xC0000005).
std::atomic<bool> g_launcher_entry{false};

#ifdef SIN30_AGENT_BREADCRUMB
// Bounded diagnostic trail for the entry path: every stage appends one line to
// %TEMP%\sin30-entry-<pid>.txt with raw Win32 calls, so it still works when the
// logger itself cannot open its file or when the stage crashes.
void breadcrumb(const char* tag) {
    wchar_t tmp[MAX_PATH];
    if (GetTempPathW(MAX_PATH, tmp) == 0) return;
    wchar_t path[MAX_PATH];
    _snwprintf_s(path, MAX_PATH, _TRUNCATE, L"%ssin30-entry-%lu.txt", tmp,
                 GetCurrentProcessId());
    HANDLE file = CreateFileW(path, FILE_APPEND_DATA,
                              FILE_SHARE_READ | FILE_SHARE_WRITE, nullptr,
                              OPEN_ALWAYS, FILE_ATTRIBUTE_NORMAL, nullptr);
    if (file == INVALID_HANDLE_VALUE) return;
    char line[160];
    const int size = _snprintf_s(line, sizeof line, _TRUNCATE, "%s %lu\r\n", tag,
                                 GetLastError());
    DWORD written = 0;
    if (size > 0) WriteFile(file, line, (DWORD)size, &written, nullptr);
    FlushFileBuffers(file);
    CloseHandle(file);
}
#else
void breadcrumb(const char*) {}
#endif

// Session-local name: a second copy of the DLL in the same process (a double
// injection, or a copy mapped by another tool) must not start a second
// bootstrap. The per-image g_attach_started flag alone cannot see other copies.
constexpr wchar_t kAttachMutexName[] = L"Local\\sin30-payload-entry";

// The game class loader shows up late in a Forge launch: poll instead of
// blocking with a fixed sleep. 60 * 500ms = 30s of budget, with the back-off
// capped so a slow launch still gets retried often.
constexpr int   kMaxAttempts = 60;
constexpr int   kPollMs      = 500;
constexpr DWORD kPollCapMs   = 5000;

// Upper bound for JVMTI GetJavaVM when the DLL is loaded before the VM exists.
constexpr unsigned kJvmWaitMs = 120000;

// Publishes the module-owned native HWID entry so the Java payload never has to
// guess the address of this mapping.
void publish_hardware_bridge(JNIEnv* env) {
    jclass system = env->FindClass("java/lang/System");
    jmethodID setProperty = system ? env->GetStaticMethodID(system, "setProperty",
            "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;") : nullptr;
    if (setProperty) {
        char address[32]{};
        sprintf_s(address, "%llx", static_cast<unsigned long long>(
                reinterpret_cast<uintptr_t>(&sin30::hwid::configure)));
        jstring key = env->NewStringUTF("sin30.hwid.configure");
        jstring value = env->NewStringUTF(address);
        jobject previous = env->CallStaticObjectMethod(system, setProperty, key, value);
        if (previous) env->DeleteLocalRef(previous);
        env->DeleteLocalRef(key);
        env->DeleteLocalRef(value);
    }
    if (system) env->DeleteLocalRef(system);
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        log::error("Hardware bridge publication failed");
    }
}

// ---------------------------------------------------------------------------
#ifdef SIN30_JNIC_BRIDGE
// JNIC native image: mapped from memory, never written to disk
//
// The JNIC build phase turns a few hundred cold-path methods into native code
// and ships that code as a DLL image inside its data file. Writing the image to
// %TEMP% and calling System.load() would leave a file behind and add a module
// entry that does nothing a user could see, so the payload maps the image here
// instead and wires the natives of the requesting class. GameLoaderBridge owns
// the Java side (nativeMapImage); RegisterNatives below installs it before the
// bridge is asked to load the payload, so the JNIC runtime always finds it.
// ---------------------------------------------------------------------------
std::mutex g_image_mutex;
HMODULE g_image_module = nullptr;
bool g_image_attempted = false;

using JnicRegisterNativesFn = void(JNICALL*)(JNIEnv*, jclass, jclass);
using JniOnLoadFn = jint(JNICALL*)(JavaVM*, void*);

jboolean JNICALL map_native_image(JNIEnv* env, jclass, jbyteArray image, jclass owner, jclass target) {
    if (!env || !image || !owner || !target) {
        log::error("nativeMapImage: missing argument");
        return JNI_FALSE;
    }

    const jsize length = env->GetArrayLength(image);
    if (length <= 0) {
        log::error("nativeMapImage: empty image");
        return JNI_FALSE;
    }
    std::vector<std::uint8_t> bytes(static_cast<std::size_t>(length));
    env->GetByteArrayRegion(image, 0, length, reinterpret_cast<jbyte*>(bytes.data()));
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        log::error("nativeMapImage: could not read the image bytes");
        return JNI_FALSE;
    }

    std::lock_guard<std::mutex> guard(g_image_mutex);
    if (!g_image_module && !g_image_attempted) {
        g_image_attempted = true;

        HMODULE mapped = nullptr;
        std::wstring error;
        if (!sin30::image::load(bytes.data(), bytes.size(), mapped, error)) {
            log::error("nativeMapImage: mapping failed: %ls", error.c_str());
            return JNI_FALSE;
        }

        JavaVM* vm = nullptr;
        if (env->GetJavaVM(&vm) != JNI_OK || !vm) {
            log::error("nativeMapImage: GetJavaVM failed");
            return JNI_FALSE;
        }
        const auto on_load = reinterpret_cast<JniOnLoadFn>(
                sin30::image::export_address(mapped, "JNI_OnLoad"));
        if (on_load && on_load(vm, nullptr) == 0) {
            log::error("nativeMapImage: JNI_OnLoad rejected the mapped image");
            return JNI_FALSE;
        }

        g_image_module = mapped;
        log::info("Mapped the JNIC native image from memory at %p (%ld bytes)", mapped,
                  static_cast<long>(bytes.size()));
    }
    if (!g_image_module) return JNI_FALSE;

    const auto register_natives = reinterpret_cast<JnicRegisterNativesFn>(
            sin30::image::export_address(
                    g_image_module, "Java_cn_sky_jnic_JNICLoader_registerNatives"));
    if (!register_natives) {
        log::error("nativeMapImage: the image does not export JNICLoader_registerNatives");
        return JNI_FALSE;
    }
    register_natives(env, owner, target);
    if (env->ExceptionCheck()) {
        env->ExceptionDescribe();
        env->ExceptionClear();
        log::error("nativeMapImage: RegisterNatives failed");
        return JNI_FALSE;
    }
    return JNI_TRUE;
}

const JNINativeMethod kBridgeNatives[] = {
    { const_cast<char*>("nativeMapImage"),
      const_cast<char*>("([BLjava/lang/Class;Ljava/lang/Class;)Z"),
      reinterpret_cast<void*>(&map_native_image) },
};
#endif  // SIN30_JNIC_BRIDGE

DWORD WINAPI bootstrap_thread(LPVOID param) {
    JavaVM* vm = static_cast<JavaVM*>(param);

    JNIEnv* env = nullptr;
    JavaVMAttachArgs args{};
    args.version = JNI_VERSION_1_8;
    args.name = const_cast<char*>("Sin30-Bootstrap");
    args.group = nullptr;
    if (vm->AttachCurrentThreadAsDaemon((void**)&env, &args) != JNI_OK || !env) {
        log::error("AttachCurrentThreadAsDaemon failed");
        return 2;
    }
    log::info("Attached bootstrap thread to JavaVM");

    publish_hardware_bridge(env);

    std::wstring jar_path;
    if (!jar::extract_embedded(jar_path)) {
        vm->DetachCurrentThread();
        return 3;
    }

    // Poll until the Minecraft class loader is ready (or deadline).
    jobject game_loader = nullptr;
    for (int attempt = 0; attempt < kMaxAttempts; ++attempt) {
        game_loader = classes::find_game_class_loader(vm, env);
        if (game_loader) break;
        if (attempt + 1 < kMaxAttempts) {
            DWORD wait = static_cast<DWORD>(kPollMs) * (attempt + 1);
            if (wait > kPollCapMs) wait = kPollCapMs;
            log::info("Minecraft class not ready, retrying in %lu ms (attempt %d/%d)",
                      wait, attempt + 1, kMaxAttempts);
            Sleep(wait);
        }
    }

    if (!game_loader) {
        log::error("Minecraft class never became available within the deadline; "
                   "the DLL stays loaded and a later attach can retry");
        // Clear the gates so a later Sin30Attach can start over.
        g_attach_started.store(false);
        vm->DetachCurrentThread();
        return 4;
    }

    // Instrumentation still comes from the JDK's own JVMTI agent: retransforming
    // the game classes needs java.lang.instrument.Instrumentation, and that is
    // only handed out to an agent. Its Agent_OnAttach loads PatchAgent.agentmain
    // from our jar, which stores Instrumentation for ClassAgent.
    jint rc = jvm::attach_instrument(vm, jar_path);
    if (rc != 0) {
        log::error("instrument.dll Agent_OnAttach reported error %d", static_cast<int>(rc));
        // Continue: some JDK builds return non-zero after a successful attach.
    }

    // Define the payload on the game class loader, then run the documented
    // bootstrap: Bootstrap.init() (SRG mapping) -> registerPatches().
    jclass bridge_cls = classes::load_dll_bootstrap(env, game_loader, jar_path);
    if (!bridge_cls) {
        env->DeleteLocalRef(game_loader);
        g_attach_started.store(false);
        vm->DetachCurrentThread();
        return 5;
    }

#ifdef SIN30_JNIC_BRIDGE
    // The JNIC runtime reaches back into this image for its native payload; the
    // entry has to exist before the bridge loads any payload class.
    if (env->RegisterNatives(bridge_cls, kBridgeNatives,
            static_cast<jint>(sizeof(kBridgeNatives) / sizeof(kBridgeNatives[0]))) != JNI_OK) {
        log::error("RegisterNatives(GameLoaderBridge.nativeMapImage) failed");
        env->ExceptionClear();
    }
#endif

    jmethodID load_mid = env->GetStaticMethodID(bridge_cls, "load",
            "(Ljava/lang/String;Ljava/lang/ClassLoader;)V");
    if (!load_mid) {
        log::error("GameLoaderBridge.load(String, ClassLoader) method not found");
        env->ExceptionClear();
        env->DeleteLocalRef(bridge_cls);
        env->DeleteLocalRef(game_loader);
        g_attach_started.store(false);
        vm->DetachCurrentThread();
        return 6;
    }

    jstring jar_jstr = env->NewString(
        reinterpret_cast<const jchar*>(jar_path.c_str()),
        static_cast<jsize>(jar_path.size()));

    env->CallStaticVoidMethod(bridge_cls, load_mid, jar_jstr, game_loader);
    if (env->ExceptionCheck()) {
        log::error("GameLoaderBridge.load threw an exception");
        env->ExceptionDescribe();
        env->ExceptionClear();
    } else {
        log::info("GameLoaderBridge.load returned without exception");
    }

    env->DeleteLocalRef(jar_jstr);
    env->DeleteLocalRef(bridge_cls);
    env->DeleteLocalRef(game_loader);
    vm->DetachCurrentThread();
    return 0;
}

} // namespace

jint attach(JavaVM* vm, const char* options) {
    log::init();
    (void)options;   // The payload jar is embedded in this DLL, so there is
                     // nothing to parse: extract_embedded() owns the path.

    if (!vm) {
        log::error("Agent_OnAttach called without a JavaVM");
        return JNI_ERR;
    }

    // HotSpot's JVMTI GetEnv casts the calling thread to a JavaThread, so a
    // plain native caller faults inside jvm.dll: a manual mapping enters on a
    // thread the VM knows nothing about, and JavaThread::cast(Thread::current())
    // on that thread dereferences a null pointer (0xC0000005 in jvm.dll).
    // Attaching the entry thread first makes it a real JavaThread. When the VM
    // itself calls Agent_OnAttach (LoadLibraryW, -agentpath, jcmd) the caller is
    // already the Attach Listener's JavaThread and this is a no-op.
    JNIEnv* caller_env = nullptr;
    if (vm->GetEnv(reinterpret_cast<void**>(&caller_env), JNI_VERSION_1_6) != JNI_OK) {
        JavaVMAttachArgs caller_args{};
        caller_args.version = JNI_VERSION_1_8;
        caller_args.name = const_cast<char*>("Sin30-Entry");
        caller_args.group = nullptr;
        if (vm->AttachCurrentThreadAsDaemon(reinterpret_cast<void**>(&caller_env),
                                            &caller_args) != JNI_OK) {
            log::error("AttachCurrentThreadAsDaemon failed for the entry thread");
            return JNI_ERR;
        }
        log::info("Entry thread attached to the JavaVM");
    }

    // Make the JVMTI side able to retransform as well; Instrumentation remains
    // the path the patch framework uses, this is a safety net for diagnostics.
    jvmtiEnv* jvmti = nullptr;
    if (vm->GetEnv(reinterpret_cast<void**>(&jvmti), JVMTI_VERSION_1_2) == JNI_OK && jvmti) {
        jvmtiCapabilities capabilities{};
        capabilities.can_retransform_classes = 1;
        const jvmtiError rc = jvmti->AddCapabilities(&capabilities);
        if (rc != JVMTI_ERROR_NONE)
            log::info("AddCapabilities(can_retransform_classes) returned %d", static_cast<int>(rc));
    } else {
        log::error("GetEnv(JVMTI_VERSION_1_2) failed");
    }

    bool expected = false;
    if (!g_attach_started.compare_exchange_strong(expected, true)) {
        log::info("Agent_OnAttach ignored: this image already started the bootstrap");
        return JNI_OK;
    }

    HANDLE single = CreateMutexW(nullptr, TRUE, kAttachMutexName);
    if (!single) {
        log::error("CreateMutex(%ls) failed: %lu", kAttachMutexName, GetLastError());
    } else if (GetLastError() == ERROR_ALREADY_EXISTS) {
        log::info("Agent_OnAttach ignored: another sin30 copy owns the bootstrap");
        CloseHandle(single);
        return JNI_OK;
    }

    HANDLE worker = CreateThread(nullptr, 0, bootstrap_thread, vm, 0, nullptr);
    if (!worker) {
        log::error("CreateThread(bootstrap) failed: %lu", GetLastError());
        g_attach_started.store(false);
        return JNI_ERR;
    }
    CloseHandle(worker);
    log::info("Agent_OnAttach accepted; bootstrap thread started");
    return JNI_OK;
}

// Claimed by the launcher entry (-agentpath) so DllMain's worker can back off.
void note_launcher_entry() { g_launcher_entry.store(true); }
bool launcher_entry_owned() { return g_launcher_entry.load(); }
bool bootstrap_started() { return g_attach_started.load(); }

unsigned long run_attach(void* reserved) {
    (void)reserved;
    breadcrumb("run-attach");
    log::init();
    log::info("Sin30Attach entry started, pid=%lu", GetCurrentProcessId());

    // Early mode can land the DLL before the JVM exists; a loader that injects
    // into a ready Minecraft process gets the VM immediately.
    breadcrumb("wait-for-vm");
    JavaVM* vm = jvm::wait_for_vm(kJvmWaitMs);
    breadcrumb(vm ? "vm-found" : "vm-missing");
    if (!vm) {
        log::error("No JavaVM after %u ms - attach gives up", kJvmWaitMs);
        return 1;
    }
    return attach(vm, nullptr) == JNI_OK ? 0ul : 2ul;
}

} // namespace sin30::agent

// ---------------------------------------------------------------------------
// Exported entry points
// ---------------------------------------------------------------------------

// JVMTI agent convention: a launcher can pass this DLL with -agentpath, and the
// sin30° injector calls it through Sin30Attach after loading the image.
extern "C" __declspec(dllexport) jint JNICALL
Agent_OnAttach(JavaVM* vm, char* options, void* reserved) {
    (void)reserved;
    return sin30::agent::attach(vm, options);
}

// Launcher form: `-agentpath:"<dir>\sin30.dll"` makes the JVM call Agent_OnLoad
// during VM creation, which is the only way to mount the payload without an
// injector and without a Java agent. Late attach paths (Attach API, LoadLibraryW,
// jcmd, a remote thread) reach Agent_OnAttach instead; both entries funnel into
// the same gated bootstrap, so the payload still boots exactly once.
//
// Agent_OnLoad runs on the primordial thread, which is already a JavaThread, so
// attach()'s GetEnv succeeds and the comment about manual mapping above does not
// apply here.
namespace {

// Agent_OnLoad body after the VM finished initialising. The launcher entry itself
// must not touch the VM: HotSpot calls Agent_OnLoad from inside Threads::create_vm
// and a GetEnv / AttachCurrentThread there faults in jvm.dll (0xC0000005 writing to
// null+0x10) because the primordial thread's thread-local storage is not published
// yet. Waiting for VMInit and then attaching from a fresh thread is the safe order.
DWORD WINAPI deferred_launcher_attach(LPVOID param) {
    JavaVM* vm = static_cast<JavaVM*>(param);
    Sleep(1500);
    sin30::log::info("deferred launcher attach: VM should be initialised by now");
    sin30::agent::attach(vm, nullptr);
    return 0;
}

}  // namespace

extern "C" __declspec(dllexport) jint JNICALL
Agent_OnLoad(JavaVM* vm, char* options, void* reserved) {
    (void)reserved;
    (void)options;
    sin30::log::init();
    sin30::log::info("Agent_OnLoad entry (-agentpath)");
    sin30::agent::note_launcher_entry();
    HANDLE t = CreateThread(nullptr, 0, deferred_launcher_attach, vm, 0, nullptr);
    if (!t) {
        sin30::log::error("CreateThread(deferred launcher attach) failed: %lu", GetLastError());
        return JNI_ERR;
    }
    CloseHandle(t);
    sin30::log::info("Agent_OnLoad accepted; attach deferred past VM init");
    return JNI_OK;
}

// Remote-thread entry used by the injector: CreateRemoteThread(pid,
// base + RVA(Sin30Attach), nullptr). Returns 0 when Agent_OnAttach accepted the
// bootstrap, 1 when no JVM was found, 2 when Agent_OnAttach failed.
extern "C" __declspec(dllexport) DWORD WINAPI Sin30Attach(void* reserved) {
    return static_cast<DWORD>(sin30::agent::run_attach(reserved));
}

BOOL APIENTRY DllMain(HMODULE module, DWORD reason, LPVOID) {
    if (reason == DLL_PROCESS_ATTACH) {
        sin30::g_self_module = module;
        sin30::agent::breadcrumb("dllmain");
        DisableThreadLibraryCalls(module);
        // Never touch JNI from inside DllMain (loader lock). The wait for the
        // VM and the attach both happen on this worker; Agent_OnAttach's gates
        // make a concurrent injector-side Sin30Attach call a no-op.
        //
        // `-agentpath` also lands here, but the JVM then calls Agent_OnLoad on its
        // own thread a few milliseconds later. Racing that with this worker is what
        // crashed on 2026-11-28 (0xC0000005 writing to 0x10 inside jvm.dll: GetEnv
        // from a thread the VM has not registered yet), so give the launcher entry a
        // short window to claim the bootstrap first.
        HANDLE t = CreateThread(nullptr, 0, [](LPVOID) -> DWORD {
            for (int i = 0; i < 100; ++i) {
                if (sin30::agent::launcher_entry_owned()) {
                    sin30::agent::breadcrumb("launcher-entry-owns-bootstrap");
                    return 0ul;
                }
                if (sin30::agent::bootstrap_started()) return 0ul;
                Sleep(10);
            }
            return static_cast<DWORD>(sin30::agent::run_attach(nullptr));
        }, nullptr, 0, nullptr);
        sin30::agent::breadcrumb(t ? "worker-started" : "worker-failed");
        if (t) CloseHandle(t);
    }
    return TRUE;
}
