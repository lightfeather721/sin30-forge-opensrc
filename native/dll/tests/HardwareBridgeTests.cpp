#include "hwid/hardware_bridge.h"
#include <windows.h>
#include <wbemidl.h>
#include <oleauto.h>
#include <GL/gl.h>
#include <iostream>
#include <stdexcept>
#include <string>

static void require(bool value,const char* text) { if (!value) throw std::runtime_error(text); }
static std::wstring name() {
    wchar_t buffer[256]{}; DWORD length = 256;
    require(GetComputerNameW(buffer,&length),"GetComputerName"); return buffer;
}
static std::wstring registryCpu(const wchar_t* path = L"HARDWARE\\DESCRIPTION\\System\\CentralProcessor\\0",
        const wchar_t* property = L"ProcessorNameString") {
    HKEY key{}; require(RegOpenKeyExW(HKEY_LOCAL_MACHINE,path,0,KEY_READ,&key) == ERROR_SUCCESS,"CPU registry key");
    DWORD bytes = 0, type = 0;
    require(RegQueryValueExW(key,property,nullptr,&type,nullptr,&bytes) == ERROR_SUCCESS,"CPU registry size");
    std::wstring value(bytes/sizeof(wchar_t),L'\0');
    auto status = RegQueryValueExW(key,property,nullptr,&type,reinterpret_cast<BYTE*>(value.data()),&bytes);
    RegCloseKey(key); require(status == ERROR_SUCCESS,"CPU registry value");
    value.resize(wcslen(value.c_str())); return value;
}
static IWbemClassObject* query(const wchar_t* klass) {
    IWbemLocator* locator = nullptr; IWbemServices* services = nullptr; IEnumWbemClassObject* enumerator = nullptr;
    require(SUCCEEDED(CoCreateInstance(CLSID_WbemLocator,nullptr,CLSCTX_INPROC_SERVER,IID_IWbemLocator,reinterpret_cast<void**>(&locator))),"WMI locator");
    BSTR space = SysAllocString(L"ROOT\\CIMV2");
    HRESULT result = locator->ConnectServer(space,nullptr,nullptr,nullptr,0,nullptr,nullptr,&services); SysFreeString(space); locator->Release();
    require(SUCCEEDED(result),"WMI connect");
    result = CoSetProxyBlanket(services,RPC_C_AUTHN_WINNT,RPC_C_AUTHZ_NONE,nullptr,RPC_C_AUTHN_LEVEL_CALL,RPC_C_IMP_LEVEL_IMPERSONATE,nullptr,EOAC_NONE);
    require(SUCCEEDED(result),"WMI proxy");
    BSTR language = SysAllocString(L"WQL"), statement = SysAllocString((std::wstring(L"SELECT * FROM ")+klass).c_str());
    result = services->ExecQuery(language,statement,WBEM_FLAG_FORWARD_ONLY|WBEM_FLAG_RETURN_IMMEDIATELY,nullptr,&enumerator);
    SysFreeString(language); SysFreeString(statement); services->Release(); require(SUCCEEDED(result),"WMI query");
    IWbemClassObject* object = nullptr; ULONG returned = 0;
    result = enumerator->Next(15000,1,&object,&returned); enumerator->Release();
    require(SUCCEEDED(result) && returned == 1 && object,"WMI result"); return object;
}
static std::wstring value(IWbemClassObject* object,const wchar_t* property) {
    VARIANT result{}; VariantInit(&result); require(SUCCEEDED(object->Get(property,0,&result,nullptr,nullptr)),"WMI property");
    std::wstring text;
    if (result.vt == VT_BSTR && result.bstrVal) text = result.bstrVal;
    else if (result.vt == VT_I4) text = std::to_wstring(result.lVal);
    VariantClear(&result); return text;
}
static void expect(const wchar_t* klass,const wchar_t* property,const wchar_t* expected) {
    auto* object = query(klass); auto actual = value(object,property); object->Release();
    if (actual != expected) { std::wcerr << klass << L"." << property << L": " << actual << L" != " << expected << L"\n"; throw std::runtime_error("WMI value mismatch"); }
}
int main() {
    try {
        require(SUCCEEDED(CoInitializeEx(nullptr,COINIT_MULTITHREADED)),"COM initialize");
        const auto realName = name(), realCpu = registryCpu();
        const auto realSystemIdentifier = registryCpu(L"HARDWARE\\DESCRIPTION\\System", L"Identifier");
        HWND window = CreateWindowExW(0, L"STATIC", L"HWID query test", WS_POPUP, 0, 0, 32, 32,
                nullptr, nullptr, GetModuleHandleW(nullptr), nullptr);
        require(window != nullptr, "OpenGL test window");
        HDC dc = GetDC(window);
        PIXELFORMATDESCRIPTOR format{};
        format.nSize = sizeof(format); format.nVersion = 1;
        format.dwFlags = PFD_DRAW_TO_WINDOW | PFD_SUPPORT_OPENGL;
        format.iPixelType = PFD_TYPE_RGBA; format.cColorBits = 24;
        require(SetPixelFormat(dc, ChoosePixelFormat(dc, &format), &format), "OpenGL pixel format");
        HGLRC context = wglCreateContext(dc);
        require(context && wglMakeCurrent(dc, context), "OpenGL context");
        auto rawGl = reinterpret_cast<decltype(&glGetString)>(GetProcAddress(GetModuleHandleW(L"opengl32.dll"), "glGetString"));
        const std::string realRenderer(reinterpret_cast<const char*>(rawGl(GL_RENDERER)));
        const std::string base = "seed=11223344\nmodel=126\ncpu=17\ngpu=0\nboard=17\nnetwork=0\ndisk.0=0\nvalue.cpu.threads=24\nvalue.board.serial=BOARD-EDITOR-TEST\nvalue.bios.version=EDITOR-BIOS-1\nvalue.gpu.driver=EDITOR-DRIVER-1\nvalue.system.computer_name=SIN30-EDIT-TEST\nvalue.system.uuid=ABCDEF01-2345-6789-ABCD-EF0123456789\nvalue.disk.0.size=123456789000\n";
        require(sin30::hwid::configure((base+"enabled=true").c_str()) == 18,"Hardware hook installation");
        require(name() == L"SIN30-EDIT-TEST","Custom computer name");
        require(registryCpu() == L"AMD Ryzen 7 9800X3D 8-Core Processor","Custom CPU registry");
        require(registryCpu(L"HARDWARE\\DESCRIPTION\\System", L"Identifier") == realSystemIdentifier,
                "Unrelated registry Identifier must retain its original value");
        auto* cpu = query(L"Win32_Processor");
        require(value(cpu,L"Name") == L"AMD Ryzen 7 9800X3D 8-Core Processor","Custom CPU WMI");
        require(value(cpu,L"NumberOfLogicalProcessors") == L"24","Custom logical processors");
        expect(L"Win32_BaseBoard",L"SerialNumber",L"BOARD-EDITOR-TEST");
        expect(L"Win32_BIOS",L"Version",L"EDITOR-BIOS-1");
        expect(L"Win32_VideoController",L"DriverVersion",L"EDITOR-DRIVER-1");
        expect(L"Win32_ComputerSystemProduct",L"UUID",L"ABCDEF01-2345-6789-ABCD-EF0123456789");
        expect(L"Win32_DiskDrive",L"Size",L"123456789000");
        require(sin30::hwid::configure((base+"enabled=false").c_str()) == 18,"Disable hardware");
        require(name() == realName && registryCpu() == realCpu,"Disable restores original native results");
        require(value(cpu,L"Name") != L"AMD Ryzen 7 9800X3D 8-Core Processor" || realCpu == L"AMD Ryzen 7 9800X3D 8-Core Processor","Disable restores retained WMI object");
        require(sin30::hwid::configure((base+"enabled=true").c_str()) == 18,"Reenable hardware");
        require(value(cpu,L"Name") == L"AMD Ryzen 7 9800X3D 8-Core Processor","Reenable updates retained WMI object");
        require(sin30::hwid::configure("seed=0\nenabled=true") < 0,"Reject invalid profile");
        require(name() == L"SIN30-EDIT-TEST","Invalid profile preserves current identity");
        cpu->Release();
        require(sin30::hwid::configure((base+"enabled=false").c_str()) == 18,"Final disable");
        const char* preset = "seed=12345\nenabled=true\ncpu.name=13th Gen Intel(R) Core(TM) i7-13700K\n"
                "gpu.name=NVIDIA GeForce RTX 4070 SUPER\nvalue.cpu.threads=24";
        require(sin30::hwid::configure(preset) == 18, "Java preset name mapping");
        require(registryCpu() == L"13th Gen Intel(R) Core(TM) i7-13700K", "Preset CPU registry");
        expect(L"Win32_Processor", L"Name", L"13th Gen Intel(R) Core(TM) i7-13700K");
        expect(L"Win32_VideoController", L"Name", L"NVIDIA GeForce RTX 4070 SUPER");
        require(std::string(reinterpret_cast<const char*>(rawGl(GL_RENDERER))) ==
                "NVIDIA GeForce RTX 4070 SUPER/PCIe/SSE2", "Raw OpenGL renderer");
        require(std::string(reinterpret_cast<const char*>(glGetString(GL_VENDOR))) ==
                "NVIDIA Corporation", "Raw OpenGL vendor");
        require(sin30::hwid::configure("seed=12345\nenabled=true\ncpu.name=Unknown CPU") == -6,
                "Unknown preset rejected");
        require(registryCpu() == L"13th Gen Intel(R) Core(TM) i7-13700K", "Failed update preserves preset");
        require(sin30::hwid::configure("seed=54321\nenabled=true\n"
                "cpu.name=AMD Ryzen 7 5800X3D 8-Core Processor\n"
                "gpu.name=AMD Radeon RX 6800 XT\nvalue.cpu.threads=16") == 18, "AMD preset mapping");
        expect(L"Win32_Processor", L"Name", L"AMD Ryzen 7 5800X3D 8-Core Processor");
        expect(L"Win32_VideoController", L"Name", L"AMD Radeon RX 6800 XT");
        require(std::string(reinterpret_cast<const char*>(rawGl(GL_RENDERER))) == "AMD Radeon RX 6800 XT",
                "AMD raw OpenGL renderer");
        require(std::string(reinterpret_cast<const char*>(rawGl(GL_VENDOR))) == "ATI Technologies Inc.",
                "AMD raw OpenGL vendor");
        require(sin30::hwid::configure("seed=12345\nenabled=false") == 18, "Disable preset");
        require(registryCpu() == realCpu, "Preset disable restores CPU");
        require(std::string(reinterpret_cast<const char*>(rawGl(GL_RENDERER))) == realRenderer,
                "Disable restores raw OpenGL renderer");
        wglMakeCurrent(nullptr, nullptr); wglDeleteContext(context);
        ReleaseDC(window, dc); DestroyWindow(window);
        CoUninitialize();
        std::cout << "HWID query tests: registry, WMI, raw OpenGL, preset mapping, enable/disable and validation passed\n";
        return 0;
    } catch (const std::exception& error) { std::cerr << error.what() << "\n"; return 1; }
}
