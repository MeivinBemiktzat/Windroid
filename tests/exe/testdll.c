/* Windroid test DLL: exported function used by wdtest.exe to verify DLL loading. */
#include <windows.h>
__declspec(dllexport) int __cdecl wd_add(int a, int b) { return a + b; }
BOOL WINAPI DllMain(HINSTANCE h, DWORD reason, LPVOID r) { (void)h; (void)reason; (void)r; return TRUE; }
