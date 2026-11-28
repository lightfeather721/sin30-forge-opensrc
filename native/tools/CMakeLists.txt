# Build-time helpers. These are plain console tools that run during the build
# and never ship; they exist so encryption happens once, at pack time, with the
# same ChaCha20 code the runtime decryptors use.

add_executable(Sin30PayloadCipher payload_cipher/main.cpp)
target_include_directories(Sin30PayloadCipher PRIVATE ${CMAKE_SOURCE_DIR}/common)
set_target_properties(Sin30PayloadCipher PROPERTIES WIN32_EXECUTABLE OFF)
