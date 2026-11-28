#include "sin30°.h"

#include <cstdarg>
#include <cstdio>
#include <mutex>

namespace sin30::log {

namespace {
    std::mutex g_mutex;
    HANDLE g_file = INVALID_HANDLE_VALUE;

    void write_line(const char* level, const char* fmt, va_list ap) {
        std::lock_guard<std::mutex> lock(g_mutex);

        SYSTEMTIME st;
        GetLocalTime(&st);

        char buf[2048];
        int prefix = std::snprintf(buf, sizeof buf,
                                   "[%02d:%02d:%02d.%03d %s] ",
                                   st.wHour, st.wMinute, st.wSecond,
                                   st.wMilliseconds, level);
        if (prefix < 0) prefix = 0;
        int body = std::vsnprintf(buf + prefix, sizeof buf - prefix - 2, fmt, ap);
        if (body < 0) body = 0;
        int total = prefix + body;
        if (total > (int)sizeof buf - 2) total = (int)sizeof buf - 2;
        buf[total++] = '\r';
        buf[total++] = '\n';

        OutputDebugStringA(buf);

        if (g_file != INVALID_HANDLE_VALUE) {
            DWORD written = 0;
            WriteFile(g_file, buf, (DWORD)total, &written, nullptr);
            FlushFileBuffers(g_file);
        }
    }
}

void init() {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_file != INVALID_HANDLE_VALUE) return;

    wchar_t tmp[MAX_PATH];
    DWORD n = GetTempPathW(MAX_PATH, tmp);
    if (n == 0 || n > MAX_PATH) return;

    wchar_t path[MAX_PATH];
    std::swprintf(path, MAX_PATH, L"%ssin30.log", tmp);

    // Append, and share the handle: several injected processes (a restart while an
    // older one is still running, or two game instances) write the same file. With
    // CREATE_ALWAYS + FILE_SHARE_READ the second process failed to open it and lost
    // every log line silently, which made a crash look unexplainable.
    g_file = CreateFileW(path, GENERIC_WRITE,
                         FILE_SHARE_READ | FILE_SHARE_WRITE | FILE_SHARE_DELETE,
                         nullptr, OPEN_ALWAYS, FILE_ATTRIBUTE_NORMAL, nullptr);

    if (g_file == INVALID_HANDLE_VALUE) {
        // An older copy of this DLL may still hold sin30.log with the previous,
        // reader-only share mode. Fall back to a per-process file instead of
        // dropping the log.
        std::swprintf(path, MAX_PATH, L"%ssin30-%lu.log", tmp,
                      static_cast<unsigned long>(GetCurrentProcessId()));
        g_file = CreateFileW(path, GENERIC_WRITE,
                             FILE_SHARE_READ | FILE_SHARE_WRITE | FILE_SHARE_DELETE,
                             nullptr, OPEN_ALWAYS, FILE_ATTRIBUTE_NORMAL, nullptr);
    }
    if (g_file == INVALID_HANDLE_VALUE) return;

    LARGE_INTEGER end{};
    const BOOL have_end = SetFilePointerEx(g_file, LARGE_INTEGER{}, &end, FILE_END);
    if (!have_end || end.QuadPart == 0) {
        SetFilePointer(g_file, 0, nullptr, FILE_BEGIN);
    } else {
        // Separate runs with a marker so a tail of the log is unambiguous.
        const char marker[] = "\r\n===== sin30 attach =====\r\n";
        DWORD written = 0;
        WriteFile(g_file, marker, (DWORD)(sizeof(marker) - 1), &written, nullptr);
    }
}

void info(const char* fmt, ...) {
    va_list ap; va_start(ap, fmt);
    write_line("INFO", fmt, ap);
    va_end(ap);
}

void error(const char* fmt, ...) {
    va_list ap; va_start(ap, fmt);
    write_line("ERROR", fmt, ap);
    va_end(ap);
}

} // namespace sin30::log
