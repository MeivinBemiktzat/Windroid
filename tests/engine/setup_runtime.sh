#!/bin/bash
# Builds Windroid's runtime on a Linux host exactly like the app does on a device:
# rootfs + Windroid overlay (fonts, he_IL locale) from the APK assets, then one program
# environment (Wine prefix from container_pattern, shared DLLs symlinked, isolated Z:,
# Windroid registry defaults). ARM64 binaries run through qemu-user (binfmt_misc).
# The rootfs has its install path compiled in, so it must live at /data/data/com.windroid.
set -euo pipefail
REPO=$(cd "$(dirname "$0")/../.." && pwd)
A=$REPO/app/src/main/assets
R=/data/data/com.windroid/files/rootfs
rm -rf "$R"; mkdir -p "$R"
echo "== extracting runtime"
zstd -dc "$A/rootfs.tzst" | tar -x -C "$R"
zstd -dc "$A/rootfs_patches.tzst" | tar -x -C "$R"          # applyGeneralPatches()
zstd -dc "$A/box64/box64-0.4.4.tzst" | tar -x -C "$R"        # GuestProgramLauncherComponent.extractBox64File()
cp "$A/box64/default.box64rc" "$R/etc/config.box64rc"
zstd -dc "$A/windroid/overlay.tzst" | tar -x -C "$R"         # RuntimeInstaller overlay
# HebrewFonts.cleanRuntime(): Wine fonts without Hebrew letters (they draw boxes/bars).
( cd "$R/opt/wine/share/wine/fonts" && for p in tahoma vgasys vgas1 vgas8 cvgasys hvgasys jvgasys svgasys sserif ssee ssef cour coue small smae jsmalle; do rm -f "$p"*.fon "$p"*.ttf; done )
chown -R "$(id -u):$(id -g)" "$R"; chmod -R a+rX "$R"; chmod a+x "$R"/usr/local/bin/* "$R"/opt/wine/bin/* || true

echo "== creating a program environment"
E=$R/home/xuser-1
mkdir -p "$E"
zstd -dc "$A/container_pattern.tzst" | tar -x -C "$E"
python3 - "$A/common_dlls.json" "$R" "$E" <<'PY'
import json, os, sys
dlls, root, env = json.load(open(sys.argv[1])), sys.argv[2], sys.argv[3]
for src, dst in (("x86_64-windows", "system32"), ("i386-windows", "syswow64")):
    for name in dlls[dst]:
        target = os.path.join(root, "opt/wine/lib/wine", src, name)
        link = os.path.join(env, ".wine/drive_c/windows", dst, name)
        os.makedirs(os.path.dirname(link), exist_ok=True)
        if os.path.lexists(link): os.remove(link)
        os.symlink(target, link)
PY
# HebrewFonts.cleanEnvironment(): template TrueType fonts without Hebrew.
( cd "$E/.wine/drive_c/windows/Fonts" && for p in verdana georgia trebuc comic impact ariblk andalemo; do rm -f "$p"*.ttf; done )
rm -rf "$R/home/xuser"; ln -s xuser-1 "$R/home/xuser"   # ContainerManager.activateContainer()
zstd -dc "$A/rootfs_patches.tzst" | tar -x --keep-directory-symlink --no-same-owner -C "$R"  # applyGeneralPatches() on launch: winhandler.exe etc. into the active environment
# Isolated drives, as WineUtils.createDosdevicesSymlinks does for Windroid programs.
D=$E/.wine/dosdevices; mkdir -p "$D"; rm -f "$D"/?:
ln -s ../drive_c "$D/c:"
mkdir -p "$E/.wine/drive_z/home/xuser" "$E/.cache" "$E/.config"
ln -sfn "$E/.cache" "$E/.wine/drive_z/home/xuser/.cache"; ln -sfn "$E/.config" "$E/.wine/drive_z/home/xuser/.config"
ln -s ../drive_z "$D/z:"
mkdir -p "$R/tmp/.sysvshm"
du -sh "$E" | sed 's/^/environment size: /'
