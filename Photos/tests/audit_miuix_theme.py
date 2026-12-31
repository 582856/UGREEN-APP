"""Check the shipped Photos APK after resource shrinking, without a device."""

import re
import subprocess
import sys
from pathlib import Path
from zipfile import ZipFile

from PIL import Image, ImageChops

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from local_build import BT
from miuix_resources import _COLORS, _CORNERS, _DP


def audit(original, apk):
    dump = subprocess.check_output([BT / "aapt2.exe", "dump", "resources", apk], encoding="utf-8")
    colors = {}
    for block in dump.split("resource 0x7f06")[1:]:
        if not re.match(r"[\da-f]{4} color/", block):
            continue
        colors[int(block[:4], 16)] = tuple(
            int(value, 16) for value in re.findall(r"\((?:night)?\) #([\da-f]{8})", block)
        )
    for index, pair in _COLORS.items():
        assert colors[index] == tuple(c for c in pair if c is not None), hex(index)
    for index, fixed in ((0x025, 0xFF17171A), (0x213, 0xFF17171A), (0x217, 0xFF1A1A1A)):
        assert colors[index] == (fixed,), f"Preview backdrop changed at {index:#x}"

    with ZipFile(original) as source, ZipFile(apk) as built:
        for (old, new, count), names in _CORNERS.items():
            for name in names:
                path = f"res/drawable/{name}.xml"
                raw = source.read(path)
                old_ref = _DP[old].to_bytes(4, "little")
                new_ref = _DP[new].to_bytes(4, "little")
                assert raw.count(old_ref) == count, path
                assert built.read(path) == raw.replace(old_ref, new_ref), path

        backgrounds = [p for p in source.namelist() if p.endswith(("login_bg.webp", "ugreen_id_login_pad_bg.webp"))]
        assert len(backgrounds) == 7
        for name in backgrounds:
            assert source.getinfo(name).CRC != built.getinfo(name).CRC, name
            with Image.open(source.open(name)) as a, Image.open(built.open(name)) as b:
                assert a.mode == b.mode and a.size == b.size, name
                assert a.info.get("icc_profile") == b.info.get("icc_profile"), name
                if "A" in a.getbands():
                    assert ImageChops.difference(a.getchannel("A"), b.getchannel("A")).getbbox() is None, name
    print("Photos MIUIX resources verified")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit("Usage: audit_miuix_theme.py <official-1.22.0.apk> <photos.apk>")
    audit(*sys.argv[1:])
