#!/usr/bin/env python3
"""Check every PT_LOAD segment in ELF shared objects uses at least 16 KiB alignment."""
from __future__ import annotations
import glob
import os
import struct
import sys
import zipfile

MIN_ALIGN = 16384

def inspect(data: bytes, label: str) -> list[str]:
    if len(data) < 16 or data[:4] != b"\x7fELF":
        return []
    cls, enc = data[4], data[5]
    endian = "<" if enc == 1 else ">" if enc == 2 else None
    if endian is None or cls not in (1, 2):
        return [f"{label}: invalid ELF class/encoding"]
    if cls == 2:
        if len(data) < 64: return [f"{label}: truncated ELF64 header"]
        phoff = struct.unpack_from(endian + "Q", data, 32)[0]
        phentsize, phnum = struct.unpack_from(endian + "HH", data, 54)
        fmt, minsize = endian + "IIQQQQQQ", 56
    else:
        if len(data) < 52: return [f"{label}: truncated ELF32 header"]
        phoff = struct.unpack_from(endian + "I", data, 28)[0]
        phentsize, phnum = struct.unpack_from(endian + "HH", data, 42)
        fmt, minsize = endian + "IIIIIIII", 32
    if phentsize < minsize or phoff + phentsize * phnum > len(data):
        return [f"{label}: invalid program-header table"]
    errors = []
    loads = 0
    for i in range(phnum):
        off = phoff + i * phentsize
        fields = struct.unpack_from(fmt, data, off)
        ptype = fields[0]
        align = fields[-1]
        if ptype == 1:
            loads += 1
            if align < MIN_ALIGN:
                errors.append(f"{label}: PT_LOAD #{i} alignment 0x{align:x} < 0x4000")
    if loads == 0:
        errors.append(f"{label}: no PT_LOAD headers found")
    return errors

def main() -> int:
    paths = sys.argv[1:]
    failures = []
    checked = 0
    for path in paths:
        if path.endswith(".apk"):
            try:
                with zipfile.ZipFile(path) as archive:
                    for name in archive.namelist():
                        if name.endswith(".so"):
                            checked += 1
                            failures.extend(inspect(archive.read(name), f"{path}:{name}"))
            except (OSError, zipfile.BadZipFile) as exc:
                failures.append(f"{path}: {exc}")
        elif os.path.isfile(path):
            checked += 1
            failures.extend(inspect(open(path, "rb").read(), path))
    if checked == 0:
        print("No ELF shared objects found to check", file=sys.stderr)
        return 2
    if failures:
        print("\n".join(failures), file=sys.stderr)
        return 1
    print(f"16 KiB ELF PT_LOAD alignment: PASS ({checked} ELF file(s))")
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
