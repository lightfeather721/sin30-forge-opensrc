#pragma once

#include <windows.h>

namespace sin30::jvm {

// Remove a loaded module from the Windows loader's bookkeeping so that module
// enumerations stop reporting it.
//
// The loader keeps three intrusive lists (load order, memory order,
// initialization order) plus a hash table of loaded modules. Everything that
// draws a "module list" - K32EnumProcessModules, CreateToolhelp32Snapshot,
// debugging/WMI walkers, Process Hacker, cheat scanners - reads those lists, so
// an unlinked module is invisible while its image stays mapped, executable and
// fully functional.
//
// The two UNICODE_STRING names are blanked as well: the loader hash buckets
// still hold the entry, and LdrpFindLoadedDll compares the case-folded
// BaseDllName, so an empty name makes GetModuleHandleW(L"name") return NULL
// instead of a stale base address.
//
// Must be called after the module finished its own DllMain/JNI_OnLoad work; the
// module must stay loaded for the lifetime of the process (never FreeLibrary).
// Returns false when the entry was not found in the load-order list.
bool hide_module(HMODULE module);

} // namespace sin30::jvm
