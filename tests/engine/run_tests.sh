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

echo "== network: GetAdaptersAddresses as Chromium/Electron call it (no crash, also with no interface)"
( cd "$C/wdtests/x64" && timeout 600 bash -c "source '$HERE/env.sh'; wine wdnet.exe" ) > "$OUT/wdnet.log" 2>&1
grep -q "^PASS net.adapters" "$OUT/wdnet.log" && echo "PASS net.adapters" || { echo "FAIL net.adapters"; tail -n 5 "$OUT/wdnet.log"; FAIL=1; }

echo "== PowerShell checks of installers (stand-in for Wine's stub, as WdHelper installs it)"
cp "$REPO/app/src/main/assets/windroid/wdpowershell-x64.exe" "$C/windows/system32/WindowsPowerShell/v1.0/powershell.exe"
cp "$REPO/app/src/main/assets/windroid/wdpowershell-x86.exe" "$C/windows/syswow64/WindowsPowerShell/v1.0/powershell.exe"
for ARCH in x64 x86; do
  ( cd "$C/wdtests/$ARCH" && timeout 900 bash -c "source '$HERE/env.sh'; wine wdps.exe" ) > "$OUT/wdps-$ARCH.log" 2>&1
  grep -q "^PASS powershell.installer_checks" "$OUT/wdps-$ARCH.log" && echo "PASS powershell.installer_checks-$ARCH" \
    || { echo "FAIL powershell.installer_checks-$ARCH"; tail -n 6 "$OUT/wdps-$ARCH.log"; FAIL=1; }
done

echo "== desktop wallpaper (as WineThemeManager sets it: BMP in the environment's .cache, path via Z:)"
convert "$REPO/app/src/main/assets/wallpapers/wallpaper-4/image.jpg" -resize 1280x720^ -gravity center -extent 1280x720 "BMP3:$WINEPREFIX/../.cache/wallpaper.bmp"
timeout 600 bash -c "source '$HERE/env.sh'; wine reg add 'HKCU\\Control Panel\\Desktop' /v Wallpaper /d 'Z:\\home\\xuser\\.cache\\wallpaper.bmp' /f" > "$OUT/wallpaper-reg.log" 2>&1

echo "== GUI + input test (x64), Wine desktop 'windroid' as the app runs it"
rm -f "$C/wdgui.log"
# Same command line XServerDisplayActivity builds for a program: desktop + winhandler + full DOS path.
( WDGUI_NOTIMEOUT=1 timeout 900 bash -c "source '$HERE/env.sh'; wine explorer /desktop=windroid,1280x720 'C:\\windows\\winhandler.exe' 'C:\wdtests\x64\wdgui.exe'" ) > "$OUT/wdgui.out" 2>&1 &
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
# Hebrew typed as text (Unicode keysyms): a letter and a niqqud mark (qamats).
send "WM_CHAR ch=1488" key U05D0
send "WM_CHAR ch=1464" key U05B8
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
for ev in WINDOW_CREATED WM_PAINT LBUTTONDOWN "KEYDOWN vk=65" "KEYDOWN vk=116" "WM_CHAR ch=1488" "WM_CHAR ch=1464" BUTTON_CLICKED RBUTTONDOWN MOUSEWHEEL; do
  grep -q "$ev" "$OUT/wdgui.log" 2>/dev/null && echo "PASS gui.$ev" || { echo "FAIL gui.$ev"; FAIL=1; GUIFAIL=1; }
done
[ -n "${GUIFAIL:-}" ] && { echo "-- wdgui.log:"; tr -d '\r' < "$OUT/wdgui.log"; echo "-- keymap:"; cat "$OUT/keymap.txt"; } | sed 's/^/   /'

xdotool key alt+F4 2>/dev/null; sleep 2
pkill -f "wine" 2>/dev/null; sleep 3

# wdhelper.exe, as the app ships it, started the way XServerDisplayActivity starts a program.
cp "$REPO/app/src/main/assets/windroid/wdhelper.exe" "$C/windows/wdhelper.exe"
helper() { # <log> <helper options...> -- <program>
  local log=$1; shift
  timeout 900 bash -c 'source "$0"; wine "$@"' "$HERE/env.sh" explorer /desktop=windroid,1280x720 'C:\windows\winhandler.exe' /dir 'C:\wdtests\x64' 'C:\windows\wdhelper.exe' "$@" > "$OUT/$log" 2>&1
}
echo "== wdhelper: windows larger than the screen / off-screen are fitted"
rm -f "$C/wdbig.log" "$C/wdhelper.status"
helper wdbig.out -fit -status 'C:\wdhelper.status' -- 'C:\wdtests\x64\wdbig.exe'
tr -d '\r' < "$C/wdbig.log" 2>/dev/null | tee "$OUT/wdbig.log" | sed 's/^/   /'
python3 - "$C/wdbig.log" <<'PYX' && echo "PASS helper.fit" || { echo "FAIL helper.fit"; FAIL=1; }
import sys
v = {l.split()[0]: list(map(int, l.split()[1:])) for l in open(sys.argv[1]) if l.strip()}
wl, wt, wr, wb = v["work"]
ok = all(r[0] >= wl and r[1] >= wt and r[2] <= wr and r[3] <= wb for r in (v["big"], v["fixed"]))
ok = ok and v["fixed"][2] - v["fixed"][0] == 600   # fixed-size window moved, not resized
sys.exit(0 if ok else 1)
PYX
grep -q "^exit=0x00000000" "$C/wdhelper.status" 2>/dev/null && echo "PASS helper.status" || { echo "FAIL helper.status"; FAIL=1; }

