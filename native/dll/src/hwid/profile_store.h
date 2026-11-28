#pragma once
#include <cstddef>
#include <cstdint>
#include <array>
#include <map>
#include <string>

namespace sin30::profiles {
inline constexpr std::size_t Automatic = static_cast<std::size_t>(-1);
enum class Component { Cpu, Gpu, Motherboard, Network, Storage, Bios, System };
struct Identity {
    std::uint64_t seed = 0;
    std::size_t model = 0;
    bool hwid_spoof_enabled = true;
    std::size_t cpu = Automatic, gpu = Automatic, board = Automatic, network = Automatic;
    std::array<std::size_t, 8> disks{{Automatic, Automatic, Automatic, Automatic, Automatic, Automatic, Automatic, Automatic}};
    std::map<std::wstring, std::wstring> values;
};
} // namespace sin30::profiles
