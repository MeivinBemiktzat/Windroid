/*
 * wdpowershell.exe - Windroid's stand-in for powershell.exe inside program environments.
 *
 * Wine ships a stub powershell.exe that ignores its command and exits with 0. Installers read that 0
 * as an answer: the NSIS installers of Electron apps (electron-builder: Antigravity, VS Code forks,
 * Discord-like apps...) ask PowerShell whether the app is running, get "yes" and then loop forever
 * on "<App> is running. Click OK to close it". This replacement understands the few commands that
 * installers really send and answers them truthfully:
 *   - Get-Command <cmdlet>      -> the cmdlets below exist
 *   - Get-ExecutionPolicy       -> Unrestricted
 *   - Get-CimInstance/Get-WmiObject Win32_Process, Get-Process: the processes whose path starts with
 *     a StartsWith('...') literal or $env:NAME of the command, or whose name is given with -Name
 *   - Stop-Process on such a query: ends the matching processes
 *   - $PSVersionTable, Write-Host / Write-Output "text", exit N
 * "if (<condition>) { exit A } else { exit B }" picks A or B from the condition. Everything else
 * succeeds quietly, like the stub did.
 * Built for x64 and x86 (tools/build_helper.sh); the app puts it at
 * C:\windows\{system32,syswow64}\WindowsPowerShell\v1.0\powershell.exe.
 */
#include <windows.h>
#include <tlhelp32.h>
#include <wchar.h>
#include <wctype.h>
#include <stdio.h>
#include <stdlib.h>

#define MAXP 64
static WCHAR *prefixes[MAXP]; static int nprefix;
static DWORD skip_pids[MAXP]; static int nskip;
static WCHAR *names[MAXP]; static int nname;

static WCHAR *lower_dup(const WCHAR *s) {
    size_t n = wcslen(s); WCHAR *d = malloc((n + 1) * sizeof(WCHAR));
    for (size_t i = 0; i <= n; i++) d[i] = towlower(s[i]);
    return d;
}

static void out(const WCHAR *s) {
    char buf[4096]; int n = WideCharToMultiByte(GetConsoleOutputCP(), 0, s, -1, buf, sizeof buf, NULL, NULL);
    if (n > 0) { DWORD w; WriteFile(GetStdHandle(STD_OUTPUT_HANDLE), buf, n - 1, &w, NULL); WriteFile(GetStdHandle(STD_OUTPUT_HANDLE), "\r\n", 2, &w, NULL); }
}

/* Base64 (EncodedCommand: UTF-16LE text). */
static WCHAR *b64_utf16(const WCHAR *in) {
    static const char *T = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    size_t n = wcslen(in); unsigned char *b = malloc(n + 4); size_t o = 0; unsigned v = 0; int bits = 0;
    for (size_t i = 0; i < n; i++) {
        const char *p = (in[i] < 128) ? strchr(T, (char)in[i]) : NULL;
        if (!p || !in[i]) continue;
        v = (v << 6) | (unsigned)(p - T); bits += 6;
        if (bits >= 8) { bits -= 8; b[o++] = (unsigned char)(v >> bits); }
    }
    WCHAR *w = calloc(o / 2 + 1, sizeof(WCHAR)); memcpy(w, b, o & ~1u); free(b);
    return w;
}

/* The text of a quoted string starting at s ('...' or "..."), into a new buffer. */
static WCHAR *quoted(const WCHAR *s, const WCHAR **end) {
    while (*s == ' ' || *s == '(') s++;
    if (*s != '\'' && *s != '"') return NULL;
    WCHAR q = *s++; const WCHAR *e = wcschr(s, q); if (!e) return NULL;
    WCHAR *r = calloc(e - s + 1, sizeof(WCHAR)); memcpy(r, s, (e - s) * sizeof(WCHAR));
    if (end) *end = e + 1;
    return r;
}

/* $env:NAME at s -> its value (NULL when unset or empty). */
static WCHAR *env_at(const WCHAR *s, const WCHAR **end) {
    while (*s == ' ' || *s == '(') s++;
    if (_wcsnicmp(s, L"$env:", 5)) return NULL;
    s += 5; const WCHAR *b = s;
    while (iswalnum(*s) || *s == '_') s++;
    WCHAR name[256]; size_t n = s - b; if (!n || n > 255) return NULL;
    memcpy(name, b, n * sizeof(WCHAR)); name[n] = 0;
    if (end) *end = s;
    WCHAR val[MAX_PATH * 2]; DWORD got = GetEnvironmentVariableW(name, val, MAX_PATH * 2);
    if (!got || got >= MAX_PATH * 2) return NULL;
    /* "+ '\'" right after the variable */
    const WCHAR *t = s; while (*t == ' ') t++;
    if (*t == '+') { const WCHAR *e2; WCHAR *suf = quoted(t + 1, &e2); if (suf) { wcscat(val, suf); free(suf); if (end) *end = e2; } }
    return _wcsdup(val);
}

