/* Engine test for wdhelper -fit: opens a resizable window larger than the screen and a fixed-size
 * window partly off-screen, then logs where they ended up (C:\wdbig.log). */
#include <windows.h>
#include <stdio.h>
static LRESULT CALLBACK proc(HWND h, UINT m, WPARAM w, LPARAM l) {
    if (m == WM_DESTROY) { PostQuitMessage(0); return 0; }
    return DefWindowProcA(h, m, w, l);
}
int WINAPI WinMain(HINSTANCE i, HINSTANCE p, LPSTR c, int s) {
    WNDCLASSA wc = {0}; wc.lpfnWndProc = proc; wc.hInstance = i; wc.lpszClassName = "wdbig";
    wc.hbrBackground = (HBRUSH)(COLOR_WINDOW + 1); wc.hCursor = LoadCursor(NULL, IDC_ARROW);
    RegisterClassA(&wc);
    HWND big = CreateWindowA("wdbig", "big", WS_OVERLAPPEDWINDOW, 50, 50, 2400, 1600, NULL, NULL, i, NULL);
    HWND fixed = CreateWindowA("wdbig", "fixed", WS_CAPTION | WS_SYSMENU, -300, 500, 600, 400, NULL, NULL, i, NULL);
    ShowWindow(big, SW_SHOW); ShowWindow(fixed, SW_SHOW);
    DWORD start = GetTickCount();
    MSG msg;
    while (GetTickCount() - start < 15000) {
        while (PeekMessageA(&msg, NULL, 0, 0, PM_REMOVE)) { TranslateMessage(&msg); DispatchMessageA(&msg); }
        Sleep(50);
    }
    RECT a, b, work; GetWindowRect(big, &a); GetWindowRect(fixed, &b);
    SystemParametersInfoA(SPI_GETWORKAREA, 0, &work, 0);
    FILE *f = fopen("C:\\wdbig.log", "w");
    fprintf(f, "work %ld %ld %ld %ld\nbig %ld %ld %ld %ld\nfixed %ld %ld %ld %ld\n",
            work.left, work.top, work.right, work.bottom, a.left, a.top, a.right, a.bottom, b.left, b.top, b.right, b.bottom);
    fclose(f);
    return 0;
}
