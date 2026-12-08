#!/bin/bash
# Runs Windroid's engine (Box64 + Wine, ARM64 binaries under qemu-user) on the test programs
# from tests/exe: console self-tests (x64 and x86/WoW64) and the GUI/input test.
# Needs: setup_runtime.sh done, Xvfb, xdotool, imagemagick (import). Output in $OUT.
set -uo pipefail
HERE=$(cd "$(dirname "$0")" && pwd); REPO=$(cd "$HERE/../.." && pwd)
OUT=${OUT:-$REPO/build/engine-tests}; mkdir -p "$OUT"
source "$HERE/env.sh"
C=$WINEPREFIX/drive_c
FAIL=0

echo "== display + shared-memory server (stand-ins for the app's X server and SysV SHM service)"
Xvfb :0 -screen 0 1280x720x24 -extension MIT-SHM > "$OUT/xvfb.log" 2>&1 &
python3 "$HERE/shmserver.py" "$ANDROID_SYSVSHM_SERVER" > "$OUT/shm.log" 2>&1 &
sleep 2
# The engine's libxcb is built to reach the X server where the app's own X server listens:
# <rootfs>/tmp/.X11-unix/X0. Point that path at Xvfb's socket.
mkdir -p "$R/tmp/.X11-unix"; ln -sf /tmp/.X11-unix/X0 "$R/tmp/.X11-unix/X0"
# A full US keymap before Wine reads it (Wine caches the keymap; keys xdotool maps later are unknown to it).
DISPLAY=:0 setxkbmap us 2>/dev/null || true
DISPLAY=:0 xmodmap -pke 2>/dev/null | grep -E " (F5|a) " > "$OUT/keymap.txt" || true

echo "== registry defaults"
cp "$REPO/runtime/reg/windroid-defaults.reg" "$C/windroid-defaults.reg"
timeout 900 bash -c "source '$HERE/env.sh'; wine regedit /S 'C:\\windroid-defaults.reg'" > "$OUT/regedit.log" 2>&1
# wineserver flushes the registry to user.reg a few seconds after the last client exits.
for i in $(seq 1 120); do grep -q '"Tahoma"="Liberation Sans"' "$WINEPREFIX/user.reg" && break; sleep 1; done
grep -q '"Tahoma"="Liberation Sans"' "$WINEPREFIX/user.reg" && echo "PASS registry.defaults" || { echo "FAIL registry.defaults"; FAIL=1; }

mkdir -p "$C/wdtests"; cp -r "$REPO/tests/exe/out/"* "$C/wdtests/"
for ARCH in x64 x86; do
  echo "== console self-test $ARCH"
  ( cd "$C/wdtests/$ARCH" && timeout 1200 bash -c "source '$HERE/env.sh'; wine wdtest.exe" ) > "$OUT/wdtest-$ARCH.log" 2>&1
  rc=$?
  tr -d '\r' < "$OUT/wdtest-$ARCH.log" | grep -E "^(PASS|FAIL)" | sed "s/^/  [$ARCH] /"
  if [ $rc -ne 0 ] || ! grep -q "^PASS" "$OUT/wdtest-$ARCH.log"; then echo "FAIL wdtest-$ARCH (exit $rc)"; FAIL=1; else echo "PASS wdtest-$ARCH"; fi
done

for ARCH in x64 x86; do
  echo "== Hebrew text in every common font + Hebrew code page ($ARCH)"
  ( cd "$C/wdtests/$ARCH" && timeout 1200 bash -c "source '$HERE/env.sh'; wine wdfonts.exe" ) > "$OUT/wdfonts-$ARCH.log" 2>&1
  tr -d '\r' < "$OUT/wdfonts-$ARCH.log" | grep -E "^FAIL" | sed "s/^/   [$ARCH] /"
  if grep -q "^PASS wdfonts" "$OUT/wdfonts-$ARCH.log"; then echo "PASS wdfonts-$ARCH"; else echo "FAIL wdfonts-$ARCH"; FAIL=1; fi
done

echo "== isolation: Z: must not expose the runtime root"
( timeout 600 bash -c "source '$HERE/env.sh'; wine cmd /c 'if exist Z:\\opt\\wine (echo VISIBLE) else (echo HIDDEN)'" ) > "$OUT/isolation.log" 2>&1
grep -q HIDDEN "$OUT/isolation.log" && echo "PASS isolation.z_drive" || { echo "FAIL isolation.z_drive"; cat "$OUT/isolation.log"; FAIL=1; }

