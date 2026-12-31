"""Build a private, independently installed standalone album APK from official 1.22.0.

Retains the original compiled resource table and resource IDs, keeps official
1.22.0 SplashActivity / LocalDeviceConnectingActivity / Login flows, customizes
the splash logo to '绿联云相册', and layers all standalone album features.
"""
from pathlib import Path
import argparse
import copy
import re
import struct
import subprocess
from tempfile import TemporaryDirectory
import zipfile
from branding import launcher_overrides, splash_overrides
from miuix_build import build_miuix
from miuix_resources import theme_overrides
from local_build import ANDROID_JAR, BT, JADX, JDK, ROOT, check_tools, sign

PACKAGE = "dev.ugphoto.extracted"
ORIGINAL = "com.ugreen.pro"
ANDROID = "http://schemas.android.com/apk/res/android"
NO_INDEX = 0xFFFFFFFF


def u32(data, offset):
    return struct.unpack_from("<I", data, offset)[0]


def p32(data, offset, value):
    struct.pack_into("<I", data, offset, value)


def read_length(data, offset, utf8):
    if utf8:
        value = data[offset]
        if value & 128:
            return ((value & 127) << 8) | data[offset + 1], offset + 2
        return value, offset + 1
    value = struct.unpack_from("<H", data, offset)[0]
    if value & 0x8000:
        return ((value & 0x7FFF) << 16) | struct.unpack_from("<H", data, offset + 2)[0], offset + 4
    return value, offset + 2


def write_length(value, utf8):
    if utf8:
        return bytes([value]) if value < 128 else bytes([(value >> 8) | 128, value & 255])
    return struct.pack("<H", value) if value < 0x8000 else struct.pack("<HH", (value >> 16) | 0x8000, value & 65535)


