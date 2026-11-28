// Hardware query interception adapted from sin30-hwid-tui. Module-owned,
// dynamically configured; contains no launcher, registry-write or proxy setup.
#include "hardware_bridge.h"
#include "hardware_options.h"
#include <winsock2.h>
#include <ws2ipdef.h>
#include <windows.h>
#include <iptypes.h>
#include <iphlpapi.h>
#include <setupapi.h>
#include <netioapi.h>
#include <objbase.h>
#include <oleauto.h>
#include <MinHook.h>
#include <algorithm>
#include <atomic>
#include <array>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <cwctype>
#include <cwchar>
#include <mutex>
#include <unordered_map>
#include <string>
#include <vector>
#include <memory>
#include <new>
#include <sstream>
#include <map>
#include <set>
#include <stdexcept>

namespace sin30::hwid {
namespace {
struct State {
    profiles::Identity identity;
    HardwareProfile hardware{};
};
std::shared_ptr<const State> current = std::make_shared<const State>();

// The DLL is also loaded by the project's manual mapper.  A C++
// thread_local object creates a PE TLS directory; a manual mapper that only
// copies sections and calls the entry point does not ask the Windows loader to
// allocate that TLS slot for every existing/future thread.  Use a dynamically
// allocated FLS slot instead.  FLS has the same per-thread lifetime semantics
// without adding static TLS metadata to the image.
DWORD active_fls_index = FLS_OUT_OF_INDEXES;
std::once_flag active_fls_once;

void CALLBACK destroy_active(void* value) {
    delete static_cast<std::shared_ptr<const State>*>(value);
}

DWORD active_fls() noexcept {
    std::call_once(active_fls_once, [] {
        active_fls_index = FlsAlloc(&destroy_active);
    });
    return active_fls_index;
}

std::shared_ptr<const State>* active_slot() noexcept {
    const DWORD index = active_fls();
    if (index == FLS_OUT_OF_INDEXES) return nullptr;
    return static_cast<std::shared_ptr<const State>*>(FlsGetValue(index));
}

std::shared_ptr<const State>& active_ref() noexcept {
    static std::shared_ptr<const State> empty;
    auto* slot = active_slot();
    return slot ? *slot : empty;
}

struct ProfileView {
    std::shared_ptr<const State>* slot = nullptr;
    bool owner = false;

    ProfileView() {
        slot = active_slot();
        if (!slot) {
            const DWORD index = active_fls();
            if (index != FLS_OUT_OF_INDEXES) {
                slot = new (std::nothrow) std::shared_ptr<const State>();
                if (slot) {
                    if (!FlsSetValue(index, slot)) {
                        delete slot;
                        slot = nullptr;
                    }
                }
            }
        }
        owner = slot && !*slot;
        if (owner) *slot = std::atomic_load(&current);
    }

    ~ProfileView() {
        if (owner && slot) slot->reset();
    }

