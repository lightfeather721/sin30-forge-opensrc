// ============================================================================
// sin30 - in-process PE mapper for the JNIC native image
//
// Implementation notes
// -------------------
// * Only what a shared library needs is handled: headers, sections, base
//   relocations, imports, the x64 exception table, TLS callbacks, section
//   protections and DllMain(DLL_PROCESS_ATTACH).
// * The image is not registered with the loader, so LdrFindEntryForAddress,
//   GetModuleFileName and Thread32 enumeration cannot see it. That is the point:
//   the DLL never touches the disk and never shows up as a module.
// * The JNIC image produced by the build declares a TLS directory, but its code
//   never reads the TEB TLS pointer nor the _tls_index slot (verified by
//   scanning .text for `gs:[0x58]` and for RIP-relative reads of the index), so
//   no per-thread TLS block has to be emulated; only the callbacks are run, as
//   the real loader would.
// ============================================================================
#include "native_image.h"
#include "sin30°.h"

#include <cstring>
#include <vector>

namespace sin30::image {
namespace {

constexpr std::size_t kMaxImageBytes = 256u * 1024u * 1024u;

using RtlAddFunctionTableFn = BOOLEAN(NTAPI*)(PRUNTIME_FUNCTION, DWORD, DWORD64);
using TlsCallbackFn = void(NTAPI*)(PVOID, DWORD, PVOID);
using DllMainFn = BOOL(WINAPI*)(HINSTANCE, DWORD, LPVOID);

std::wstring widen(const char* text) {
    if (!text) return std::wstring();
    const int needed = ::MultiByteToWideChar(CP_ACP, 0, text, -1, nullptr, 0);
    if (needed <= 1) return std::wstring();
    std::wstring out(static_cast<std::size_t>(needed - 1), L'\0');
    ::MultiByteToWideChar(CP_ACP, 0, text, -1, out.data(), needed);
    return out;
}

std::wstring with_code(const wchar_t* what, unsigned long code) {
    wchar_t tail[32]{};
    ::swprintf_s(tail, L" (error %lu)", code);
    return std::wstring(what) + tail;
}

const IMAGE_SECTION_HEADER* section_table(const IMAGE_NT_HEADERS64* nt) {
    const auto* raw = reinterpret_cast<const std::uint8_t*>(nt);
    return reinterpret_cast<const IMAGE_SECTION_HEADER*>(
            raw + 4 + sizeof(IMAGE_FILE_HEADER) + nt->FileHeader.SizeOfOptionalHeader);
}

bool apply_relocations(std::uint8_t* base, const IMAGE_NT_HEADERS64& nt, std::wstring& error) {
    const auto& directory = nt.OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_BASERELOC];
    if (directory.Size == 0) return true;

    const auto delta = static_cast<std::uintptr_t>(reinterpret_cast<std::uintptr_t>(base) -
                                                   static_cast<std::uintptr_t>(nt.OptionalHeader.ImageBase));
    if (delta == 0) return true;

