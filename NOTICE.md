# NOTICE

Windroid is a modified version of **Winlator** (https://github.com/brunodev85/winlator,
app sources: https://github.com/brunodev85/winlator-app, version 11.2), Copyright (c) brunodev85,
licensed under the GNU Lesser General Public License v2.1. Windroid is distributed under the same license
(see `LICENSE`). The complete corresponding source code is this repository.

## Changes made in Windroid (2026-12)
* Application id changed to `com.windroid`; app name, launcher icon and logo replaced.
* Bundled runtime archives (`app/src/main/assets/**/*.tzst`) patched so the hard-coded prefix
  `/data/data/com.winlator` becomes `/data/data/com.windroid` (`tools/rebrand_assets.py`);
  a compiled `he_IL.utf8` glibc locale was added to `rootfs.tzst`.
* Native sources (`gladio.h`, `vortek.h`, `winlator.h`) and `AppUtils.java` updated for the new prefix.
* New `LaunchActivity`: opens Windows executables/installers from other apps and from pinned shortcuts,
  creates a default container automatically.
* New `windroid/HomeShortcuts`: pins programs to the Android home screen.
* "Add to home screen" entries in the Shortcuts and container file-manager menus.
* `XServerDisplayActivity.exit()` closes like a regular app when started standalone.
* Hebrew translation (`res/values-iw`) and Hebrew in the language selector / Wine locale.
* FileProvider authority derived from the application id; release signing configuration; CI workflow.

The Java package name `com.winlator` was intentionally kept for compatibility with the native (JNI) code.
"Winlator" is the name of the original project; Windroid is not affiliated with or endorsed by it.

## Third-party components (bundled binaries)
Wine (LGPL-2.1+), Box64 (MIT), Mesa (MIT), DXVK (zlib), VKD3D-Proton/VKD3D (LGPL-2.1),
CNC DDraw (MIT), glibc (LGPL-2.1+), PulseAudio (LGPL-2.1+) and others as shipped by Winlator.

Added by Windroid:
* Wine Mono 10.1.0 (`assets/windroid/wine-mono.tar.xz`, MIT / LGPL and others, see the licenses inside the archive),
  the Wine project's open-source .NET implementation, unpacked on first use.
* DOSBox 0.74-3 (GPL-2.0+) with SDL 1.2 compat / SDL2 and the libraries it needs, ARM64 builds from Ubuntu 24.04
  (`assets/windroid/dosbox.tar.xz`; copyright files in `opt/dosbox/licenses`). Source: https://www.dosbox.com and
  the Ubuntu source packages of the same versions.
* `wdhelper.exe` (built from `runtime/helper/wdhelper.c`, part of Windroid).
* `wdpowershell-x64.exe` / `wdpowershell-x86.exe` (built from `runtime/helper/wdpowershell.c`, part of Windroid): replaces
  Wine's powershell.exe stub inside program environments.
* A modified Wine 10.10 `iphlpapi.dll` (x86_64, LGPL-2.1+) in the overlay: a crash fix in GetAdaptersAddresses() for
  systems that report no network interface, made by `tools/patch_wine_iphlpapi.py` from the shipped binary (the change
  is described there; upstream source: https://gitlab.winehq.org/wine/wine, tag wine-10.10, dlls/iphlpapi).
