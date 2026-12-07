# Windroid architecture

```
 Android app (process com.windroid)                     Engine (process com.windroid:engine)
 ┌───────────────────────────────────────────┐          ┌─────────────────────────────────────────┐
 │ ui/            Compose UI (Hebrew, RTL)    │  Intent  │ XServerDisplayActivity (one session)     │
 │  MainActivity, RunProgramActivity          ├─────────►│  X server (Java) + input (touch/kbd/mouse)│
 │ programs/      PeAnalyzer, ProgramManager, │          │  SysV SHM, ALSA/Pulse, Vortek/VirGL       │
 │                ProgramRepository           │          │  GuestProgramLauncher:                   │
 │ engine/        RuntimeInstaller,           │          │    box64 → wine explorer /desktop=windroid│
 │                PrefixDefaults, EngineSession│         │    → the program's EXE                   │
 │ launcher/      launcher-APK builder        │          └─────────────────────────────────────────┘
 │ core/          DeviceInfo                  │
 └───────────────────────────────────────────┘
        │ PackageInstaller (user confirms)
        ▼
 com.windroid.app.p<id>  (tiny launcher APK per program: name + icon → RunProgramActivity)
```

## Modules (spec → code)

| Module | Code |
|---|---|
| Android UI | `com.windroid.ui` (Compose, Material 3, RTL) |
| File Manager | `com.windroid.ui.explorer` (`Fs`: local environments + SAF trees) |
| EXE Loader / analysis | `com.windroid.programs.PeAnalyzer` (PE/COFF, NE/DOS, MSI; arch, subsystem, .NET, imports, version info, icon, installer type) |
| Windows Compatibility Runtime | Wine 10.10 (rootfs asset), registry defaults `engine.PrefixDefaults` |
| CPU Translation | Box64 0.4.4 (`assets/box64`) |
| Graphics | DXVK / WineD3D / VKD3D, Mesa drivers, Vortek (`com.winlator.contents`, `xenvironment.components`) |
| Audio | ALSA / PulseAudio components |
| Input | Java X server input, on-screen controls (`com.winlator.inputcontrols`, `winhandler`) |
| Process Manager | `engine.EngineSession` (one session; engine process exits when the program closes) |
| App Profiles | `programs.Program` + one Wine prefix (container) per program |
| Settings | `ui.SettingsScreen`, per-program settings in `ProgramDetailsScreen` |
| Logging | Wine/Box64 debug output (setting "Debug logs") |
| Compatibility Database | Static rules in `PeInfo.compatibilityNotes()`; no crowd-sourced database yet |

## Program environments

- A program = one Winlator `Container` (`rootfs/home/xuser-N`) with extra `windroidProgramId`.
- Program files are copied into `C:\Programs\<name>\`; the source file is never modified.
- Builtin Wine DLLs (`common_dlls.json`) are **symlinked** into `system32`/`syswow64`: about 61 MB per
  environment instead of about 320 MB. Every writer replaces a link rather than writing through it
  (`FileUtils.copy`, `TarCompressorUtils.extract`), so the shared runtime cannot be modified.
- Drives: `C:` plus `Z:`, which points only to the environment's own cache/config folder (not the runtime root).
- Registry defaults: font replacements (Tahoma and others → Liberation Sans, which has Hebrew),
  no Wine taskbar (`EnableShell=0` on desktop `windroid`), the light msstyles theme.
- The locale is `he_IL.UTF-8` (glibc locale from the overlay) when the program's "Hebrew locale"
  setting is on, else `en_US.UTF-8`.

## Runtime installation (offline)

`RuntimeInstaller` extracts `rootfs.tzst` (Linux userland, Wine) and the Windroid overlay
(`assets/windroid/overlay.tzst`: Liberation + Noto Sans Hebrew fonts, he_IL locale) into
`/data/data/com.windroid/files/rootfs`. That path is compiled into the prebuilt binaries
(`tools/rebrand_assets.py` patches the original Winlator path). Nothing is downloaded.

## Programs as Android apps

`launcher/StubApkAssembler` takes the template APK built from `:stub`. It:
1. renames the package (`com.windroid.app.p<12 hex>`) inside the binary manifest and `resources.arsc`;
2. sets the label and icon;
3. zip-aligns the APK;
4. signs it (v1+v2, apksig) with a public key shipped in the assets.

The APK has no permissions. Its activity only starts `RunProgramActivity` with its own package
name; Windroid maps that back to the program id.

## Tests

- JVM unit tests: PE analyzer on real mingw-built EXEs + fuzzing, AXML rewriting, launcher-APK assembly + signature verification.
- Robolectric/Roborazzi: every Compose screen rendered (Hebrew, RTL), screenshots as CI artifacts.
- Engine tests (`tests/engine`): runtime set up exactly as the app does it, ARM64 binaries through
  qemu-user on the CI host. It runs `wdtest.exe` (x64 + x86): files, memory, threads, DLL loading, registry,
  child processes, Unicode/Hebrew. It runs `wdgui.exe` (window, GDI paint, mouse, keyboard, F-keys, right
  click, wheel, a Hebrew button). It also checks Z: isolation.
- Not covered: a physical Android device (no device/emulator with ARM64 acceleration in CI).
