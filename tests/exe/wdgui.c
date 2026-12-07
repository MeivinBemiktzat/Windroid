/*
 * Windroid GUI test: creates a window with controls, paints with GDI, logs the
 * messages it receives (keyboard, mouse, paint) to C:\wdgui.log, and closes
 * itself after a timeout so it can run unattended.
 */
#include <windows.h>
#include <stdio.h>

static FILE *logf;
static HFONT uifont;
static void lg(const char *s) { if (logf) { fprintf(logf, "%s\n", s); fflush(logf); } }

static LRESULT CALLBACK wndproc(HWND hwnd, UINT msg, WPARAM wp, LPARAM lp) {
    char b[96];
    switch (msg) {
    case WM_CREATE: {
        NONCLIENTMETRICSW ncm = { sizeof ncm };
        SystemParametersInfoW(SPI_GETNONCLIENTMETRICS, sizeof ncm, &ncm, 0);
        ncm.lfMessageFont.lfHeight = -18;
        uifont = CreateFontIndirectW(&ncm.lfMessageFont);   /* the font real programs use (MS Shell Dlg / Tahoma) */
        HWND b = CreateWindowW(L"BUTTON", L"\x05DC\x05D7\x05E5 \x05DB\x05D0\x05DF", WS_CHILD | WS_VISIBLE, 20, 120, 160, 32, hwnd, (HMENU)1, NULL, NULL);
        SendMessageW(b, WM_SETFONT, (WPARAM)uifont, TRUE);
        HWND e = CreateWindowW(L"EDIT", L"Windroid", WS_CHILD | WS_VISIBLE | WS_BORDER, 20, 170, 240, 26, hwnd, (HMENU)2, NULL, NULL);
        SendMessageW(e, WM_SETFONT, (WPARAM)uifont, TRUE);
        SetTimer(hwnd, 1, (UINT)(GetEnvironmentVariableA("WDGUI_NOTIMEOUT", NULL, 0) ? 0x7fffffff : 90000), NULL);
        lg("WM_CREATE"); return 0; }
    case WM_PAINT: {
        PAINTSTRUCT ps; HDC dc = BeginPaint(hwnd, &ps);
        HBRUSH br = CreateSolidBrush(RGB(21, 101, 192)); RECT r = {20, 20, 300, 100}; FillRect(dc, &r, br); DeleteObject(br);
        SelectObject(dc, uifont); SetBkMode(dc, TRANSPARENT); SetTextColor(dc, RGB(255, 255, 255));
        TextOutW(dc, 40, 50, L"Windroid GDI \x05E9\x05DC\x05D5\x05DD", 17);
        EndPaint(hwnd, &ps); lg("WM_PAINT"); return 0; }
    case WM_KEYDOWN: snprintf(b, sizeof b, "WM_KEYDOWN vk=%u scan=%u", (unsigned)wp, (unsigned)((lp >> 16) & 0x1ff)); lg(b); return 0;
    case WM_KEYUP: case WM_SYSKEYDOWN: case WM_SYSKEYUP:
        snprintf(b, sizeof b, "KEYMSG %04x vk=%u scan=%u", msg, (unsigned)wp, (unsigned)((lp >> 16) & 0x1ff)); lg(b);
        return DefWindowProcW(hwnd, msg, wp, lp);
    case WM_CHAR: snprintf(b, sizeof b, "WM_CHAR ch=%u", (unsigned)wp); lg(b); return 0;
    case WM_LBUTTONDOWN: snprintf(b, sizeof b, "WM_LBUTTONDOWN x=%d y=%d", LOWORD(lp), HIWORD(lp)); lg(b); return 0;
    case WM_RBUTTONDOWN: lg("WM_RBUTTONDOWN"); return 0;
    case WM_MOUSEWHEEL: lg("WM_MOUSEWHEEL"); return 0;
    case WM_COMMAND: if (LOWORD(wp) == 1) lg("BUTTON_CLICKED"); return 0;
    case WM_TIMER: lg("TIMEOUT"); DestroyWindow(hwnd); return 0;
    case WM_DESTROY: lg("WM_DESTROY"); PostQuitMessage(0); return 0;
    }
    return DefWindowProcW(hwnd, msg, wp, lp);
}

int WINAPI WinMain(HINSTANCE inst, HINSTANCE prev, LPSTR cmd, int show) {
    (void)prev; (void)cmd;
    logf = fopen("C:\\wdgui.log", "w");
    WNDCLASSW wc = {0}; wc.lpfnWndProc = wndproc; wc.hInstance = inst; wc.lpszClassName = L"WindroidTest";
    wc.hCursor = LoadCursor(NULL, IDC_ARROW); wc.hbrBackground = (HBRUSH)(COLOR_WINDOW + 1);
    RegisterClassW(&wc);
    HWND hwnd = CreateWindowW(L"WindroidTest", L"Windroid GUI Test", WS_OVERLAPPEDWINDOW, 0, 0, 360, 260, NULL, NULL, inst, NULL);
    lg(hwnd ? "WINDOW_CREATED" : "WINDOW_FAILED");
    (void)show; ShowWindow(hwnd, SW_SHOWNORMAL); UpdateWindow(hwnd);
    lg(IsWindowVisible(hwnd) ? "WINDOW_VISIBLE" : "WINDOW_HIDDEN");
    MSG m; while (GetMessageW(&m, NULL, 0, 0) > 0) { TranslateMessage(&m); DispatchMessageW(&m); }
    lg("EXIT"); if (logf) fclose(logf);
    return 0;
}
