cmake_minimum_required(VERSION 3.20)
# CMP0091 NEW lets us drive the MSVC runtime via MSVC_RUNTIME_LIBRARY
# instead of patching CMAKE_CXX_FLAGS_*. CMake 3.15+ default, set
# explicitly so the build stays predictable across CMake versions.
cmake_policy(SET CMP0091 NEW)
project(Sin30Native LANGUAGES C CXX)
include(CTest)

set(SIN30_TARGET_VERSION "1.20.1" CACHE STRING "Minecraft version accepted by this injector")
set(SIN30_TARGET_LOADER "Forge" CACHE STRING "Minecraft mod loader accepted by this client")
set(SIN30_MIN_JAVA "17" CACHE STRING "Minimum Java major version for the embedded payload")
option(SIN30_OVERLAY_STATUS "Confirm injection using the overlay's per-process render status" OFF)
add_compile_definitions(
    SIN30_TARGET_VERSION="${SIN30_TARGET_VERSION}"
    SIN30_TARGET_LOADER="${SIN30_TARGET_LOADER}"
    SIN30_MIN_JAVA=${SIN30_MIN_JAVA}
    SIN30_OVERLAY_STATUS=$<BOOL:${SIN30_OVERLAY_STATUS}>
)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

# Statically link the MSVC C/C++ runtime into the injected DLL. This matters
# most for the DLL: our manual mapper resolves
# import addresses locally and assumes the imported DLL has the same base
# in both processes - true for kernel32/user32/ntdll (KnownDLLs) but NOT
# for vcruntime140/ucrtbase, so the mapped DLL would otherwise call CRT
# functions through wild pointers and crash the target Java process. /MT
# eliminates those imports entirely.
if(NOT DEFINED CMAKE_MSVC_RUNTIME_LIBRARY)
    set(CMAKE_MSVC_RUNTIME_LIBRARY "MultiThreaded$<$<CONFIG:Debug>:Debug>")
endif()

if(NOT DEFINED ENV{JAVA_HOME})
    message(FATAL_ERROR "JAVA_HOME must be set so we can locate jni.h / jvmti.h")
endif()

set(JDK_INCLUDE "$ENV{JAVA_HOME}/include")
include_directories(${JDK_INCLUDE} ${JDK_INCLUDE}/win32)

if(NOT WIN32)
    message(FATAL_ERROR "Sin30 native build only supports Windows")
endif()

add_compile_definitions(
    UNICODE
    _UNICODE
    WIN32_LEAN_AND_MEAN
    NOMINMAX
)

if(MSVC)
    # /MP enables cl.exe-level multi-process compilation: every translation
    # unit inside a single vcxproj compiles in parallel. Without it, MSBuild
    # only parallelises *across* projects (the -j N forwarded by
    # `cmake --build --parallel` controls that), so a single project with
    # a dozen .cpp files would still compile serially.
    add_compile_options(/W3 /permissive- /utf-8 /EHsc /MP)
endif()

# Shared header-only helpers (ChaCha20 for the encrypted payload artefacts).
include_directories(${CMAKE_CURRENT_SOURCE_DIR}/common)

# ---------------------------------------------------------------------------
# Payload encryption keys.
#
# The payload DLL (embedded in the injector EXE) and the payload JAR (embedded
# in that DLL) are ChaCha20-encrypted at build time, so a plain FindResourceW
# dump no longer yields a runnable PE / readable JAR. The keys live here and
# are generated into headers, so CMake is the single source of truth: change a
# key here and both the packer and the runtime decryptors follow.
#
# Rotating the keys only needs a rebuild - there is nothing to distribute.
# ---------------------------------------------------------------------------
set(SIN30_PAYLOAD_KEY "2510809e7a2bff7486b47465a9889c813d6e00cd43a89e692714801e5304e583"
    CACHE STRING "ChaCha20 key (64 hex chars) for the embedded payload DLL")
set(SIN30_PAYLOAD_NONCE "69cef1c129efe48b41f9b22c"
    CACHE STRING "ChaCha20 nonce (24 hex chars) for the embedded payload DLL")
set(SIN30_JAR_KEY "de9fae52b76d5174083cd1b630ed3a10bbecef45a0597ca3ac3c39b55e415fb9"
    CACHE STRING "ChaCha20 key (64 hex chars) for the embedded payload JAR")
set(SIN30_JAR_NONCE "c1e1b0a3ec9dcdd363dd1f81"
    CACHE STRING "ChaCha20 nonce (24 hex chars) for the embedded payload JAR")

# Turn a hex string into a C array initialiser: "a1b2" -> "0xa1, 0xb2, ".
function(sin30_hex_bytes out hex)
    string(REGEX REPLACE "([0-9a-fA-F][0-9a-fA-F])" "0x\\1, " formatted "${hex}")
    set(${out} "${formatted}" PARENT_SCOPE)
endfunction()

sin30_hex_bytes(SIN30_PAYLOAD_KEY_BYTES "${SIN30_PAYLOAD_KEY}")
sin30_hex_bytes(SIN30_PAYLOAD_NONCE_BYTES "${SIN30_PAYLOAD_NONCE}")
sin30_hex_bytes(SIN30_JAR_KEY_BYTES "${SIN30_JAR_KEY}")
sin30_hex_bytes(SIN30_JAR_NONCE_BYTES "${SIN30_JAR_NONCE}")

# Publish the key material so Verify-Artifacts.ps1 can prove the embedded blobs
# decrypt back to the shipped artefacts (build-tree local, never shipped).
file(WRITE "${CMAKE_BINARY_DIR}/cipher-keys.json"
"{
  \"payload\": { \"key\": \"${SIN30_PAYLOAD_KEY}\", \"nonce\": \"${SIN30_PAYLOAD_NONCE}\" },
  \"jar\": { \"key\": \"${SIN30_JAR_KEY}\", \"nonce\": \"${SIN30_JAR_NONCE}\" }
}
")


# Build-time tooling: encrypts the payload DLL and the payload JAR before they
# are embedded as RCDATA resources.
add_subdirectory(tools)

# This tree ships the payload side only: the injectable DLL (with the payload JAR
# embedded as an encrypted RCDATA blob). The GUI injector lives in its own
# project, so there is no loader sub-project to configure here.
add_subdirectory(dll)
