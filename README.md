# Windroid

<div dir="rtl">

**Windroid** היא אפליקציית אנדרואיד שמריצה תוכנות Windows (קובצי EXE ו-MSI) על מכשירי ARM64, **ללא אינטרנט** ובלי Windows מלא. כל תוכנה שמוסיפים מקבלת סביבה נפרדת, נכנסת לספרייה של Windroid, ויכולה גם להופיע ברשימת האפליקציות של המכשיר כאפליקציה עם שם וסמל משלה.

> **מצב:** גרסת אלפא (0.2.0-alpha.1). המנוע נבדק בפועל (ראו "מה נבדק"), אבל האפליקציה המלאה **עדיין לא נבדקה על מכשיר אנדרואיד אמיתי** בסביבת הפיתוח. דיווחי בדיקה מתקבלים בברכה.

## איך זה עובד (ולמה זה לא "גשר")

אין דרך "לתרגם מראש" תוכנת Windows סגורה לאפליקציית אנדרואיד כמו שעושים עם קוד מקור. מה שאפשר, ומה ש-Windroid עושה:

| שכבה | רכיב | תפקיד |
|---|---|---|
| ממשקי Windows | **Wine 10.10** (כולל WoW64 ל-32 ביט) | מממש את ה-API של Windows: קבצים, רישום, חלונות, GDI, DirectX ועוד. זו שכבת תאימות, לא Windows ולא מכונה וירטואלית |
| מעבד | **Box64 0.4.4** (dynarec) | מתרגם קוד x86-64 לקוד ARM64 בזמן ריצה (תרגום, לא אמולציה של מחשב שלם) |
| גרפיקה | DXVK / WineD3D, Mesa (Turnip, Zink, VirGL), Vortek | Direct3D מתורגם ל-Vulkan או OpenGL ES |
| תצוגה | שרת X מובנה (Java) | מציג את חלונות התוכנה בתוך Windroid, עם מגע, מקלדת ועכבר |
| אנדרואיד | ממשק Compose חדש בעברית | ספרייה, הוספת תוכנה, סייר קבצים, הגדרות |

