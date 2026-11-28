#ifndef SIN30_INSTRUMENT_SHIM_H
#define SIN30_INSTRUMENT_SHIM_H

#include <windows.h>

// Intercepts ntdll!LdrLoadDll and answers "instrument.dll" with the image the
// payload mapped by hand, so the JVM's own loadLibrary call never creates a
// loader module entry. Install it before the first reference to
// sun.instrument.InstrumentationImpl, because that class resolves its native
// library eagerly.
namespace sin30::instrument_shim {

bool install(HMODULE mapped_image);
bool installed();

}  // namespace sin30::instrument_shim

#endif  // SIN30_INSTRUMENT_SHIM_H
