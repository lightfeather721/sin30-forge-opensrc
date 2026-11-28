// ============================================================================
// sin30 - bind a hand-mapped JNI library's exports to a Java class
//
// The Windows loader resolves JNI symbols through LdrGetProcedureAddress, which
// only works for modules the loader itself owns. An image we map by hand is not
// one of them, so GetProcAddress() on it fails - and the JVM then tries to load
// its own copy of the library to find the symbol, which is exactly the module
// entry a manual mapping is supposed to avoid.
//
// RegisterNatives() takes function pointers directly, so binding the exports
// ourselves keeps the image unlisted and still gives the Java class working
// natives. Signatures are read from the live class, not hard-coded, so the code
// survives a JDK that adds or reshapes a native method.
// ============================================================================
#pragma once

#include <jni.h>

#include <windows.h>

#include <string>

namespace sin30::jni {

// Registers every native method of `owner` whose implementation is exported by
// `image` under `symbol_prefix` + method name. Returns how many were bound;
// methods without a matching export are skipped. `error` is only set when
// RegisterNatives itself rejects the table.
std::size_t register_exported_natives(JNIEnv* env, jclass owner, HMODULE image,
                                      const char* symbol_prefix, std::string& error);

}  // namespace sin30::jni
