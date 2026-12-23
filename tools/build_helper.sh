#!/bin/sh
# Builds runtime/helper/wdhelper.c (x64, mingw-w64) into the app's assets. The app copies it into
# every program environment (C:\windows\wdhelper.exe) and starts programs through it.
set -e
cd "$(dirname "$0")/.."
x86_64-w64-mingw32-gcc -O2 -s -static -municode -mwindows -Wall \
  -o app/src/main/assets/windroid/wdhelper.exe runtime/helper/wdhelper.c
ls -la app/src/main/assets/windroid/wdhelper.exe
# wdpowershell.exe: answers the PowerShell checks of installers (Wine's stub says "yes" to everything).
x86_64-w64-mingw32-gcc -O2 -s -static -municode -Wall \
  -o app/src/main/assets/windroid/wdpowershell-x64.exe runtime/helper/wdpowershell.c
i686-w64-mingw32-gcc -O2 -s -static -municode -Wall \
  -o app/src/main/assets/windroid/wdpowershell-x86.exe runtime/helper/wdpowershell.c
ls -la app/src/main/assets/windroid/wdpowershell-*.exe