static void collect(const WCHAR *cmd) {
    const WCHAR *lc = lower_dup(cmd), *p;
    /* StartsWith('C:\...') / StartsWith($env:X + '\') */
    for (p = lc; (p = wcsstr(p, L"startswith(")); ) {
        const WCHAR *arg = cmd + (p - lc) + 11, *end = NULL; WCHAR *v = quoted(arg, &end);
        if (!v) v = env_at(arg, &end);
        if (v && *v && nprefix < MAXP) prefixes[nprefix++] = lower_dup(v);
        free(v); p += 11;
    }
    /* -ne $env:X_PID: processes to leave out */
    for (p = lc; (p = wcsstr(p, L"-ne ")); p += 4) {
        WCHAR *v = env_at(cmd + (p - lc) + 4, NULL);
        if (v) { if (nskip < MAXP) skip_pids[nskip++] = wcstoul(v, NULL, 10); free(v); }
    }
    /* Get-Process -Name x / Get-Process x / Name -eq 'x.exe' */
    for (p = lc; (p = wcsstr(p, L"-name")); p += 5) {
        WCHAR *v = quoted(cmd + (p - lc) + 5, NULL);
        if (!v) { const WCHAR *s = cmd + (p - lc) + 5; while (*s == ' ') s++; const WCHAR *b = s; while (*s && *s != ' ' && *s != ')' && *s != ';' && *s != '|' && *s != ',') s++;
            if (s > b) { v = calloc(s - b + 1, sizeof(WCHAR)); memcpy(v, b, (s - b) * sizeof(WCHAR)); } }
        if (v && *v && nname < MAXP) names[nname++] = lower_dup(v);
        free(v);
    }
    for (p = lc; (p = wcsstr(p, L"name -eq")); p += 8) {
        WCHAR *v = quoted(cmd + (p - lc) + 8, NULL); if (v && *v && nname < MAXP) names[nname++] = lower_dup(v); free(v);
    }
}

static BOOL name_matches(const WCHAR *exe) {
    WCHAR *l = lower_dup(exe); BOOL m = FALSE;
    for (int i = 0; i < nname && !m; i++) {
        size_t n = wcslen(names[i]);
        m = !wcscmp(l, names[i]) || (!wcsncmp(l, names[i], n) && !wcscmp(l + n, L".exe"));
    }
    free(l); return m;
}

/* Matching processes; ends them when kill is set. Returns how many matched. */
static int find_processes(BOOL kill) {
    if (!nprefix && !nname) return 0;
    DWORD self = GetCurrentProcessId(), parent = 0; int found = 0;
    HANDLE snap = CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0);
    if (snap == INVALID_HANDLE_VALUE) return 0;
    PROCESSENTRY32W pe = { sizeof pe };
    for (BOOL ok = Process32FirstW(snap, &pe); ok; ok = Process32NextW(snap, &pe))
        if (pe.th32ProcessID == self) parent = pe.th32ParentProcessID;
    pe.dwSize = sizeof pe;
    for (BOOL ok = Process32FirstW(snap, &pe); ok; ok = Process32NextW(snap, &pe)) {
        DWORD pid = pe.th32ProcessID; BOOL skip = pid == self || pid == parent || pid == 0;
        for (int i = 0; i < nskip; i++) if (skip_pids[i] == pid) skip = TRUE;
        if (skip) continue;
        BOOL match = name_matches(pe.szExeFile);
        if (!match && nprefix) {
            HANDLE h = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, FALSE, pid);
            if (h) {
                WCHAR path[MAX_PATH * 2]; DWORD n = MAX_PATH * 2;
                if (QueryFullProcessImageNameW(h, 0, path, &n)) {
                    WCHAR *l = lower_dup(path);
                    for (int i = 0; i < nprefix && !match; i++) match = !wcsncmp(l, prefixes[i], wcslen(prefixes[i]));
                    free(l);
                }
                CloseHandle(h);
            }
        }
        if (!match) continue;
        found++;
        if (kill) { HANDLE h = OpenProcess(PROCESS_TERMINATE, FALSE, pid); if (h) { TerminateProcess(h, 1); CloseHandle(h); } }
    }
    CloseHandle(snap);
    return found;
}

