/* Engine test for wdhelper: like an installer, starts a WebView2 installer and waits for it
 * (it never ends by itself); logs "continued" to C:\wdwait.log when the wait is over. */
#include <windows.h>
#include <stdio.h>
int main(void) {
    STARTUPINFOA si = {sizeof(si)}; PROCESS_INFORMATION pi;
    char cmd[] = "MicrosoftEdgeWebView2RuntimeInstaller.exe /silent /install";
    if (!CreateProcessA(NULL, cmd, NULL, NULL, FALSE, 0, NULL, NULL, &si, &pi)) { printf("start failed %lu\n", GetLastError()); return 1; }
    WaitForSingleObject(pi.hProcess, INFINITE);
    DWORD code; GetExitCodeProcess(pi.hProcess, &code);
    FILE *f = fopen("C:\\wdwait.log", "w"); fprintf(f, "continued exit=%lu\n", code); fclose(f);
    return 0;
}
