#!/bin/sh
# Builds the Windroid engine test programs (x64 and x86) with mingw-w64.
set -e
cd "$(dirname "$0")"
mkdir -p out/x64 out/x86
for a in x64:x86_64 x86:i686; do
  d=${a%%:*}; t=${a##*:}-w64-mingw32
  $t-gcc -O2 -s -shared -o out/$d/testdll.dll testdll.c
  $t-gcc -O2 -s -static -o out/$d/wdtest.exe wdtest.c
  $t-gcc -O2 -s -static -o out/$d/wdfonts.exe wdfonts.c -lgdi32 -luser32
  $t-gcc -O2 -s -static -mwindows -o out/$d/wdbig.exe wdbig.c
  $t-gcc -O2 -s -static -o out/$d/wdwait.exe wdwait.c
  $t-gcc -O2 -s -static -o out/$d/wdnet.exe wdnet.c -liphlpapi -lws2_32
  $t-gcc -O2 -s -static -o out/$d/wdps.exe wdps.c
  $t-gcc -O2 -s -static -o out/$d/MicrosoftEdgeWebView2RuntimeInstaller.exe wdstuck.c
  ${t}-windres wdgui.rc -O coff -o out/$d/wdgui.res
  $t-gcc -O2 -s -static -mwindows -o out/$d/wdgui.exe wdgui.c out/$d/wdgui.res -lgdi32
done
# A .NET (WinForms) program for the Wine Mono test; needs mono-mcs + libmono-system-windows-forms4.0-cil.
if command -v mcs >/dev/null; then
  mcs -target:winexe -r:System.Windows.Forms.dll -r:System.Drawing.dll -out:out/x64/wddotnet.exe wddotnet.cs
  cp out/x64/wddotnet.exe out/x86/wddotnet.exe
fi
# A DOS program for the DOSBox test (needs nasm).
if command -v nasm >/dev/null; then nasm -f bin -o out/x64/WDDOS.COM wddos.asm; fi
ls -la out/*/