    std::uint8_t* cursor = base + directory.VirtualAddress;
    std::uint8_t* end = cursor + directory.Size;
    while (cursor + sizeof(IMAGE_BASE_RELOCATION) <= end) {
        const auto* block = reinterpret_cast<const IMAGE_BASE_RELOCATION*>(cursor);
        if (block->SizeOfBlock < sizeof(IMAGE_BASE_RELOCATION) ||
            cursor + block->SizeOfBlock > end) {
            error = L"Base relocation block is malformed";
            return false;
        }
        const DWORD count = (block->SizeOfBlock - sizeof(IMAGE_BASE_RELOCATION)) / sizeof(WORD);
        const auto* entries = reinterpret_cast<const WORD*>(cursor + sizeof(IMAGE_BASE_RELOCATION));
        for (DWORD i = 0; i < count; ++i) {
            const WORD type = static_cast<WORD>(entries[i] >> 12);
            const WORD offset = static_cast<WORD>(entries[i] & 0x0FFF);
            std::uint8_t* target = base + block->VirtualAddress + offset;
            switch (type) {
                case IMAGE_REL_BASED_ABSOLUTE:
                    break;
                case IMAGE_REL_BASED_DIR64:
                    *reinterpret_cast<std::uint64_t*>(target) += delta;
                    break;
                case IMAGE_REL_BASED_HIGHLOW:
                    *reinterpret_cast<std::uint32_t*>(target) += static_cast<std::uint32_t>(delta);
                    break;
                case IMAGE_REL_BASED_HIGH:
                    *reinterpret_cast<std::uint16_t*>(target) += static_cast<std::uint16_t>(delta >> 16);
                    break;
                case IMAGE_REL_BASED_LOW:
                    *reinterpret_cast<std::uint16_t*>(target) += static_cast<std::uint16_t>(delta);
                    break;
                default:
                    error = L"Unsupported base relocation type " + std::to_wstring(type);
                    return false;
            }
        }
        cursor += block->SizeOfBlock;
    }
    return true;
}

bool resolve_imports(std::uint8_t* base, const IMAGE_NT_HEADERS64& nt, std::wstring& error) {
    const auto& directory = nt.OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_IMPORT];
    if (directory.Size == 0) return true;

    auto* descriptor = reinterpret_cast<IMAGE_IMPORT_DESCRIPTOR*>(base + directory.VirtualAddress);
    for (; descriptor->Name != 0; ++descriptor) {
        const char* library = reinterpret_cast<const char*>(base + descriptor->Name);
        HMODULE handle = ::LoadLibraryA(library);
        if (!handle) {
            error = with_code((L"LoadLibrary(" + widen(library) + L") failed").c_str(), ::GetLastError());
            return false;
        }

        auto* thunk = reinterpret_cast<IMAGE_THUNK_DATA64*>(base + descriptor->FirstThunk);
        auto* lookup = descriptor->OriginalFirstThunk
                ? reinterpret_cast<IMAGE_THUNK_DATA64*>(base + descriptor->OriginalFirstThunk)
                : thunk;
        for (; lookup->u1.AddressOfData != 0; ++lookup, ++thunk) {
            FARPROC address = nullptr;
            if (IMAGE_SNAP_BY_ORDINAL64(lookup->u1.Ordinal)) {
                address = ::GetProcAddress(handle, MAKEINTRESOURCEA(IMAGE_ORDINAL64(lookup->u1.Ordinal)));
            } else {
                const auto* by_name = reinterpret_cast<const IMAGE_IMPORT_BY_NAME*>(
                        base + lookup->u1.AddressOfData);
                address = ::GetProcAddress(handle, reinterpret_cast<const char*>(by_name->Name));
                if (!address) {
                    error = L"GetProcAddress(" + widen(library) + L"!" + widen(
                            reinterpret_cast<const char*>(by_name->Name)) + L") failed";
                    return false;
                }
            }
            if (!address) {
                error = L"Import lookup failed in " + widen(library);
                return false;
            }
            thunk->u1.Function = reinterpret_cast<std::uint64_t>(address);
        }
    }
    return true;
}

bool register_exception_table(std::uint8_t* base, const IMAGE_NT_HEADERS64& nt, std::wstring& error) {
    const auto& directory = nt.OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_EXCEPTION];
    if (directory.Size == 0) return true;

    HMODULE ntdll = ::GetModuleHandleW(L"ntdll.dll");
    const auto add = ntdll
            ? reinterpret_cast<RtlAddFunctionTableFn>(::GetProcAddress(ntdll, "RtlAddFunctionTable"))
            : nullptr;
    if (!add) {
        error = L"ntdll!RtlAddFunctionTable is unavailable";
        return false;
    }
    const DWORD count = directory.Size / sizeof(IMAGE_RUNTIME_FUNCTION_ENTRY);
    if (!add(reinterpret_cast<PRUNTIME_FUNCTION>(base + directory.VirtualAddress), count,
             reinterpret_cast<DWORD64>(base))) {
        error = with_code(L"RtlAddFunctionTable rejected the exception table", ::GetLastError());
        return false;
    }
    return true;
}

