/* The checks electron-builder's NSIS installers run through PowerShell must get true answers
 * (runtime/helper/wdpowershell.c): available, not restricted, the app is not running. */
#include <windows.h>
#include <stdio.h>
static DWORD ps(const char *cmd) {
    char line[2048]; STARTUPINFOA si = { sizeof si }; PROCESS_INFORMATION pi; DWORD code = 999;
    snprintf(line, sizeof line, "\"C:\\windows\\system32\\WindowsPowerShell\\v1.0\\powershell.exe\" -NoProfile -NonInteractive -C \"%s\"", cmd);
    if (!CreateProcessA(NULL, line, NULL, NULL, FALSE, 0, NULL, NULL, &si, &pi)) return 998;
    WaitForSingleObject(pi.hProcess, 60000); GetExitCodeProcess(pi.hProcess, &code);
    CloseHandle(pi.hProcess); CloseHandle(pi.hThread);
    return code;
}
int main(void) {
    int fail = 0; DWORD r;
    SetEnvironmentVariableA("ELECTRON_BUILDER_PROCESS_PATH_FILTER_INSTDIR", "C:\\users\\xuser\\AppData\\Local\\Programs\\NotInstalledApp");
    r = ps("$env:PSModulePath = $PSHOME + '\\Modules'; if (Get-Command Get-CimInstance -ErrorAction SilentlyContinue) { exit 37 } else { exit 1 }");
    printf("probe=%lu\n", r); if (r != 37) fail = 1;
    r = ps("if ((Get-ExecutionPolicy -Scope Process) -eq 'Restricted') { exit 1 } else { exit 0 }");
    printf("policy=%lu\n", r); if (r != 0) fail = 1;
    r = ps("try { if (@(Get-CimInstance -ClassName Win32_Process -ErrorAction Stop | ? {$_.Path -and ($env:ELECTRON_BUILDER_PROCESS_PATH_FILTER_INSTDIR -and $_.Path.StartsWith($env:ELECTRON_BUILDER_PROCESS_PATH_FILTER_INSTDIR + '\\', 'CurrentCultureIgnoreCase'))}).Count -gt 0) { exit 0 } else { exit 1 } } catch { exit 3 }");
    printf("app_running=%lu\n", r); if (r != 1) fail = 1;
    r = ps("if ((Get-CimInstance -ClassName Win32_Process | ? {$_.Path -and $_.Path.StartsWith('C:\\windows\\system32', 'CurrentCultureIgnoreCase')}).Count -gt 0) { exit 0 } else { exit 1 }");
    printf("system_running=%lu\n", r); if (r != 0) fail = 1;
    printf("%s powershell.installer_checks\n", fail ? "FAIL" : "PASS");
    return fail;
}
