/*
 * wdhelper.exe - Windroid's companion inside the Wine environment.
 *
 * Usage: wdhelper.exe [-fit] [-max] [-status <file>] -- <command line>
 *
 * Starts <command line> and, while any program of the session runs:
 *   -fit   moves windows that are larger than the screen or partly off it back into the screen
 *          (resizable windows are shrunk to the screen, others are moved so their title bar shows);
 *   -max   maximizes the program's main window once, when it first appears (resizable windows only);
 *   always ends sub-installers that cannot work under Wine and would wait forever (Edge WebView2),
 *          with exit code 0, so the installer that started them goes on.
 * -status <file>: writes "exit=<code>" and "skipped=<name>" lines, read by the app afterwards.
 * Exits when the started program and every program it started have ended.
 */
#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <tlhelp32.h>
#include <wchar.h>

#define MAX_TRACKED 512

static BOOL opt_fit, opt_max, maximized_once;
static wchar_t status_path[MAX_PATH];
static HWND fitted[MAX_TRACKED];
static int fitted_count;
static DWORD helper_pid;

/* Processes of Wine itself and of Windroid: not "the program". */
static const wchar_t *SYSTEM_PROCESSES[] = {
    L"explorer.exe", L"services.exe", L"winedevice.exe", L"plugplay.exe", L"svchost.exe", L"rpcss.exe",
    L"winhandler.exe", L"wdhelper.exe", L"conhost.exe", L"start.exe", L"tabtip.exe", L"wineboot.exe",
    L"winemenubuilder.exe", L"mscorsvw.exe", L"dllhost.exe", NULL
};

/* Sub-installers that never finish under Wine (they need Microsoft Edge). Matched by prefix. */
static const wchar_t *STUCK_INSTALLERS[] = {
    L"microsoftedgewebview2", L"microsoftedgeupdate", L"microsoftedgesetup", L"medgesetup", NULL
};

static BOOL is_in(const wchar_t *name, const wchar_t **list, BOOL prefix) {
    for (int i = 0; list[i]; i++)
        if (prefix ? _wcsnicmp(name, list[i], wcslen(list[i])) == 0 : _wcsicmp(name, list[i]) == 0) return TRUE;
    return FALSE;
}

static void status_line(const wchar_t *fmt, ...) {
    if (!status_path[0]) return;
    wchar_t line[512];
    va_list ap; va_start(ap, fmt); _vsnwprintf(line, 511, fmt, ap); va_end(ap); line[511] = 0;
    char utf8[1024];
    int n = WideCharToMultiByte(CP_UTF8, 0, line, -1, utf8, sizeof(utf8) - 2, NULL, NULL);
    if (n <= 0) return;
    utf8[n - 1] = '\n';
    HANDLE f = CreateFileW(status_path, FILE_APPEND_DATA, FILE_SHARE_READ | FILE_SHARE_WRITE, NULL, OPEN_ALWAYS, 0, NULL);
    if (f == INVALID_HANDLE_VALUE) return;
    DWORD w; WriteFile(f, utf8, n, &w, NULL); CloseHandle(f);
}

/* Ends stuck sub-installers; returns the number of other (non-system) processes still running. */
static int scan_processes(void) {
    int others = 0;
    HANDLE snap = CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0);
    if (snap == INVALID_HANDLE_VALUE) return 1;
    PROCESSENTRY32W pe; pe.dwSize = sizeof(pe);
    for (BOOL ok = Process32FirstW(snap, &pe); ok; ok = Process32NextW(snap, &pe)) {
        if (pe.th32ProcessID == helper_pid || pe.th32ProcessID == 0) continue;
        if (is_in(pe.szExeFile, STUCK_INSTALLERS, TRUE)) {
            HANDLE h = OpenProcess(PROCESS_TERMINATE, FALSE, pe.th32ProcessID);
            if (h) { TerminateProcess(h, 0); CloseHandle(h); status_line(L"skipped=%ls", pe.szExeFile); }
            continue;
        }
        if (!is_in(pe.szExeFile, SYSTEM_PROCESSES, FALSE)) others++;
    }
    CloseHandle(snap);
    return others;
}

static BOOL already_fitted(HWND hwnd) {
    for (int i = 0; i < fitted_count; i++) if (fitted[i] == hwnd) return TRUE;
    return FALSE;
}

