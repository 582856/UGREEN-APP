"""Offline checks for the signed album and manga variants. No device or NAS needed."""
from hashlib import file_digest
from io import BytesIO
from pathlib import Path
from tempfile import TemporaryDirectory
from urllib.parse import unquote
import argparse
import re
import subprocess
import sys
from zipfile import ZipFile

from elftools.elf.elffile import ELFFile
from PIL import Image, ImageChops

project = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(project))
from local_build import BT as bt, JDK, ROOT

java = JDK / "java.exe"


def signer(path):
    text = subprocess.check_output([java, "-jar", bt/"lib/apksigner.jar", "verify", "--print-certs", path])
    return re.search(rb"certificate SHA-256 digest: ([a-fA-F0-9]+)", text)[1]


def audit(original, slim, manga):
    certificate = signer(slim)
    if manga:
        assert signer(original) == certificate
    subprocess.run([bt/"zipalign.exe", "-c", "-P", "16", "4", slim], check=True)
    table = subprocess.check_output([bt/"aapt2.exe", "dump", "resources", slim])
    with ZipFile(original) as base, ZipFile(slim) as apk:
        files = set(apk.namelist())
        assert len(files) == len(apk.infolist()) and apk.testzip() is None
        paths = set(re.findall(rb"\(file\) (res/[^\s]+)", table))
        assert len(paths) > 4000
        missing = {p.decode() for p in paths} - files
        assert not missing, sorted(missing)[:3]
        expected = base.read("AndroidManifest.xml")
        patched = set()
        icons = {}
        if not manga:
            # The Photos input is the original vendor APK. Only the patched DEX files may differ.
            from build_clone import patch_manifest
            from branding import launcher_overrides
            expected = patch_manifest(expected, "com.ugreen.pro.ProApplication")
            patched = {"classes.dex", "classes4.dex", "classes5.dex", "classes6.dex"}
            assert {n for n in files if n.endswith(".dex")} == {"classes.dex", *(f"classes{i}.dex" for i in range(2, 14))}
            with TemporaryDirectory() as work:
                icons = launcher_overrides(base, Path(work)/"icon.png")
            for path, data in icons.items():
                assert apk.read(path) == data, path
        assert apk.read("AndroidManifest.xml") == expected
        assert apk.getinfo("resources.arsc").compress_type == 0
        for path in base.namelist():
            if path in patched:
                assert apk.read(path) != base.read(path), path
                continue
            if path.endswith(".dex") or path.startswith(("assets/flutter_assets/packages/ug_auth_login/",
                    "assets/flutter_assets/packages/ug_safety_verification/", "assets/models/",
                    "assets/flutter_assets/packages/ug_comic/" if manga else "assets/cfg/")):
                assert apk.read(path) == base.read(path), path
        libs = {p.split("/")[-1] for p in files if p.startswith("lib/")}
        removed = {p.split("/")[-1] for p in base.namelist() if p.startswith("lib/")} - libs
        assert {"libapp.so", "libflutter.so", "libopencv_java4.so", "libug_upload.so",
                "libimagedecoder.so" if manga else "libnasplayer.so"} <= libs
        for lib in libs:
            path = "lib/arm64-v8a/" + lib
            data = apk.read(path)
            assert data == base.read(path), lib
            dynamic = ELFFile(BytesIO(data)).get_section_by_name(".dynamic")
            dependencies = {t.needed for t in dynamic.iter_tags("DT_NEEDED")}
            assert not dependencies.intersection(removed), lib
        manifest = apk.read("assets/flutter_assets/AssetManifest.bin")
        indexed = set(re.findall(rb"\x0c\x01\x0d\x01\x07\x05asset\x07.([^\x00-\x1f]+)", manifest, re.S))
        assert len(indexed) == int.from_bytes(manifest[2:4], "little")
        available = {unquote(path) for path in files} | files
        assert all("assets/flutter_assets/" + key.decode() in available for key in indexed)
        changed = 0
        for p in files:
            if p in icons or not p.endswith(".webp") or apk.getinfo(p).CRC == base.getinfo(p).CRC:
                continue
            with Image.open(BytesIO(base.read(p))) as a, Image.open(BytesIO(apk.read(p))) as b:
                assert a.size == b.size and a.n_frames == b.n_frames == 1, p
                assert a.info.get("icc_profile") == b.info.get("icc_profile"), p
                assert not ImageChops.difference(a.convert("RGBA").getchannel("A"),
                                                 b.convert("RGBA").getchannel("A")).getbbox(), p
            changed += 1
    with slim.open("rb") as data:
        print(slim.name, slim.stat().st_size, changed, file_digest(data, "sha256").hexdigest())


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--source-apk", type=Path, default=ROOT/".reference/ugreen-official-1.22.0.apk")
    parser.add_argument("--manga", action="store_true", help="Check the separate manga build instead")
    args = parser.parse_args()
    if args.manga:
        manga = project.parent/"Manga/dist"
        audit(manga/"ug-manga-1.23.0.apk", manga/"ug-manga-1.23.0-slim.apk", True)
    else:
        audit(args.source_apk, project/"dist/ugphoto-miuix-slim.apk", False)
