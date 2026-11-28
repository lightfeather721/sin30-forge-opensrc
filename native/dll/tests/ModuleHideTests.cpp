// Verifies that sin30::jvm::hide_module removes a loaded module from every
// enumeration the OS exposes, while the image stays mapped and callable.
//
// The module under test is %SystemRoot%\System32\version.dll: a real PE with an
// export the test calls both before and after hiding, so the test proves
// "hidden but alive" instead of just "gone".

#include "module_hide.h"

#include <psapi.h>
#include <tlhelp32.h>

#include <cstdio>
#include <cwchar>
#include <string>

namespace {

int failures = 0;

void check(bool condition, const char* what) {
    if (condition) {
        std::printf("ok   %s\n", what);
    } else {
        std::printf("FAIL %s\n", what);
        ++failures;
    }
}

bool module_listed(const wchar_t* module_name) {
    HANDLE snapshot = CreateToolhelp32Snapshot(TH32CS_SNAPMODULE | TH32CS_SNAPMODULE32, GetCurrentProcessId());
    if (snapshot == INVALID_HANDLE_VALUE) {
        return false;
    }
    MODULEENTRY32W entry{};
    entry.dwSize = sizeof(entry);
    bool found = false;
    if (Module32FirstW(snapshot, &entry)) {
        do {
            if (_wcsicmp(entry.szModule, module_name) == 0) {
                found = true;
                break;
            }
        } while (Module32NextW(snapshot, &entry));
    }
    CloseHandle(snapshot);
    return found;
}

bool psapi_listed(const wchar_t* module_name) {
    HMODULE modules[1024];
    DWORD needed = 0;
    if (!K32EnumProcessModules(GetCurrentProcess(), modules, sizeof(modules), &needed)) {
        return false;
    }
    const DWORD count = needed / sizeof(HMODULE);
    for (DWORD i = 0; i < count; ++i) {
        wchar_t base[64];
        if (K32GetModuleBaseNameW(GetCurrentProcess(), modules[i], base, 64) && _wcsicmp(base, module_name) == 0) {
            return true;
        }
    }
    return false;
}

} // namespace

int wmain() {
    wchar_t root[MAX_PATH];
    if (GetSystemDirectoryW(root, MAX_PATH) == 0) {
        std::printf("FAIL GetSystemDirectoryW\n");
        return 1;
    }
    std::wstring path = std::wstring(root) + L"\\version.dll";

    HMODULE module = LoadLibraryW(path.c_str());
    if (!module) {
        std::printf("SKIP cannot load %ls (%lu)\n", path.c_str(), GetLastError());
        return 0;
    }

    using GetFileVersionInfoSizeW_t = DWORD(WINAPI*)(LPCWSTR, LPDWORD);
    auto get_size = reinterpret_cast<GetFileVersionInfoSizeW_t>(GetProcAddress(module, "GetFileVersionInfoSizeW"));
    check(get_size != nullptr, "export resolved before hiding");

    check(GetModuleHandleW(L"version.dll") == module, "module is visible before hiding");
    check(module_listed(L"version.dll"), "toolhelp lists it before hiding");
    check(psapi_listed(L"version.dll"), "psapi lists it before hiding");

    check(sin30::jvm::hide_module(module), "hide_module() succeeded");

    check(GetModuleHandleW(L"version.dll") == nullptr, "GetModuleHandle no longer resolves it");
    check(!module_listed(L"version.dll"), "toolhelp no longer lists it");
    check(!psapi_listed(L"version.dll"), "psapi no longer lists it");

    // Image must stay mapped and callable after unlinking.
    DWORD handle = 0;
    const DWORD size = get_size ? get_size(path.c_str(), &handle) : 0;
    check(size > 0, "hidden module is still callable");

    std::printf(failures == 0 ? "PASSED\n" : "FAILED (%d)\n", failures);
    return failures == 0 ? 0 : 1;
}
