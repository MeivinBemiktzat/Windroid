#!/usr/bin/env python3
"""Rewrite the Winlator runtime archives for the Windroid package name.

The glibc/Wine root filesystem shipped in app/src/main/assets was built with
the absolute prefix /data/data/com.winlator/... compiled into binaries,
configuration files and symlinks.  "com.winlator" and "com.windroid" have the
same length, so the prefix can be replaced byte-for-byte without breaking any
ELF offsets.

Usage:  python3 tools/rebrand_assets.py [--locale-dir DIR] ASSET_DIR
        (needs: pip install zstandard)

The script is idempotent: archives that no longer contain the old prefix are
left untouched.  With --locale-dir, every compiled locale directory found in
DIR (e.g. he_IL.utf8) is added to rootfs.tzst under usr/lib/locale/.
"""
import argparse
import io
import os
import sys
import tarfile

import zstandard

OLD = b"com.winlator"
NEW = b"com.windroid"
assert len(OLD) == len(NEW)


def patch_str(s):
    return s.replace(OLD.decode(), NEW.decode()) if s else s


def process(path, extra_locales=None):
    raw = zstandard.ZstdDecompressor().stream_reader(open(path, "rb")).read()
    if OLD not in raw and not extra_locales:
        return False
    src = tarfile.open(fileobj=io.BytesIO(raw), mode="r:")
    out = io.BytesIO()
    dst = tarfile.open(fileobj=out, mode="w:", format=src.format)
    changed = 0
    existing = set()
    for m in src.getmembers():
        data = src.extractfile(m).read() if m.isreg() else None
        name, link = m.name, m.linkname
        m.name, m.linkname = patch_str(m.name), patch_str(m.linkname)
        if m.pax_headers:
            m.pax_headers = {k: patch_str(v) for k, v in m.pax_headers.items()}
        if data is not None and OLD in data:
            data = data.replace(OLD, NEW)
        if data is not None or name != m.name or link != m.linkname:
            changed += 1
        existing.add(m.name.lstrip("./"))
        dst.addfile(m, io.BytesIO(data) if data is not None else None)
    if extra_locales:
        prefix = "./" if any(n.startswith("./") for n in src.getnames()[:5]) else ""
        for locdir in extra_locales:
            base = os.path.basename(locdir.rstrip("/"))
            target = "usr/lib/locale/" + base
            if target in existing:
                continue
            for root, _, files in os.walk(locdir):
                rel = os.path.relpath(root, locdir)
                arc_dir = target if rel == "." else target + "/" + rel
                ti = tarfile.TarInfo(prefix + arc_dir)
                ti.type, ti.mode = tarfile.DIRTYPE, 0o755
                dst.addfile(ti)
                for f in sorted(files):
                    fp = os.path.join(root, f)
                    ti = tarfile.TarInfo(prefix + arc_dir + "/" + f)
                    ti.size, ti.mode = os.path.getsize(fp), 0o644
                    with open(fp, "rb") as fh:
                        dst.addfile(ti, fh)
            print(f"  + locale {base}")
    dst.close()
    params = zstandard.ZstdCompressionParameters.from_level(
        22, enable_ldm=True, window_log=25, threads=-1)  # 32 MiB window: safe for low-RAM phones
    cctx = zstandard.ZstdCompressor(compression_params=params)
    tmp = path + ".tmp"
    with open(tmp, "wb") as fh:
        fh.write(cctx.compress(out.getvalue()))
    os.replace(tmp, path)
    print(f"patched {path} ({changed} entries)")
    return True


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("asset_dir")
    ap.add_argument("--locale-dir")
    a = ap.parse_args()
    locales = None
    if a.locale_dir:
        locales = [os.path.join(a.locale_dir, d) for d in sorted(os.listdir(a.locale_dir))]
    for root, _, files in os.walk(a.asset_dir):
        for f in sorted(files):
            if f.endswith(".tzst"):
                p = os.path.join(root, f)
                process(p, locales if f == "rootfs.tzst" else None)


if __name__ == "__main__":
    sys.exit(main())
