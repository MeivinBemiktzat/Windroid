/* Windroid Hebrew text test: for each font an old or new Windows program may use, checks that
 * Hebrew letters exist in the font Wine actually selects (missing glyphs show as boxes/bars),
 * and that the ANSI code page is Hebrew (1255), so non-Unicode programs show Hebrew, not gibberish.
 * Prints PASS/FAIL lines; exit code = number of failures. */
#include <windows.h>
#include <stdio.h>

static int fails;

/* Draws [text] with the font into a monochrome bitmap and returns a checksum of the pixels. */
static unsigned render(HDC dc, const WCHAR *text, int len, int *ink) {
    HDC mem = CreateCompatibleDC(dc);
    HBITMAP bmp = CreateBitmap(400, 60, 1, 1, NULL);
    HGDIOBJ oldb = SelectObject(mem, bmp), oldf = SelectObject(mem, GetCurrentObject(dc, OBJ_FONT));
    RECT rc = {0, 0, 400, 60}; FillRect(mem, &rc, GetStockObject(WHITE_BRUSH));
    SetTextColor(mem, RGB(0, 0, 0)); SetBkMode(mem, TRANSPARENT);
    TextOutW(mem, 2, 2, text, len);
    BYTE bits[60 * 50]; int got = GetBitmapBits(bmp, sizeof bits, bits);
    unsigned h = 2166136261u; *ink = 0;
    for (int i = 0; i < got; i++) { h = (h ^ bits[i]) * 16777619u; for (int b = 0; b < 8; b++) if (!(bits[i] & (1 << b))) (*ink)++; }
    SelectObject(mem, oldf); SelectObject(mem, oldb); DeleteObject(bmp); DeleteDC(mem);
    return h;
}

static void check_font(const char *label, HFONT font) {
    HDC dc = CreateCompatibleDC(NULL);
    HGDIOBJ old = SelectObject(dc, font);
    WCHAR face[LF_FACESIZE] = L"";
    GetTextFaceW(dc, LF_FACESIZE, face);
    /* Four different Hebrew letters vs. four characters no font has: if they draw the same
     * (boxes/bars), the Hebrew letters are missing. Also catches an empty drawing. */
    static const WCHAR heb[] = L"\x05E9\x05DC\x05D5\x05DD", none[] = L"\xE000\xE001\xE002\xE003";
    int inkH, inkN;
    unsigned h = render(dc, heb, 4, &inkH), n = render(dc, none, 4, &inkN);
    int missing = (h == n) || inkH == 0;
    char faceA[64]; WideCharToMultiByte(CP_UTF8, 0, face, -1, faceA, sizeof faceA, NULL, NULL);
    printf("%s font.%s (selected: %s)%s\n", missing ? "FAIL" : "PASS", label, faceA, missing ? " - Hebrew draws as boxes/bars" : "");
    if (missing) fails++;
    SelectObject(dc, old); DeleteDC(dc);
}

static HFONT named(const char *face, int charset) {
    return CreateFontA(-13, 0, 0, 0, FW_NORMAL, 0, 0, 0, charset, 0, 0, 0, 0, face);
}

int main(void) {
    setvbuf(stdout, NULL, _IONBF, 0);
    UINT acp = GetACP();
    printf("%s codepage.ansi=%u\n", acp == 1255 ? "PASS" : "FAIL", acp); if (acp != 1255) fails++;
    /* An ANSI string in Windows-1255, as old (non-Unicode) programs store Hebrew. */
    const char ansi[] = "\xF9\xEC\xE5\xED"; WCHAR back[8] = L"";
    MultiByteToWideChar(CP_ACP, 0, ansi, -1, back, 8);
    int ok = back[0] == 0x05E9 && back[3] == 0x05DD;
    printf("%s codepage.ansi_hebrew_text\n", ok ? "PASS" : "FAIL"); if (!ok) fails++;

    check_font("SYSTEM_FONT", (HFONT)GetStockObject(SYSTEM_FONT));
    check_font("DEFAULT_GUI_FONT", (HFONT)GetStockObject(DEFAULT_GUI_FONT));
    check_font("ANSI_VAR_FONT", (HFONT)GetStockObject(ANSI_VAR_FONT));
    check_font("ANSI_FIXED_FONT", (HFONT)GetStockObject(ANSI_FIXED_FONT));
    check_font("SYSTEM_FIXED_FONT", (HFONT)GetStockObject(SYSTEM_FIXED_FONT));
    NONCLIENTMETRICSW ncm = { sizeof ncm };
    SystemParametersInfoW(SPI_GETNONCLIENTMETRICS, sizeof ncm, &ncm, 0);
    check_font("message_font", CreateFontIndirectW(&ncm.lfMessageFont));
    check_font("menu_font", CreateFontIndirectW(&ncm.lfMenuFont));
    check_font("caption_font", CreateFontIndirectW(&ncm.lfCaptionFont));
    const char *faces[] = { "MS Sans Serif", "MS Shell Dlg", "MS Shell Dlg 2", "System", "Fixedsys", "Terminal",
                            "Small Fonts", "Courier", "MS Serif", "Arial", "Tahoma", "Times New Roman",
                            "Courier New", "Segoe UI", "David", "Miriam", "Verdana", "Microsoft Sans Serif", "Georgia", "Trebuchet MS",
                            "Comic Sans MS", "Impact", "Arial Black", "Andale Mono", "Calibri", "Gisha", "Narkisim" };
    for (int i = 0; i < (int)(sizeof faces / sizeof *faces); i++) {
        char label[80];
        snprintf(label, sizeof label, "%s,hebrew", faces[i]); check_font(label, named(faces[i], HEBREW_CHARSET));
        snprintf(label, sizeof label, "%s,default", faces[i]); check_font(label, named(faces[i], DEFAULT_CHARSET));
    }
    printf("%s wdfonts (%d failures)\n", fails ? "FAIL" : "PASS", fails);
    return fails;
}
