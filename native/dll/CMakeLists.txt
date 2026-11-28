set(SIN30_PAYLOAD_JAR "${CMAKE_SOURCE_DIR}/sin30°.jar" CACHE FILEPATH "Jar embedded in the sin30 DLL")
set(JAR_SOURCE "${SIN30_PAYLOAD_JAR}")
set(JAR_PLAIN "${CMAKE_CURRENT_BINARY_DIR}/sin30°.jar.plain")
set(JAR_STAGED "${CMAKE_CURRENT_BINARY_DIR}/sin30°.jar")

# The jar embedded into the DLL is ChaCha20 ciphertext, so unpacking the DLL's
# resources no longer yields a readable, decompilable jar. jar_extract.cpp
# decrypts it in memory and only then writes the plain copy the JVM needs.
if(NOT EXISTS ${JAR_SOURCE})
    message(WARNING
        "sin30°.jar not found at ${JAR_SOURCE}; "
        "did you run the Gradle 'stageNativeJar' task first? "
        "The DLL will be built but the embedded jar resource will be empty.")
    file(WRITE ${JAR_STAGED} "")
else()
    add_custom_command(
        OUTPUT  "${JAR_STAGED}"
        COMMAND ${CMAKE_COMMAND} -E copy_if_different "${JAR_SOURCE}" "${JAR_PLAIN}"
        COMMAND Sin30PayloadCipher encrypt
                --in "${JAR_PLAIN}" --out "${JAR_STAGED}"
                --key "${SIN30_JAR_KEY}" --nonce "${SIN30_JAR_NONCE}"
        DEPENDS "${JAR_SOURCE}" Sin30PayloadCipher
        COMMENT "Encrypting sin30°.jar for the payload DLL"
        VERBATIM
    )
    add_custom_target(stage_jar_for_payload DEPENDS "${JAR_STAGED}")
endif()

# Runtime key material, generated so CMake stays the single source of truth.
set(GENERATED_DIR "${CMAKE_CURRENT_BINARY_DIR}/generated")
file(MAKE_DIRECTORY "${GENERATED_DIR}")
configure_file(src/jar_key.h.in "${GENERATED_DIR}/jar_key.h" @ONLY)

option(SIN30_JNIC_BRIDGE "Compile the in-memory JNIC image bridge into the payload (only when the JNIC stage runs)" OFF)

set(SIN30_SOURCES
    src/main.cpp
    src/agent.cpp
    src/jvm_attach.cpp
    src/module_hide.cpp
    src/jar_extract.cpp
    src/class_loader.cpp
    src/native_image.cpp
    src/jni_register.cpp
    src/instrument_shim.cpp
    src/diagnostics.cpp
    src/hwid/hardware_options.cpp
    src/hwid/hardware_bridge.cpp
    res/sin30°.rc
)

# src/native_image.cpp is always compiled: the payload maps the JVM's own
# instrument.dll from disk with it, so that file never enters the loader lists.

add_library(Sin30 SHARED ${SIN30_SOURCES})

# The encrypted jar has to exist before rc.exe assembles sin30°.rc.
if(TARGET stage_jar_for_payload)
    add_dependencies(Sin30 stage_jar_for_payload)
endif()

add_library(Sin30HardwareHooks STATIC
    ../third_party/minhook/src/buffer.c
    ../third_party/minhook/src/hook.c
    ../third_party/minhook/src/trampoline.c
    ../third_party/minhook/src/hde/hde64.c
)
target_include_directories(Sin30HardwareHooks PUBLIC ../third_party/minhook/include)
target_link_libraries(Sin30 PRIVATE Sin30HardwareHooks advapi32 iphlpapi ole32 oleaut32 setupapi uuid)

