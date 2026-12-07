/*
 * Windroid engine self-test (console).  Exercises the Windows APIs a typical
 * program needs and prints one line per check: "PASS <name>" / "FAIL <name>".
 * Exit code = number of failures.
 */
#include <windows.h>
#include <stdio.h>
#include <string.h>

static int failures = 0;
#define CHECK(name, cond) do { if (cond) printf("PASS %s\n", name); else { printf("FAIL %s (err=%lu)\n", name, GetLastError()); failures++; } fflush(stdout); } while (0)

static DWORD WINAPI worker(LPVOID p) { InterlockedIncrement((volatile LONG *)p); return 42; }

int main(int argc, char **argv) {
    if (argc > 1 && strcmp(argv[1], "--child") == 0) return 7;   /* child process mode */

    SYSTEM_INFO si; GetNativeSystemInfo(&si);
    printf("INFO arch=%s ptrsize=%d cpus=%lu\n",
           si.wProcessorArchitecture == PROCESSOR_ARCHITECTURE_AMD64 ? "x64" :
           si.wProcessorArchitecture == PROCESSOR_ARCHITECTURE_INTEL ? "x86" : "other",
           (int)sizeof(void *), si.dwNumberOfProcessors);

    /* files and directories */
    CreateDirectoryA("C:\\wdtest", NULL);
    HANDLE f = CreateFileA("C:\\wdtest\\a.txt", GENERIC_WRITE, 0, NULL, CREATE_ALWAYS, 0, NULL);
    DWORD n = 0; const char *msg = "windroid";
    BOOL ok = f != INVALID_HANDLE_VALUE && WriteFile(f, msg, 8, &n, NULL) && n == 8; CloseHandle(f);
    CHECK("file.write", ok);
    char buf[16] = {0}; f = CreateFileA("C:\\wdtest\\a.txt", GENERIC_READ, 0, NULL, OPEN_EXISTING, 0, NULL);
    ok = f != INVALID_HANDLE_VALUE && ReadFile(f, buf, 15, &n, NULL) && n == 8 && memcmp(buf, msg, 8) == 0; CloseHandle(f);
    CHECK("file.read", ok);
    CHECK("file.move", MoveFileExA("C:\\wdtest\\a.txt", "C:\\wdtest\\b.txt", MOVEFILE_REPLACE_EXISTING));
    WIN32_FIND_DATAA fd; HANDLE h = FindFirstFileA("C:\\wdtest\\*.txt", &fd);
    CHECK("file.find", h != INVALID_HANDLE_VALUE && strcmp(fd.cFileName, "b.txt") == 0); FindClose(h);
    CHECK("file.delete", DeleteFileA("C:\\wdtest\\b.txt"));
    CHECK("dir.remove", RemoveDirectoryA("C:\\wdtest"));

    /* memory */
    char *mem = VirtualAlloc(NULL, 1 << 20, MEM_COMMIT | MEM_RESERVE, PAGE_READWRITE);
    if (mem) { memset(mem, 0x5a, 1 << 20); }
    CHECK("memory.virtualalloc", mem && mem[12345] == 0x5a && VirtualFree(mem, 0, MEM_RELEASE));
    void *hp = HeapAlloc(GetProcessHeap(), HEAP_ZERO_MEMORY, 4096);
    CHECK("memory.heap", hp && HeapFree(GetProcessHeap(), 0, hp));

    /* threads + synchronisation */
    volatile LONG counter = 0; HANDLE th[4];
    for (int i = 0; i < 4; i++) th[i] = CreateThread(NULL, 0, worker, (LPVOID)&counter, 0, NULL);
    DWORD w = WaitForMultipleObjects(4, th, TRUE, 30000);
    DWORD code = 0; GetExitCodeThread(th[0], &code);
    CHECK("threads", w == WAIT_OBJECT_0 && counter == 4 && code == 42);
    for (int i = 0; i < 4; i++) CloseHandle(th[i]);

    /* DLL loading */
    HMODULE dll = LoadLibraryA("testdll.dll");
    typedef int (__cdecl *add_t)(int, int);
    add_t add = dll ? (add_t)GetProcAddress(dll, "wd_add") : NULL;
    CHECK("dll.load", dll != NULL);
    CHECK("dll.call", add && add(40, 2) == 42);
    CHECK("dll.system", GetProcAddress(GetModuleHandleA("kernel32.dll"), "CreateFileW") != NULL);

    /* registry */
    HKEY key; DWORD val = 1234, type, size = sizeof(DWORD), out = 0;
    ok = RegCreateKeyExA(HKEY_CURRENT_USER, "Software\\WindroidTest", 0, NULL, 0, KEY_ALL_ACCESS, NULL, &key, NULL) == ERROR_SUCCESS &&
         RegSetValueExA(key, "v", 0, REG_DWORD, (BYTE *)&val, sizeof val) == ERROR_SUCCESS &&
         RegQueryValueExA(key, "v", NULL, &type, (BYTE *)&out, &size) == ERROR_SUCCESS && out == 1234;
    if (ok) { RegCloseKey(key); RegDeleteKeyA(HKEY_CURRENT_USER, "Software\\WindroidTest"); }
    CHECK("registry", ok);

    /* child process */
    char self[MAX_PATH], cmd[MAX_PATH + 16]; GetModuleFileNameA(NULL, self, MAX_PATH);
    snprintf(cmd, sizeof cmd, "\"%s\" --child", self);
    STARTUPINFOA sti = { sizeof sti }; PROCESS_INFORMATION pi;
    ok = CreateProcessA(NULL, cmd, NULL, NULL, FALSE, 0, NULL, NULL, &sti, &pi);
    if (ok) { WaitForSingleObject(pi.hProcess, 60000); GetExitCodeProcess(pi.hProcess, &code); CloseHandle(pi.hProcess); CloseHandle(pi.hThread); }
    CHECK("process.create", ok && code == 7);

    /* unicode / Hebrew */
    WCHAR wide[16]; int len = MultiByteToWideChar(CP_UTF8, 0, "\xd7\xa9\xd7\x9c\xd7\x95\xd7\x9d", -1, wide, 16);
    CHECK("unicode.hebrew", len == 5 && wide[0] == 0x05E9);

    printf("RESULT failures=%d\n", failures);
    return failures;
}