static BOOL CALLBACK fit_window(HWND hwnd, LPARAM unused) {
    (void)unused;
    if (!IsWindowVisible(hwnd) || IsIconic(hwnd)) return TRUE;
    DWORD pid; GetWindowThreadProcessId(hwnd, &pid);
    if (pid == helper_pid) return TRUE;
    wchar_t cls[64];
    if (GetClassNameW(hwnd, cls, 64) && (!wcscmp(cls, L"Progman") || !wcscmp(cls, L"Shell_TrayWnd") || !wcscmp(cls, L"#32769"))) return TRUE;
    LONG style = GetWindowLongW(hwnd, GWL_STYLE), exstyle = GetWindowLongW(hwnd, GWL_EXSTYLE);
    if ((style & WS_CHILD) || (exstyle & WS_EX_TOOLWINDOW)) return TRUE;

    RECT r, work;
    if (!GetWindowRect(hwnd, &r)) return TRUE;
    SystemParametersInfoW(SPI_GETWORKAREA, 0, &work, 0);
    int sw = work.right - work.left, sh = work.bottom - work.top;
    int w = r.right - r.left, h = r.bottom - r.top;
    if (w <= 1 || h <= 1) return TRUE;

    BOOL resizable = (style & WS_THICKFRAME) != 0;
    BOOL is_main = GetWindow(hwnd, GW_OWNER) == NULL && (style & WS_CAPTION) == WS_CAPTION;

    if (opt_max && !maximized_once && is_main && resizable && (style & WS_MAXIMIZEBOX) && !IsZoomed(hwnd)) {
        maximized_once = TRUE;
        ShowWindowAsync(hwnd, SW_MAXIMIZE);
        return TRUE;
    }
    if (!opt_fit || IsZoomed(hwnd)) return TRUE;

    BOOL too_big = w > sw || h > sh;
    BOOL off = r.left < work.left || r.top < work.top || r.right > work.right || r.bottom > work.bottom;
    if (!too_big && !off) return TRUE;
    /* Each window is fitted once; a program that moves its window back keeps its choice. */
    if (already_fitted(hwnd)) return TRUE;
    if (fitted_count < MAX_TRACKED) fitted[fitted_count++] = hwnd;

    int nw = w, nh = h;
    if (resizable) { if (nw > sw) nw = sw; if (nh > sh) nh = sh; }
    int x = r.left, y = r.top;
    if (x + nw > work.right) x = work.right - nw;
    if (y + nh > work.bottom) y = work.bottom - nh;
    if (x < work.left) x = work.left;
    if (y < work.top) y = work.top;   /* the title bar always stays reachable */
    SetWindowPos(hwnd, NULL, x, y, nw, nh, SWP_NOZORDER | SWP_NOACTIVATE | (resizable ? 0 : SWP_NOSIZE));
    return TRUE;
}

/* Skips one argument of a Windows command line (quotes as CommandLineToArgvW does). */
static const wchar_t *skip_arg(const wchar_t *p) {
    BOOL q = FALSE;
    while (*p == L' ' || *p == L'\t') p++;
    for (; *p; p++) {
        if (*p == L'"') q = !q;
        else if (!q && (*p == L' ' || *p == L'\t')) break;
    }
    while (*p == L' ' || *p == L'\t') p++;
    return p;
}

static const wchar_t *next_arg(const wchar_t *p, wchar_t *out, int max) {
    while (*p == L' ' || *p == L'\t') p++;
    int n = 0; BOOL q = FALSE;
    for (; *p; p++) {
        if (*p == L'"') { q = !q; continue; }
        if (!q && (*p == L' ' || *p == L'\t')) break;
        if (n < max - 1) out[n++] = *p;
    }
    out[n] = 0;
    while (*p == L' ' || *p == L'\t') p++;
    return p;
}

int WINAPI wWinMain(HINSTANCE inst, HINSTANCE prev, LPWSTR unused, int show) {
    (void)inst; (void)prev; (void)unused; (void)show;
    helper_pid = GetCurrentProcessId();
    const wchar_t *p = skip_arg(GetCommandLineW());   /* our own name */
    wchar_t arg[MAX_PATH];
    for (;;) {
        const wchar_t *after = next_arg(p, arg, MAX_PATH);
        if (!wcscmp(arg, L"-fit")) opt_fit = TRUE;
        else if (!wcscmp(arg, L"-max")) opt_max = TRUE;
        else if (!wcscmp(arg, L"-status")) { after = next_arg(after, status_path, MAX_PATH); DeleteFileW(status_path); }
        else if (!wcscmp(arg, L"--")) { p = after; break; }
        else break;   /* no "--": the rest is the command line */
        p = after;
    }
    if (!*p) return 2;

    size_t len = wcslen(p);
    wchar_t *cmd = HeapAlloc(GetProcessHeap(), 0, (len + 1) * sizeof(wchar_t));
    memcpy(cmd, p, (len + 1) * sizeof(wchar_t));
    STARTUPINFOW si; ZeroMemory(&si, sizeof(si)); si.cb = sizeof(si);
    PROCESS_INFORMATION pi;
    if (!CreateProcessW(NULL, cmd, NULL, NULL, FALSE, 0, NULL, NULL, &si, &pi)) {
        status_line(L"startfail=%lu", GetLastError());
        return 1;
    }
    CloseHandle(pi.hThread);

    BOOL main_done = FALSE;
    DWORD exit_code = 0;
    int idle = 0;
    for (;;) {
        if (!main_done && WaitForSingleObject(pi.hProcess, 0) == WAIT_OBJECT_0) {
            GetExitCodeProcess(pi.hProcess, &exit_code);
            status_line(L"exit=0x%08lx", exit_code);
            main_done = TRUE;
        }
        int others = scan_processes();
        if (opt_fit || opt_max) EnumWindows(fit_window, 0);
        if (main_done && others == 0) { if (++idle >= 6) break; } else idle = 0;
        Sleep(400);
    }
    CloseHandle(pi.hProcess);
    return (int)exit_code;
}
