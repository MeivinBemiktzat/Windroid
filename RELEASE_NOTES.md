## Windroid 0.1.0-alpha.1

גרסת האלפא הראשונה. מבוססת על Winlator 11.2, עם Wine, ‏Box64 0.4.4, ‏DXVK, ‏VKD3D ו-Turnip.

**חדש:**
* פתיחת קובצי EXE, ‏MSI, ‏LNK, ‏BAT, ‏CMD ו-COM ישירות ממנהל קבצים, מהדפדפן או משיתוף ("הפעלה עם Windroid").
* מכולת ברירת מחדל נוצרת אוטומטית בפתיחה הראשונה.
* "הוספה למסך הבית" לכל תוכנה או קיצור דרך, והתוכנה נפתחת ונסגרת כמו אפליקציה רגילה.
* כונן F: שממופה לזיכרון המשותף של המכשיר.
* ממשק בעברית ולוקאל עברי בתוך Wine.
* שם חבילה נפרד (`com.windroid`), כך שאפשר להתקין לצד Winlator.

**דרישות:** ‏ARM64, ‏Android 8 ומעלה, כ-700MB פנויים.

**ידוע:**
* גרסת אלפא שלא נבדקה עדיין באופן נרחב על מכשירים. נשמח לדיווחים ב-Issues.
* הגרסה חתומה במפתח האלפא הציבורי (ראו `keystore/README.md`). בעתיד, מעבר למפתח פרטי יחייב התקנה מחדש.
* בהפעלה הראשונה התקנת קובצי המערכת נמשכת כמה דקות.

---
First alpha, based on Winlator 11.2. It adds "Run with Windroid" for Windows files, an automatic default container, home-screen shortcuts, an F: drive mapped to shared storage, and Hebrew.
Requires an ARM64 device with Android 8+.
