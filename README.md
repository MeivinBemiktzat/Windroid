<p align="center"><img src="logo.png" width="376" height="128" alt="Windroid" /></p>

# Windroid

**Windroid** מריצה תוכנות Windows (‏EXE, ‏MSI, תוכנות ניידות, קיצורי LNK וקובצי BAT) על מכשירי אנדרואיד.
לחיצה על קובץ EXE או MSI במנהל הקבצים פותחת אותו ישירות. אפשר להוסיף כל תוכנה כאייקון במסך הבית ולהפעיל אותה כמו אפליקציה רגילה.

> ⚠️ **גרסת אלפא.** הגרסה מבוססת על Winlator 11.2 ועדיין לא נבדקה באופן נרחב על מכשירים. ייתכנו תקלות.

## איך זה עובד
* **‏[Wine](https://www.winehq.org)** מממש מחדש את ה-API של Windows. לא רצה כאן מערכת Windows אמיתית ולא מכונה וירטואלית.
* **‏[Box64](https://github.com/ptitSeb/box64)** מתרגם את קוד המעבד x86/x64 של התוכנה לקוד ARM64 בזמן ריצה (JIT).
* **גרפיקה:** ‏DXVK / VKD3D / WineD3D מעל Vulkan. בשבבי Adreno משתמשים ב-Turnip, ובשאר המכשירים ב-VirGL / Zink / Vortek.
* **‏rootfs** מבוסס glibc ומכיל את Wine. הוא נפרס פעם אחת בהפעלה הראשונה, וכל תוכנה רצה בתוך "מכולה" (‏Wine prefix).

## מה Windroid מוסיפה על Winlator
| תכונה | פירוט |
|---|---|
| **"הפעלה עם Windroid"** | אפשר לפתוח קובצי EXE, ‏MSI, ‏LNK, ‏BAT, ‏CMD ו-COM ישירות ממנהל קבצים, מהדפדפן או משיתוף. אם הקובץ נמצא בזיכרון הטלפון הוא רץ במקומו (כדי שקובצי ה-DLL שלידו יימצאו). אחרת הוא מועתק לכונן C:. |
| **מכולה אוטומטית** | משתמש חדש לא צריך להגדיר דבר. מכולת ברירת מחדל נוצרת בפעם הראשונה שפותחים תוכנה. |
| **תוכנה כאפליקציה** | בתפריט של כל קיצור דרך או קובץ EXE יש אפשרות "הוספה למסך הבית". התוכנה מקבלת אייקון משלה במסך הבית, ונסגרת כמו אפליקציה רגילה. |
| **כונן F:** | הזיכרון המשותף של המכשיר כולו זמין לתוכנות בכונן F: (במכולות ש-Windroid יוצרת). |
| **עברית** | ממשק מלא בעברית ולוקאל `he_IL.UTF-8` בתוך סביבת Wine. |
| **אפליקציה נפרדת** | שם החבילה הוא `com.windroid`, ולכן אפשר להתקין אותה לצד Winlator. |

## דרישות
* מכשיר **ARM64** (‏arm64-v8a) עם **Android 8.0** ומעלה.
* כ-**700MB** פנויים אחרי ההתקנה (ה-APK שוקל כ-150MB), ומומלץ 4GB ראם ומעלה.
* מומלץ מעבד Snapdragon (‏Adreno) לגרפיקה תלת-ממדית.

## התקנה
1. מורידים את קובץ `Windroid-*-arm64.apk` מעמוד ה-[Releases](../../releases).
2. מתקינים, פותחים את האפליקציה, מאשרים גישה לקבצים וממתינים לסיום התקנת קובצי המערכת.
3. בוחרים קובץ EXE או MSI במנהל הקבצים ובוחרים "הפעלה עם Windroid".

## בנייה מקוד המקור
```bash
# דרישות: JDK 17+, Android SDK, NDK 24.0.8215888, CMake 3.22.1
./gradlew assembleRelease
```
קובצי ה-rootfs ב-`app/src/main/assets` כבר עברו תיקון לשם החבילה `com.windroid`. כדי לעדכן אותם מגרסה חדשה של Winlator, מריצים:
```bash
pip install zstandard
python3 tools/rebrand_assets.py --locale-dir <compiled-locales> app/src/main/assets
```
פרטים נוספים במסמך [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## רישיון וקרדיטים
Windroid היא fork של **[Winlator](https://github.com/brunodev85/winlator)** מאת brunodev85. היא מופצת תחת אותו רישיון, **‏GNU LGPL 2.1** (ראו `LICENSE`), ופירוט השינויים נמצא בקובץ [NOTICE.md](NOTICE.md).
רכיבי צד שלישי: Wine, ‏Box64, ‏Mesa (‏Turnip/Zink/VirGL), ‏DXVK, ‏VKD3D, ‏CNC DDraw ו-GLIBC patches של Termux Pacman. כל רכיב כפוף לרישיון שלו.

---

## English

**Windroid** runs Windows programs (EXE, MSI, portable apps, LNK, BAT) on Android devices with Wine and Box64. You can open an `.exe` or `.msi` straight from any file manager, and pin a program to the home screen so it starts like a regular Android app. It is a fork of [Winlator](https://github.com/brunodev85/winlator), LGPL-2.1, and adds:
* "Run with Windroid" for Windows files from file managers, browsers and the share sheet.
* An automatic default container.
* Home-screen shortcuts for programs.
* F: mapped to shared storage.
* Hebrew UI and an `he_IL` locale.
* A separate package id (`com.windroid`).

Alpha quality: see [RELEASE_NOTES.md](RELEASE_NOTES.md).