def patch_manifest(data, application):
    """Edit binary XML attributes without relinking any application resources."""
    chunks = []
    offset = 8
    while offset < len(data):
        size = u32(data, offset + 4)
        if size < 8 or offset + size > len(data):
            raise ValueError("Invalid XML chunk")
        chunks.append(bytearray(data[offset:offset + size]))
        offset += size
    pool = next(c for c in chunks if struct.unpack_from("<H", c)[0] == 1)
    count, style_count, flags, strings_start, styles_start = struct.unpack_from("<IIIII", pool, 8)
    header_size = struct.unpack_from("<H", pool, 2)[0]
    utf8 = bool(flags & 256)
    strings = []
    for i in range(count):
        pos = strings_start + u32(pool, header_size + 4 * i)
        length, pos = read_length(pool, pos, utf8)
        if utf8:
            byte_length, pos = read_length(pool, pos, True)
            strings.append(bytes(pool[pos:pos + byte_length]).decode("utf-8"))
        else:
            strings.append(bytes(pool[pos:pos + 2 * length]).decode("utf-16le"))

    def string(index):
        return None if index == NO_INDEX else strings[index]

    def intern(text):
        if text not in strings:
            strings.append(text)
        return strings.index(text)

    edits = []
    for c in chunks:
        if struct.unpack_from("<H", c)[0] != 0x102:
            continue
        tag = string(u32(c, 20))
        attr_start, attr_size, attr_count = struct.unpack_from("<HHH", c, 24)
        attrs = []
        for i in range(attr_count):
            at = 16 + attr_start + attr_size * i
            ns, name, raw = struct.unpack_from("<III", c, at)
            attrs.append((at, string(ns), string(name), string(raw)))
        for at, ns, name, raw in attrs:
            value = raw
            if tag == "manifest" and name == "package":
                value = PACKAGE
            elif tag == "application" and ns == ANDROID and name == "name":
                value = application
            elif tag == "application" and ns == ANDROID and name == "label":
                value = "绿联相册"
            elif ns == ANDROID and name in ("authorities", "permission", "readPermission", "writePermission", "taskAffinity") and raw:
                value = raw.replace(ORIGINAL, PACKAGE)
            elif tag in ("permission", "permission-group", "uses-permission") and name in ("name", "permissionGroup") and raw:
                value = raw.replace(ORIGINAL, PACKAGE)
            elif ns == ANDROID and name in ("name", "targetActivity") and raw and raw.startswith(".") and tag in ("activity", "activity-alias", "service", "receiver", "provider"):
                value = ORIGINAL + raw
            if value is not None and value != raw:
                index = intern(value)
                p32(c, at + 8, index)
                c[at + 15] = 3  # TYPE_STRING
                p32(c, at + 16, index)
                edits.append((tag, name, value))

    def attribute(name, value):
        index = intern(value)
        return struct.pack("<IIIHBBI", intern(ANDROID), intern(name), index, 8, 0, 3, index)

    activity_name = intern("activity")
    declarations = []
    for component in ("dev.ugphoto.bridge.ToolbarEditorActivity", "dev.ugphoto.bridge.FolderSortSettingsActivity",
                      "dev.ugphoto.miuix.MiuixSortActivity"):
        attrs = attribute("name", component) + struct.pack("<IIIHBBI", intern(ANDROID), intern("exported"), NO_INDEX, 8, 0, 0x12, 0)
        activity = bytearray(struct.pack("<HHIII", 0x102, 16, 36 + len(attrs), 0, NO_INDEX)
            + struct.pack("<IIHHHHHH", NO_INDEX, activity_name, 20, 20, 2, 0, 0, 0) + attrs)
        activity_end = bytearray(struct.pack("<HHIIIII", 0x103, 16, 24, 0, NO_INDEX, NO_INDEX, activity_name))
        declarations.extend((activity, activity_end))
    alias_position = next(i for i, c in enumerate(chunks) if struct.unpack_from("<H", c)[0] == 0x102 and string(u32(c, 20)) == "activity-alias")
    chunks[alias_position:alias_position] = declarations

    # Preserve every existing string index; append only new values.
    body = bytearray()
    offsets = []
    for text in strings:
        offsets.append(len(body))
        encoded16 = text.encode("utf-16le")
        if utf8:
            encoded = text.encode("utf-8")
            body += write_length(len(encoded16) // 2, True) + write_length(len(encoded), True) + encoded + b"\0"
        else:
            body += write_length(len(encoded16) // 2, False) + encoded16 + b"\0\0"
    body += b"\0" * (-len(body) % 4)
    style_offsets = pool[header_size + count * 4:header_size + (count + style_count) * 4]
    styles = pool[styles_start:] if styles_start else b""
    new_start = header_size + 4 * len(strings) + len(style_offsets)
    new_pool = bytearray(pool[:header_size])
    struct.pack_into("<IIIII", new_pool, 8, len(strings), style_count, flags & ~1, new_start, new_start + len(body) if styles else 0)
    new_pool += struct.pack(f"<{len(offsets)}I", *offsets) + style_offsets + body + styles
    p32(new_pool, 4, len(new_pool))
    chunks[chunks.index(pool)] = new_pool
    output = bytearray(data[:8]) + b"".join(chunks)
    p32(output, 4, len(output))
    for tag, name, value in edits:
        if name in ("package", "label") or tag == "application":
            print(f"manifest {tag}.{name} = {value}", flush=True)
    return output


def run(*args):
    subprocess.run([str(a) for a in args], check=True)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--offline", action="store_true", help="Build MIUIX from the local Gradle cache")
    parser.add_argument("--slim", action="store_true", help="Shrink the existing full album build, preserving it")
    parser.add_argument("--application", default="com.ugreen.pro.ProApplication")
    parser.add_argument("--source-apk", default=str(ROOT / ".reference/ugreen-official-1.22.0.apk"))
    args = parser.parse_args()

    project = Path(__file__).resolve().parent
    source_apk = Path(args.source_apk)
    if not args.slim and not source_apk.is_file():
        raise SystemExit(f"Missing official 1.22.0 APK: {source_apk}")
    check_tools()
    if not args.slim:
        from hashlib import file_digest
        with source_apk.open("rb") as apk:
            if file_digest(apk, "sha256").hexdigest() != "39d3b78b2b8323b7ae1f9ba554b01a50211308ae07ef789c389e261f0beaa03c":
                raise SystemExit("Expected original 1.22.0 (40565) arm64 APK. See README.md.")

    (project / "build").mkdir(exist_ok=True)
    with TemporaryDirectory(dir=project / "build") as temp:
        build_apk(project, args, source_apk, Path(temp))


def build_apk(project, args, source_apk, build):
    dist = project / "dist"
    dist.mkdir(exist_ok=True)
    unsigned = build / "unsigned.apk"
    tools = BT
    java = JDK / "java.exe"
    full = dist / "ugphoto-miuix-full.apk"
    if args.slim:
        from slim_apk import shrink
        if not full.is_file():
            raise SystemExit("Run build_clone.py without --slim first.")
        shrink(full, unsigned, tools, manga=False)
        sign(project, build, dist / "ugphoto-miuix-slim.apk")
        return
    android = ANDROID_JAR
    jadx = JADX

    # Extract 8 original DEX files directly from official 1.22.0 APK.
    orig_dex = build / "orig-dex"
    orig_dex.mkdir()
    with zipfile.ZipFile(source_apk) as z:
        dex_names = sorted(
            [n for n in z.namelist() if re.fullmatch(r"classes\d*\.dex", n)],
            key=lambda n: 1 if n == "classes.dex" else int(n[7:-4]),
        )
        if len(dex_names) != 8:
            raise SystemExit(f"Expected 8 DEX files in 1.22.0 APK, found {dex_names}")
        for name in dex_names:
            (orig_dex / name).write_bytes(z.read(name))

    # Compile patchers & bridge type rewriter.
    patch_classes = build / "patch-classes"
    patch_classes.mkdir()
    run(java.with_name("javac.exe"), "-encoding", "UTF-8", "-cp", jadx, "-d", patch_classes,
        project / "LinkMiuix.java", project / "PatchMiuixColors.java",
        project / "RewriteBridgeTypes.java", project / "PatchAlbumUpload.java",
        project / "PatchNavigation.java", project / "PatchGalleryState.java", project / "PatchDeleteSafety.java",
        project / "PatchFolderSorting.java", project / "PatchLocalRotation.java", project / "PatchFolderTimeline.java")

    # Compile compile-only stubs and bridge classes (excluding legacy LoginActivity/LoginApi/RememberedPassword).
    # Keep host API declarations on R8's classpath, never in the app's program inputs.
    compile_only = build / "compile-only"
    compile_only.mkdir()
    signatures = sorted((project / "compile-only").rglob("*.java"))
    run(java.with_name("javac.exe"), "--release", "8", "-encoding", "UTF-8", "-cp", android,
        "-d", compile_only, *signatures)

    classes = build / "classes"
    classes.mkdir()
    excluded = {"LoginActivity.java", "LoginApi.java", "RememberedPassword.java"}
    sources = sorted(p for p in (project / "bridge").rglob("*.java") if p.name not in excluded)
    run(java.with_name("javac.exe"), "--release", "8", "-encoding", "UTF-8", "-cp",
        str(android) + ";" + str(compile_only), "-d", classes, *sources)
    # Keep the compiled bridge available to local Android component tests as well.
    jar = project / "build/bridge.jar"
    run(java.with_name("jar.exe"), "--create", "--file", jar, "-C", classes, ".")
    stubs = build / "stubs.jar"
    run(java.with_name("jar.exe"), "--create", "--file", stubs, "-C", compile_only, ".")
    dex_out = build / "bridge-dex"
    dex_out.mkdir()
    run(java, "-Xmx2g", "-cp", tools / "lib/d8.jar", "com.android.tools.r8.R8", "--release",
        "--lib", android, "--min-api", "24", "--classpath", stubs, "--pg-conf", project / "bridge-r8.pro",
        "--pg-map-output", project / "build/bridge-mapping.txt", "--output", dex_out, jar)
    rewritten_bridge = build / "bridge-rewritten.dex"
    run(java, "-Xmx1g", "-cp", str(patch_classes) + ";" + str(jadx), "RewriteBridgeTypes",
        dex_out / "classes.dex", rewritten_bridge)

    feature, services = build_miuix(project, build, source_apk, jar, patch_classes,
                                    [orig_dex / name for name in dex_names], args.offline)

    # Apply 1.22.0 DEX patchers.
    theme4, theme5 = build / "theme4.dex", build / "theme5.dex"
    run(java, "-Xmx2g", "-cp", str(patch_classes) + ";" + str(jadx), "PatchMiuixColors",
        orig_dex / "classes4.dex", orig_dex / "classes5.dex", theme4, theme5)
    nav4 = build / "nav4.dex"
    nav5 = build / "nav5.dex"
    run(java, "-Xmx2g", "-cp", str(patch_classes) + ";" + str(jadx), "PatchNavigation",
        theme4, theme5, nav4, nav5)

    del4 = build / "del4.dex"
    delete_sidecar = build / "delete-sidecar.dex"
    run(java, "-Xmx2g", "-cp", str(patch_classes) + ";" + str(jadx), "PatchDeleteSafety",
        nav4, del4, delete_sidecar)

    gal4 = build / "gal4.dex"
    gallery_sidecar = build / "gallery-sidecar.dex"
    run(java, "-Xmx2g", "-cp", str(patch_classes) + ";" + str(jadx), "PatchGalleryState",
        del4, gal4, gallery_sidecar)

    sort4 = build / "sort4.dex"
    sort_sidecar = build / "sort-sidecar.dex"
    run(java, "-Xmx2g", "-cp", str(patch_classes) + ";" + str(jadx), "PatchFolderSorting",
        gal4, gallery_sidecar, sort4, sort_sidecar)

    tl4 = build / "tl4.dex"
    timeline_sidecar = build / "timeline-sidecar.dex"
    run(java, "-Xmx2g", "-cp", str(patch_classes) + ";" + str(jadx), "PatchFolderTimeline",
        sort4, sort_sidecar, tl4, timeline_sidecar)

    rot1 = build / "rot1.dex"
    rot4 = build / "rot4.dex"
    rotation_sidecar = build / "rotation-sidecar.dex"
    run(java, "-Xmx2g", "-cp", str(patch_classes) + ";" + str(jadx), "PatchLocalRotation",
        orig_dex / "classes.dex", tl4, rot1, rot4, rotation_sidecar)

    upload6 = build / "upload6.dex"
    run(java, "-Xmx2g", "-cp", str(patch_classes) + ";" + str(jadx), "PatchAlbumUpload",
        orig_dex / "classes6.dex", upload6)

    # Package unsigned APK.
    with zipfile.ZipFile(source_apk) as source, zipfile.ZipFile(unsigned, "w") as target:
        branding = launcher_overrides(source, dist / "ugphoto-icon.png")
        branding.update(splash_overrides(source))
        branding.update(theme_overrides(source))
        for entry in source.infolist():
            if re.fullmatch(r"classes\d*\.dex", entry.filename):
                continue
            if entry.filename.startswith("META-INF/") and entry.filename.upper().endswith((".SF", ".RSA", ".DSA", ".EC", "MANIFEST.MF")):
                continue
            contents = branding[entry.filename] if entry.filename in branding else source.read(entry)
            if entry.filename == "AndroidManifest.xml":
                contents = patch_manifest(contents, args.application)
            info = copy.copy(entry)
            target.writestr(info, contents)

        patched_map = {"classes.dex": rot1, "classes4.dex": rot4, "classes5.dex": nav5, "classes6.dex": upload6}
        for name in dex_names:
            target.write(patched_map.get(name, orig_dex / name), name, compress_type=zipfile.ZIP_DEFLATED)
        target.write(rewritten_bridge, "classes9.dex", compress_type=zipfile.ZIP_DEFLATED)
        target.write(timeline_sidecar, "classes10.dex", compress_type=zipfile.ZIP_DEFLATED)
        target.write(delete_sidecar, "classes11.dex", compress_type=zipfile.ZIP_DEFLATED)
        target.write(rotation_sidecar, "classes12.dex", compress_type=zipfile.ZIP_DEFLATED)
        target.write(feature, "classes13.dex", compress_type=zipfile.ZIP_DEFLATED)
        for name, data in services.items():
            target.writestr(name, data, compress_type=zipfile.ZIP_DEFLATED)
        target.write(project / "MIUIX-LICENSE", "assets/ugphoto/MIUIX-LICENSE", compress_type=zipfile.ZIP_DEFLATED)
        target.write(project / "NOTICE.md", "assets/ugphoto/NOTICE.md", compress_type=zipfile.ZIP_DEFLATED)
        target.write(project / "UgPort-LICENSE", "assets/ugphoto/UgPort-LICENSE", compress_type=zipfile.ZIP_DEFLATED)

    sign(project, build, full)


if __name__ == "__main__":
    main()
