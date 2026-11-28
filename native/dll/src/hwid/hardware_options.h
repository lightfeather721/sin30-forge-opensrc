#pragma once
#include "profile_store.h"
#include "hardware_profiles.h"
#include <vector>

namespace sin30::profiles {
struct Model {
    std::size_t id;
    std::wstring brand, family, label;
};
enum class ValueType { Text, Hex16, Guid, Mac, Threads, Bytes, Fingerprint };
struct Field {
    Component component;
    std::wstring key, label;
    ValueType type = ValueType::Text;
};
const std::vector<Model>& models(Component component);
const std::vector<Field>& fields();
std::wstring component_name(Component component);
std::wstring value(const Identity& identity, const std::wstring& key);
std::wstring normalize(const Field& field, std::wstring input);
std::size_t selection(const Identity& identity, Component component, std::size_t disk = 0);
void select(Identity& identity, Component component, std::size_t model, std::size_t disk = 0);
void validate(const Identity& identity);
bool compatible_board(const Identity& identity, std::size_t board);
hwid::HardwareProfile hardware(const Identity& identity);
std::wstring description(const Identity& identity, Component component, std::size_t disk = 0);
inline std::wstring disk_key(std::size_t disk, const wchar_t* key) { return L"disk." + std::to_wstring(disk) + L"." + key; }
} // namespace sin30::profiles
