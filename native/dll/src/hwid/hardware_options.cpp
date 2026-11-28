#include "hardware_options.h"
#include <algorithm>
#include <cwctype>
#include <cerrno>
#include <stdexcept>

namespace sin30::profiles {
namespace {
using namespace hwid;
std::size_t cpu_index(const Identity& identity) { return identity.cpu == Automatic ? kProfiles.at(identity.model).cpuIndex : identity.cpu; }
int platform_family(std::size_t index) {
    const std::wstring cpu = kPlatforms.at(index).cpu;
    if (cpu.find(L"Ultra") != cpu.npos) return 0;
    if (cpu.find(L"Intel") != cpu.npos) {
        const auto generation = wcstoul(cpu.c_str() + cpu.find(L'-') + 1, nullptr, 10) / 1000;
        return generation >= 12 ? 1 : (generation >= 10 ? 4 : 5);
    }
    const auto model = cpu.find(L' ', cpu.find(L"Ryzen ") + 6) + 1;
    return wcstoul(cpu.c_str() + model, nullptr, 10) / 1000 >= 7 ? 2 : 3;
}
std::wstring board_family(std::size_t index) {
    switch (platform_family(index)) {
    case 0: return L"Intel LGA1851";
    case 1: return L"Intel LGA1700";
    case 2: return L"AMD AM5";
    case 3: return L"AMD AM4";
    case 4: return L"Intel LGA1200";
    default: return L"Intel LGA1151";
    }
}
bool hex(wchar_t c) { return (c >= L'0' && c <= L'9') || (c >= L'A' && c <= L'F'); }
}

std::wstring component_name(Component component) {
    switch (component) {
    case Component::Cpu: return L"CPU";
    case Component::Gpu: return L"GPU";
    case Component::Motherboard: return L"Motherboard";
    case Component::Network: return L"Network adapter";
    case Component::Storage: return L"Storage";
    case Component::Bios: return L"BIOS";
    default: return L"Device identity";
    }
}

const std::vector<Model>& models(Component component) {
    static const auto catalogs = [] {
        std::array<std::vector<Model>, 7> result;
        for (std::size_t index = 0; index < kPlatforms.size(); ++index) {
            const auto& platform = kPlatforms[index];
            const std::wstring cpu = platform.cpu;
            const bool amd = cpu.find(L"AMD") != cpu.npos;
            std::wstring family;
            if (amd) {
                const auto model = cpu.find(L' ', cpu.find(L"Ryzen ") + 6) + 1;
                const auto generation = wcstoul(cpu.c_str() + model, nullptr, 10) / 1000 * 1000;
                family = cpu.substr(4, model - 5) + L" / " + std::to_wstring(generation) + L" series";
            }
            else if (cpu.find(L"Ultra") != cpu.npos) family = L"Core Ultra";
            else {
                const auto dash = cpu.find(L'-');
                const auto generation = wcstoul(cpu.c_str() + dash + 1, nullptr, 10) / 1000;
                family = L"Core " + cpu.substr(dash - 2, 2) + L" / " + std::to_wstring(generation) + L"th gen";
            }
            result[0].push_back({index, amd ? L"AMD" : L"Intel", family, cpu});
            const std::wstring vendor = platform.boardVendor;
            const auto brand = vendor.find(L"ASUS") != vendor.npos ? L"ASUS" : (vendor.find(L"Gigabyte") != vendor.npos ? L"Gigabyte" : L"MSI");
            result[2].push_back({index, brand, board_family(index), platform.motherboard});
            const std::wstring nic = platform.nic;
            if (std::none_of(result[3].begin(), result[3].end(), [&](const Model& item) { return item.label == nic; })) {
                const auto nicBrand = nic.find(L"Intel") != nic.npos ? L"Intel" : (nic.find(L"Realtek") != nic.npos ? L"Realtek"
                    : (nic.find(L"MediaTek") != nic.npos ? L"MediaTek" : L"Marvell"));
                const bool wireless = nic.find(L"Wi-Fi") != nic.npos || nic.find(L"Wireless") != nic.npos;
                result[3].push_back({result[3].size(), nicBrand, wireless ? L"Wi-Fi" : L"Ethernet", nic});
            }
        }
        for (std::size_t index = 0; index < kGraphicsCards.size(); ++index) {
            const std::wstring gpu = kGraphicsCards[index];
            const bool nvidia = gpu.find(L"NVIDIA") != gpu.npos;
            const bool rtx = gpu.find(L"RTX ") != gpu.npos;
            const auto model = gpu.find(rtx ? L"RTX " : (nvidia ? L"GTX " : L"RX ")) + (nvidia ? 4 : 3);
            const auto number = wcstoul(gpu.c_str() + model, nullptr, 10);
            const auto family = nvidia ? (rtx ? L"GeForce RTX " + std::to_wstring(number / 1000 * 10)
                : L"GeForce GTX " + std::to_wstring(number < 1000 ? number / 100 * 100 : number / 100))
                : L"Radeon RX " + std::to_wstring(number < 1000 ? number / 100 * 100 : number / 1000 * 1000);
            result[1].push_back({index, nvidia ? L"NVIDIA" : L"AMD", family, gpu});
        }
        for (std::size_t index = 0; index < kStorageModels.size(); ++index) {
            const std::wstring disk = kStorageModels[index];
            const auto brand = disk.find(L"Samsung") == 0 ? L"Samsung" : (disk.find(L"WD") == 0 ? L"Western Digital"
                : (disk.find(L"SK hynix") == 0 ? L"SK hynix" : (disk.find(L"KINGSTON") == 0 ? L"Kingston"
                : (disk.find(L"Crucial") == 0 ? L"Crucial" : (disk.find(L"KIOXIA") == 0 ? L"KIOXIA"
                : (disk.find(L"CORSAIR") == 0 ? L"Corsair" : L"Solidigm"))))));
            result[4].push_back({index, brand, L"NVMe SSD", disk});
        }
        return result;
    }();
    return catalogs.at(static_cast<std::size_t>(component));
}

const std::vector<Field>& fields() {
    static const auto result = [] {
        std::vector<Field> list{
            {Component::Cpu, L"cpu.threads", L"Logical processors", ValueType::Threads},
            {Component::Cpu, L"cpu.processor_id", L"Processor ID", ValueType::Hex16},
            {Component::Cpu, L"cpu.serial", L"Serial number"},
            {Component::Gpu, L"gpu.pnp_id", L"PCI / PnP device ID"},
            {Component::Gpu, L"gpu.device_id", L"Device ID"},
            {Component::Gpu, L"gpu.driver", L"Driver version"},
            {Component::Motherboard, L"board.serial", L"Serial number"},
            {Component::Motherboard, L"board.revision", L"Revision"},
            {Component::Network, L"network.mac", L"MAC address", ValueType::Mac},
            {Component::Bios, L"bios.vendor", L"Manufacturer"},
            {Component::Bios, L"bios.name", L"Name"},
            {Component::Bios, L"bios.version", L"Version"},
            {Component::Bios, L"bios.date", L"Release date (WMI)"},
            {Component::Bios, L"bios.serial", L"Serial number"},
            {Component::System, L"system.machine_guid", L"Machine GUID", ValueType::Guid},
            {Component::System, L"system.uuid", L"System UUID", ValueType::Guid},
            {Component::System, L"system.profile_guid", L"Hardware profile GUID", ValueType::Guid},
            {Component::System, L"system.serial", L"System serial number"},
            {Component::System, L"system.product_id", L"Windows product ID"},
            {Component::System, L"system.computer_name", L"Computer name"},
            {Component::System, L"system.fingerprint", L"Device fingerprint", ValueType::Fingerprint}
        };
        for (std::size_t disk = 0; disk < 8; ++disk) {
            list.push_back({Component::Storage, disk_key(disk, L"serial"), L"Serial number"});
            list.push_back({Component::Storage, disk_key(disk, L"firmware"), L"Firmware revision"});
            list.push_back({Component::Storage, disk_key(disk, L"size"), L"Capacity (bytes)", ValueType::Bytes});
            list.push_back({Component::Storage, disk_key(disk, L"uuid"), L"Unique ID", ValueType::Guid});
        }
        return list;
    }();
    return result;
}

std::wstring value(const Identity& identity, const std::wstring& key) {
    const auto found = identity.values.find(key);
    return found == identity.values.end() ? std::wstring() : found->second;
}

std::wstring normalize(const Field& field, std::wstring input) {
    const auto first = input.find_first_not_of(L" \t");
    input = first == input.npos ? std::wstring() : input.substr(first, input.find_last_not_of(L" \t") - first + 1);
    if (input.empty()) return input;
    if (input.size() > 128 || std::any_of(input.begin(), input.end(), [](wchar_t c) { return c < 32 || c > 126 || c == L'[' || c == L']' || c == L'"'; }))
        throw std::runtime_error("Use up to 128 printable ASCII characters without quotes or brackets.");
    if (field.type == ValueType::Hex16 || field.type == ValueType::Guid || field.type == ValueType::Mac || field.type == ValueType::Fingerprint)
        std::transform(input.begin(), input.end(), input.begin(), [](wchar_t c) { return static_cast<wchar_t>(std::towupper(c)); });
    if (field.type == ValueType::Hex16 || field.type == ValueType::Fingerprint) {
        const std::size_t length = field.type == ValueType::Hex16 ? 16 : 128;
        if (input.size() != length || !std::all_of(input.begin(), input.end(), hex)) throw std::runtime_error("Enter the required number of hexadecimal digits.");
    } else if (field.type == ValueType::Guid) {
        if (input.size() == 38 && input.front() == L'{' && input.back() == L'}') input = input.substr(1, 36);
        if (input.size() != 36) throw std::runtime_error("Use a GUID in 8-4-4-4-12 hexadecimal format.");
        for (std::size_t index = 0; index < input.size(); ++index)
            if ((index == 8 || index == 13 || index == 18 || index == 23) ? input[index] != L'-' : !hex(input[index]))
                throw std::runtime_error("Use a GUID in 8-4-4-4-12 hexadecimal format.");
    } else if (field.type == ValueType::Mac) {
        input.erase(std::remove_if(input.begin(), input.end(), [](wchar_t c) { return c == L':' || c == L'-'; }), input.end());
        if (input.size() != 12 || !std::all_of(input.begin(), input.end(), hex) || ((wcstoul(input.substr(0, 2).c_str(), nullptr, 16) & 1) != 0)
                || input == L"000000000000") throw std::runtime_error("Enter a nonzero unicast MAC address (12 hexadecimal digits).");
    } else if (field.type == ValueType::Threads || field.type == ValueType::Bytes) {
        if (!std::all_of(input.begin(), input.end(), [](wchar_t c) { return c >= L'0' && c <= L'9'; })) throw std::runtime_error("Enter a positive whole number.");
        wchar_t* end = nullptr;
        errno = 0;
        const auto number = wcstoull(input.c_str(), &end, 10);
        if (errno || !number || (field.type == ValueType::Threads && number > 256)) throw std::runtime_error("Value is outside the allowed range.");
        input = std::to_wstring(number);
    }
    return input;
}

std::size_t selection(const Identity& identity, Component component, std::size_t disk) {
    switch (component) {
    case Component::Cpu: return identity.cpu;
    case Component::Gpu: return identity.gpu;
    case Component::Motherboard: return identity.board;
    case Component::Network: return identity.network;
    case Component::Storage: return identity.disks.at(disk);
    default: return Automatic;
    }
}

bool compatible_board(const Identity& identity, std::size_t board) {
    return board < hwid::kPlatforms.size() && platform_family(cpu_index(identity)) == platform_family(board);
}

void validate(const Identity& identity) {
    if (!identity.seed || identity.model >= hwid::kProfiles.size()) throw std::runtime_error("Invalid saved hardware profile.");
    for (const auto component : {Component::Cpu, Component::Gpu, Component::Motherboard, Component::Network, Component::Storage}) {
        for (std::size_t disk = 0; disk < (component == Component::Storage ? 8u : 1u); ++disk) {
            const auto id = selection(identity, component, disk);
            if (id != Automatic && id >= models(component).size()) throw std::runtime_error("A saved hardware model is unavailable.");
        }
    }
    if (identity.board != Automatic && !compatible_board(identity, identity.board)) throw std::runtime_error("The motherboard is incompatible with the CPU.");
    for (const auto& item : identity.values) {
        const auto field = std::find_if(fields().begin(), fields().end(), [&](const Field& current) { return current.key == item.first; });
        if (field == fields().end() || normalize(*field, item.second) != item.second) throw std::runtime_error("A saved hardware value is invalid.");
    }
}

void select(Identity& identity, Component component, std::size_t model, std::size_t disk) {
    if (model != Automatic && model >= models(component).size()) throw std::runtime_error("Select a valid hardware model.");
    switch (component) {
    case Component::Cpu:
        identity.cpu = model;
        if (identity.board != Automatic && !compatible_board(identity, identity.board)) identity.board = Automatic;
        break;
    case Component::Gpu: identity.gpu = model; break;
    case Component::Motherboard: identity.board = model; break;
    case Component::Network: identity.network = model; break;
    case Component::Storage: identity.disks.at(disk) = model; break;
    default: throw std::runtime_error("This category uses custom fields.");
    }
    validate(identity);
}

hwid::HardwareProfile hardware(const Identity& identity) {
    const auto cpu = cpu_index(identity);
    const auto& platform = hwid::kPlatforms.at(cpu);
    const auto board = identity.board == Automatic ? cpu : identity.board;
    const auto gpu = identity.gpu == Automatic ? hwid::kProfiles.at(identity.model).gpuIndex : identity.gpu;
    const auto* nic = identity.network == Automatic ? hwid::kProfiles.at(identity.model).nic : models(Component::Network).at(identity.network).label.c_str();
    const auto threads = value(identity, L"cpu.threads");
    return {platform.cpu, threads.empty() ? platform.logicalProcessors : static_cast<unsigned>(wcstoul(threads.c_str(), nullptr, 10)),
        hwid::kGraphicsCards.at(gpu), hwid::kPlatforms.at(board).motherboard, hwid::kPlatforms.at(board).boardVendor, nic, cpu, gpu};
}

std::wstring description(const Identity& identity, Component component, std::size_t disk) {
    const auto current = hardware(identity);
    switch (component) {
    case Component::Cpu: return current.cpu;
    case Component::Gpu: return current.gpu;
    case Component::Motherboard: return current.motherboard;
    case Component::Network: return current.nic;
    case Component::Storage: return identity.disks.at(disk) == Automatic ? L"Automatic" : models(component).at(identity.disks[disk]).label;
    default: return L"Custom fields";
    }
}
} // namespace sin30::profiles