    bool enabled() const {
        return slot && *slot && (*slot)->identity.seed &&
               (*slot)->identity.hwid_spoof_enabled;
    }
};
#define g_identity (active_ref()->identity)
#define g_profile (&active_ref()->hardware)
#define g_seed (active_ref()->identity.seed)
std::wstring configured(const std::wstring& key, const std::wstring& fallback = {}) {
    const auto custom = profiles::value(g_identity, key);
    return custom.empty() ? fallback : custom;
}
void appendLog(const std::wstring& message) { OutputDebugStringW(message.c_str()); }
using GetSystemFirmwareTableFn = UINT(WINAPI*)(DWORD, DWORD, PVOID, DWORD);
using GetVolumeInformationWFn = BOOL(WINAPI*)(LPCWSTR, LPWSTR, DWORD, LPDWORD,
                                              LPDWORD, LPDWORD, LPWSTR, DWORD);
using GetVolumeInformationAFn = BOOL(WINAPI*)(LPCSTR, LPSTR, DWORD, LPDWORD,
                                              LPDWORD, LPDWORD, LPSTR, DWORD);
using GetAdaptersAddressesFn = ULONG(WINAPI*)(ULONG, ULONG, PVOID,
                                              PIP_ADAPTER_ADDRESSES_LH, PULONG);
using GetAdaptersInfoFn = ULONG(WINAPI*)(PIP_ADAPTER_INFO, PULONG);
using SetupDiGetDeviceInstanceIdWFn = BOOL(WINAPI*)(HDEVINFO,
    PSP_DEVINFO_DATA, PWSTR, DWORD, PDWORD);
using RegQueryValueExWFn = LSTATUS(WINAPI*)(HKEY, LPCWSTR, LPDWORD, LPDWORD,
                                            LPBYTE, LPDWORD);
using RegQueryValueExAFn = LSTATUS(WINAPI*)(HKEY, LPCSTR, LPDWORD, LPDWORD,
                                            LPBYTE, LPDWORD);
using GetComputerNameWFn = BOOL(WINAPI*)(LPWSTR, LPDWORD);
using GetComputerNameAFn = BOOL(WINAPI*)(LPSTR, LPDWORD);
using GetComputerNameExWFn = BOOL(WINAPI*)(COMPUTER_NAME_FORMAT, LPWSTR, LPDWORD);
using GetComputerNameExAFn = BOOL(WINAPI*)(COMPUTER_NAME_FORMAT, LPSTR, LPDWORD);
using GetCurrentHwProfileWFn = BOOL(WINAPI*)(LPHW_PROFILE_INFOW);
using GetCurrentHwProfileAFn = BOOL(WINAPI*)(LPHW_PROFILE_INFOA);
using GetProcAddressFn = FARPROC(WINAPI*)(HMODULE, LPCSTR);
using GetIfEntry2Fn = NETIO_STATUS(WINAPI*)(PMIB_IF_ROW2);
using GetIfTable2Fn = NETIO_STATUS(WINAPI*)(PMIB_IF_TABLE2*);
using CoCreateInstanceFn = HRESULT(WINAPI*)(REFCLSID, LPUNKNOWN, DWORD,
                                            REFIID, LPVOID*);
using WbemConnectServerFn = HRESULT(STDMETHODCALLTYPE*)(void*, BSTR, BSTR, BSTR,
    BSTR, LONG, BSTR, void*, void**);
using WbemExecQueryFn = HRESULT(STDMETHODCALLTYPE*)(void*, BSTR, BSTR, LONG,
    void*, void**);
using WbemNextFn = HRESULT(STDMETHODCALLTYPE*)(void*, LONG, ULONG, void**,
                                               ULONG*);
using WbemGetFn = HRESULT(STDMETHODCALLTYPE*)(void*, LPCWSTR, LONG, VARIANT*,
                                              LONG*, LONG*);

GetSystemFirmwareTableFn pGetSystemFirmwareTable = nullptr;
GetVolumeInformationWFn pGetVolumeInformationW = nullptr;
GetVolumeInformationAFn pGetVolumeInformationA = nullptr;
GetAdaptersAddressesFn pGetAdaptersAddresses = nullptr;
GetAdaptersInfoFn pGetAdaptersInfo = nullptr;
SetupDiGetDeviceInstanceIdWFn pSetupDiGetDeviceInstanceIdW = nullptr;
RegQueryValueExWFn pRegQueryValueExW = nullptr;
RegQueryValueExAFn pRegQueryValueExA = nullptr;
GetComputerNameWFn pGetComputerNameW = nullptr;
GetComputerNameAFn pGetComputerNameA = nullptr;
GetComputerNameExWFn pGetComputerNameExW = nullptr;
GetComputerNameExAFn pGetComputerNameExA = nullptr;
GetCurrentHwProfileWFn pGetCurrentHwProfileW = nullptr;
GetCurrentHwProfileAFn pGetCurrentHwProfileA = nullptr;
GetProcAddressFn pGetProcAddress = nullptr;
GetIfEntry2Fn pGetIfEntry2 = nullptr;
GetIfTable2Fn pGetIfTable2 = nullptr;
CoCreateInstanceFn pCoCreateInstance = nullptr;
using GlGetStringFn = const unsigned char*(WINAPI*)(unsigned int);
GlGetStringFn pGlGetString = nullptr;
std::vector<void*> ownedHooks;
std::string toAnsi(const std::wstring& value);

const unsigned char* WINAPI hookedGlGetString(unsigned int name) {
    ProfileView view;
    const auto* original = pGlGetString(name);
    if (!view.enabled() || !original || (name != 0x1F00 && name != 0x1F01)) return original;
    std::string text = name == 0x1F01 ? toAnsi(g_profile->gpu)
        : (wcsstr(g_profile->gpu, L"NVIDIA") ? "NVIDIA Corporation" : "ATI Technologies Inc.");
    if (name == 0x1F01 && wcsstr(g_profile->gpu, L"NVIDIA")) text += "/PCIe/SSE2";
    // OpenGL callers retain these pointers; intern strings across profile changes.
    static std::mutex stringsMutex;
    static std::set<std::string> strings;
    std::lock_guard<std::mutex> lock(stringsMutex);
    return reinterpret_cast<const unsigned char*>(strings.insert(std::move(text)).first->c_str());
}
WbemConnectServerFn pWbemConnectServer = nullptr;
WbemExecQueryFn pWbemExecQuery = nullptr;
WbemNextFn pWbemNext = nullptr;
WbemGetFn pWbemGet = nullptr;
std::atomic_bool g_loggedCpuRegistry{false};
std::atomic_bool g_loggedWmiCpu{false};
std::atomic_bool g_loggedWmiGpu{false};
std::atomic_bool g_loggedWmiBios{false};
std::atomic_bool g_loggedWmiDisk{false};
std::atomic_bool g_loggedMac{false};
std::recursive_mutex g_wmiMutex;

struct WmiObjectContext {
    std::wstring query;
    ULONG index = 0;
};

struct WmiEnumeratorContext {
    std::wstring query;
    ULONG nextIndex = 0;
};

std::unordered_map<void*, WmiEnumeratorContext> g_wmiEnumerators;
std::unordered_map<void*, WmiObjectContext> g_wmiObjects;

void appendLog(const std::wstring& message);

std::uint64_t mix(std::uint64_t value) {
    value += 0x9E3779B97F4A7C15ull;
    value = (value ^ (value >> 30)) * 0xBF58476D1CE4E5B9ull;
    value = (value ^ (value >> 27)) * 0x94D049BB133111EBull;
    return value ^ (value >> 31);
}

std::wstring toWide(const std::string& value) {
    if (value.empty()) return {};
    const int count = MultiByteToWideChar(CP_UTF8, 0, value.data(),
                                           static_cast<int>(value.size()),
                                           nullptr, 0);
    std::wstring out(static_cast<size_t>(count), L'\0');
    MultiByteToWideChar(CP_UTF8, 0, value.data(),
                        static_cast<int>(value.size()), out.data(), count);
    return out;
}

std::string toAnsi(const std::wstring& value) {
    if (value.empty()) return {};
    const int count = WideCharToMultiByte(CP_ACP, 0, value.data(),
                                          static_cast<int>(value.size()),
                                          nullptr, 0, nullptr, nullptr);
    std::string out(static_cast<size_t>(count), '\0');
    WideCharToMultiByte(CP_ACP, 0, value.data(),
                        static_cast<int>(value.size()), out.data(), count,
                        nullptr, nullptr);
    return out;
}

std::wstring machineGuid() {
    const auto custom = configured(L"system.machine_guid");
    if (!custom.empty()) return custom;
    const auto a = mix(g_seed ^ 0x174F23A5ull);
    const auto b = mix(g_seed ^ 0x8B39C107ull);
    wchar_t text[64]{};
    swprintf_s(text, L"%08X-%04X-%04X-%04X-%04X%08X",
        static_cast<unsigned>(a >> 32),
        static_cast<unsigned>((a >> 16) & 0xFFFF),
        static_cast<unsigned>(a & 0xFFFF),
        static_cast<unsigned>(b >> 48),
        static_cast<unsigned>((b >> 32) & 0xFFFF),
        static_cast<unsigned>(b));
    return text;
}

std::wstring productId() {
    const auto custom = configured(L"system.product_id");
    if (!custom.empty()) return custom;
    const auto value = mix(g_seed ^ 0x612D1139ull);
    wchar_t text[32]{};
    swprintf_s(text, L"%05u-%05u-%05u-%05u",
        static_cast<unsigned>(value % 100000),
        static_cast<unsigned>((value >> 12) % 100000),
        static_cast<unsigned>((value >> 24) % 100000),
        static_cast<unsigned>((value >> 36) % 100000));
    return text;
}

std::wstring computerName() {
    const auto custom = configured(L"system.computer_name");
    if (!custom.empty()) return custom;
    const auto value = mix(g_seed ^ 0xD35B09A7ull);
    wchar_t text[24]{};
    swprintf_s(text, L"DESKTOP-%07llX",
               static_cast<unsigned long long>(value & 0x0FFFFFFFull));
    return text;
}

std::wstring generatedGuid(std::uint64_t salt) {
    const auto a = mix(g_seed ^ salt);
    const auto b = mix(g_seed ^ (salt + 0x7F4A7C15ull));
    wchar_t text[64]{};
    swprintf_s(text, L"%08X-%04X-%04X-%04X-%04X%08X",
        static_cast<unsigned>(a >> 32),
        static_cast<unsigned>((a >> 16) & 0xFFFF),
        static_cast<unsigned>((a & 0x0FFF) | 0x4000),
        static_cast<unsigned>(((b >> 48) & 0x3FFF) | 0x8000),
        static_cast<unsigned>((b >> 32) & 0xFFFF),
        static_cast<unsigned>(b));
    return text;
}

bool isAmdProfile() {
    return g_profile && wcsstr(g_profile->cpu, L"AMD") != nullptr;
}

std::wstring cpuVendorIdentifier() {
    return isAmdProfile() ? L"AuthenticAMD" : L"GenuineIntel";
}

std::wstring cpuIdentifier() {
    const auto value = mix(g_seed ^ 0x44C9D10Bull);
    wchar_t text[96]{};
    if (isAmdProfile()) {
        swprintf_s(text, L"AMD64 Family %u Model %u Stepping %u",
            25u, static_cast<unsigned>(value % 128),
            static_cast<unsigned>((value >> 9) % 8));
    } else {
        swprintf_s(text, L"Intel64 Family 6 Model %u Stepping %u",
            151u + static_cast<unsigned>(value % 64),
            static_cast<unsigned>((value >> 9) % 8));
    }
    return text;
}

std::wstring processorId() {
    const auto custom = configured(L"cpu.processor_id");
    if (!custom.empty()) return custom;
    wchar_t text[24]{};
    swprintf_s(text, L"%016llX",
        static_cast<unsigned long long>(mix(g_seed ^ 0xB16B00B5ull)));
    return text;
}

std::wstring serialToken(const wchar_t* prefix, std::uint64_t salt);

std::wstring cpuSerial() {
    return configured(L"cpu.serial", serialToken(L"CPU", 0xC0015E21ull));
}

std::wstring boardSerial() {
    return configured(L"board.serial", serialToken(L"BOARD", 0xB04D0001ull));
}

std::wstring hardwareProfileGuid() {
    return L"{" + configured(L"system.profile_guid", generatedGuid(0x485750524F46494Cull)) + L"}";
}

std::wstring deviceFingerprint128() {
    const auto custom = configured(L"system.fingerprint");
    if (!custom.empty()) return custom;
    std::wstring result;
    result.reserve(128);
    for (std::uint64_t index = 0; index < 8; ++index) {
        wchar_t part[17]{};
        swprintf_s(part, L"%016llX",
            static_cast<unsigned long long>(
                mix(g_seed ^ (0xF17E200000000000ull + index))));
        result += part;
    }
    return result;
}

std::wstring serialToken(const wchar_t* prefix, std::uint64_t salt) {
    wchar_t text[48]{};
    swprintf_s(text, L"%s-%08X%08X", prefix,
        static_cast<unsigned>(mix(g_seed ^ salt) >> 32),
        static_cast<unsigned>(mix(g_seed ^ (salt + 1))));
    return text;
}

std::wstring diskModel(ULONG index) {
    if (index < g_identity.disks.size() && g_identity.disks[index] != sin30::profiles::Automatic)
        return kStorageModels[g_identity.disks[index]];
    const auto count = g_identity.model < kLegacyProfileCount ? kLegacyStorageCount : kStorageModels.size();
    return kStorageModels[(mix(g_seed ^ (0xD15C0000ull + index)) % count)];
}

std::wstring diskSerial(ULONG index) {
    return configured(sin30::profiles::disk_key(index, L"serial"), serialToken(L"OZNVME", 0xD15C5100ull + index));
}

std::wstring diskPnpId(ULONG index) {
    return L"SCSI\\DISK&VEN_NVME&PROD_" +
        std::wstring(diskModel(index)) + L"\\" + diskSerial(index);
}

std::wstring diskDeviceId(ULONG index) {
    return L"\\\\.\\PHYSICALDRIVE" + std::to_wstring(index);
}

std::wstring hexEncodeAscii(const std::wstring& value) {
    std::wstring out;
    out.reserve(value.size() * 2);
    static constexpr wchar_t digits[] = L"0123456789ABCDEF";
    for (wchar_t current : value) {
        const unsigned byte = static_cast<unsigned>(current) & 0xFFu;
        out.push_back(digits[byte >> 4]);
        out.push_back(digits[byte & 0x0F]);
    }
    return out;
}

std::wstring gpuPnpId() {
    const auto custom = configured(L"gpu.pnp_id");
    if (!custom.empty()) return custom;
    const bool nvidia = g_profile && wcsstr(g_profile->gpu, L"NVIDIA") != nullptr;
    const auto value = mix(g_seed ^ 0x6A9F13E7ull);
    wchar_t text[128]{};
    swprintf_s(text, L"PCI\\VEN_%s&DEV_%04X&SUBSYS_%08X&REV_A1",
        nvidia ? L"10DE" : L"1002",
        static_cast<unsigned>(0x2000u + (value & 0x0FFFu)),
        static_cast<unsigned>(value >> 32));
    return text;
}

std::wstring gpuDeviceId() {
    const auto custom = configured(L"gpu.device_id");
    if (!custom.empty()) return custom;
    const auto value = mix(g_seed ^ 0x6A9F13E8ull);
    return L"VideoController" + std::to_wstring(value & 0xFFFFu);
}

void generatedMac(BYTE* out, ULONG length, std::uint64_t salt) {
    if (!out || !length) return;
    const auto custom = configured(L"network.mac");
    if (!custom.empty() && length == 6) {
        for (ULONG index = 0; index < 6; ++index)
            out[index] = static_cast<BYTE>(wcstoul(custom.substr(index * 2, 2).c_str(), nullptr, 16));
        return;
    }
    std::uint64_t value = mix(g_seed ^ salt);
    for (ULONG i = 0; i < length; ++i) {
        if ((i & 7u) == 0u) value = mix(value + i);
        out[i] = static_cast<BYTE>(value >> ((i & 7u) * 8));
    }
    out[0] = static_cast<BYTE>((out[0] | 0x02u) & 0xFEu);
}

void generatedUuid(BYTE* out) {
    const auto custom = configured(L"system.uuid");
    GUID uuid{};
    if (!custom.empty() && SUCCEEDED(CLSIDFromString((L"{" + custom + L"}").c_str(), &uuid))) {
        memcpy(out, &uuid, sizeof(uuid));
        return;
    }
    auto a = mix(g_seed ^ 0x5D75B913ull);
    auto b = mix(g_seed ^ 0xA2173F49ull);
    memcpy(out, &a, sizeof(a));
    memcpy(out + sizeof(a), &b, sizeof(b));
    out[6] = static_cast<BYTE>((out[6] & 0x0F) | 0x40);
    out[8] = static_cast<BYTE>((out[8] & 0x3F) | 0x80);
}

void replaceSameLength(char* destination, const std::string& replacement) {
    if (!destination || !*destination) return;
    const size_t length = strlen(destination);
    const size_t copy = std::min(length, replacement.size());
    memcpy(destination, replacement.data(), copy);
    if (copy < length) memset(destination + copy, ' ', length - copy);
}

char* smbiosString(BYTE* structure, BYTE formattedLength,
                   BYTE index, BYTE* end) {
    if (!index || structure + formattedLength >= end) return nullptr;
    char* current = reinterpret_cast<char*>(structure + formattedLength);
    for (BYTE i = 1; i < index && reinterpret_cast<BYTE*>(current) < end; ++i) {
        const size_t remaining = static_cast<size_t>(end - reinterpret_cast<BYTE*>(current));
        const size_t length = strnlen_s(current, remaining);
        if (length >= remaining) return nullptr;
        current += length + 1;
    }
    return reinterpret_cast<BYTE*>(current) < end && *current ? current : nullptr;
}

void patchSmbios(PVOID table, DWORD size) {
    if (!table || size < 12 || !g_profile) return;
    BYTE* raw = static_cast<BYTE*>(table);
    // RawSMBIOSData starts with Used20CallingMethod, major/minor/DMI and a
    // DWORD table length.  Validate it before walking the variable records.
    DWORD declared = 0;
    memcpy(&declared, raw + 4, sizeof(declared));
    if (declared == 0 || declared > size - 8) return;
    BYTE* cursor = raw + 8;
    BYTE* end = cursor + declared;
    const std::string cpu = toAnsi(g_profile->cpu);
    const std::string board = toAnsi(g_profile->motherboard);
    const std::string vendor = toAnsi(g_profile->boardVendor);
    const std::string serial = toAnsi(configured(L"system.serial", machineGuid()));
    const std::string boardId = toAnsi(configured(L"board.serial", machineGuid()));

    while (cursor + 4 <= end) {
        const BYTE type = cursor[0];
        const BYTE length = cursor[1];
        if (length < 4 || cursor + length > end) break;

        if (type == 1 && length >= 24) {
            replaceSameLength(smbiosString(cursor, length, cursor[4], end), vendor);
            replaceSameLength(smbiosString(cursor, length, cursor[5], end), board);
            replaceSameLength(smbiosString(cursor, length, cursor[7], end), serial);
            generatedUuid(cursor + 8);
        } else if (type == 2 && length >= 9) {
            replaceSameLength(smbiosString(cursor, length, cursor[4], end), vendor);
            replaceSameLength(smbiosString(cursor, length, cursor[5], end), board);
            replaceSameLength(smbiosString(cursor, length, cursor[7], end), boardId);
        } else if (type == 3 && length >= 9) {
            replaceSameLength(smbiosString(cursor, length, cursor[4], end), vendor);
            replaceSameLength(smbiosString(cursor, length, cursor[7], end), serial);
        } else if (type == 4 && length >= 17) {
            replaceSameLength(smbiosString(cursor, length, cursor[16], end), cpu);
        }

        BYTE* next = cursor + length;
        while (next + 1 < end && (next[0] != 0 || next[1] != 0)) ++next;
        if (next + 1 >= end) break;
        cursor = next + 2;
        if (type == 127) break;
    }
}

bool containsInsensitive(std::wstring value, const wchar_t* needle) {
    std::transform(value.begin(), value.end(), value.begin(), towlower);
    std::wstring target(needle);
    std::transform(target.begin(), target.end(), target.begin(), towlower);
    return value.find(target) != std::wstring::npos;
}

bool isGraphicsDescription(const std::wstring& text) {
    return containsInsensitive(text, L"geforce") ||
           containsInsensitive(text, L"radeon") ||
           containsInsensitive(text, L"graphics") ||
           containsInsensitive(text, L"display adapter");
}

bool isNetworkDescription(const std::wstring& text) {
    return containsInsensitive(text, L"ethernet") ||
           containsInsensitive(text, L"wi-fi") ||
           containsInsensitive(text, L"wireless") ||
           containsInsensitive(text, L"network adapter") ||
           containsInsensitive(text, L"gbe");
}

bool cpuRegistryKey(HKEY key) {
    using QueryKey = LONG(NTAPI*)(HANDLE, int, PVOID, ULONG, PULONG);
    static auto queryKey = reinterpret_cast<QueryKey>(
        GetProcAddress(GetModuleHandleW(L"ntdll.dll"), "NtQueryKey"));
    if (!queryKey) return false;
    ULONG needed = 0;
    queryKey(key, 3, nullptr, 0, &needed); // KeyNameInformation
    if (needed < sizeof(ULONG) || needed > 65536) return false;
    std::vector<BYTE> buffer(needed);
    if (queryKey(key, 3, buffer.data(), needed, &needed) < 0) return false;
    ULONG bytes = 0;
    memcpy(&bytes, buffer.data(), sizeof(bytes));
    if (bytes > buffer.size() - sizeof(ULONG) || bytes % sizeof(wchar_t)) return false;
    const std::wstring path(reinterpret_cast<const wchar_t*>(buffer.data() + sizeof(ULONG)), bytes / sizeof(wchar_t));
    return containsInsensitive(path, L"\\HARDWARE\\DESCRIPTION\\System\\CentralProcessor\\");
}

std::wstring registryReplacement(HKEY key, const std::wstring& valueName,
                                 const std::wstring& original) {
    if (!g_profile) return {};
    if ((_wcsicmp(valueName.c_str(), L"ProcessorNameString") == 0 ||
         _wcsicmp(valueName.c_str(), L"VendorIdentifier") == 0 ||
         _wcsicmp(valueName.c_str(), L"Identifier") == 0) && !cpuRegistryKey(key)) return {};
    if (_wcsicmp(valueName.c_str(), L"MachineGuid") == 0) return machineGuid();
    if (_wcsicmp(valueName.c_str(), L"ProductId") == 0) return productId();
    if (_wcsicmp(valueName.c_str(), L"DeviceFingerprint") == 0 ||
        _wcsicmp(valueName.c_str(), L"DeviceId") == 0 ||
        _wcsicmp(valueName.c_str(), L"HWID") == 0) return deviceFingerprint128();
    if (_wcsicmp(valueName.c_str(), L"ProcessorNameString") == 0) {
        if (!g_loggedCpuRegistry.exchange(true))
            appendLog(L"[HardwareHook] ProcessorNameString intercepted");
        return g_profile->cpu;
    }
    if (_wcsicmp(valueName.c_str(), L"VendorIdentifier") == 0)
        return cpuVendorIdentifier();
    if (_wcsicmp(valueName.c_str(), L"Identifier") == 0)
        return cpuIdentifier();
    if (_wcsicmp(valueName.c_str(), L"BaseBoardProduct") == 0 ||
        _wcsicmp(valueName.c_str(), L"SystemProductName") == 0)
        return g_profile->motherboard;
    if (_wcsicmp(valueName.c_str(), L"BaseBoardManufacturer") == 0 ||
        _wcsicmp(valueName.c_str(), L"SystemManufacturer") == 0)
        return g_profile->boardVendor;
    if (_wcsicmp(valueName.c_str(), L"DriverDesc") == 0 ||
        _wcsicmp(valueName.c_str(), L"DeviceDesc") == 0) {
        if (isGraphicsDescription(original)) return g_profile->gpu;
        if (isNetworkDescription(original)) return g_profile->nic;
    }
    return {};
}

UINT WINAPI hookedGetSystemFirmwareTable(DWORD provider, DWORD id,
                                          PVOID buffer, DWORD size) {
    ProfileView view;
    if (!view.enabled()) return pGetSystemFirmwareTable(provider, id, buffer, size);
    const UINT result = pGetSystemFirmwareTable(provider, id, buffer, size);
    if (provider == 0x52534D42 && result && buffer && result <= size) patchSmbios(buffer, result);
    return result;
}

BOOL WINAPI hookedGetVolumeInformationW(LPCWSTR root, LPWSTR volumeName,
    DWORD volumeNameSize, LPDWORD serial, LPDWORD maximumComponentLength,
    LPDWORD flags, LPWSTR fileSystemName, DWORD fileSystemNameSize) {
    ProfileView view;
    if (!view.enabled()) return pGetVolumeInformationW(root, volumeName, volumeNameSize, serial, maximumComponentLength, flags, fileSystemName, fileSystemNameSize);
    const BOOL ok = pGetVolumeInformationW(root, volumeName, volumeNameSize,
        serial, maximumComponentLength, flags, fileSystemName, fileSystemNameSize);
    if (ok && serial) *serial = static_cast<DWORD>(mix(g_seed ^ 0x718D2A11ull));
    return ok;
}

BOOL WINAPI hookedGetVolumeInformationA(LPCSTR root, LPSTR volumeName,
    DWORD volumeNameSize, LPDWORD serial, LPDWORD maximumComponentLength,
    LPDWORD flags, LPSTR fileSystemName, DWORD fileSystemNameSize) {
    ProfileView view;
    if (!view.enabled()) return pGetVolumeInformationA(root, volumeName, volumeNameSize, serial, maximumComponentLength, flags, fileSystemName, fileSystemNameSize);
    const BOOL ok = pGetVolumeInformationA(root, volumeName, volumeNameSize,
        serial, maximumComponentLength, flags, fileSystemName, fileSystemNameSize);
    if (ok && serial) *serial = static_cast<DWORD>(mix(g_seed ^ 0x718D2A11ull));
    return ok;
}

ULONG WINAPI hookedGetAdaptersAddresses(ULONG family, ULONG flags, PVOID reserved,
                                         PIP_ADAPTER_ADDRESSES_LH addresses,
                                         PULONG size) {
    ProfileView view;
    if (!view.enabled()) return pGetAdaptersAddresses(family, flags, reserved, addresses, size);
    const ULONG result = pGetAdaptersAddresses(family, flags, reserved, addresses, size);
    if (result == NO_ERROR && addresses) {
        std::uint64_t index = 0;
        for (auto* item = addresses; item; item = item->Next, ++index) {
            if (item->PhysicalAddressLength)
                generatedMac(item->PhysicalAddress, item->PhysicalAddressLength,
                             0x33A9C48Dull + index);
        }
    }
    return result;
}

ULONG WINAPI hookedGetAdaptersInfo(PIP_ADAPTER_INFO info, PULONG size) {
    ProfileView view;
    if (!view.enabled()) return pGetAdaptersInfo(info, size);
    const ULONG result = pGetAdaptersInfo(info, size);
    if (result == ERROR_SUCCESS && info) {
        std::uint64_t index = 0;
        for (auto* item = info; item; item = item->Next, ++index) {
            strncpy_s(item->Description, toAnsi(g_profile->nic).c_str(), _TRUNCATE);
            if (item->AddressLength)
                generatedMac(item->Address, item->AddressLength,
                             0xA51E7003ull + index);
        }
    }
    return result;
}

NETIO_STATUS WINAPI hookedGetIfEntry2(PMIB_IF_ROW2 row) {
    ProfileView view;
    if (!view.enabled()) return pGetIfEntry2(row);
    const NETIO_STATUS status = pGetIfEntry2(row);
    if (status == NO_ERROR && row) {
        wcsncpy_s(row->Description, g_profile->nic, _TRUNCATE);
        if (row->PhysicalAddressLength) {
            generatedMac(row->PhysicalAddress, row->PhysicalAddressLength,
                         0x1F220000ull + row->InterfaceIndex);
        }
        if (row->PhysicalAddressLength) {
            generatedMac(row->PermanentPhysicalAddress,
                         row->PhysicalAddressLength,
                         0x1F230000ull + row->InterfaceIndex);
        }
        if (!g_loggedMac.exchange(true))
            appendLog(L"[HardwareHook] GetIfEntry2 MAC intercepted");
    }
    return status;
}

NETIO_STATUS WINAPI hookedGetIfTable2(PMIB_IF_TABLE2* table) {
    ProfileView view;
    if (!view.enabled()) return pGetIfTable2(table);
    const NETIO_STATUS status = pGetIfTable2(table);
    if (status == NO_ERROR && table && *table) {
        for (ULONG index = 0; index < (*table)->NumEntries; ++index) {
            auto& row = (*table)->Table[index];
            wcsncpy_s(row.Description, g_profile->nic, _TRUNCATE);
            if (row.PhysicalAddressLength) {
                generatedMac(row.PhysicalAddress, row.PhysicalAddressLength,
                             0x1F240000ull + row.InterfaceIndex);
                generatedMac(row.PermanentPhysicalAddress,
                             row.PhysicalAddressLength,
                             0x1F250000ull + row.InterfaceIndex);
            }
        }
        if (!g_loggedMac.exchange(true))
            appendLog(L"[HardwareHook] GetIfTable2 MAC intercepted");
    }
    return status;
}

BOOL WINAPI hookedSetupDiGetDeviceInstanceIdW(HDEVINFO set,
    PSP_DEVINFO_DATA data, PWSTR id, DWORD idSize, PDWORD requiredSize) {
    ProfileView view;
    if (!view.enabled()) return pSetupDiGetDeviceInstanceIdW(set, data, id, idSize, requiredSize);
    const BOOL ok = pSetupDiGetDeviceInstanceIdW(set, data, id, idSize, requiredSize);
    if (ok && id && idSize) {
        std::wstring current(id);
        const size_t slash = current.find_last_of(L'\\');
        if (slash != std::wstring::npos && slash + 1 < current.size()) {
            const std::wstring replacement = machineGuid();
            const size_t available = std::min(current.size() - slash - 1,
                                               replacement.size());
            memcpy(id + slash + 1, replacement.data(), available * sizeof(wchar_t));
        }
    }
    return ok;
}

LSTATUS WINAPI hookedRegQueryValueExW(HKEY key, LPCWSTR valueName,
    LPDWORD reserved, LPDWORD type, LPBYTE data, LPDWORD dataSize) {
    ProfileView view;
    if (!view.enabled()) return pRegQueryValueExW(key, valueName, reserved, type, data, dataSize);
    if (!valueName || !dataSize)
        return pRegQueryValueExW(key, valueName, reserved, type, data, dataSize);

    // Read the real value into our own buffer before advertising the spoofed
    // size.  Calling the real API with the caller's spoof-sized buffer breaks
    // whenever the replacement is shorter than the physical CPU name: Windows
    // returns ERROR_MORE_DATA before this hook gets a chance to replace it.
    DWORD originalType = 0;
    DWORD originalSize = 0;
    LSTATUS status = pRegQueryValueExW(key, valueName, reserved, &originalType,
                                      nullptr, &originalSize);
    if (status != ERROR_SUCCESS ||
        (originalType != REG_SZ && originalType != REG_EXPAND_SZ) ||
        originalSize > 1024 * 1024) {
        return pRegQueryValueExW(key, valueName, reserved, type, data, dataSize);
    }

    std::vector<BYTE> originalData(
        static_cast<size_t>(originalSize) + sizeof(wchar_t), 0);
    DWORD readSize = originalSize;
    status = pRegQueryValueExW(key, valueName, reserved, &originalType,
                              originalData.data(), &readSize);
    if (status != ERROR_SUCCESS)
        return pRegQueryValueExW(key, valueName, reserved, type, data, dataSize);

    const std::wstring original(
        reinterpret_cast<const wchar_t*>(originalData.data()));
    const std::wstring replacement = registryReplacement(key, valueName, original);
    if (replacement.empty())
        return pRegQueryValueExW(key, valueName, reserved, type, data, dataSize);

    const DWORD capacity = *dataSize;
    const DWORD required = static_cast<DWORD>((replacement.size() + 1) * sizeof(wchar_t));
    if (type) *type = originalType;
    *dataSize = required;
    if (!data) return ERROR_SUCCESS;
    if (capacity < required) return ERROR_MORE_DATA;
    memcpy(data, replacement.c_str(), required);
    return ERROR_SUCCESS;
}

LSTATUS WINAPI hookedRegQueryValueExA(HKEY key, LPCSTR valueName,
    LPDWORD reserved, LPDWORD type, LPBYTE data, LPDWORD dataSize) {
    ProfileView view;
    if (!view.enabled()) return pRegQueryValueExA(key, valueName, reserved, type, data, dataSize);
    if (!valueName || !dataSize)
        return pRegQueryValueExA(key, valueName, reserved, type, data, dataSize);

    DWORD originalType = 0;
    DWORD originalSize = 0;
    LSTATUS status = pRegQueryValueExA(key, valueName, reserved, &originalType,
                                      nullptr, &originalSize);
    if (status != ERROR_SUCCESS ||
        (originalType != REG_SZ && originalType != REG_EXPAND_SZ) ||
        originalSize > 1024 * 1024) {
        return pRegQueryValueExA(key, valueName, reserved, type, data, dataSize);
    }

    std::vector<BYTE> originalData(static_cast<size_t>(originalSize) + 1, 0);
    DWORD readSize = originalSize;
    status = pRegQueryValueExA(key, valueName, reserved, &originalType,
                              originalData.data(), &readSize);
    if (status != ERROR_SUCCESS)
        return pRegQueryValueExA(key, valueName, reserved, type, data, dataSize);

    const std::wstring original = toWide(
        reinterpret_cast<const char*>(originalData.data()));
    const std::wstring replacement = registryReplacement(key, toWide(valueName), original);
    if (replacement.empty())
        return pRegQueryValueExA(key, valueName, reserved, type, data, dataSize);

    const DWORD capacity = *dataSize;
    const std::string ansi = toAnsi(replacement);
    const DWORD required = static_cast<DWORD>(ansi.size() + 1);
    if (type) *type = originalType;
    *dataSize = required;
    if (!data) return ERROR_SUCCESS;
    if (capacity < required) return ERROR_MORE_DATA;
    memcpy(data, ansi.c_str(), required);
    return ERROR_SUCCESS;
}

BOOL WINAPI hookedGetComputerNameW(LPWSTR buffer, LPDWORD size) {
    ProfileView view;
    if (!view.enabled()) return pGetComputerNameW(buffer, size);
    const DWORD capacity = size ? *size : 0;
    const BOOL ok = pGetComputerNameW(buffer, size);
    if (!ok || !buffer || !size) return ok;
    const std::wstring name = computerName();
    if (capacity <= name.size()) {
        *size = static_cast<DWORD>(name.size() + 1);
        SetLastError(ERROR_BUFFER_OVERFLOW);
        return FALSE;
    }
    wcscpy_s(buffer, capacity, name.c_str());
    *size = static_cast<DWORD>(name.size());
    return TRUE;
}

BOOL WINAPI hookedGetComputerNameA(LPSTR buffer, LPDWORD size) {
    ProfileView view;
    if (!view.enabled()) return pGetComputerNameA(buffer, size);
    const DWORD capacity = size ? *size : 0;
    const BOOL ok = pGetComputerNameA(buffer, size);
    if (!ok || !buffer || !size) return ok;
    const std::string name = toAnsi(computerName());
    if (capacity <= name.size()) {
        *size = static_cast<DWORD>(name.size() + 1);
        SetLastError(ERROR_BUFFER_OVERFLOW);
        return FALSE;
    }
    strcpy_s(buffer, capacity, name.c_str());
    *size = static_cast<DWORD>(name.size());
    return TRUE;
}

BOOL WINAPI hookedGetComputerNameExW(COMPUTER_NAME_FORMAT format,
                                     LPWSTR buffer, LPDWORD size) {
    ProfileView view;
    if (!view.enabled()) return pGetComputerNameExW(format, buffer, size);
    const DWORD capacity = size ? *size : 0;
    const BOOL ok = pGetComputerNameExW(format, buffer, size);
    if (!ok || !buffer || !size) return ok;
    const std::wstring name = computerName();
    if (capacity <= name.size()) {
        *size = static_cast<DWORD>(name.size() + 1);
        SetLastError(ERROR_MORE_DATA);
        return FALSE;
    }
    wcscpy_s(buffer, capacity, name.c_str());
    *size = static_cast<DWORD>(name.size());
    return TRUE;
}

BOOL WINAPI hookedGetComputerNameExA(COMPUTER_NAME_FORMAT format,
                                     LPSTR buffer, LPDWORD size) {
    ProfileView view;
    if (!view.enabled()) return pGetComputerNameExA(format, buffer, size);
    const DWORD capacity = size ? *size : 0;
    const BOOL ok = pGetComputerNameExA(format, buffer, size);
    if (!ok || !buffer || !size) return ok;
    const std::string name = toAnsi(computerName());
    if (capacity <= name.size()) {
        *size = static_cast<DWORD>(name.size() + 1);
        SetLastError(ERROR_MORE_DATA);
        return FALSE;
    }
    strcpy_s(buffer, capacity, name.c_str());
    *size = static_cast<DWORD>(name.size());
    return TRUE;
}

BOOL WINAPI hookedGetCurrentHwProfileW(LPHW_PROFILE_INFOW profile) {
    ProfileView view;
    if (!view.enabled()) return pGetCurrentHwProfileW(profile);
    const BOOL ok = pGetCurrentHwProfileW(profile);
    if (!ok || !profile || !g_profile) return ok;
    const std::wstring guid = hardwareProfileGuid();
    const std::wstring name = L"SIN30 Hardware Profile";
    wcsncpy_s(profile->szHwProfileGuid, guid.c_str(), _TRUNCATE);
    wcsncpy_s(profile->szHwProfileName, name.c_str(), _TRUNCATE);
    return TRUE;
}

BOOL WINAPI hookedGetCurrentHwProfileA(LPHW_PROFILE_INFOA profile) {
    ProfileView view;
    if (!view.enabled()) return pGetCurrentHwProfileA(profile);
    const BOOL ok = pGetCurrentHwProfileA(profile);
    if (!ok || !profile || !g_profile) return ok;
    const std::string guid = toAnsi(hardwareProfileGuid());
    const std::string name = "SIN30 Hardware Profile";
    strncpy_s(profile->szHwProfileGuid, guid.c_str(), _TRUNCATE);
    strncpy_s(profile->szHwProfileName, name.c_str(), _TRUNCATE);
    return TRUE;
}



std::map<std::pair<void**,size_t>,void*> comOriginals;
template<typename Function> Function comOriginal(void* object,size_t index) {
    std::lock_guard<std::recursive_mutex> lock(g_wmiMutex);
    auto** vtable = *reinterpret_cast<void***>(object);
    return reinterpret_cast<Function>(comOriginals.at({vtable,index}));
}
ULONG STDMETHODCALLTYPE hookedWmiRelease(void* self) {
    using Release = ULONG(STDMETHODCALLTYPE*)(void*);
    auto original = comOriginal<Release>(self,2);
    ULONG remaining = original(self);
    if (!remaining) {
        std::lock_guard<std::recursive_mutex> lock(g_wmiMutex);
        g_wmiObjects.erase(self);
        g_wmiEnumerators.erase(self);
    }
    return remaining;
}
void* patchComMethod(void* object, size_t index, void* replacement) {
    if (!object || !replacement) return nullptr;
    std::lock_guard<std::recursive_mutex> lock(g_wmiMutex);
    auto** vtable = *reinterpret_cast<void***>(object);
    if (!vtable || vtable[index] == replacement) return nullptr;
    void* original = vtable[index];
    DWORD oldProtect = 0;
    if (!VirtualProtect(&vtable[index], sizeof(void*), PAGE_READWRITE,
                        &oldProtect)) return nullptr;
    comOriginals[{vtable,index}] = original;
    InterlockedExchangePointer(reinterpret_cast<PVOID volatile*>(&vtable[index]),replacement);
    DWORD ignored = 0;
    VirtualProtect(&vtable[index], sizeof(void*), oldProtect, &ignored);
    FlushInstructionCache(GetCurrentProcess(), &vtable[index], sizeof(void*));
    if (index != 2) patchComMethod(object,2,reinterpret_cast<void*>(&hookedWmiRelease));
    return original;
}

void setWmiString(VARIANT* value, LONG* type, const std::wstring& replacement,
                  LONG cimType = 8) {
    if (!value) return;
    VariantClear(value);
    VariantInit(value);
    V_VT(value) = VT_BSTR;
    V_BSTR(value) = SysAllocString(replacement.c_str());
    if (type) *type = cimType;
}

void setWmiUint32(VARIANT* value, LONG* type, ULONG replacement) {
    if (!value) return;
    VariantClear(value);
    VariantInit(value);
    V_VT(value) = VT_I4;
    V_I4(value) = static_cast<LONG>(replacement);
    if (type) *type = 19; // CIM_UINT32
}

bool propertyEquals(LPCWSTR property, const wchar_t* expected) {
    return property && _wcsicmp(property, expected) == 0;
}

HRESULT STDMETHODCALLTYPE hookedWbemGet(void* self, LPCWSTR property, LONG flags,
                                        VARIANT* value, LONG* type,
                                        LONG* flavor) {
    ProfileView view;
    const HRESULT result = comOriginal<WbemGetFn>(self,4)(self, property, flags, value, type, flavor);
    if (FAILED(result) || !property || !value || !view.enabled()) return result;

    WmiObjectContext context;
    {
        std::lock_guard<std::recursive_mutex> lock(g_wmiMutex);
        const auto found = g_wmiObjects.find(self);
        if (found == g_wmiObjects.end()) return result;
        context = found->second;
    }

    const std::wstring& query = context.query;
    if (containsInsensitive(query, L"win32_processor")) {
        if (propertyEquals(property, L"PROCESSORID"))
            setWmiString(value, type, processorId());
        else if (propertyEquals(property, L"UNIQUEID") ||
                 propertyEquals(property, L"SERIALNUMBER"))
            setWmiString(value, type, cpuSerial());
        else if (propertyEquals(property, L"NAME") ||
                 propertyEquals(property, L"CAPTION") ||
                 propertyEquals(property, L"DESCRIPTION"))
            setWmiString(value, type, g_profile->cpu);
        else if (propertyEquals(property, L"MANUFACTURER"))
            setWmiString(value, type,
                isAmdProfile() ? L"AuthenticAMD" : L"GenuineIntel");
        else if (propertyEquals(property, L"DEVICEID"))
            setWmiString(value, type, L"CPU0");
        else if (propertyEquals(property, L"NUMBEROFLOGICALPROCESSORS") ||
                 propertyEquals(property, L"THREADCOUNT"))
            setWmiUint32(value, type, g_profile->logicalProcessors);
        else
            return result;
        if (!g_loggedWmiCpu.exchange(true))
            appendLog(L"[WMIHook] Win32_Processor identity intercepted");
        return result;
    }

    if (containsInsensitive(query, L"win32_videocontroller")) {
        if (propertyEquals(property, L"NAME"))
            setWmiString(value, type, g_profile->gpu);
        else if (propertyEquals(property, L"PNPDEVICEID"))
            setWmiString(value, type, gpuPnpId());
        else if (propertyEquals(property, L"DEVICEID"))
            setWmiString(value, type, gpuDeviceId());
        else if (propertyEquals(property, L"VIDEOPROCESSOR") ||
                 propertyEquals(property, L"CAPTION") ||
                 propertyEquals(property, L"DESCRIPTION"))
            setWmiString(value, type, g_profile->gpu);
        else if (propertyEquals(property, L"ADAPTERCOMPATIBILITY"))
            setWmiString(value, type, wcsstr(g_profile->gpu, L"NVIDIA")
                ? L"NVIDIA" : L"Advanced Micro Devices, Inc.");
        else if (propertyEquals(property, L"DRIVERVERSION"))
            setWmiString(value, type, configured(L"gpu.driver", wcsstr(g_profile->gpu, L"NVIDIA")
                ? L"32.0.15.9100" : L"32.0.22024.1002"));
        else if (propertyEquals(property, L"ADAPTERRAM"))
            setWmiUint32(value, type, 0xFFF00000u);
        else
            return result;
        if (!g_loggedWmiGpu.exchange(true))
            appendLog(L"[WMIHook] Win32_VideoController intercepted");
        return result;
    }

    if (containsInsensitive(query, L"win32_computersystemproduct")) {
        if (propertyEquals(property, L"UUID"))
            setWmiString(value, type, configured(L"system.uuid", generatedGuid(0xC05A1001ull)));
        else if (propertyEquals(property, L"IDENTIFYINGNUMBER"))
            setWmiString(value, type, configured(L"system.serial", serialToken(L"SYS", 0xC05A1002ull)));
        else if (propertyEquals(property, L"NAME"))
            setWmiString(value, type, g_profile->motherboard);
        else if (propertyEquals(property, L"VENDOR"))
            setWmiString(value, type, g_profile->boardVendor);
        else if (propertyEquals(property, L"VERSION"))
            setWmiString(value, type, configured(L"board.revision", L"Rev 1.0"));
        else
            return result;
        if (!g_loggedWmiBios.exchange(true))
            appendLog(L"[WMIHook] System UUID/BIOS intercepted");
        return result;
    }

    if (containsInsensitive(query, L"win32_bios")) {
        if (propertyEquals(property, L"SERIALNUMBER"))
            setWmiString(value, type, configured(L"bios.serial", serialToken(L"BIOS", 0xB1050001ull)));
        else if (propertyEquals(property, L"MANUFACTURER"))
            setWmiString(value, type, configured(L"bios.vendor", g_profile->boardVendor));
        else if (propertyEquals(property, L"NAME") ||
                 propertyEquals(property, L"DESCRIPTION"))
            setWmiString(value, type, configured(L"bios.name", L"UEFI BIOS"));
        else if (propertyEquals(property, L"VERSION"))
            setWmiString(value, type, configured(L"bios.version", L"sin30.4.0"));
        else if (propertyEquals(property, L"RELEASEDATE"))
            setWmiString(value, type, configured(L"bios.date", L"20250115000000.000000+000"), 101);
        else
            return result;
        if (!g_loggedWmiBios.exchange(true))
            appendLog(L"[WMIHook] System UUID/BIOS intercepted");
        return result;
    }

    if (containsInsensitive(query, L"win32_baseboard")) {
        if (propertyEquals(property, L"MANUFACTURER"))
            setWmiString(value, type, g_profile->boardVendor);
        else if (propertyEquals(property, L"MODEL") ||
                 propertyEquals(property, L"PRODUCT"))
            setWmiString(value, type, g_profile->motherboard);
        else if (propertyEquals(property, L"VERSION"))
            setWmiString(value, type, configured(L"board.revision", L"Rev 1.0"));
        else if (propertyEquals(property, L"SERIALNUMBER"))
            setWmiString(value, type, boardSerial());
        else if (propertyEquals(property, L"TAG"))
            setWmiString(value, type, L"Base Board");
        else
            return result;
        if (!g_loggedWmiBios.exchange(true))
            appendLog(L"[WMIHook] System UUID/BIOS intercepted");
        return result;
    }

    if (containsInsensitive(query, L"win32_computersystem")) {
        if (propertyEquals(property, L"MANUFACTURER"))
            setWmiString(value, type, g_profile->boardVendor);
        else if (propertyEquals(property, L"MODEL"))
            setWmiString(value, type, g_profile->motherboard);
        else if (propertyEquals(property, L"NAME"))
            setWmiString(value, type, computerName());
        else
            return result;
        if (!g_loggedWmiBios.exchange(true))
            appendLog(L"[WMIHook] System UUID/BIOS intercepted");
        return result;
    }

    if (containsInsensitive(query, L"win32_networkadapter")) {
        if (propertyEquals(property, L"NAME") || propertyEquals(property, L"DESCRIPTION") || propertyEquals(property, L"PRODUCTNAME"))
            setWmiString(value, type, g_profile->nic);
        else if (propertyEquals(property, L"MACADDRESS")) {
            BYTE bytes[6]{};
            generatedMac(bytes, 6, 0x33A9C48Dull + context.index);
            wchar_t text[24]{};
            swprintf_s(text, L"%02X:%02X:%02X:%02X:%02X:%02X", bytes[0], bytes[1], bytes[2], bytes[3], bytes[4], bytes[5]);
            setWmiString(value, type, text);
        }
        return result;
    }

    if (containsInsensitive(query, L"win32_diskdrive")) {
        if (propertyEquals(property, L"MODEL"))
            setWmiString(value, type, diskModel(context.index));
        else if (propertyEquals(property, L"NAME") ||
                 propertyEquals(property, L"CAPTION") ||
                 propertyEquals(property, L"DESCRIPTION"))
            setWmiString(value, type, diskModel(context.index));
        else if (propertyEquals(property, L"MANUFACTURER"))
            setWmiString(value, type, L"NVMe");
        else if (propertyEquals(property, L"SERIALNUMBER"))
            setWmiString(value, type, hexEncodeAscii(diskSerial(context.index)));
        else if (propertyEquals(property, L"PNPDEVICEID"))
            setWmiString(value, type, diskPnpId(context.index));
        else if (propertyEquals(property, L"DEVICEID"))
            setWmiString(value, type, diskDeviceId(context.index));
        else if (propertyEquals(property, L"FIRMWAREREVISION"))
            setWmiString(value, type, configured(sin30::profiles::disk_key(context.index, L"firmware"), L"SIN30.1"));
        else if (propertyEquals(property, L"INTERFACETYPE"))
            setWmiString(value, type, L"SCSI");
        else if (propertyEquals(property, L"SIZE"))
            setWmiString(value, type, configured(sin30::profiles::disk_key(context.index, L"size"), context.index == 0
                ? L"1000204886016" : L"2000396321280"), 21);
        else
            return result;
        if (!g_loggedWmiDisk.exchange(true))
            appendLog(L"[WMIHook] Win32_DiskDrive intercepted");
        return result;
    }

    if (containsInsensitive(query, L"win32_physicalmedia")) {
        if (propertyEquals(property, L"SERIALNUMBER"))
            setWmiString(value, type, diskSerial(context.index));
        else if (propertyEquals(property, L"TAG"))
            setWmiString(value, type, diskDeviceId(context.index));
        else
            return result;
        if (!g_loggedWmiDisk.exchange(true))
            appendLog(L"[WMIHook] Win32_PhysicalMedia intercepted");
        return result;
    }

    if (containsInsensitive(query, L"msft_physicaldisk")) {
        if (propertyEquals(property, L"FRIENDLYNAME") ||
            propertyEquals(property, L"MODEL"))
            setWmiString(value, type, diskModel(context.index));
        else if (propertyEquals(property, L"SERIALNUMBER"))
            setWmiString(value, type, diskSerial(context.index));
        else if (propertyEquals(property, L"UNIQUEID") ||
                 propertyEquals(property, L"OBJECTID"))
            setWmiString(value, type,
                configured(sin30::profiles::disk_key(context.index, L"uuid"), generatedGuid(0xD15C9000ull + context.index)));
        else
            return result;
        if (!g_loggedWmiDisk.exchange(true))
            appendLog(L"[WMIHook] MSFT_PhysicalDisk intercepted");
        return result;
    }
    return result;
}

HRESULT STDMETHODCALLTYPE hookedWbemNext(void* self, LONG timeout, ULONG count,
                                         void** objects, ULONG* returned) {
    const HRESULT result = comOriginal<WbemNextFn>(self,4)(self, timeout, count, objects, returned);
    if (FAILED(result) || !objects || !returned) return result;

    std::lock_guard<std::recursive_mutex> lock(g_wmiMutex);
    const auto query = g_wmiEnumerators.find(self);
    if (query == g_wmiEnumerators.end()) return result;
    for (ULONG index = 0; index < *returned; ++index) {
        if (!objects[index]) continue;
        g_wmiObjects[objects[index]] = {
            query->second.query, query->second.nextIndex++};
        if (void* original = patchComMethod(objects[index], 4,
                reinterpret_cast<void*>(&hookedWbemGet))) {
            if (!pWbemGet) pWbemGet = reinterpret_cast<WbemGetFn>(original);
        }
    }
    return result;
}

HRESULT STDMETHODCALLTYPE hookedWbemExecQuery(void* self, BSTR language,
                                              BSTR query, LONG flags,
                                              void* context, void** enumerator) {
    const HRESULT result = comOriginal<WbemExecQueryFn>(self,20)(self, language, query, flags,
                                          context, enumerator);
    if (SUCCEEDED(result) && enumerator && *enumerator) {
        std::lock_guard<std::recursive_mutex> lock(g_wmiMutex);
        g_wmiEnumerators[*enumerator] = {query ? query : L"", 0};
        if (void* original = patchComMethod(*enumerator, 4,
                reinterpret_cast<void*>(&hookedWbemNext))) {
            if (!pWbemNext) pWbemNext = reinterpret_cast<WbemNextFn>(original);
        }
    }
    return result;
}

HRESULT STDMETHODCALLTYPE hookedWbemConnectServer(void* self, BSTR resource,
    BSTR user, BSTR password, BSTR locale, LONG flags, BSTR authority,
    void* context, void** services) {
    const HRESULT result = comOriginal<WbemConnectServerFn>(self,3)(self, resource, user, password,
        locale, flags, authority, context, services);
    if (SUCCEEDED(result) && services && *services) {
        if (void* original = patchComMethod(*services, 20,
                reinterpret_cast<void*>(&hookedWbemExecQuery))) {
            if (!pWbemExecQuery)
                pWbemExecQuery = reinterpret_cast<WbemExecQueryFn>(original);
        }
    }
    return result;
}

HRESULT WINAPI hookedCoCreateInstance(REFCLSID classId, LPUNKNOWN outer,
                                      DWORD context, REFIID interfaceId,
                                      LPVOID* object) {
    const HRESULT result = pCoCreateInstance(classId, outer, context,
                                              interfaceId, object);
    static const GUID wbemLocator =
        {0x4590F811, 0x1D3A, 0x11D0, {0x89, 0x1F, 0x00, 0xAA, 0x00, 0x4B, 0x2E, 0x24}};
    if (SUCCEEDED(result) && object && *object &&
        InlineIsEqualGUID(classId, wbemLocator)) {
        if (void* original = patchComMethod(*object, 3,
                reinterpret_cast<void*>(&hookedWbemConnectServer))) {
            if (!pWbemConnectServer)
                pWbemConnectServer = reinterpret_cast<WbemConnectServerFn>(original);
        }
    }
    return result;
}

void resolveOriginals() {
    const HMODULE kernel = GetModuleHandleW(L"kernel32.dll");
    const HMODULE advapi = LoadLibraryW(L"advapi32.dll");
    const HMODULE iphlp = LoadLibraryW(L"iphlpapi.dll");
    const HMODULE setup = LoadLibraryW(L"setupapi.dll");
    const HMODULE ole32 = LoadLibraryW(L"ole32.dll");
    const HMODULE opengl = LoadLibraryW(L"opengl32.dll");
    pGlGetString = reinterpret_cast<GlGetStringFn>(GetProcAddress(opengl, "glGetString"));
    pGetProcAddress = reinterpret_cast<GetProcAddressFn>(
        ::GetProcAddress(kernel, "GetProcAddress"));
    pGetSystemFirmwareTable = reinterpret_cast<GetSystemFirmwareTableFn>(
        GetProcAddress(kernel, "GetSystemFirmwareTable"));
    pGetVolumeInformationW = reinterpret_cast<GetVolumeInformationWFn>(
        GetProcAddress(kernel, "GetVolumeInformationW"));
    pGetVolumeInformationA = reinterpret_cast<GetVolumeInformationAFn>(
        GetProcAddress(kernel, "GetVolumeInformationA"));
    pGetComputerNameW = reinterpret_cast<GetComputerNameWFn>(
        GetProcAddress(kernel, "GetComputerNameW"));
    pGetComputerNameA = reinterpret_cast<GetComputerNameAFn>(
        GetProcAddress(kernel, "GetComputerNameA"));
    pGetComputerNameExW = reinterpret_cast<GetComputerNameExWFn>(
        GetProcAddress(kernel, "GetComputerNameExW"));
    pGetComputerNameExA = reinterpret_cast<GetComputerNameExAFn>(
        GetProcAddress(kernel, "GetComputerNameExA"));
    pGetCurrentHwProfileW = reinterpret_cast<GetCurrentHwProfileWFn>(
        GetProcAddress(advapi, "GetCurrentHwProfileW"));
    pGetCurrentHwProfileA = reinterpret_cast<GetCurrentHwProfileAFn>(
        GetProcAddress(advapi, "GetCurrentHwProfileA"));
    pGetAdaptersAddresses = reinterpret_cast<GetAdaptersAddressesFn>(
        GetProcAddress(iphlp, "GetAdaptersAddresses"));
    pGetAdaptersInfo = reinterpret_cast<GetAdaptersInfoFn>(
        GetProcAddress(iphlp, "GetAdaptersInfo"));
    pGetIfEntry2 = reinterpret_cast<GetIfEntry2Fn>(
        GetProcAddress(iphlp, "GetIfEntry2"));
    pGetIfTable2 = reinterpret_cast<GetIfTable2Fn>(
        GetProcAddress(iphlp, "GetIfTable2"));
    pSetupDiGetDeviceInstanceIdW = reinterpret_cast<SetupDiGetDeviceInstanceIdWFn>(
        GetProcAddress(setup, "SetupDiGetDeviceInstanceIdW"));
    pRegQueryValueExW = reinterpret_cast<RegQueryValueExWFn>(
        GetProcAddress(advapi, "RegQueryValueExW"));
    pRegQueryValueExA = reinterpret_cast<RegQueryValueExAFn>(
        GetProcAddress(advapi, "RegQueryValueExA"));
    pCoCreateInstance = reinterpret_cast<CoCreateInstanceFn>(
        GetProcAddress(ole32, "CoCreateInstance"));
}

template <typename Function>
bool createInlineHook(Function& original, void* replacement) {
    if (!original || !replacement) return false;
    void* trampoline = nullptr;
    const MH_STATUS status = MH_CreateHook(
        reinterpret_cast<void*>(original), replacement, &trampoline);
    if (status != MH_OK) return false;
    ownedHooks.push_back(reinterpret_cast<void*>(original));
    if (trampoline) original = reinterpret_cast<Function>(trampoline);
    return true;
}

size_t installInlineHooks() {
    const MH_STATUS initialized = MH_Initialize();
    if (initialized != MH_OK && initialized != MH_ERROR_ALREADY_INITIALIZED)
        return 0;

    size_t installed = 0;
    installed += createInlineHook(pGetSystemFirmwareTable,
        reinterpret_cast<void*>(&hookedGetSystemFirmwareTable));
    installed += createInlineHook(pGetVolumeInformationW,
        reinterpret_cast<void*>(&hookedGetVolumeInformationW));
    installed += createInlineHook(pGetVolumeInformationA,
        reinterpret_cast<void*>(&hookedGetVolumeInformationA));
    installed += createInlineHook(pGetAdaptersAddresses,
        reinterpret_cast<void*>(&hookedGetAdaptersAddresses));
    installed += createInlineHook(pGetAdaptersInfo,
        reinterpret_cast<void*>(&hookedGetAdaptersInfo));
    installed += createInlineHook(pGetIfEntry2,
        reinterpret_cast<void*>(&hookedGetIfEntry2));
    installed += createInlineHook(pGetIfTable2,
        reinterpret_cast<void*>(&hookedGetIfTable2));
    installed += createInlineHook(pSetupDiGetDeviceInstanceIdW,
        reinterpret_cast<void*>(&hookedSetupDiGetDeviceInstanceIdW));
    installed += createInlineHook(pRegQueryValueExW,
        reinterpret_cast<void*>(&hookedRegQueryValueExW));
    installed += createInlineHook(pRegQueryValueExA,
        reinterpret_cast<void*>(&hookedRegQueryValueExA));
    installed += createInlineHook(pGetComputerNameW,
        reinterpret_cast<void*>(&hookedGetComputerNameW));
    installed += createInlineHook(pGetComputerNameA,
        reinterpret_cast<void*>(&hookedGetComputerNameA));
    installed += createInlineHook(pGetComputerNameExW,
        reinterpret_cast<void*>(&hookedGetComputerNameExW));
    installed += createInlineHook(pGetComputerNameExA,
        reinterpret_cast<void*>(&hookedGetComputerNameExA));
    installed += createInlineHook(pGetCurrentHwProfileW,
        reinterpret_cast<void*>(&hookedGetCurrentHwProfileW));
    installed += createInlineHook(pGetCurrentHwProfileA,
        reinterpret_cast<void*>(&hookedGetCurrentHwProfileA));
    installed += createInlineHook(pCoCreateInstance,
        reinterpret_cast<void*>(&hookedCoCreateInstance));
    installed += createInlineHook(pGlGetString,
        reinterpret_cast<void*>(&hookedGlGetString));

    bool complete = installed == 18;
    if (complete) {
        for (void* target : ownedHooks) {
            if (MH_EnableHook(target) != MH_OK) { complete = false; break; }
        }
    }
    if (!complete) {
        for (void* target : ownedHooks) {
            MH_DisableHook(target);
            MH_RemoveHook(target);
        }
        ownedHooks.clear();
        return 0;
    }
    return installed;
}


} // namespace
int configure(const char* payload) noexcept {
    try {
        if (!payload || strlen(payload) > 32768) return -1;
        auto next = std::make_shared<State>();
        next->identity.hwid_spoof_enabled = false;
        std::istringstream input(payload);
        std::string line;
        while (std::getline(input, line)) {
            const auto split = line.find('=');
            if (split == line.npos) return -2;
            auto key = line.substr(0, split), value = line.substr(split + 1);
            auto index = [&] { size_t used = 0; auto result = std::stoull(value, &used); if (used != value.size()) throw std::runtime_error("Invalid number"); return result; };
            if (key == "enabled") next->identity.hwid_spoof_enabled = value == "true";
            else if (key == "seed") next->identity.seed = index();
            else if (key == "model") next->identity.model = index();
            else if (key == "cpu.name") {
                const auto name = toWide(value);
                auto found = std::find_if(kPlatforms.begin(), kPlatforms.end(),
                    [&](const auto& platform) { return name == platform.cpu; });
                if (found == kPlatforms.end()) return -6;
                next->identity.cpu = static_cast<size_t>(found - kPlatforms.begin());
            }
            else if (key == "gpu.name") {
                const auto name = toWide(value);
                auto found = std::find_if(kGraphicsCards.begin(), kGraphicsCards.end(),
                    [&](const auto* gpu) { return name == gpu; });
                if (found == kGraphicsCards.end()) return -6;
                next->identity.gpu = static_cast<size_t>(found - kGraphicsCards.begin());
            }
            else if (key == "cpu") next->identity.cpu = value == "-1" ? profiles::Automatic : index();
            else if (key == "gpu") next->identity.gpu = value == "-1" ? profiles::Automatic : index();
            else if (key == "board") next->identity.board = value == "-1" ? profiles::Automatic : index();
            else if (key == "network") next->identity.network = value == "-1" ? profiles::Automatic : index();
            else if (key.size() == 6 && key.rfind("disk.",0) == 0 && key[5] >= '0' && key[5] <= '7')
                next->identity.disks[key[5]-'0'] = value == "-1" ? profiles::Automatic : index();
            else if (key.rfind("value.",0) == 0) next->identity.values[toWide(key.substr(6))] = toWide(value);
            else return -3;
        }
        profiles::validate(next->identity);
        next->hardware = profiles::hardware(next->identity);
        static std::mutex installation;
        static bool installed = false;
        std::lock_guard<std::mutex> lock(installation);
        if (next->identity.hwid_spoof_enabled && !installed) {
            resolveOriginals();
            if (installInlineHooks() != 18) return -4;
            installed = true;
        }
        std::atomic_store(&current, std::shared_ptr<const State>(next));
        return installed ? 18 : 0;
    } catch (...) { return -5; }
}
} // namespace sin30::hwid
