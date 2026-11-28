// ============================================================================
// sin30 - in-process PE mapping for helper images (JNIC native image)
//
// The JNIC phase of the build turns a few hundred cold-path methods into native
// code and ships that code as a DLL payload inside the data file. Loading it
// with System.load() would drop a DLL into %TEMP% and leave a module entry in
// the process, so the payload maps the image straight from memory instead:
// sections, relocations, imports, exception table, TLS callbacks and DllMain,
// all inside the JVM process, with nothing written to disk.
// ============================================================================
#pragma once

#include <windows.h>

#include <cstddef>
#include <cstdint>
#include <string>

namespace sin30::image {

// Maps a PE32+ image from memory into this process. The mapping is intentionally
// invisible to the Windows loader, so it never appears in the module list and no
// file is created. `module` receives the image base on success.
bool load(const void* raw, std::size_t raw_size, HMODULE& module, std::wstring& error);

// Resolves one export by name in a mapping returned by load(). Returns nullptr
// for unknown names and for forwarder exports.
void* export_address(HMODULE module, const char* name);

}  // namespace sin30::image
