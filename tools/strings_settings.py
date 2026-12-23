# Settings, help, lock and time limits, engine check, about, per-program advanced settings.
# key: (hebrew, english)
S = {
# ---- general
"wd_set_help": ("עזרה", "Help"),
"wd_set_help_desc": ("מדריכים קצרים ותשובות לשאלות נפוצות, בלי אינטרנט", "Short guides and answers to common questions, offline"),
"wd_set_search_hint": ("חיפוש בהגדרות", "Search settings"),
"wd_set_search_none": ("לא נמצאו הגדרות מתאימות.", "No matching settings."),
"wd_set_clear_search": ("ניקוי החיפוש", "Clear search"),
"wd_set_expanded": ("פתוח", "Expanded"),
"wd_set_collapsed": ("סגור", "Collapsed"),
"wd_set_copied": ("הועתק", "Copied"),
"wd_set_reset": ("איפוס", "Reset"),
"wd_set_minutes_short": ("%1$s דק'", "%1$s min"),
"wd_set_close_program_first": ("קודם יש לסגור את התוכנה שפועלת (%1$s).", "First close the program that is running (%1$s)."),
"wd_set_next_start": ("השינויים חלים מההפעלה הבאה של התוכנה.", "Changes apply from the program's next start."),

# ---- sections
"wd_set_section_appearance": ("מראה", "Appearance"),
"wd_set_section_appearance_desc": ("ערכת הנושא והצבעים של Windroid עצמה.", "Windroid's own theme and colours."),
"wd_set_section_access": ("נגישות ונוחות", "Accessibility"),
"wd_set_section_access_desc": ("טקסט גדול, כפתורים גדולים וניגודיות גבוהה – לקריאה ולהקשה נוחות יותר.", "Large text, large buttons and high contrast for easier reading and tapping."),
"wd_set_section_lock": ("נעילה וזמן שימוש", "Lock and screen time"),
"wd_set_section_lock_desc": ("קוד אישי שמגן על האפליקציה ועל תוכנות שבחרתם. מגבלת זמן יומית מוגדרת בדף של כל תוכנה.", "A PIN that protects the app and programs you choose. A daily time limit is set on each program's page."),
"wd_set_section_storage": ("אחסון", "Storage"),
"wd_set_section_help": ("עזרה ומידע", "Help and information"),

# ---- appearance
"wd_set_accent": ("צבע ראשי", "Main colour"),
"wd_set_accent_blue": ("כחול", "Blue"),
"wd_set_accent_teal": ("טורקיז", "Teal"),
"wd_set_accent_green": ("ירוק", "Green"),
"wd_set_accent_purple": ("סגול", "Purple"),
"wd_set_accent_orange": ("כתום", "Orange"),
"wd_set_accent_rose": ("ורוד", "Rose"),
"wd_set_pure_black": ("שחור מלא בערכה הכהה", "Pure black in the dark theme"),
"wd_set_pure_black_desc": ("רקע שחור לגמרי: נעים בחושך וחוסך סוללה במסכי OLED.", "A fully black background: easy on the eyes at night and saves battery on OLED screens."),
"wd_set_appearance_reset": ("חזרה למראה הרגיל", "Restore the default look"),
"wd_set_appearance_reset_desc": ("צבע כחול, טקסט בגודל רגיל, בלי מצב פשוט ובלי ניגודיות גבוהה.", "Blue, normal text size, no simple mode and no high contrast."),
"wd_set_text_size": ("גודל הטקסט", "Text size"),
"wd_set_text_normal": ("רגיל", "Normal"),
"wd_set_text_large": ("גדול", "Large"),
"wd_set_text_larger": ("גדול מאוד", "Extra large"),
"wd_set_large_touch": ("מצב פשוט: הכול גדול יותר", "Simple mode: everything larger"),
"wd_set_large_touch_desc": ("כפתורים, רווחים וסמלים גדולים יותר, כך שקל יותר להקיש עליהם.", "Larger buttons, spacing and icons, so they are easier to tap."),
"wd_set_high_contrast": ("ניגודיות גבוהה", "High contrast"),
"wd_set_high_contrast_desc": ("טקסט כהה יותר על רקע בהיר (או בהיר יותר על רקע כהה) וקווי מסגרת בולטים.", "Darker text on light backgrounds (lighter on dark) and stronger outlines."),

# ---- lock
"wd_set_pin": ("קוד אישי", "PIN"),
"wd_set_pin_create": ("יצירת קוד אישי", "Create a PIN"),
"wd_set_pin_change": ("שינוי הקוד האישי", "Change the PIN"),
"wd_set_pin_desc": ("קוד של 4 עד 8 ספרות. הוא נדרש לפתיחת האפליקציה (אם תבחרו), לתוכנות נעולות ולשינוי מגבלות הזמן.", "A 4 to 8 digit code. It is needed to open the app (if you choose), for locked programs and to change time limits."),
"wd_set_pin_on_desc": ("הקוד מוגדר. נשמר רק בצורה מוצפנת (גיבוב), ואי אפשר לשחזר אותו ממנה.", "A PIN is set. Only a one-way hash is stored; the PIN cannot be recovered from it."),
"wd_set_pin_remove": ("הסרת הקוד האישי", "Remove the PIN"),
"wd_set_pin_remove_desc": ("מבטל את נעילת האפליקציה ואת נעילת התוכנות.", "Turns off the app lock and the program locks."),
"wd_set_pin_enter": ("קוד אישי", "PIN"),
"wd_set_pin_new": ("בחירת קוד אישי", "Choose a PIN"),
"wd_set_pin_confirm": ("הקלידו את הקוד שוב", "Type the PIN again"),
"wd_set_pin_current": ("הקלידו את הקוד הנוכחי", "Enter the current PIN"),
"wd_set_pin_rules": ("%1$d עד %2$d ספרות.", "%1$d to %2$d digits."),
"wd_set_pin_mismatch": ("הקודים אינם זהים. נסו שוב מההתחלה.", "The PINs do not match. Start again."),
"wd_set_pin_wrong": ("הקוד שגוי.", "Wrong PIN."),
"wd_set_pin_wait": ("יותר מדי ניסיונות. אפשר לנסות שוב בעוד %1$d שניות.", "Too many attempts. Try again in %1$d seconds."),
"wd_set_pin_saved": ("הקוד האישי נשמר", "PIN saved"),
"wd_set_pin_removed": ("הקוד האישי הוסר", "PIN removed"),
"wd_set_pin_required": ("נדרש הקוד האישי", "PIN required"),
"wd_set_needs_pin": ("יש ליצור קודם קוד אישי.", "Create a PIN first."),
"wd_set_app_lock": ("נעילת האפליקציה", "Lock the app"),
"wd_set_app_lock_desc": ("פתיחת Windroid תבקש את הקוד האישי.", "Opening Windroid asks for the PIN."),
"wd_set_lock_use_device": ("שימוש בנעילת המסך של הטלפון", "Use the phone's screen lock"),
"wd_set_device_cred_desc": ("אפשר לפתוח גם בטביעת אצבע, בתבנית או בקוד של הטלפון.", "Unlock also with the phone's fingerprint, pattern or PIN."),
"wd_set_relock": ("נעילה מחדש אחרי יציאה מהאפליקציה", "Lock again after leaving the app"),
"wd_set_relock_now": ("מיד", "Right away"),
"wd_set_relock_minutes": ("אחרי %1$d דק'", "After %1$d min"),
"wd_set_lock_program_hint": ("נעילה של תוכנה מסוימת ומגבלת זמן יומית: בדף התוכנה, תחת \"נעילה וזמן שימוש\".", "To lock one program or limit its daily time: on the program's page, under \"Lock and screen time\"."),
"wd_set_lock_title": ("Windroid נעולה", "Windroid is locked"),
"wd_set_lock_body": ("הקלידו את הקוד האישי כדי להמשיך.", "Enter the PIN to continue."),
"wd_set_lock_forgot": ("שכחתם את הקוד? אם הופעלה האפשרות, אפשר לפתוח בנעילת המסך של הטלפון. אחרת יש למחוק את נתוני האפליקציה בהגדרות Android – פעולה שמוחקת גם את התוכנות.", "Forgot the PIN? If turned on, use the phone's screen lock. Otherwise clear the app's data in Android's settings, which also deletes the programs."),
"wd_set_program_locked": ("התוכנה נעולה", "This program is locked"),

# ---- time limits
"wd_set_time_up_title": ("הזמן להיום הסתיים", "Time is up for today"),
"wd_set_time_up_body": ("נקבעה לתוכנה הזו מגבלה של %1$s דקות ביום, והיא נוצלה. אפשר להמשיך מחר.", "This program has a limit of %1$s minutes a day, and it has been used. You can continue tomorrow."),
"wd_set_time_up_now": ("הזמן היומי לתוכנה הסתיים. כדאי לשמור את העבודה ולסגור.", "The daily time for this program is over. Please save your work and close it."),
"wd_set_time_left_warning": ("נותרו %1$d דקות מהזמן היומי לתוכנה.", "%1$d minutes of today's time are left."),
"wd_set_time_extra": ("עוד 15 דקות", "15 more minutes"),

# ---- engine
"wd_set_engine_versions": ("גרסאות המנוע", "Engine versions"),
"wd_set_integrity": ("בדיקת תקינות המנוע", "Check the engine"),
"wd_set_integrity_desc": ("משווה את קובצי המנוע לעותק שבאפליקציה ומתקן רק את מה שחסר או פגום.", "Compares the engine files with the copy in the app and repairs only what is missing or damaged."),
"wd_set_integrity_checking": ("בודק את קובצי המנוע… (עד כדקה)", "Checking the engine files… (up to a minute)"),
"wd_set_integrity_repairing": ("מתקן את הקבצים…", "Repairing the files…"),
"wd_set_integrity_ok": ("הכול תקין. נבדקו %1$d קבצים.", "Everything is fine. %1$d files checked."),
"wd_set_integrity_problems": ("נמצאו %1$d קבצים חסרים ו-%2$d פגומים (מתוך %3$d).", "Found %1$d missing and %2$d damaged files (of %3$d)."),
"wd_set_integrity_marker": ("גם תוספות Windroid (גופנים עבריים) דורשות עדכון.", "Windroid's additions (Hebrew fonts) also need an update."),
"wd_set_integrity_repair": ("תיקון", "Repair"),
"wd_set_integrity_repaired": ("התיקון הושלם. אפשר להפעיל את התוכנות כרגיל.", "Repair complete. Programs can run as usual."),
"wd_set_integrity_failed": ("הבדיקה או התיקון לא הצליחו. כדאי לבדוק שיש מקום פנוי, או להתקין את רכיבי המנוע מחדש.", "The check or the repair did not succeed. Make sure there is free space, or reinstall the engine components."),
"wd_set_integrity_running": ("יש לסגור קודם את התוכנה שפועלת.", "First close the program that is running."),
"wd_set_reinstall_desc": ("מתקין את כל רכיבי המנוע מההתחלה. התוכנות וההגדרות שלכם נשמרות.", "Installs all engine components from scratch. Your programs and settings are kept."),
"wd_set_reinstall_confirm": ("רכיבי המנוע יותקנו מחדש מתוך האפליקציה (בלי אינטרנט). זה לוקח כמה דקות. התוכנות שהוספתם וההגדרות שלהן נשמרות. להמשיך?", "The engine components will be reinstalled from the app (offline). This takes a few minutes. Your programs and their settings are kept. Continue?"),
"wd_set_reinstall_go": ("התקנה מחדש", "Reinstall"),
"wd_set_debug_logs_slow": ("עלול להאט את התוכנות; כדאי להדליק רק לצורך בדיקה.", "May slow programs down; turn on only while troubleshooting."),

# ---- storage
"wd_set_storage_runtime": ("רכיבי המנוע", "Engine components"),
"wd_set_storage_programs": ("תוכנות והסביבות שלהן", "Programs and their environments"),
"wd_set_storage_temp": ("קבצים זמניים", "Temporary files"),
"wd_set_storage_free": ("פנוי בטלפון", "Free on the phone"),
"wd_set_clear_temp": ("ניקוי קבצים זמניים", "Clear temporary files"),
"wd_set_clear_temp_desc": ("מוחק קבצים זמניים ושאריות של התקנות. התוכנות והקבצים שלכם לא נפגעים.", "Deletes temporary files and leftovers of installs. Your programs and files are not touched."),
"wd_set_clear_temp_done": ("פונו %1$s", "Freed %1$s"),

# ---- help & about
"wd_set_diagnostics_share": ("שליחת מידע לאיתור תקלות", "Send troubleshooting info"),
"wd_set_diagnostics_desc": ("יוצר קובץ ZIP עם גרסאות, פרטי המכשיר ודוחות ההפעלה האחרונים (בלי הקוד האישי), ומאפשר לשלוח אותו למי שתבחרו.", "Creates a ZIP with versions, device details and the latest run reports (without the PIN) and lets you send it to whoever you choose."),
"wd_set_diagnostics_building": ("מכין את הקובץ…", "Preparing the file…"),
"wd_set_about_desc": ("גרסה, רכיבי המנוע, פרטי המכשיר ורישיונות", "Version, engine components, device details and licences"),
"wd_set_about_versions": ("גרסאות", "Versions"),
"wd_set_about_app_version": ("גרסת Windroid", "Windroid version"),
"wd_set_about_runtime_version": ("סביבת ההרצה", "Runtime"),
"wd_set_about_additions_version": ("תוספות Windroid", "Windroid additions"),
"wd_set_about_model": ("דגם", "Model"),
"wd_set_about_ram": ("זיכרון (RAM)", "Memory (RAM)"),
"wd_set_about_cores": ("ליבות מעבד", "CPU cores"),
"wd_set_about_free_storage": ("אחסון פנוי", "Free storage"),
"wd_set_about_supported": ("המכשיר נתמך", "Device supported"),
"wd_set_about_copy": ("העתקת הפרטים", "Copy the details"),
"wd_set_about_licences": ("רישיונות", "Licences"),
"wd_set_about_licences_desc": ("Windroid היא תוכנה חופשית בקוד פתוח. אלה תנאי הרישיון והרכיבים שבה.", "Windroid is free, open-source software. These are its licence and components."),
"wd_set_about_notice": ("רכיבים וקרדיטים (NOTICE)", "Components and credits (NOTICE)"),
"wd_set_about_license": ("רישיון LGPL-2.1", "LGPL-2.1 licence"),
"wd_set_about_licence_missing": ("הקובץ אינו זמין בגרסה זו.", "The file is not available in this build."),

# ---- setup
"wd_set_setup_what": ("מה יותקן", "What will be installed"),
"wd_set_setup_item_runtime": ("סביבת ההרצה: Linux,‏ Wine ו-Box64", "The runtime: Linux, Wine and Box64"),
"wd_set_setup_item_additions": ("תוספות Windroid: גופנים עבריים ושפה עברית", "Windroid's additions: Hebrew fonts and locale"),
"wd_set_setup_keep_open": ("ההתקנה נמשכת כמה דקות. המסך יישאר דלוק; אפשר להשאיר את הטלפון בצד.", "The install takes a few minutes. The screen stays on; you can put the phone aside."),
"wd_set_setup_need_more": ("חסרים עוד כ-%1$s. אפשר לפנות מקום (למשל תמונות, סרטונים או אפליקציות שלא בשימוש) ולחזור לכאן.", "About %1$s more is needed. Free some space (photos, videos or unused apps, for example) and come back."),
"wd_set_setup_free_space": ("פתיחת הגדרות האחסון", "Open storage settings"),
"wd_set_setup_failed_space": ("ההתקנה נעצרה כי נגמר המקום הפנוי בטלפון.", "The install stopped because the phone ran out of free space."),

# ---- program page
"wd_set_prog_family": ("נעילה וזמן שימוש", "Lock and screen time"),
"wd_set_prog_family_desc": ("שינוי ההגדרות האלה דורש את הקוד האישי, אם הוגדר.", "Changing these needs the PIN, if one is set."),
"wd_set_prog_lock": ("נעילת התוכנה", "Lock this program"),
"wd_set_prog_lock_desc": ("הפעלת התוכנה תבקש את הקוד האישי (גם מקיצור דרך במסך הבית).", "Starting the program asks for the PIN (also from a home-screen shortcut)."),
"wd_set_prog_limit": ("מגבלת זמן יומית", "Daily time limit"),
"wd_set_prog_limit_none": ("ללא מגבלה", "No limit"),
"wd_set_prog_used_today": ("בשימוש היום: %1$s דק'", "Used today: %1$s min"),
"wd_set_prog_used_left": ("בשימוש היום: %1$s דק' · נותרו: %2$s דק'", "Used today: %1$s min · left: %2$s min"),
"wd_set_prog_locked_short": ("נעולה", "Locked"),
"wd_set_prog_left_today": ("נותרו היום: %1$s דק'", "Left today: %1$s min"),
"wd_set_prog_reset_today": ("איפוס הזמן של היום", "Reset today's time"),
"wd_set_prog_advanced": ("הגדרות מתקדמות", "Advanced settings"),
"wd_set_prog_advanced_desc": ("לתוכנות שלא עובדות כראוי. אם אינכם בטוחים – השאירו את ברירת המחדל.", "For programs that do not work well. If unsure, keep the defaults."),
"wd_set_winver": ("גרסת Windows שהתוכנה רואה", "Windows version the program sees"),
"wd_set_winver_default": ("ברירת מחדל", "Default"),
"wd_set_winver_desc": ("תוכנות ישנות עובדות לפעמים טוב יותר כשהן \"חושבות\" שהן ב-Windows 7 או XP.", "Old programs sometimes work better when they \"think\" they run on Windows 7 or XP."),
"wd_set_box64": ("מצב תרגום המעבד (Box64)", "Processor translation (Box64)"),
"wd_set_box64_fast": ("מהיר (ברירת מחדל)", "Fast (default)"),
"wd_set_box64_balanced": ("מאוזן", "Balanced"),
"wd_set_box64_compatible": ("תואם", "Compatible"),
"wd_set_box64_stable": ("יציב", "Stable"),
"wd_set_box64_desc": ("אם התוכנה קורסת או מתנהגת מוזר, נסו \"תואם\" או \"יציב\" – הם איטיים יותר אבל בטוחים יותר.", "If the program crashes or misbehaves, try \"Compatible\" or \"Stable\": slower, but safer."),
"wd_set_cpu": ("ליבות מעבד לתוכנה", "CPU cores for the program"),
"wd_set_cpu_all": ("כולן (%1$d)", "All (%1$d)"),
"wd_set_cpu_desc": ("יש תוכנות ישנות שעובדות רק עם ליבה אחת. פחות ליבות גם מחממות פחות את הטלפון.", "Some old programs work only on one core. Fewer cores also keep the phone cooler."),
"wd_set_env": ("משתני סביבה", "Environment variables"),
"wd_set_env_none": ("אין משתנים.", "No variables."),
"wd_set_env_edit": ("עריכה", "Edit"),
"wd_set_env_help": ("שורה לכל משתנה, בצורה NAME=value (בלי רווחים בערך). שורה שמתחילה ב-# היא הערה.", "One variable per line, as NAME=value (no spaces in the value). Lines starting with # are comments."),
"wd_set_env_bad_lines": ("שורות שאי אפשר להשתמש בהן: %1$s", "Lines that cannot be used: %1$s"),
"wd_set_dll": ("החלפת קובצי DLL", "DLL overrides"),
"wd_set_dll_desc": ("קובע אם לטעון את קובץ ה-DLL של התוכנה עצמה או את זה של Wine.", "Chooses whether the program's own DLL or Wine's is loaded."),
"wd_set_dll_native_builtin": ("של התוכנה, ואם אין – של Wine", "Program's, else Wine's"),
"wd_set_dll_builtin_native": ("של Wine, ואם אין – של התוכנה", "Wine's, else program's"),
"wd_set_dll_native": ("רק של התוכנה", "Program's only"),
"wd_set_dll_builtin": ("רק של Wine", "Wine's only"),
"wd_set_dll_disabled": ("לא לטעון", "Do not load"),
"wd_set_prog_reset_section": ("איפוס", "Reset"),
"wd_set_prog_reset_settings": ("איפוס הגדרות התוכנה", "Reset the program's settings"),
"wd_set_prog_reset_settings_desc": ("מחזיר את ההגדרות לברירת המחדל. הקבצים והנתונים של התוכנה לא משתנים.", "Restores the default settings. The program's files and data are not changed."),
"wd_set_prog_reset_settings_confirm": ("הרזולוציה, הגרפיקה, הפרמטרים, כפתורי המקשים וההגדרות המתקדמות יחזרו לברירת המחדל. דרכי ההפעלה, סוגי הקבצים, הרכיבים, הנעילה ומגבלת הזמן נשמרים.", "Resolution, graphics, arguments, key buttons and advanced settings go back to the defaults. Presets, file types, components, the lock and the time limit are kept."),
"wd_set_prog_reset_done": ("ההגדרות אופסו", "Settings reset"),
"wd_set_prog_reset_env": ("איפוס הסביבה של התוכנה", "Reset the program's environment"),
"wd_set_prog_reset_env_desc": ("יוצר מחדש את סביבת ה-Windows של התוכנה (רישום, תיקיית Windows ותיקיות המשתמש). קובצי התוכנה נשמרים.", "Recreates the program's Windows environment (registry, Windows folder and user folders). The program's files are kept."),
"wd_set_prog_reset_env_confirm": ("הסביבה של \"%1$s\" תיווצר מחדש. התיקיות C:\\\\Programs ו-Program Files נשמרות, אבל הגדרות שהתוכנה שמרה, מסמכים בתיקיות המשתמש ומה שנרשם ברישום יימחקו. תוכנה שהותקנה מקובץ התקנה עלולה לדרוש התקנה מחדש. להמשיך?", "The environment of \"%1$s\" will be recreated. C:\\\\Programs and Program Files are kept, but settings the program saved, documents in the user folders and registry entries are deleted. A program installed from a setup file may need to be installed again. Continue?"),
"wd_set_prog_reset_env_done": ("הסביבה אופסה. ההגדרות של Windroid יוחלו בהפעלה הבאה.", "The environment was reset. Windroid's setup is applied at the next start."),

# ---- help center
"wd_set_help_search": ("חיפוש בעזרה", "Search help"),
"wd_set_help_none": ("לא נמצא מדריך מתאים. נסו מילה אחרת.", "No matching guide. Try another word."),
"wd_set_help_not_opening_link": ("מה עוד אפשר לנסות?", "What else can I try?"),

"wd_set_help_t_add": ("איך מוסיפים תוכנה?", "How do I add a program?"),
"wd_set_help_b_add": (
"1. במסך הראשי מקישים על \"הוספת תוכנה\".\n"
"2. בוחרים קובץ EXE או MSI, תיקייה שלמה של תוכנה, קובץ ZIP, או קובץ מתוך סייר הקבצים.\n"
"3. Windroid בודקת את הקובץ, מציגה מה ידוע עליו, ומעתיקה אותו לסביבה נפרדת משלו. הקובץ המקורי לא משתנה.\n\n"
"טיפים:\n"
"• לתוכנה \"ניידת\" שיש לה קובצי DLL ונתונים לצידה – בחרו את כל התיקייה, ולא רק את קובץ ה-EXE.\n"
"• אפשר גם לפתוח קובץ EXE מכל אפליקציה אחרת (למשל מנהל הקבצים או WhatsApp) בעזרת \"פתיחה באמצעות Windroid\".\n"
"• אחרי ההוספה אפשר להוסיף את התוכנה לרשימת האפליקציות של הטלפון או להצמיד אותה למסך הבית.",
"1. On the main screen tap \"Add program\".\n"
"2. Choose an EXE or MSI file, a whole program folder, a ZIP file, or a file from the file explorer.\n"
"3. Windroid checks the file, shows what it knows about it and copies it into its own separate environment. The original file is not changed.\n\n"
"Tips:\n"
"• For a \"portable\" program with DLLs and data next to it, choose the whole folder, not just the EXE.\n"
"• You can also open an EXE from any other app (a file manager, a messaging app) with \"Open with Windroid\".\n"
"• After adding, you can add the program to the phone's app list or pin it to the home screen."),

"wd_set_help_t_installers": ("התקנת תוכנה מקובץ התקנה (Setup)", "Installing from a setup file"),
"wd_set_help_b_installers": (
"קובצי התקנה (Setup, Install, MSI) עובדים בשני שלבים:\n"
"1. מוסיפים את קובץ ההתקנה כמו כל תוכנה, ומקישים \"הפעלת ההתקנה\".\n"
"2. עוברים על אשף ההתקנה עד הסוף, כמו במחשב.\n"
"3. חוזרים לדף התוכנה ומקישים \"בחירת התוכנה שהותקנה\". Windroid מוצאת אותה לפי קיצורי הדרך שההתקנה יצרה.\n"
"מאותו רגע הסמל פותח את התוכנה עצמה.\n\n"
"אם ההתקנה נתקעת: חכו מעט – התקנות גדולות איטיות יותר בטלפון. אם היא לא מתקדמת כלל, סגרו אותה ונסו שוב. "
"אפליקציות מודרניות וכבדות (כאלה שבנויות על דפדפן מובנה, כמו Electron) עשויות להותקן אבל לפעול לאט או לא לפעול – זה תלוי בעוצמת הטלפון.",
"Setup files (Setup, Install, MSI) work in two steps:\n"
"1. Add the setup file like any program and tap \"Run the installer\".\n"
"2. Go through the setup wizard to the end, as on a PC.\n"
"3. Back on the program's page tap \"Choose the installed program\". Windroid finds it by the shortcuts the installer created.\n"
"From then on the icon opens the program itself.\n\n"
"If the installer seems stuck: wait a little, large installers are slower on a phone. If it does not move at all, close it and try again. "
"Heavy modern apps (built on an embedded browser, such as Electron) may install but run slowly or not at all, depending on the phone."),

"wd_set_help_t_not_opening": ("התוכנה לא נפתחת או נסגרת מיד", "The program does not open or closes at once"),
"wd_set_help_b_not_opening": (
"נסו לפי הסדר:\n"
"1. הפעלה ראשונה איטית יותר – חכו עד דקה.\n"
"2. אחרי שהתוכנה נסגרת, בדף שלה עשוי להופיע כרטיס \"בהפעלה האחרונה היו בעיות\" עם תיקון בלחיצה (הפעלת רכיב, הוספת DLL, מצב גרפיקה קל). השתמשו בו.\n"
"3. נסו מצב גרפיקה \"קל\" ורזולוציה נמוכה יותר.\n"
"4. בהגדרות המתקדמות של התוכנה: נסו גרסת Windows אחרת (Windows 7 לתוכנות ישנות), מצב תרגום \"תואם\" או \"יציב\", או ליבה אחת.\n"
"5. תוכנת ‎.NET – ודאו שהרכיב ‎.NET Framework מסומן.\n"
"6. \"איפוס הסביבה של התוכנה\" בתחתית הדף מתחיל סביבה נקייה.\n"
"7. בהגדרות: \"בדיקת תקינות המנוע\".\n"
"8. עדיין לא עובד? \"שליחת מידע לאיתור תקלות\" בהגדרות יוצר קובץ שאפשר לשלוח למפתח.\n\n"
"חשוב לדעת: תוכנות עם הגנה ברמת מערכת (מנהלי התקנים, אנטי-צ'יט) לא יכולות לפעול כאן.",
"Try in this order:\n"
"1. The first start is slower: wait up to a minute.\n"
"2. After the program closes, its page may show a \"The last run had problems\" card with a one-tap fix (turn on a component, add DLLs, lite graphics). Use it.\n"
"3. Try the \"Lite\" graphics mode and a lower resolution.\n"
"4. In the program's advanced settings: try another Windows version (Windows 7 for old programs), \"Compatible\" or \"Stable\" processor translation, or one core.\n"
"5. A .NET program: make sure the .NET Framework component is selected.\n"
"6. \"Reset the program's environment\" at the bottom of the page starts a clean environment.\n"
"7. In Settings: \"Check the engine\".\n"
"8. Still not working? \"Send troubleshooting info\" in Settings creates a file you can send to the developer.\n\n"
"Note: programs with system-level protection (drivers, anti-cheat) cannot run here."),

"wd_set_help_t_hebrew": ("עברית: תצוגה והקלדה", "Hebrew: display and typing"),
"wd_set_help_b_hebrew": (
"תצוגה: כל תוכנה מקבלת שפת מערכת עברית וגופנים עם אותיות עבריות, כך שתוכנות ישנות לא מציגות סימנים משובשים. אפשר לכבות זאת בדף התוכנה (\"שפת מערכת עברית בתוך התוכנה\").\n\n"
"הקלדה:\n"
"• \"מקלדת הטלפון (עברית)\" בכלים הצפים – מקלידים כרגיל, כולל ניקוד.\n"
"• \"מקלדת Windows\" – מקלדת מחשב מלאה עם Ctrl,‏ Alt ו-F1–F12, ומעבר בין עברית לאנגלית.\n"
"• מקלדת אמיתית שחוברה לטלפון עובדת ישירות.",
"Display: every program gets a Hebrew system locale and fonts with Hebrew letters, so old programs do not show garbled text. You can turn this off on the program's page (\"Hebrew system locale inside the program\").\n\n"
"Typing:\n"
"• \"Phone keyboard\" in the floating tools: type as usual, including vowel marks.\n"
"• \"Windows keyboard\": a full PC keyboard with Ctrl, Alt and F1–F12, and switching between Hebrew and English.\n"
"• A real keyboard connected to the phone works directly."),

"wd_set_help_t_tools": ("הכלים הצפים בתוך התוכנה", "The floating tools"),
"wd_set_help_b_tools": (
"בזמן שתוכנה פועלת יש כפתור צף קטן. הקשה עליו פותחת:\n"
"• מקלדת Windows ומקלדת הטלפון.\n"
"• כפתורי מקשים – קיצורים שהגדרתם בדף התוכנה (למשל Ctrl+S לשמירה).\n"
"• זכוכית מגדלת – להגדלת אזור קטן במסך.\n"
"• מד משאבים – כמה זיכרון ומעבד התוכנה צורכת.\n"
"• תפריט – יציאה מהתוכנה ופעולות נוספות.\n"
"אפשר לגרור את הכפתור לכל מקום נוח במסך.",
"While a program runs there is a small floating button. Tapping it opens:\n"
"• The Windows keyboard and the phone keyboard.\n"
"• Key buttons: shortcuts you set on the program's page (Ctrl+S to save, for example).\n"
"• Magnifier: enlarges a small area of the screen.\n"
"• Resource meter: how much memory and CPU the program uses.\n"
"• Menu: leave the program and more.\n"
"You can drag the button anywhere on the screen."),

"wd_set_help_t_gestures": ("מחוות מגע ועכבר", "Touch gestures and mouse"),
"wd_set_help_b_gestures": (
"• הקשה – קליק.\n"
"• לחיצה ארוכה – קליק ימני.\n"
"• שתי אצבעות – גלילה.\n"
"• צביטה – הגדלה והקטנה של התצוגה.\n"
"• בהגדרות, \"העכבר זז לנקודת המגע\" קובע אם הסמן קופץ למקום הנגיעה או זז כמו במשטח מגע.\n"
"• עכבר ומקלדת שמחוברים לטלפון (Bluetooth או USB) עובדים כמו במחשב, והכלים שעל המסך מפנים להם מקום.\n"
"• שלט משחק: בדף התוכנה בוחרים אם הוא שלט Windows, עכבר ומקשים, או חיצים ומקשים.",
"• Tap: click.\n"
"• Long press: right click.\n"
"• Two fingers: scroll.\n"
"• Pinch: zoom the view in and out.\n"
"• In Settings, \"Cursor moves to the touch point\" chooses whether the cursor jumps to your finger or moves like a touchpad.\n"
"• A mouse and keyboard connected to the phone (Bluetooth or USB) work as on a PC, and the on-screen tools make room.\n"
"• Game controller: on the program's page choose Windows controller, mouse and keys, or arrows and keys."),

"wd_set_help_t_dos_dotnet": ("תוכנות DOS ותוכנות ‎.NET", "DOS and .NET programs"),
"wd_set_help_b_dos_dotnet": (
"DOS: תוכנות DOS ישנות מזוהות אוטומטית ורצות ב-DOSBox שכלול באפליקציה, כשהתיקייה של התוכנה משמשת ככונן C. בפעם הראשונה ההכנה לוקחת מעט זמן.\n\n"
"‎.NET: תוכנות שנכתבו ב-‎.NET רצות על Wine Mono שכלול באפליקציה. הרכיב מודלק אוטומטית כשהתוכנה צריכה אותו, ואפשר להדליק אותו ידנית ברשימת הרכיבים בדף התוכנה.\n\n"
"לא נתמכות עדיין: תוכנות Windows 3.x של 16 ביט.",
"DOS: old DOS programs are detected automatically and run in the bundled DOSBox, with the program's folder as drive C. The first time takes a little longer to prepare.\n\n"
".NET: programs written in .NET run on the bundled Wine Mono. The component is turned on automatically when needed, and you can turn it on in the program's components list.\n\n"
"Not supported yet: 16-bit Windows 3.x programs."),

"wd_set_help_t_display": ("מסך חיצוני, מצב לאורך ורזולוציה", "External display, portrait and resolution"),
"wd_set_help_b_display": (
"• מסך חיצוני: חברו מסך או טלוויזיה (בכבל או בשיקוף אלחוטי). התוכנה תוצג במסך הגדול, והטלפון ישמש כמשטח מגע.\n"
"• מצב לאורך: בדף התוכנה, \"כיוון המסך\" – לרוחב, לאורך או לפי הטלפון.\n"
"• רזולוציה: \"לפי המסך\" מתאימה לרוב. רזולוציה נמוכה יותר מגדילה את הכול ומקלה על טלפונים חלשים.\n"
"• \"התאמת חלונות למסך\" מקטינה חלון שגדול מהמסך ומחזירה חלון שיצא ממנו.",
"• External display: connect a monitor or TV (by cable or wireless casting). The program is shown on the big screen and the phone becomes a touchpad.\n"
"• Portrait: on the program's page, \"Screen orientation\": landscape, portrait or like the phone.\n"
"• Resolution: \"Match screen\" suits most programs. A lower one makes everything bigger and helps weaker phones.\n"
"• \"Fit windows to the screen\" shrinks a window larger than the screen and brings back one that went off it."),

"wd_set_help_t_files": ("קבצים: איפה הם ואיך פותחים אותם", "Files: where they are and how to open them"),
"wd_set_help_b_files": (
"• לכל תוכנה יש כונן C משלה. קובצי התוכנה נמצאים ב-C:\\\\Programs.\n"
"• \"פתיחת קבצי התוכנה\" בדף התוכנה פותח את התיקייה שלה בסייר הקבצים של Windroid, שם אפשר להעתיק קבצים פנימה והחוצה.\n"
"• בסייר הקבצים אפשר לתת גישה לתיקייה בטלפון (למשל הורדות), כדי לעבוד על קבצים משם.\n"
"• \"סוגי קבצים\" בדף התוכנה: הסיומות שהתוכנה תפתח מתוך \"פתיחה באמצעות\" באפליקציות אחרות.\n"
"• מחיקת תוכנה מוחקת גם את הסביבה שלה ואת הקבצים שבתוכה – העתיקו קודם את מה שחשוב לכם.",
"• Each program has its own drive C. The program's files are in C:\\\\Programs.\n"
"• \"Open program files\" on the program's page opens its folder in Windroid's file explorer, where you can copy files in and out.\n"
"• In the file explorer you can give access to a folder on the phone (Downloads, for example) to work on files there.\n"
"• \"File types\" on the program's page: the extensions it opens from \"Open with\" in other apps.\n"
"• Deleting a program also deletes its environment and the files in it, so copy out what matters first."),

"wd_set_help_t_speed": ("שיפור מהירות וחיסכון בסוללה", "Better speed and battery"),
"wd_set_help_b_speed": (
"• סגרו אפליקציות אחרות לפני שמפעילים תוכנה כבדה.\n"
"• מצב גרפיקה \"קל\" ורזולוציה נמוכה יותר עוזרים מאוד בטלפונים חלשים.\n"
"• מצב תרגום \"מהיר\" (ברירת המחדל) הוא המהיר ביותר; \"יציב\" איטי יותר.\n"
"• טלפון חם מאט את עצמו. מומלץ להוריד כיסוי עבה ולא להפעיל תוכנות כבדות בזמן טעינה מהירה.\n"
"• \"ניקוי קבצים זמניים\" בהגדרות מפנה מקום.",
"• Close other apps before starting a heavy program.\n"
"• The \"Lite\" graphics mode and a lower resolution help a lot on weaker phones.\n"
"• \"Fast\" processor translation (the default) is the fastest; \"Stable\" is slower.\n"
"• A hot phone slows itself down. Remove a thick case and avoid heavy programs while fast-charging.\n"
"• \"Clear temporary files\" in Settings frees space."),

"wd_set_help_t_lock": ("נעילה, קוד אישי ומגבלת זמן", "Lock, PIN and time limits"),
"wd_set_help_b_lock": (
"• בהגדרות, \"נעילה וזמן שימוש\": יוצרים קוד אישי של 4–8 ספרות. אפשר לנעול את כל האפליקציה, ולבחור כמה זמן אחרי היציאה ממנה היא ננעלת שוב.\n"
"• בדף של כל תוכנה: \"נעילת התוכנה\" (הפעלה תבקש את הקוד) ו\"מגבלת זמן יומית\".\n"
"• כשהזמן היומי מתקרב לסופו מופיעה הודעה, וכשהוא נגמר התוכנה לא תיפתח שוב עד מחר. העבודה הפתוחה לא נסגרת בכוח, כדי שלא תאבד. עם הקוד האישי אפשר לתת עוד 15 דקות.\n"
"• שינוי מגבלות הזמן וביטול הנעילה דורשים את הקוד.\n"
"• הקוד נשמר רק כגיבוב מוצפן. אם שכחתם אותו ואין נעילת מסך של הטלפון – יש למחוק את נתוני האפליקציה.",
"• In Settings, \"Lock and screen time\": create a 4–8 digit PIN. You can lock the whole app and choose how soon after leaving it locks again.\n"
"• On each program's page: \"Lock this program\" (starting it asks for the PIN) and \"Daily time limit\".\n"
"• As the daily time runs low a notice appears, and once it is over the program will not open again until tomorrow. Open work is never closed by force, so nothing is lost. With the PIN you can give 15 more minutes.\n"
"• Changing time limits and unlocking need the PIN.\n"
"• Only a one-way hash of the PIN is stored. If you forget it and the phone's screen lock is not enabled, clear the app's data."),

"wd_set_help_t_engine": ("המנוע: התקנה, בדיקה ותיקון", "The engine: install, check and repair"),
"wd_set_help_b_engine": (
"המנוע (Wine ו-Box64) מאפשר להריץ תוכנות Windows על הטלפון. הוא כלול באפליקציה ומותקן פעם אחת, בלי אינטרנט, ותופס כ-900MB.\n\n"
"• אם ההתקנה נכשלה: בדרך כלל חסר מקום. פנו מקום ונסו שוב.\n"
"• \"בדיקת תקינות המנוע\" בהגדרות משווה את הקבצים לעותק שבאפליקציה ומתקנת רק את מה שחסר או פגום.\n"
"• \"התקנה מחדש של רכיבי המנוע\" מתקינה הכול מההתחלה. התוכנות שלכם נשמרות.",
"The engine (Wine and Box64) lets Windows programs run on the phone. It is inside the app, installs once without internet, and takes about 900 MB.\n\n"
"• If the install failed: usually there was not enough space. Free some and try again.\n"
"• \"Check the engine\" in Settings compares the files with the copy in the app and repairs only what is missing or damaged.\n"
"• \"Reinstall engine components\" installs everything again. Your programs are kept."),

"wd_set_help_t_faq": ("שאלות נפוצות", "Frequently asked questions"),
"wd_set_help_b_faq": (
"האם זה Windows אמיתי?\nלא. זו שכבת תאימות (Wine) שמריצה הרבה תוכנות Windows, אבל לא את כולן.\n\n"
"צריך אינטרנט?\nלא להתקנה ולא להפעלה. תוכנה שצריכה אינטרנט בעצמה תשתמש בחיבור של הטלפון.\n\n"
"אפשר להפעיל כמה תוכנות יחד?\nעדיין לא: תוכנה אחת בכל פעם.\n\n"
"האם זה בטוח?\nכל תוכנה רצה בסביבה נפרדת, אבל זו לא הגנה מלאה. הפעילו רק תוכנות ממקור שאתם סומכים עליו.\n\n"
"משחקים?\nמשחקים פשוטים וישנים עובדים לרוב. משחקים חדשים וכבדים, או כאלה עם הגנת אנטי-צ'יט, בדרך כלל לא.\n\n"
"איך מוחקים תוכנה?\nבתחתית דף התוכנה: \"מחיקת התוכנה\". הסביבה שלה נמחקת יחד איתה.",
"Is this real Windows?\nNo. It is a compatibility layer (Wine) that runs many Windows programs, but not all.\n\n"
"Is internet needed?\nNot to install or to run. A program that needs the internet itself uses the phone's connection.\n\n"
"Can several programs run together?\nNot yet: one program at a time.\n\n"
"Is it safe?\nEach program runs in a separate environment, but this is not full protection. Only run programs from sources you trust.\n\n"
"Games?\nSimple and older games usually work. New, heavy games or ones with anti-cheat usually do not.\n\n"
"How do I delete a program?\nAt the bottom of the program's page: \"Delete program\". Its environment is deleted with it."),
}
