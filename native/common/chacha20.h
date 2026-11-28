// ChaCha20 (RFC 8439) keystream XOR, shared by the build-time encryptor and
// the runtime decryptors. Header-only so the loader, the payload DLL and the
// cipher tool all run byte-identical code.
//
// Why ChaCha20 instead of AES: no new import (no bcrypt.dll in the loader's
// import table, which would itself be a fingerprint), ~90 lines, constant
// time, and small enough that VMProtect can virtualise the whole routine.
#pragma once

#include <cstddef>
#include <cstdint>
#include <cstring>

// Quarter round: a += b; d ^= a; d <<<= 16; c += d; b ^= c; b <<<= 12;
//               a += b; d ^= a; d <<<= 8;  c += d; b ^= c; b <<<= 7;
//
// Defined at file scope (a macro cannot be namespace-qualified) and using a
// fully qualified rotate so it expands correctly wherever it is invoked.
#define SIN30_CHACHA_QR(a, b, c, d)                              \
    do {                                                        \
        a += b; d ^= a; d = ::sin30::crypto::detail::rotl32(d, 16); \
        c += d; b ^= c; b = ::sin30::crypto::detail::rotl32(b, 12); \
        a += b; d ^= a; d = ::sin30::crypto::detail::rotl32(d, 8); \
        c += d; b ^= c; b = ::sin30::crypto::detail::rotl32(b, 7); \
    } while (0)

namespace sin30::crypto {

namespace detail {

inline std::uint32_t rotl32(std::uint32_t value, int count) {
    return (value << count) | (value >> (32 - count));
}

} // namespace detail

// One 64-byte keystream block from a full 16-word state (counter already set).
inline void chacha20_block(const std::uint32_t state[16], unsigned char out[64]) {
    std::uint32_t x[16];
    std::memcpy(x, state, sizeof x);
    for (int round = 0; round < 10; ++round) {
        SIN30_CHACHA_QR(x[0], x[4], x[8], x[12]);
        SIN30_CHACHA_QR(x[1], x[5], x[9], x[13]);
        SIN30_CHACHA_QR(x[2], x[6], x[10], x[14]);
        SIN30_CHACHA_QR(x[3], x[7], x[11], x[15]);
        SIN30_CHACHA_QR(x[0], x[5], x[10], x[15]);
        SIN30_CHACHA_QR(x[1], x[6], x[11], x[12]);
        SIN30_CHACHA_QR(x[2], x[7], x[8], x[13]);
        SIN30_CHACHA_QR(x[3], x[4], x[9], x[14]);
    }
    for (int i = 0; i < 16; ++i) {
        const std::uint32_t value = x[i] + state[i];
        out[i * 4 + 0] = static_cast<unsigned char>(value);
        out[i * 4 + 1] = static_cast<unsigned char>(value >> 8);
        out[i * 4 + 2] = static_cast<unsigned char>(value >> 16);
        out[i * 4 + 3] = static_cast<unsigned char>(value >> 24);
    }
}

// XOR `size` bytes of `data` with the keystream starting at `counter`.
// Encryption and decryption are the same operation.
inline void chacha20_xor(const unsigned char key[32], const unsigned char nonce[12],
                         std::uint32_t counter, unsigned char* data, std::size_t size) {
    std::uint32_t state[16];
    state[0] = 0x61707865u; // "expa"
    state[1] = 0x3320646eu; // "nd 3"
    state[2] = 0x79622d32u; // "2-by"
    state[3] = 0x6b206574u; // "te k"
    for (int i = 0; i < 8; ++i) {
        state[4 + i] = static_cast<std::uint32_t>(key[i * 4 + 0]) |
                       (static_cast<std::uint32_t>(key[i * 4 + 1]) << 8) |
                       (static_cast<std::uint32_t>(key[i * 4 + 2]) << 16) |
                       (static_cast<std::uint32_t>(key[i * 4 + 3]) << 24);
    }
    state[12] = counter;
    for (int i = 0; i < 3; ++i) {
        state[13 + i] = static_cast<std::uint32_t>(nonce[i * 4 + 0]) |
                        (static_cast<std::uint32_t>(nonce[i * 4 + 1]) << 8) |
                        (static_cast<std::uint32_t>(nonce[i * 4 + 2]) << 16) |
                        (static_cast<std::uint32_t>(nonce[i * 4 + 3]) << 24);
    }

    unsigned char keystream[64];
    std::size_t offset = 0;
    while (offset < size) {
        chacha20_block(state, keystream);
        ++state[12];
        const std::size_t chunk = (size - offset < 64) ? (size - offset) : 64;
        for (std::size_t i = 0; i < chunk; ++i) {
            data[offset + i] ^= keystream[i];
        }
        offset += chunk;
    }
    std::memset(keystream, 0, sizeof keystream);
}

// Small helper: decrypt `cipher` into `out` while checking the plaintext
// starts with `magic` (2 bytes, e.g. "MZ" / "PK"). Returns false on a short
// or undecryptable buffer.
inline bool chacha20_decrypt_with_magic(const unsigned char key[32], const unsigned char nonce[12],
                                        std::uint32_t counter, const unsigned char* cipher,
                                        std::size_t size, unsigned char* out,
                                        const char magic[2]) {
    if (!cipher || !out || size < 2) return false;
    std::memcpy(out, cipher, size);
    chacha20_xor(key, nonce, counter, out, size);
    const bool ok = out[0] == static_cast<unsigned char>(magic[0]) &&
                    out[1] == static_cast<unsigned char>(magic[1]);
    if (!ok) {
        // Never leave partially decrypted bytes around on failure.
        std::memset(out, 0, size);
    }
    return ok;
}

} // namespace sin30::crypto