if(BUILD_TESTING)
    add_library(Sin30ImageHost SHARED tests/image_host.cpp src/native_image.cpp src/jni_register.cpp)
    target_include_directories(Sin30ImageHost PRIVATE ${CMAKE_CURRENT_SOURCE_DIR}/src)
    target_link_libraries(Sin30ImageHost PRIVATE Sin30HardwareHooks psapi)

    add_executable(Sin30ImageTests tests/NativeImageTests.cpp src/native_image.cpp)
    target_include_directories(Sin30ImageTests PRIVATE ${CMAKE_CURRENT_SOURCE_DIR}/src)
    add_test(NAME Sin30ImageTests
             COMMAND Sin30ImageTests "${CMAKE_SOURCE_DIR}/../../_probe/jnic-image.dll")
    set_tests_properties(Sin30ImageTests PROPERTIES TIMEOUT 60)

    add_executable(Sin30HardwareTests tests/HardwareBridgeTests.cpp src/hwid/hardware_options.cpp src/hwid/hardware_bridge.cpp)
    target_include_directories(Sin30HardwareTests PRIVATE src)
    target_link_libraries(Sin30HardwareTests PRIVATE Sin30HardwareHooks advapi32 iphlpapi ole32 oleaut32 setupapi uuid wbemuuid opengl32)
    add_test(NAME Sin30HardwareTests COMMAND Sin30HardwareTests)
    set_tests_properties(Sin30HardwareTests PROPERTIES TIMEOUT 90)

    # Module hiding: proves the loader-list unlink works and the image survives.
    add_executable(Sin30ModuleHideTests tests/ModuleHideTests.cpp src/module_hide.cpp src/diagnostics.cpp)
    target_include_directories(Sin30ModuleHideTests PRIVATE src)
    target_link_libraries(Sin30ModuleHideTests PRIVATE psapi)
    add_test(NAME Sin30ModuleHideTests COMMAND Sin30ModuleHideTests)
    set_tests_properties(Sin30ModuleHideTests PROPERTIES TIMEOUT 60)
endif()

target_include_directories(Sin30 PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/src
    ${CMAKE_CURRENT_SOURCE_DIR}/res
    ${GENERATED_DIR}
)

# rc.exe needs to find the encrypted sin30°.jar (staged into
# CMAKE_CURRENT_BINARY_DIR above) when assembling RCDATA from sin30°.rc.
set_source_files_properties(res/sin30°.rc PROPERTIES
    COMPILE_FLAGS "/I\"${CMAKE_CURRENT_BINARY_DIR}\""
    OBJECT_DEPENDS "${JAR_STAGED}"
)

target_compile_definitions(Sin30 PRIVATE
    SIN30_DLL_EXPORTS
)

# Diagnostic breadcrumb trail for the entry path; off unless a debugging build
# asks for it (-DSIN30_AGENT_BREADCRUMB=ON writes %TEMP%\sin30-entry-<pid>.txt).
option(SIN30_AGENT_BREADCRUMB "Record entry-path breadcrumbs from the payload DLL" OFF)
if(SIN30_AGENT_BREADCRUMB)
    target_compile_definitions(Sin30 PRIVATE SIN30_AGENT_BREADCRUMB=1)
endif()

if(SIN30_JNIC_BRIDGE)
    target_compile_definitions(Sin30 PRIVATE SIN30_JNIC_BRIDGE=1)
endif()

if(MSVC)
    # The injector loads this DLL with LoadLibraryW, so the Windows loader does
    # create the static-TLS slot MSVC's thread-safe function-local static guard
    # needs. The flag stays anyway: the payload must also survive tools that
    # still map the image by hand (no loader-created TLS), and the DLL keeps its
    # shared state in explicit globals/FLS.
    target_compile_options(Sin30 PRIVATE /Zc:threadSafeInit-)
endif()

if(DEFINED SIN30_BRIDGE_FQCN AND NOT SIN30_BRIDGE_FQCN STREQUAL "")
    target_compile_definitions(Sin30 PRIVATE OZ_BRIDGE_FQCN="${SIN30_BRIDGE_FQCN}")
endif()

set_target_properties(Sin30 PROPERTIES
    OUTPUT_NAME "sin30°"
    PREFIX ""
)

# We do not link jvm.dll: jvm.dll is already loaded in the host process when the
# DLL is injected, and JNI_GetCreatedJavaVMs is provided by it. We only need
# the JNI headers at compile time.
