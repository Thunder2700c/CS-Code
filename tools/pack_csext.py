#!/usr/bin/env python3
"""Packages examples/json-tools-ext into a valid .csext (ZIP/DEFLATE) archive."""
import pathlib
import zipfile

ROOT = pathlib.Path(__file__).resolve().parent.parent
EXT = ROOT / "examples" / "json-tools-ext"
OUT = EXT / "build" / "json-tools-ext.csext"
OUT.parent.mkdir(parents=True, exist_ok=True)

files = [
    (EXT / "manifest.json", "manifest.json"),
    (EXT / "build" / "main.wasm", "main.wasm"),
    (EXT / "README.md", "README.md"),
]

with zipfile.ZipFile(OUT, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as zf:
    for src, arcname in files:
        if not src.exists():
            raise FileNotFoundError(f"Missing required extension artifact: {src}")
        info = zipfile.ZipInfo(arcname, date_time=(2026, 1, 1, 0, 0, 0))
        info.compress_type = zipfile.ZIP_DEFLATED
        info.external_attr = 0o100644 << 16  # regular file (never symlink)
        zf.writestr(info, src.read_bytes())

print(f"OK: packaged {OUT} ({OUT.stat().st_size} bytes)")
with zipfile.ZipFile(OUT) as zf:
    for info in zf.infolist():
        print(f"  - {info.filename}: raw={info.file_size}B compressed={info.compress_size}B crc=0x{info.CRC:08x}")