echo "== desktop wallpaper (as WineThemeManager sets it: BMP in the environment's .cache, path via Z:)"
convert "$REPO/app/src/main/assets/wallpapers/wallpaper-4/image.jpg" -resize 1280x720^ -gravity center -extent 1280x720 "BMP3:$WINEPREFIX/../.cache/wallpaper.bmp"
timeout 600 bash -c "source '$HERE/env.sh'; wine reg add 'HKCU\\Control Panel\\Desktop' /v Wallpaper /d 'Z:\\home\\xuser\\.cache\\wallpaper.bmp' /f" > "$OUT/wallpaper-reg.log" 2>&1

echo "== GUI + input test (x64), Wine desktop 'windroid' as the app runs it"
rm -f "$C/wdgui.log"
# Same command line XServerDisplayActivity builds for a program: desktop + winhandler + full DOS path.
( WDGUI_NOTIMEOUT=1 timeout 900 bash -c "source '$HERE/env.sh'; wine explorer /desktop=windroid,1280x720 'C:\\windows\\winhandler.exe' 'C:\\wdtests\\x64\\wdgui.exe'" ) > "$OUT/wdgui.out" 2>&1 &
for i in $(seq 1 600); do grep -q WM_PAINT "$C/wdgui.log" 2>/dev/null && break; sleep 1; done
sleep 3
export DISPLAY=:0
# Send each input, wait for the program to log it; retry a few times (timing differs per host).
send() { # <expected log text> <xdotool args...>
  local ev=$1; shift
  for try in 1 2 3; do
    if [ "$1" = key ]; then python3 "$HERE/xkey.py" "$2"; else xdotool "$@"; fi
    for i in $(seq 1 20); do grep -q "$ev" "$C/wdgui.log" 2>/dev/null && return 0; sleep 0.5; done
  done
}
send LBUTTONDOWN mousemove 60 80 click 1
send "KEYDOWN vk=65" key a
send "KEYDOWN vk=116" key F5
send BUTTON_CLICKED mousemove 100 160 click 1
send RBUTTONDOWN mousemove 200 80 click 3
send MOUSEWHEEL click 4
sleep 1
import -window root "$OUT/wdgui-x64.png" 2>/dev/null || true
# The area around the program window must show the wallpaper (not black / not Wine's default blue).
avg() { convert "$1" -crop 200x120+20+580 +repage -resize 1x1\! -depth 8 txt:- | grep -oE '\([0-9]+,[0-9]+,[0-9]+' | head -n1 | tr -d '('; }
want=$(avg "$WINEPREFIX/../.cache/wallpaper.bmp"); got=$(avg "$OUT/wdgui-x64.png")
python3 -c "import sys; a=[int(v) for v in '$want'.split(',')]; b=[int(v) for v in '$got'.split(',')]; sys.exit(0 if a and b and max(abs(x-y) for x,y in zip(a,b)) <= 24 else 1)" \
  && echo "PASS desktop.wallpaper" || { echo "FAIL desktop.wallpaper (expected ~$want, screen $got)"; FAIL=1; }
cp "$C/wdgui.log" "$OUT/wdgui.log" 2>/dev/null || true
for ev in WINDOW_CREATED WM_PAINT LBUTTONDOWN "KEYDOWN vk=65" "KEYDOWN vk=116" BUTTON_CLICKED RBUTTONDOWN MOUSEWHEEL; do
  grep -q "$ev" "$OUT/wdgui.log" 2>/dev/null && echo "PASS gui.$ev" || { echo "FAIL gui.$ev"; FAIL=1; GUIFAIL=1; }
done
[ -n "${GUIFAIL:-}" ] && { echo "-- wdgui.log:"; tr -d '\r' < "$OUT/wdgui.log"; echo "-- keymap:"; cat "$OUT/keymap.txt"; } | sed 's/^/   /'

xdotool key alt+F4 2>/dev/null; sleep 2
pkill -f "wine" 2>/dev/null; pkill Xvfb 2>/dev/null; pkill -f shmserver.py 2>/dev/null
echo "== result: $([ $FAIL -eq 0 ] && echo ALL PASSED || echo FAILURES)"
exit $FAIL