/* "{ exit N }" blocks after position p: the first (then) and the second (else). */
static BOOL exit_blocks(const WCHAR *lc, int *then_code, int *else_code) {
    const WCHAR *p = lc; int got = 0, codes[2];
    while (got < 2 && (p = wcschr(p, L'{'))) {
        const WCHAR *s = p + 1; while (*s == ' ') s++;
        if (!wcsncmp(s, L"exit", 4)) { s += 4; while (*s == ' ') s++; if (iswdigit(*s) || *s == '-') codes[got++] = _wtoi(s); }
        p++;
    }
    if (got < 1) return FALSE;
    *then_code = codes[0]; *else_code = got > 1 ? codes[1] : 0;
    return TRUE;
}

static int run(const WCHAR *cmd) {
    WCHAR *lc = lower_dup(cmd);
    BOOL has_if = wcsstr(lc, L"if (") || wcsstr(lc, L"if(");
    int then_code = 0, else_code = 0;
    BOOL blocks = has_if && exit_blocks(wcsstr(lc, L"if (") ? wcsstr(lc, L"if (") : wcsstr(lc, L"if("), &then_code, &else_code);

    if (wcsstr(lc, L"$psversiontable")) out(L"5.1.19041.1");

    BOOL query = wcsstr(lc, L"win32_process") || wcsstr(lc, L"get-process");
    if (wcsstr(lc, L"stop-process") || wcsstr(lc, L"taskkill")) {
        collect(cmd); find_processes(TRUE);
        return 0;
    }
    if (query) {
        collect(cmd);
        int n = find_processes(FALSE);
        if (blocks) return n > 0 ? then_code : else_code;
        if (wcsstr(lc, L".count")) { WCHAR b[16]; swprintf(b, 16, L"%d", n); out(b); }
        return n > 0 ? 0 : 1;
    }
    if (wcsstr(lc, L"get-command")) {
        BOOL known = wcsstr(lc, L"get-ciminstance") || wcsstr(lc, L"get-wmiobject") || wcsstr(lc, L"get-process") ||
                     wcsstr(lc, L"stop-process") || wcsstr(lc, L"get-executionpolicy");
        if (blocks) return known ? then_code : else_code;
        return known ? 0 : 1;
    }
    if (wcsstr(lc, L"get-executionpolicy")) {
        if (blocks) return else_code; /* never "Restricted" */
        out(L"Unrestricted"); return 0;
    }
    /* Write-Host / Write-Output 'text' */
    for (const WCHAR *k = lc; (k = wcsstr(k, L"write-")); k += 6) {
        const WCHAR *s = cmd + (k - lc); while (*s && *s != ' ') s++;
        WCHAR *v = quoted(s, NULL); if (v) { out(v); free(v); }
    }
    /* A plain "exit N" */
    const WCHAR *e = lc; while (*e == ' ') e++;
    if (!wcsncmp(e, L"exit", 4)) return _wtoi(e + 4);
    if (blocks) return then_code;
    return 0;
}

int wmain(int argc, WCHAR **argv) {
    WCHAR *cmd = NULL;
    for (int i = 1; i < argc; i++) {
        const WCHAR *a = argv[i];
        if (*a != '-' && *a != '/') {           /* bare command text */
            size_t len = 0; for (int j = i; j < argc; j++) len += wcslen(argv[j]) + 1;
            cmd = calloc(len + 1, sizeof(WCHAR));
            for (int j = i; j < argc; j++) { wcscat(cmd, argv[j]); if (j + 1 < argc) wcscat(cmd, L" "); }
            break;
        }
        const WCHAR *o = a + 1;
        if (!_wcsicmp(o, L"c") || !_wcsicmp(o, L"command")) {
            size_t len = 0; for (int j = i + 1; j < argc; j++) len += wcslen(argv[j]) + 1;
            cmd = calloc(len + 1, sizeof(WCHAR));
            for (int j = i + 1; j < argc; j++) { wcscat(cmd, argv[j]); if (j + 1 < argc) wcscat(cmd, L" "); }
            break;
        }
        if ((!_wcsicmp(o, L"e") || !_wcsicmp(o, L"ec") || !_wcsicmp(o, L"encodedcommand")) && i + 1 < argc) { cmd = b64_utf16(argv[i + 1]); break; }
        if ((!_wcsicmp(o, L"file") || !_wcsicmp(o, L"f")) && i + 1 < argc) return 0;  /* scripts: succeed */
        if (!_wcsicmp(o, L"version") || !_wcsicmp(o, L"v")) { i++; continue; }
        if (!_wcsicmp(o, L"executionpolicy") || !_wcsicmp(o, L"ep") || !_wcsicmp(o, L"windowstyle") || !_wcsicmp(o, L"w") ||
            !_wcsicmp(o, L"inputformat") || !_wcsicmp(o, L"outputformat") || !_wcsicmp(o, L"psconsolefile")) { i++; continue; }
    }
    if (!cmd) return 0;
    return run(cmd);
}
