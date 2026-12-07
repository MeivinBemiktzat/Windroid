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
# Some xkb setups put XF86Switch_VT_n on F-keys' higher levels; xdotool then sends Alt+F5.
# Keep the F-keys plain so the test sends exactly F5.
for n in $(seq 1 12); do kc=$(DISPLAY=:0 xmodmap -pke 2>/dev/null | awk -v k="F$n" '$4==k{print $2; exit}'); [ -n "$kc" ] && DISPLAY=:0 xmodmap -e "keycode $kc = F$n" 2>/dev/null; done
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

echo "== isolation: Z: must not expose the runtime root"
( timeout 600 bash -c "source '$HERE/env.sh'; wine cmd /c 'if exist Z:\\opt\\wine (echo VISIBLE) else (echo HIDDEN)'" ) > "$OUT/isolation.log" 2>&1
grep -q HIDDEN "$OUT/isolation.log" && echo "PASS isolation.z_drive" || { echo "FAIL isolation.z_drive"; cat "$OUT/isolation.log"; FAIL=1; }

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
    xdotool "$@"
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
cp "$C/wdgui.log" "$OUT/wdgui.log" 2>/dev/null || true
for ev in WINDOW_CREATED WM_PAINT LBUTTONDOWN "KEYDOWN vk=65" "KEYDOWN vk=116" BUTTON_CLICKED RBUTTONDOWN MOUSEWHEEL; do
  grep -q "$ev" "$OUT/wdgui.log" 2>/dev/null && echo "PASS gui.$ev" || { echo "FAIL gui.$ev"; FAIL=1; GUIFAIL=1; }
done
[ -n "${GUIFAIL:-}" ] && { echo "-- wdgui.log:"; tr -d '\r' < "$OUT/wdgui.log"; echo "-- keymap:"; cat "$OUT/keymap.txt"; } | sed 's/^/   /'

xdotool key alt+F4 2>/dev/null; sleep 2
pkill -f "wine" 2>/dev/null; pkill Xvfb 2>/dev/null; pkill -f shmserver.py 2>/dev/null
echo "== result: $([ $FAIL -eq 0 ] && echo ALL PASSED || echo FAILURES)"
exit $FAIL
