#include "module_hide.h"

#include "sin30°.h"

#include <winternl.h> // UNICODE_STRING (the SDK's PEB structs stay unused, see below)

namespace sin30::jvm {

namespace {

// The SDK's winternl.h only exposes reserved placeholders for these structures,
// so the pieces we need are declared here. Field offsets are the stable ones
// every x64 Windows since Vista uses (PEB->Ldr at 0x18, LDR_DATA_TABLE_ENTRY's
// three LIST_ENTRYs at 0x00/0x10/0x20, DllBase at 0x30, SizeOfImage at 0x40,
// FullDllName at 0x48, BaseDllName at 0x58).
struct PebLdrData {
    ULONG Length;
    ULONG Initialized;
    PVOID SsHandle;
    LIST_ENTRY InLoadOrderModuleList;
    LIST_ENTRY InMemoryOrderModuleList;
    LIST_ENTRY InInitializationOrderModuleList;
};

struct LdrDataTableEntry {
    LIST_ENTRY InLoadOrderLinks;
    LIST_ENTRY InMemoryOrderLinks;
    LIST_ENTRY InInitializationOrderLinks;
    PVOID DllBase;
    PVOID EntryPoint;
    ULONG SizeOfImage;
    UNICODE_STRING FullDllName;
    UNICODE_STRING BaseDllName;
};

PebLdrData* current_ldr() {
    // gs:[0x60] is the PEB on x64; PEB->Ldr sits at +0x18.
    auto* peb = reinterpret_cast<unsigned char*>(__readgsqword(0x60));
    if (!peb) {
        return nullptr;
    }
    return *reinterpret_cast<PebLdrData**>(peb + 0x18);
}

void unlink(LIST_ENTRY* entry) {
    if (!entry || !entry->Flink || !entry->Blink) {
        return;
    }
    if (entry->Flink == entry) {
        return; // already detached
    }
    entry->Blink->Flink = entry->Flink;
    entry->Flink->Blink = entry->Blink;
    entry->Flink = entry;
    entry->Blink = entry;
}

void blank_name(UNICODE_STRING& name) {
    if (name.Buffer && name.Length) {
        RtlZeroMemory(name.Buffer, name.Length);
    }
    name.Length = 0;
    name.MaximumLength = 0;
}

} // namespace

bool hide_module(HMODULE module) {
    if (!module) {
        return false;
    }

    PebLdrData* ldr = current_ldr();
    if (!ldr) {
        log::error("hide_module: PEB->Ldr unavailable");
        return false;
    }

    LIST_ENTRY* head = &ldr->InLoadOrderModuleList;
    for (LIST_ENTRY* cur = head->Flink; cur && cur != head; cur = cur->Flink) {
        auto* entry = CONTAINING_RECORD(cur, LdrDataTableEntry, InLoadOrderLinks);
        if (reinterpret_cast<HMODULE>(entry->DllBase) != module) {
            continue;
        }

        unlink(&entry->InLoadOrderLinks);
        unlink(&entry->InMemoryOrderLinks);
        unlink(&entry->InInitializationOrderLinks);
        blank_name(entry->BaseDllName);
        blank_name(entry->FullDllName);

        log::info("hid module %p (size=%lu) from the loader lists",
                  static_cast<void*>(module), entry->SizeOfImage);
        return true;
    }

    log::error("hide_module: %p is not in the load-order list", static_cast<void*>(module));
    return false;
}

} // namespace sin30::jvm