void run_tls_callbacks(std::uint8_t* base, const IMAGE_NT_HEADERS64& nt) {
    const auto& directory = nt.OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_TLS];
    if (directory.Size == 0) return;

    const auto* tls = reinterpret_cast<const IMAGE_TLS_DIRECTORY64*>(base + directory.VirtualAddress);
    if (!tls->AddressOfCallBacks) return;

    const auto* callbacks = reinterpret_cast<const std::uint64_t*>(tls->AddressOfCallBacks);
    for (int i = 0; i < 32 && callbacks[i] != 0; ++i) {
        reinterpret_cast<TlsCallbackFn>(callbacks[i])(base, DLL_PROCESS_ATTACH, nullptr);
    }
}

bool apply_protections(std::uint8_t* base, const IMAGE_NT_HEADERS64& nt, std::wstring& error) {
    DWORD previous = 0;
    if (!::VirtualProtect(base, nt.OptionalHeader.SizeOfHeaders, PAGE_READONLY, &previous)) {
        error = with_code(L"VirtualProtect(headers) failed", ::GetLastError());
        return false;
    }

    const IMAGE_SECTION_HEADER* section = section_table(&nt);
    for (unsigned i = 0; i < nt.FileHeader.NumberOfSections; ++i, ++section) {
        const DWORD span = section->Misc.VirtualSize ? section->Misc.VirtualSize : section->SizeOfRawData;
        if (span == 0) continue;
        const bool writable = (section->Characteristics & IMAGE_SCN_MEM_WRITE) != 0;
        const bool executable = (section->Characteristics & IMAGE_SCN_MEM_EXECUTE) != 0;
        DWORD protect = PAGE_READONLY;
        if (executable && writable) protect = PAGE_EXECUTE_READWRITE;
        else if (executable) protect = PAGE_EXECUTE_READ;
        else if (writable) protect = PAGE_READWRITE;
        if (!::VirtualProtect(base + section->VirtualAddress, span, protect, &previous)) {
            error = with_code(L"VirtualProtect(section) failed", ::GetLastError());
            return false;
        }
    }
    return true;
}

}  // namespace

