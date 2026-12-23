#!/usr/bin/env python3
"""Fixes a crash in Wine 10.10's iphlpapi.dll (x86_64) and writes the fixed copy into the overlay.

GetAdaptersAddresses() crashes when the system reports no network interface at all (possible on
Android, where the interface list can be hidden from apps): adapters_addresses_alloc() allocates an
empty adapter array and then walks it as if it held one adapter. Chromium/Electron programs
(Antigravity, VS Code forks, Discord...) call it at startup and crash before their window opens.

The fix makes that case return ERROR_NO_DATA (232), as Windows does: the `je` taken when the
interface count is 0 now jumps to a few bytes added after the end of .text that set the result to
232 and the adapter list to NULL, then go to the function's normal error exit (which frees the NSI
tables). Upstream source: dlls/iphlpapi/iphlpapi_main.c, adapters_addresses_alloc().

Usage: patch_wine_iphlpapi.py <rootfs>/opt/wine/lib/wine/x86_64-windows/iphlpapi.dll
"""
import os, struct, sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DST = os.path.join(ROOT, "runtime/overlay/opt/wine/lib/wine/x86_64-windows/iphlpapi.dll")
JE_RVA, ERR_EXIT_RVA, CAVE_RVA = 0x4de5, 0x5480, 0xf400

def main():
    d = bytearray(open(sys.argv[1], "rb").read())
    pe = struct.unpack_from("<I", d, 0x3c)[0]
    sh = pe + 24 + struct.unpack_from("<H", d, pe + 20)[0]
    vsize, va, rsize, roff = struct.unpack_from("<IIII", d, sh + 8)
    assert d[sh:sh + 5] == b".text" and va == 0x1000 and roff == 0x1000 and rsize >= CAVE_RVA + 16 - va
    off = lambda rva: rva - va + roff
    assert d[off(JE_RVA - 2):off(JE_RVA) + 6] == bytes.fromhex("85d20f84fc020000"), "not the expected Wine 10.10 build"
    assert not any(d[off(CAVE_RVA):off(CAVE_RVA) + 16])
    struct.pack_into("<i", d, off(JE_RVA) + 2, CAVE_RVA - (JE_RVA + 6))
    code = bytes.fromhex("41bfe8000000" "31ff") + b"\xe9" + struct.pack("<i", ERR_EXIT_RVA - (CAVE_RVA + 8 + 5))
    d[off(CAVE_RVA):off(CAVE_RVA) + len(code)] = code          # mov r15d,232; xor edi,edi; jmp err_exit
    struct.pack_into("<I", d, sh + 8, max(vsize, CAVE_RVA - va + 0x20))
    os.makedirs(os.path.dirname(DST), exist_ok=True)
    open(DST, "wb").write(d)
    print("wrote", DST)

if __name__ == "__main__":
    main()