המנוע מבוסס על [Winlator](https://github.com/brunodev85/winlator-app) (LGPL-2.1); הממשק, ניהול התוכנות, המנתח וההפרדה בין סביבות הם של Windroid.

## מה זה מריץ

- תוכנות Windows של **x64 (64 ביט)** ושל **x86 (32 ביט)**, גרפיות ושורת פקודה, וחבילות MSI ותוכנות התקנה.
- גרפיקה: GDI, DirectDraw, Direct3D 9-11 (דרך DXVK/WineD3D), OpenGL ו-Vulkan. הביצועים תלויים במעבד הגרפי ובמנהל ההתקן שלו.
- **לא נתמך** (ומוצג כאזהרה לפני ההוספה): תוכנות DOS ו-Windows של 16 ביט; תוכנות שנבנו ל-Windows על ARM; מנהלי התקנים ותוכנות שדורשות גישה ברמת מערכת (הגנות העתקה ונגד רמאות). תוכנות **.NET** עדיין לא נתמכות, כי Wine Mono אינו כלול בגרסה זו.
- אין רשימת תאימות מובטחת: ההרצה בפועל היא הבדיקה הקובעת. חלק מהתוכנות יעבדו טוב, חלקן חלקית, וחלקן לא.

## דרישות

- מעבד **ARM64** ואנדרואיד **64 ביט**, אנדרואיד 8.0 (API 26) ומעלה.
  - מכשירי ARM32 בלבד, ואנדרואיד 32 ביט על חומרת ARM64, **אינם נתמכים**: Box64 ו-Wine WoW64 דורשים 64 ביט.
  - מכשירי x86/x86_64 לא נתמכים בגרסה זו.
- כ-900MB פנויים להתקנת המנוע. כל סביבת תוכנה תופסת עוד כ-60MB, ועוד גודל התוכנה עצמה. ספריות המערכת המשותפות מקושרות ולא מועתקות.
- זיכרון: 3GB ומעלה מומלץ. במכשירים חלשים יותר עדיף מצב גרפיקה "קל" ותוכנות פשוטות.
- Vulkan מומלץ לתלת-ממד. בלעדיו פועל מצב מוגבל (WineD3D/OpenGL).

## התקנה

1. הורידו את `Windroid-<גרסה>-arm64.apk` מעמוד ה-[Releases](../../releases) והתקינו אותו (יש לאשר "התקנה ממקורות לא ידועים").
2. בפתיחה הראשונה לוחצים "התחלה". רכיבי המנוע נפרסים מתוך האפליקציה עצמה, **בלי אינטרנט**, תוך כמה דקות.

## הוספת תוכנה

1. במסך הבית לוחצים **"הוספת תוכנה"** ובוחרים אחת מהאפשרויות: קובץ EXE/MSI, תיקיית תוכנה (לתוכנות ניידות שצריכות את קובצי ה-DLL שלידן), קובץ ZIP, או קובץ מתוך סייר הקבצים. אפשר גם "לפתוח עם Windroid" קובץ EXE מכל מנהל קבצים.
2. Windroid מנתחת את הקובץ ומציגה שם, סמל, ארכיטקטורה (x86/x64), סוג (גרפית, שורת פקודה או התקנה), .NET, יצרן, גרסה, תלויות (DLL) ואזהרות תאימות.
3. מאשרים שהמקור מוכר. אפשר לסמן "להוסיף גם לרשימת האפליקציות של המכשיר".
4. התוכנה **מועתקת** לסביבה נפרדת משלה (`C:\Programs\<שם>`). הקובץ המקורי לא משתנה.
5. מפעילים בהקשה אחת: מהספרייה, מרשימת האפליקציות של המכשיר, או מקיצור דרך במסך הבית.

**תוכנה כאפליקציה ברשימת האפליקציות:** Windroid בונה במכשיר אפליקציית קיצור זעירה (כ-10KB) עם שם התוכנה והסמל שלה, וחותמת עליה. אנדרואיד מבקש אישור להתקנה. לאפליקציה הזו אין הרשאות; היא רק מבקשת מ-Windroid להפעיל את התוכנה. כשהתוכנה רצה, השם והסמל שלה מופיעים במסך "האפליקציות האחרונות".

## הפרדה ואבטחה

- לכל תוכנה סביבה משלה: קידומת Wine, רישום, הגדרות, כונן C:, וקובצי מטמון והגדרות. הכונן Z: לא חושף את מערכת הקבצים של המנוע.
- סייר הקבצים ניגש רק לסביבות של Windroid ולתיקיות שהמשתמש בחר במפורש (Storage Access Framework). אין צורך בהרשאת אחסון רחבה כדי להוסיף ולהריץ תוכנות.
- **זו אינה הגנה מלאה (Sandbox):** כל התוכנות רצות תחת אותו משתמש אנדרואיד של Windroid, ותוכנה זדונית עלולה לגשת לקבצים של תוכנות אחרות ב-Windroid. הריצו רק תוכנות ממקור מוכר. לפני הוספה מוצגת אזהרה.
- אין פרסומות, אין טלמטריה, אין הרשמה ואין שירותים בתשלום.

## מגבלות ידועות (בגרסה זו)

- רצה **תוכנה אחת בכל פעם** (שרת X ומנוע אחד). ניסיון להפעיל תוכנה שנייה מציג הודעה והצעה לחזור לתוכנה שפועלת.
- תוכנות .NET אינן נתמכות (Wine Mono לא כלול).
- התוכנה מוצגת במסך מלא בתוך Windroid. חלונות מרובים של אותה תוכנה מנוהלים בתוך שולחן העבודה הווירטואלי שלה, לא כחלונות אנדרואיד נפרדים.
- ערכת הנושא הבהירה של Windows (msstyles) מוגדרת, אבל במסגרות החלונות של Wine עדיין עלול להופיע עיצוב קלסי.
- אין רשימת תאימות מאומתת, וביצועי תלת-ממד תלויים מאוד במכשיר.
- גודל ה-APK הוא כ-160MB, כי כל המנוע נמצא בפנים כדי לעבוד בלי אינטרנט.

## מה נבדק

| בדיקה | איך | תוצאה |
|---|---|---|
| מנוע ARM64 (Box64 + Wine) מריץ תוכנות x64 | `tests/engine` ב-CI: ARM64 דרך qemu, תוכנית בדיקה `wdtest.exe` | קבצים, זיכרון, תהליכונים, DLL, רישום, תהליכים, Unicode/עברית |
| תוכנות x86 (32 ביט, WoW64) | אותה בדיקה ב-x86 | כנ"ל |
| חלון, ציור GDI וקלט | `wdgui.exe` + xdotool: עכבר, מקלדת, F5, לחצן ימני, גלגלת, לחצן עברי | נרשם ביומן של התוכנה |
| הפרדה | Z: אינו חושף את מערכת הקבצים של המנוע | נבדק |
| מנתח PE | בדיקות יחידה על קבצים אמיתיים, כולל קבצים פגומים (fuzz) | נבדק |
| יצירת אפליקציית קיצור | חתימה (v1+v2) ובדיקה עם apksig, aapt2 ו-zipalign | נבדק |
| ממשק בעברית | Robolectric/Roborazzi מציירים כל מסך (צילומי מסך ב-artifacts של CI) | נבדק |
| **מכשיר אנדרואיד אמיתי** | — | **טרם נבדק** |

## בנייה

```bash
sh tests/exe/build.sh                 # test programs (mingw-w64)
./gradlew :app:testDebugUnitTest      # unit + UI tests
./gradlew assembleRelease             # APK (NDK 24.0.8215888, CMake 3.22.1, JDK 17+)
sudo bash tests/engine/setup_runtime.sh && sudo bash tests/engine/run_tests.sh   # engine tests (qemu-user + binfmt, Xvfb, xdotool)
```

GitHub Actions (`.github/workflows/build.yml`) מריץ את הבדיקות, את בדיקות המנוע, את הבנייה ואת פרסום ה-Release.

## מבנה הקוד

- `app/src/main/java/com/windroid/`: קוד Windroid.
  - `ui`: ממשק Compose.
  - `programs`: מנתח PE, ספרייה וניהול תוכנות.
  - `engine`: התקנת המנוע, ברירות מחדל לרישום, מעקב אחר תוכנה פעילה.
  - `launcher`: אפליקציות הקיצור.
  - `core`: זיהוי יכולות המכשיר.
- `app/src/main/java/com/winlator/`: המנוע ותצוגת X (מ-Winlator, עם שינויים של Windroid).
- `stub/`: תבנית אפליקציית הקיצור.
- `runtime/`: תוספות למנוע (גופנים עם עברית, locale עברי, ברירות מחדל לרישום).
- `tests/`: תוכניות בדיקה ל-Windows וסקריפטים לבדיקות המנוע.
- `tools/`: כלי בנייה.
- `docs/ARCHITECTURE.md`: הארכיטקטורה בפירוט.

</div>

---

## English

**Windroid** is an Android app that runs Windows programs (EXE/MSI) on ARM64 devices, **offline**, without a full Windows. Each program you add gets its own environment and appears in Windroid's library. Optionally it also appears in the Android app list as its own app, with its own name and icon.

**Status:** alpha (0.2.0-alpha.1). The engine is tested for real (see the table above). The full app has **not yet been tested on a physical Android device** in the development environment.

**How it works:**
- **Wine 10.10** (with WoW64) implements the Windows API. It is a compatibility layer, not Windows and not a VM.
- **Box64** translates x86-64 code to ARM64 at runtime.
- **DXVK/WineD3D + Mesa** map Direct3D to Vulkan or OpenGL ES.
- A built-in X server displays the program.
- The Android side is a new Hebrew-first Jetpack Compose interface.

Closed-source Windows binaries cannot be recompiled ahead of time into Android apps, so a compatibility layer plus CPU translation is the practical approach. The engine is based on Winlator (LGPL-2.1).

**Runs:**
- x64 and x86 Windows programs: GUI, console, and MSI/installers.
- GDI, DirectDraw, Direct3D 9-11, OpenGL and Vulkan. Speed depends on the GPU.

**Does not run** (flagged before adding):
- DOS and 16-bit Windows programs.
- Windows-on-ARM binaries.
- Drivers and kernel-level anti-cheat or copy protection.
- **.NET programs**, because Wine Mono is not bundled yet.

**Requirements:**
- ARM64 CPU, 64-bit Android 8.0+, about 900 MB free.
- ARM32-only devices and x86 Android are not supported.

**Security:**
- Each program has a separate prefix, registry, C: drive and settings. Z: does not expose the runtime root.
- The file explorer only touches Windroid's environments and folders the user explicitly grants (SAF).
- This is **not a sandbox**: all programs share Windroid's Android user id. Only run software you trust.
- No ads, telemetry, sign-up or paid services.

**Known limitations:**
- One program runs at a time.
- No .NET.
- Programs are shown fullscreen inside Windroid.
- Wine window frames may still look classic.
- There is no verified compatibility list.

**Build:** see the commands above. CI runs the unit/UI tests and the engine tests (ARM64 via qemu), builds the APK and publishes the release.

Licenses: LGPL-2.1 (see `LICENSE`, `NOTICE.md`). Fonts: Liberation and Noto Sans Hebrew (SIL OFL).