bool load(const void* raw, std::size_t raw_size, HMODULE& module, std::wstring& error) {
    module = nullptr;
    if (!raw || raw_size < sizeof(IMAGE_DOS_HEADER)) {
        error = L"Image buffer is too small";
        return false;
    }

    const auto* bytes = static_cast<const std::uint8_t*>(raw);
    const auto* dos = reinterpret_cast<const IMAGE_DOS_HEADER*>(bytes);
    if (dos->e_magic != IMAGE_DOS_SIGNATURE) {
        error = L"Bad DOS signature";
        return false;
    }
    const auto nt_offset = static_cast<std::size_t>(dos->e_lfanew);
    if (nt_offset < sizeof(IMAGE_DOS_HEADER) || nt_offset + sizeof(IMAGE_NT_HEADERS64) > raw_size) {
        error = L"Bad NT header offset";
        return false;
    }
    const auto* nt = reinterpret_cast<const IMAGE_NT_HEADERS64*>(bytes + nt_offset);
    if (nt->Signature != IMAGE_NT_SIGNATURE) {
        error = L"Bad NT signature";
        return false;
    }
    if (nt->FileHeader.Machine != IMAGE_FILE_MACHINE_AMD64) {
        error = L"Image is not x64";
        return false;
    }
    if (nt->OptionalHeader.Magic != IMAGE_NT_OPTIONAL_HDR64_MAGIC) {
        error = L"Image is not PE32+";
        return false;
    }

    const std::size_t image_size = nt->OptionalHeader.SizeOfImage;
    const std::size_t headers_size = nt->OptionalHeader.SizeOfHeaders;
    if (image_size == 0 || image_size > kMaxImageBytes) {
        error = L"SizeOfImage is out of range";
        return false;
    }
    if (headers_size == 0 || headers_size > image_size || headers_size > raw_size) {
        error = L"SizeOfHeaders is out of range";
        return false;
    }

    auto* base = static_cast<std::uint8_t*>(
            ::VirtualAlloc(nullptr, image_size, MEM_COMMIT | MEM_RESERVE, PAGE_READWRITE));
    if (!base) {
        error = with_code(L"VirtualAlloc for the image failed", ::GetLastError());
        return false;
    }

    std::memcpy(base, bytes, headers_size);
    const IMAGE_SECTION_HEADER* section = section_table(nt);
    for (unsigned i = 0; i < nt->FileHeader.NumberOfSections; ++i, ++section) {
        if (section->SizeOfRawData == 0) continue;
        const std::size_t source_end = static_cast<std::size_t>(section->PointerToRawData) + section->SizeOfRawData;
        const std::size_t target_end = static_cast<std::size_t>(section->VirtualAddress) + section->SizeOfRawData;
        if (source_end > raw_size || target_end > image_size) {
            error = L"A section overruns the image buffer";
            ::VirtualFree(base, 0, MEM_RELEASE);
            return false;
        }
        std::memcpy(base + section->VirtualAddress, bytes + section->PointerToRawData,
                    section->SizeOfRawData);
    }

    const bool prepared = apply_relocations(base, *nt, error)
            && resolve_imports(base, *nt, error)
            && register_exception_table(base, *nt, error)
            && apply_protections(base, *nt, error);
    if (!prepared) {
        ::VirtualFree(base, 0, MEM_RELEASE);
        return false;
    }

    run_tls_callbacks(base, *nt);

    const DWORD entry_rva = nt->OptionalHeader.AddressOfEntryPoint;
    if (entry_rva != 0) {
        const auto entry = reinterpret_cast<DllMainFn>(base + entry_rva);
        if (!entry(reinterpret_cast<HINSTANCE>(base), DLL_PROCESS_ATTACH, nullptr)) {
            error = L"DllMain(DLL_PROCESS_ATTACH) returned FALSE";
            ::VirtualFree(base, 0, MEM_RELEASE);
            return false;
        }
    }

    ::FlushInstructionCache(::GetCurrentProcess(), base, image_size);
    module = reinterpret_cast<HMODULE>(base);
    return true;
}

void* export_address(HMODULE module, const char* name) {
    if (!module || !name) return nullptr;

    auto* base = reinterpret_cast<std::uint8_t*>(module);
    const auto* dos = reinterpret_cast<const IMAGE_DOS_HEADER*>(base);
    if (dos->e_magic != IMAGE_DOS_SIGNATURE) return nullptr;

    const auto* nt = reinterpret_cast<const IMAGE_NT_HEADERS64*>(base + dos->e_lfanew);
    if (nt->Signature != IMAGE_NT_SIGNATURE) return nullptr;

    const auto& directory = nt->OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_EXPORT];
    if (directory.Size == 0) return nullptr;

    const auto* exports = reinterpret_cast<const IMAGE_EXPORT_DIRECTORY*>(base + directory.VirtualAddress);
    const auto* names = reinterpret_cast<const DWORD*>(base + exports->AddressOfNames);
    const auto* ordinals = reinterpret_cast<const WORD*>(base + exports->AddressOfNameOrdinals);
    const auto* functions = reinterpret_cast<const DWORD*>(base + exports->AddressOfFunctions);

    for (DWORD i = 0; i < exports->NumberOfNames; ++i) {
        const char* candidate = reinterpret_cast<const char*>(base + names[i]);
        if (std::strcmp(candidate, name) != 0) continue;
        const DWORD rva = functions[ordinals[i]];
        if (rva == 0) return nullptr;
        // A forwarder points back into the export directory; none are needed.
        if (rva >= directory.VirtualAddress && rva < directory.VirtualAddress + directory.Size) return nullptr;
        return base + rva;
    }
    return nullptr;
}

}  // namespace sin30::image
