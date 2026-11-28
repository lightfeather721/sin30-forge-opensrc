// ============================================================================
// sin30 - serves the JVM's own instrument.dll request from the mapped image
//
// OpenJDK resolves sun.instrument.InstrumentationImpl eagerly: the first time
// that class is touched the VM calls System.loadLibrary("instrument"), which
// ends in ntdll!LdrLoadDll and creates a real LDR_DATA_TABLE_ENTRY. Removing
// the entry afterwards still leaves a visible window (and the section object),
// so instead we intercept the request and answer it with the image we mapped
// by hand. The VM never sees a loader-owned module, and GetModuleHandleW()
// stays null for the whole process lifetime.
//
// The VM only needs that module handle as an opaque token for
// InstrumentationImpl's natives, which we register ourselves from the mapped
// image (see jni_register.h), so no LdrGetProcedureAddress ever happens.
// ============================================================================
#include "instrument_shim.h"

#include "MinHook.h"

#include <windows.h>

#include <string>

namespace {

struct ShimString {
    USHORT Length;
    USHORT MaximumLength;
    wchar_t* Buffer;
};

using LdrLoadDllFn = LONG(NTAPI*)(const wchar_t*, ULONG*, ShimString*, HMODULE*);

HMODULE g_mapped_image = nullptr;
LdrLoadDllFn g_real_ldr_load_dll = nullptr;
bool g_installed = false;

std::wstring leaf_of(const ShimString& name) {
    const std::wstring requested(name.Buffer, name.Length / sizeof(wchar_t));
    const std::size_t slash = requested.find_last_of(L"\\/");
    return slash == std::wstring::npos ? requested : requested.substr(slash + 1);
}

LONG NTAPI shim_ldr_load_dll(const wchar_t* search_path, ULONG* flags,
                             ShimString* name, HMODULE* base) {
    if (name && name->Buffer && g_mapped_image) {
        const std::wstring leaf = leaf_of(*name);
        static const wchar_t kTarget[] = L"instrument.dll";
        if (_wcsicmp(leaf.c_str(), kTarget) == 0) {
            if (base) {
                *base = g_mapped_image;
            }
            return 0;
        }
    }
    if (!g_real_ldr_load_dll) {
        return static_cast<LONG>(0xC0000135L);  // STATUS_DLL_NOT_FOUND
    }
    return g_real_ldr_load_dll(search_path, flags, name, base);
}

}  // namespace

namespace sin30::instrument_shim {

bool install(HMODULE mapped_image) {
    if (!mapped_image) {
        return false;
    }
    g_mapped_image = mapped_image;
    if (g_installed) {
        return true;
    }

    const MH_STATUS init = MH_Initialize();
    if (init != MH_OK && init != MH_ERROR_ALREADY_INITIALIZED) {
        return false;
    }

    HMODULE ntdll = ::GetModuleHandleW(L"ntdll.dll");
    auto* target = ntdll ? ::GetProcAddress(ntdll, "LdrLoadDll") : nullptr;
    if (!target) {
        return false;
    }
    if (MH_CreateHook(reinterpret_cast<void*>(target),
                      reinterpret_cast<void*>(&shim_ldr_load_dll),
                      reinterpret_cast<void**>(&g_real_ldr_load_dll)) != MH_OK) {
        return false;
    }
    if (MH_EnableHook(reinterpret_cast<void*>(target)) != MH_OK) {
        return false;
    }
    g_installed = true;
    return true;
}

bool installed() {
    return g_installed;
}

}  // namespace sin30::instrument_shim
