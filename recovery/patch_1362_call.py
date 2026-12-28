#!/usr/bin/env python3
"""Diagnostic recovery patch for the exact KMP 1.3.62 APK only.

Produces an UNSIGNED APK; it is not installable until signed with the original
key and validated. No ESP firmware changes. Version metadata remains 1.3.62.
"""
import argparse, hashlib, struct, zipfile, zlib
from pathlib import Path

APK_SHA = "25e9a1b2795279d59fe5cc94c318f6e4d3adc8d3bf2a2de209a48260bf481c70"
DEX_SHA = "1c743b63fe106fbe4d10fe6b08539874c3664d1d70ae2916647159a4c2cb7b4d"
# MediaBridgeService.refresh: qualify cached uiCall with a currently visible
# phoneWindow (and-int v40,v14,v3 replaces move/from16 v40,v14).
# CallStatusTracker.update: Window57.fresh alone cannot jump to confirmation.
PATCHES = (
    (0x1be68 + 16 + 2 * 0x054c, bytes.fromhex("02280e00"), bytes.fromhex("95280e03")),
    (0x16498 + 16 + 2 * 0x004c, bytes.fromhex("29009300"), bytes.fromhex("29000200")),
)

def patch_dex(data):
    if hashlib.sha256(data).hexdigest() != DEX_SHA:
        raise ValueError("Unexpected classes.dex revision")
    d = bytearray(data)
    for offset, old, new in PATCHES:
        if d[offset:offset+len(old)] != old:
            raise ValueError(f"Unexpected bytecode at {offset:#x}")
        d[offset:offset+len(old)] = new
    d[12:32] = hashlib.sha1(d[32:]).digest()
    struct.pack_into("<I", d, 8, zlib.adler32(d[12:]) & 0xffffffff)
    return bytes(d)

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("original", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    if args.original.resolve() == args.output.resolve():
        raise ValueError("Original must remain unchanged")
    if hashlib.sha256(args.original.read_bytes()).hexdigest() != APK_SHA:
        raise ValueError("Unexpected APK revision")
    with zipfile.ZipFile(args.original) as src:
        with zipfile.ZipFile(args.output, "x") as dst:
            for info in src.infolist():
                if info.filename.upper().startswith("META-INF/"):
                    continue
                payload = src.read(info.filename)
                if info.filename == "classes.dex":
                    payload = patch_dex(payload)
                dst.writestr(info, payload)
    with zipfile.ZipFile(args.original) as src, zipfile.ZipFile(args.output) as dst:
        assert dst.testzip() is None
        for name in dst.namelist():
            if name != "classes.dex":
                assert src.read(name) == dst.read(name), name
        d = dst.read("classes.dex")
        assert hashlib.sha1(d[32:]).digest() == d[12:32]
        assert zlib.adler32(d[12:]) == struct.unpack_from("<I", d, 8)[0]
        for offset, old, new in PATCHES:
            assert d[offset:offset+len(new)] == new
        assert d == patch_dex(src.read("classes.dex"))
    print("Validated unsigned recovery candidate:", args.output)

if __name__ == "__main__":
    main()
