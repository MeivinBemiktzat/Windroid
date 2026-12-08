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
  ${t}-windres wdgui.rc -O coff -o out/$d/wdgui.res
  $t-gcc -O2 -s -static -mwindows -o out/$d/wdgui.exe wdgui.c out/$d/wdgui.res -lgdi32
done
ls -la out/*/
