# Windroid – Architecture & Roadmap

## Current architecture (0.1.x, inherited from Winlator 11.2)

```
Android app (Java)                         com.windroid
 ├─ MainActivity / fragments               containers, shortcuts, settings (Hebrew UI)
 ├─ LaunchActivity            [Windroid]   "Run with Windroid", pinned shortcuts, auto container
 ├─ XServerDisplayActivity                 X11 server written in Java, renders to a SurfaceView
 ├─ ALSA / PulseAudio servers              audio bridge to Android (Oboe)
 └─ native (C, JNI)                        virgl / vortek / gladio renderers, sysvshm, epoll
rootfs (/data/data/com.windroid/files/rootfs)
 ├─ glibc 2.39 (aarch64, Termux-pacman patches)
 ├─ Box64 0.4.4  → runs x86_64 code; WoW64 Wine handles 32-bit programs
 ├─ Wine (x86_64)  /opt/wine
 └─ Mesa: Turnip (Adreno, Vulkan) / Zink / VirGL;  DXVK, VKD3D, WineD3D
container  = Wine prefix in home/xuser-N  (C: drive, D: Downloads, E: private storage, F: shared storage)
```

### Package rename
The rootfs is prebuilt with absolute paths under `/data/data/com.winlator/...` (ELF interpreter,
glibc paths, fontconfig, etc.). `com.windroid` has exactly the same length as `com.winlator`, so
`tools/rebrand_assets.py` replaces the prefix byte-for-byte inside every `.tzst` archive (file data,
symlink targets and names) without breaking ELF offsets. The Java package stays `com.winlator`
because the JNI symbol names depend on it.

## Roadmap

1. **Device testing matrix:** Adreno 6xx/7xx, Mali-G7x, Dimensity, Exynos. Collect a compatibility list
   for common desktop software (7-Zip, Notepad++, LibreOffice portable, .NET WinForms tools).
2. **Wine ARM64EC + FEX:** run Wine's own DLLs natively on ARM64 and translate only the program's x86
   code (the approach Windows on ARM uses). Expected to give a big speed-up and lower RAM use for desktop apps.
3. **No X11:** replace the Java X server with `wineandroid.drv` (each Windows top-level window becomes
   an Android surface), which removes a whole layer.
4. **Bionic build:** drop glibc and proot-style path tricks, and ship binaries as `lib*.so` in `jniLibs`,
   which allows targetSdk ≥ 29.
5. **Per-program Android apps:** optionally generate a tiny signed stub APK per program (own UID,
   recents entry, settings page).
6. **Hybrid runtimes:** run pure .NET programs on native ARM64 Mono/.NET, and Java/Python programs
   with native interpreters, with no CPU translation.
7. **16 KB page-size devices:** Android 15+ devices with 16 KB pages need Box64/Wine support.
