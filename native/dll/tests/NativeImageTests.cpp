// ============================================================================
// sin30 - tests for the in-process PE mapper used by the JNIC native image
//
// Usage: Sin30ImageTests [path\to\libjnic_x86_64-windows.dll]
// Without an argument (or when the file is missing) the test reports SKIP and
// exits successfully, so CI machines without a staged image still pass.
// ============================================================================
#include "native_image.h"

#include <windows.h>

#include <cstdio>
#include <fstream>
#include <iterator>
#include <string>
#include <vector>

namespace {

int failures = 0;

void check(bool condition, const std::string& what) {
    std::printf("%s %s\n", condition ? "ok  " : "FAIL", what.c_str());
    if (!condition) ++failures;
}

std::string narrow(const std::wstring& text) {
    if (text.empty()) return std::string();
    const int needed = ::WideCharToMultiByte(CP_UTF8, 0, text.c_str(), -1, nullptr, 0, nullptr, nullptr);
    if (needed <= 1) return std::string();
    std::string out(static_cast<std::size_t>(needed - 1), '\0');
    ::WideCharToMultiByte(CP_UTF8, 0, text.c_str(), -1, out.data(), needed, nullptr, nullptr);
    return out;
}

std::vector<std::uint8_t> read_file(const wchar_t* path) {
    std::ifstream input(path, std::ios::binary);
    if (!input) return {};
    return std::vector<std::uint8_t>(std::istreambuf_iterator<char>(input),
                                     std::istreambuf_iterator<char>());
}

bool inside(HMODULE module, const void* address, std::size_t span) {
    const auto base = reinterpret_cast<std::uintptr_t>(module);
    const auto value = reinterpret_cast<std::uintptr_t>(address);
    return value >= base && value < base + span;
}

}  // namespace

int wmain(int argc, wchar_t** argv) {
    const wchar_t* path = argc > 1 ? argv[1] : L"jnic-image.dll";
    const auto bytes = read_file(path);
    if (bytes.size() < 1024) {
        std::printf("SKIP %ls is missing or too small (%zu bytes)\n", path, bytes.size());
        return 0;
    }

    HMODULE module = nullptr;
    std::wstring error;
    const bool mapped = sin30::image::load(bytes.data(), bytes.size(), module, error);
    check(mapped, "image maps into this process" + (mapped ? std::string() : ": " + narrow(error)));
    if (!mapped) return 1;

    const auto* dos = reinterpret_cast<const IMAGE_DOS_HEADER*>(module);
    check(dos->e_magic == IMAGE_DOS_SIGNATURE, "mapped base starts with a DOS header");

    const auto* nt = reinterpret_cast<const IMAGE_NT_HEADERS64*>(
            reinterpret_cast<const std::uint8_t*>(module) + dos->e_lfanew);
    check(nt->Signature == IMAGE_NT_SIGNATURE, "mapped base has an NT header");

    const std::size_t span = nt->OptionalHeader.SizeOfImage;

    const void* on_load = sin30::image::export_address(module, "JNI_OnLoad");
    check(on_load != nullptr, "JNI_OnLoad resolves");
    check(on_load && inside(module, on_load, span), "JNI_OnLoad lives inside the image");

    const void* register_natives = sin30::image::export_address(
            module, "Java_cn_sky_jnic_JNICLoader_registerNatives");
    check(register_natives != nullptr, "JNICLoader_registerNatives resolves");
    check(register_natives && inside(module, register_natives, span),
          "JNICLoader_registerNatives lives inside the image");

    check(sin30::image::export_address(module, "sin30_absent_export") == nullptr,
          "unknown exports resolve to null");

    // A buffer that is not a PE image has to be rejected without touching memory.
    std::vector<std::uint8_t> junk(256, 0x41);
    HMODULE rejected = nullptr;
    std::wstring junk_error;
    const bool rejected_ok = !sin30::image::load(junk.data(), junk.size(), rejected, junk_error);
    check(rejected_ok && rejected == nullptr, "non-PE input is rejected: " + narrow(junk_error));

    std::printf("%s (%d failure(s))\n", failures == 0 ? "PASSED" : "FAILED", failures);
    return failures == 0 ? 0 : 1;
}