echo "== wdhelper: a sub-installer that never ends (Edge WebView2) is skipped"
rm -f "$C/wdwait.log" "$C/wdhelper.status"
helper wdwait.out -status 'C:\wdhelper.status' -- 'C:\wdtests\x64\wdwait.exe'
grep -q "continued" "$C/wdwait.log" 2>/dev/null && grep -q "^skipped=MicrosoftEdgeWebView2" "$C/wdhelper.status" \
  && echo "PASS helper.skip_webview2" || { echo "FAIL helper.skip_webview2"; FAIL=1; }
pkill -f "wine" 2>/dev/null; sleep 3

if [ -f "$C/wdtests/x64/wddotnet.exe" ]; then
  echo "== .NET program (WinForms, Hebrew) on Wine Mono, unpacked as DotNetSupport does"
  M="$R/opt/wine/share/wine/mono"; mkdir -p "$M"
  [ -d "$M/wine-mono-10.1.0" ] || tar -xJf "$REPO/app/src/main/assets/windroid/wine-mono.tar.xz" -C "$M"
  # DotNetSupport.linkIntoEnvironment: Z: is isolated, so Wine finds Mono through C:\windows\mono.
  mkdir -p "$C/windows/mono"; ln -sfn "$M/wine-mono-10.1.0" "$C/windows/mono/mono-2.0"
  rm -f "$C/wddotnet.log"
  # Mono's first start under emulation is slow; wait for the program's own log, then end it.
  helper wddotnet.out -fit -max -status 'C:\wdhelper.status' -- 'C:\wdtests\x64\wddotnet.exe' &
  for i in $(seq 1 180); do [ -s "$C/wddotnet.log" ] && break; sleep 5; done
  sleep 3; "$R/usr/local/bin/box64" "$R/opt/wine/bin/wineserver" -k 2>/dev/null; wait
  tr -d '\r' < "$C/wddotnet.log" 2>/dev/null | grep -q "^PASS dotnet.winforms" && echo "PASS dotnet.winforms" \
    || { echo "FAIL dotnet.winforms"; FAIL=1; tail -n 15 "$OUT/wddotnet.out" | sed 's/^/   /'; }
  pkill -f "wine" 2>/dev/null; sleep 3
fi
if [ -f "$C/wdtests/x64/WDDOS.COM" ]; then
  echo "== DOS program in DOSBox (ARM64, unpacked and configured as DosSupport does)"
  [ -x "$R/opt/dosbox/bin/dosbox" ] || tar -xJf "$REPO/app/src/main/assets/windroid/dosbox.tar.xz" -C "$R"
  D="$C/wddos"; rm -rf "$D"; mkdir -p "$D"; cp "$C/wdtests/x64/WDDOS.COM" "$D/"
  printf '[sdl]\nfullscreen=false\noutput=surface\nautolock=false\n[render]\nscaler=normal2x\n[autoexec]\n@echo off\nmount c "%s"\nc:\nWDDOS.COM\nexit\n' "$D" > "$OUT/dosbox.conf"
  ( source "$HERE/env.sh"; LD_LIBRARY_PATH="$R/usr/lib:$R/opt/dosbox/lib" SDL_VIDEO_CENTERED=1 SDL_AUDIODRIVER=dummy \
    timeout 300 "$R/lib/ld-linux-aarch64.so.1" --library-path "$R/usr/lib:$R/opt/dosbox/lib" "$R/opt/dosbox/bin/dosbox" -noconsole -conf "$OUT/dosbox.conf" > "$OUT/dosbox.out" 2>&1 )
  tr -d '\r' < "$D/WDDOS.LOG" 2>/dev/null | grep -q "^PASS dos.program" && echo "PASS dos.program" \
    || { echo "FAIL dos.program"; FAIL=1; tail -n 15 "$OUT/dosbox.out" | sed 's/^/   /'; }
fi
pkill Xvfb 2>/dev/null; pkill -f shmserver.py 2>/dev/null
echo "== result: $([ $FAIL -eq 0 ] && echo ALL PASSED || echo FAILURES)"
exit $FAIL
