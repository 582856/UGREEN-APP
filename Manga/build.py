"""Build the self-contained manga app from the local UGREEN 41461 APK."""
import argparse
import copy
import hashlib
import os
from pathlib import Path
import re
import subprocess
import sys
import zipfile
from branding import launcher_overrides
from manifest import patch_manifest

root = Path(__file__).resolve().parent
sys.path.append(str(root.parent / "Photos"))
from local_build import ANDROID_JAR, BT as bt, JDK as jdk, JADX as jadx, check_tools, sign

out = Path("dist/ug-manga-1.23.0.apk")
build = Path("build")

def run(*args):
    subprocess.run(list(map(str, args)), check=True, timeout=180)

def sha(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()


def manga_layout(data):
    """Adjust the continue-reading card and tablet detail header in 41461 arm64."""
    if hashlib.sha256(data).hexdigest() != "7af7d114f3854cd9fc3efd580243235d77cc146458e5577853d6ea84016727e1":
        raise ValueError("Unexpected manga layout binary")
    code = bytearray(data)
    # Dart stores the small integer arguments doubled. Keep the original 66:94 cover ratio.
    edits = [
        (0x27F5560, "811380d2", "810f80d2"),  # reserve 62 instead of 78 for text and gaps
        (0x27F567C, "010380d2", "010280d2"),  # top gap 12 -> 8
        (0x27F5A1C, "810380d2", "810180d2"),  # gap above the cover 14 -> 6
        (0x27F55A8, "810680d2", "010380d2"),  # shadow offset 26/66 -> 12/66
        (0x27F5E2C, "006043f9", "00ec41f9"),  # Stack alignment: Alignment.center
        (0x27F5F08, "60cf4091001447f9", "60d74091000840f9"),  # full-width Stack, left-aligned text
        # ug_comic detail PageConstants.padCoverImageHeight: 576 -> 320 dp.
        # Keep the phone height, image fit and the title overlay unchanged.
        (0x1BB0E74, "019080d2", "015080d2"),
    ]
    for offset, old, new in edits:
        expected, replacement = bytes.fromhex(old), bytes.fromhex(new)
        if len(expected) != len(replacement) or code[offset:offset+len(expected)] != expected:
            raise ValueError(f"Unexpected manga layout at {offset:#x}")
        code[offset:offset+len(expected)] = replacement
    return code

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--slim", action="store_true", help="Shrink the existing full manga build")
    parser.add_argument("--source-apk", type=Path, default=root.parent / ".reference/ugreen-1.23.0.apk")
    args = parser.parse_args()
    src = args.source_apk.resolve()
    os.chdir(root)
    check_tools()
    if args.slim:
        from slim_apk import shrink
        if not out.is_file():
            raise SystemExit("Run build.py without --slim first.")
        build = build / "slim"
        build.mkdir(parents=True, exist_ok=True)
        shrink(out, build/"unsigned.apk", bt, manga=True)
        out = out.with_name("ug-manga-1.23.0-slim.apk")
        sign(root, build, out)
        print(out, sha(out))
        sys.exit(0)
    if not src.is_file():
        raise SystemExit(f"Missing official 1.23.0 APK: {src}")
    if sha(src) != "cf82d05d49c0bb045154574483a66c4da225ddbc1e33bf28b46fb3de0ab9f0c4":
        raise ValueError("Expected original 1.23.0 (41461)")
    build.mkdir(exist_ok=True)
    out.parent.mkdir(exist_ok=True)
    run(jdk/"javac.exe", "-encoding", "UTF-8", "-cp", jadx, "-d", build, "PatchManga.java")
    android = ANDROID_JAR
    bridge = build/"bridge"
    bridge.mkdir(exist_ok=True)
    for old in (bridge/"zephyr/ugmanga").glob("Manga*.class"):
        old.unlink()
    run(jdk/"javac.exe", "-encoding", "UTF-8", "--release", "8", "-cp", android, "-d", bridge, "MangaExit.java", "MangaSplit.java", "MangaDetailActivity.java", "MangaDock.java", "MangaReaderRail.java")
    run(jdk/"jar.exe", "cf", build/"bridge.jar", "-C", bridge, ".")
    run(jdk/"java.exe", "-cp", bt/"lib/d8.jar", "com.android.tools.r8.D8", "--lib", android,
        "--min-api", "24", "--output", build, build/"bridge.jar")
    names = ["classes4.dex", "classes5.dex", "classes7.dex"]
    with zipfile.ZipFile(src) as source:
        for name in names:
            (build/("orig-"+name)).write_bytes(source.read(name))
        run(jdk/"java.exe", "-Xmx3g", "-cp", str(build)+";"+str(jadx), "PatchManga",
            *(build/("orig-"+n) for n in names), *(build/n for n in names))
        changes = launcher_overrides(source, out.parent/"icon.png")
        app_lib = "lib/arm64-v8a/libapp.so"
        changes[app_lib] = manga_layout(source.read(app_lib))
        changes["AndroidManifest.xml"] = patch_manifest(source.read("AndroidManifest.xml"))
        for n in names:
            changes[n] = (build/n).read_bytes()
        with zipfile.ZipFile(build/"unsigned.apk", "w", compresslevel=2) as target:
            for item in source.infolist():
                if re.fullmatch(r"META-INF/(?:[^/]+\.(?:SF|RSA|DSA|EC)|MANIFEST\.MF)", item.filename, re.I):
                    continue
                data = changes[item.filename] if item.filename in changes else source.read(item)
                target.writestr(copy.copy(item), data)
            target.write(build/"classes.dex", "classes9.dex", compress_type=zipfile.ZIP_DEFLATED)
    sign(root, build, out)
    print(out, sha(out))
