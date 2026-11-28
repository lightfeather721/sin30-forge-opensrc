// Build-time helper: encrypts the payload artefacts that get embedded as
// RCDATA resources, and verifies / reverses that encryption for the build
// verification pass.
//
//   Sin30PayloadCipher encrypt --in plain.dll --out cipher.dll --key <64 hex> --nonce <24 hex>
//   Sin30PayloadCipher decrypt --in cipher.dll --out plain.dll --key <64 hex> --nonce <24 hex>
//   Sin30PayloadCipher verify  --plain plain.dll --cipher cipher.dll --key <64 hex> --nonce <24 hex>
//
// Exit codes: 0 ok, 2 usage, 3 io, 4 verify mismatch.
#include "chacha20.h"

#include <cstdio>
#include <cstring>
#include <string>
#include <vector>

namespace {

int usage() {
    std::fprintf(stderr,
                 "usage:\n"
                 "  Sin30PayloadCipher encrypt --in <plain> --out <cipher> --key <64 hex> --nonce <24 hex>\n"
                 "  Sin30PayloadCipher decrypt --in <cipher> --out <plain> --key <64 hex> --nonce <24 hex>\n"
                 "  Sin30PayloadCipher verify  --plain <plain> --cipher <cipher> --key <64 hex> --nonce <24 hex>\n");
    return 2;
}

bool parse_hex(const std::string& text, unsigned char* out, std::size_t want) {
    if (text.size() != want * 2) return false;
    for (std::size_t i = 0; i < want; ++i) {
        auto nibble = [](char c) -> int {
            if (c >= '0' && c <= '9') return c - '0';
            if (c >= 'a' && c <= 'f') return c - 'a' + 10;
            if (c >= 'A' && c <= 'F') return c - 'A' + 10;
            return -1;
        };
        const int hi = nibble(text[i * 2]);
        const int lo = nibble(text[i * 2 + 1]);
        if (hi < 0 || lo < 0) return false;
        out[i] = static_cast<unsigned char>((hi << 4) | lo);
    }
    return true;
}

bool read_file(const std::string& path, std::vector<unsigned char>& out) {
    std::FILE* file = std::fopen(path.c_str(), "rb");
    if (!file) {
        std::fprintf(stderr, "cannot open %s\n", path.c_str());
        return false;
    }
    std::fseek(file, 0, SEEK_END);
    const long size = std::ftell(file);
    std::fseek(file, 0, SEEK_SET);
    if (size < 0) {
        std::fclose(file);
        return false;
    }
    out.resize(static_cast<std::size_t>(size));
    const std::size_t read = out.empty() ? 0 : std::fread(out.data(), 1, out.size(), file);
    std::fclose(file);
    if (read != out.size()) {
        std::fprintf(stderr, "short read on %s\n", path.c_str());
        return false;
    }
    return true;
}

bool write_file(const std::string& path, const unsigned char* data, std::size_t size) {
    std::FILE* file = std::fopen(path.c_str(), "wb");
    if (!file) {
        std::fprintf(stderr, "cannot create %s\n", path.c_str());
        return false;
    }
    const std::size_t written = size == 0 ? 0 : std::fwrite(data, 1, size, file);
    std::fclose(file);
    if (written != size) {
        std::fprintf(stderr, "short write on %s\n", path.c_str());
        return false;
    }
    return true;
}

} // namespace

int main(int argc, char** argv) {
    if (argc < 2) return usage();
    const std::string mode = argv[1];

    std::string in_path, out_path, plain_path, cipher_path, key_hex, nonce_hex;
    for (int i = 2; i + 1 < argc; i += 2) {
        const std::string flag = argv[i];
        const std::string value = argv[i + 1];
        if (flag == "--in") in_path = value;
        else if (flag == "--out") out_path = value;
        else if (flag == "--plain") plain_path = value;
        else if (flag == "--cipher") cipher_path = value;
        else if (flag == "--key") key_hex = value;
        else if (flag == "--nonce") nonce_hex = value;
        else return usage();
    }

    unsigned char key[32];
    unsigned char nonce[12];
    if (!parse_hex(key_hex, key, 32) || !parse_hex(nonce_hex, nonce, 12)) {
        std::fprintf(stderr, "key must be 64 hex chars, nonce 24 hex chars\n");
        return usage();
    }

    if (mode == "encrypt") {
        if (in_path.empty() || out_path.empty()) return usage();
        std::vector<unsigned char> buffer;
        if (!read_file(in_path, buffer)) return 3;
        sin30::crypto::chacha20_xor(key, nonce, 1, buffer.data(), buffer.size());
        if (!write_file(out_path, buffer.data(), buffer.size())) return 3;
        // Round-trip check so a broken build fails here, not in the game.
        sin30::crypto::chacha20_xor(key, nonce, 1, buffer.data(), buffer.size());
        std::vector<unsigned char> original;
        if (!read_file(in_path, original)) return 3;
        if (original != buffer) {
            std::fprintf(stderr, "round-trip mismatch on %s\n", in_path.c_str());
            return 4;
        }
        std::printf("encrypted %s -> %s (%zu bytes, round-trip ok)\n", in_path.c_str(),
                    out_path.c_str(), original.size());
        return 0;
    }

    if (mode == "decrypt") {
        if (in_path.empty() || out_path.empty()) return usage();
        std::vector<unsigned char> buffer;
        if (!read_file(in_path, buffer)) return 3;
        sin30::crypto::chacha20_xor(key, nonce, 1, buffer.data(), buffer.size());
        if (!write_file(out_path, buffer.data(), buffer.size())) return 3;
        std::printf("decrypted %s -> %s (%zu bytes)\n", in_path.c_str(), out_path.c_str(),
                    buffer.size());
        return 0;
    }

    if (mode == "verify") {
        if (plain_path.empty() || cipher_path.empty()) return usage();
        std::vector<unsigned char> plain;
        std::vector<unsigned char> cipher;
        if (!read_file(plain_path, plain) || !read_file(cipher_path, cipher)) return 3;
        if (plain.size() != cipher.size()) {
            std::fprintf(stderr, "size mismatch: plain %zu vs cipher %zu\n", plain.size(), cipher.size());
            return 4;
        }
        sin30::crypto::chacha20_xor(key, nonce, 1, cipher.data(), cipher.size());
        if (cipher != plain) {
            std::fprintf(stderr, "ciphertext does not decrypt to %s\n", plain_path.c_str());
            return 4;
        }
        std::printf("verified %s decrypts to %s (%zu bytes)\n", cipher_path.c_str(),
                    plain_path.c_str(), plain.size());
        return 0;
    }

    return usage();
}
