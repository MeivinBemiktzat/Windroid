#!/usr/bin/env python3
"""Packs runtime/overlay/ into app/src/main/assets/windroid/overlay.tzst.

The overlay is extracted over the installed rootfs by the app (RuntimeInstaller) and carries
Windroid's own additions to the Linux/Wine runtime: Hebrew-capable fonts (Liberation, Noto Sans
Hebrew - SIL OFL) and the compiled he_IL.UTF-8 glibc locale. Requires: pip install zstandard
"""
import io, os, sys, tarfile
import zstandard

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "runtime", "overlay")
DST = os.path.join(ROOT, "app", "src", "main", "assets", "windroid", "overlay.tzst")

def main():
    buf = io.BytesIO()
    with tarfile.open(fileobj=buf, mode="w", format=tarfile.GNU_FORMAT) as tar:
        for base, dirs, files in sorted(os.walk(SRC)):
            dirs.sort()
            for name in sorted(dirs) + sorted(files):
                path = os.path.join(base, name)
                arc = "./" + os.path.relpath(path, SRC)
                info = tar.gettarinfo(path, arc)
                info.uid = info.gid = 0
                info.uname = info.gname = ""
                info.mtime = 0
                info.mode = 0o755 if info.isdir() else 0o644
                if info.isfile():
                    with open(path, "rb") as f:
                        tar.addfile(info, f)
                else:
                    tar.addfile(info)
    data = zstandard.ZstdCompressor(level=19).compress(buf.getvalue())
    os.makedirs(os.path.dirname(DST), exist_ok=True)
    with open(DST, "wb") as f:
        f.write(data)
    print(f"{DST}: {len(data)} bytes")

if __name__ == "__main__":
    sys.exit(main())
