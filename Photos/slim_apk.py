"""Reduce the two existing standalone builds without changing their manifest or code."""
import copy
import re
import struct
import subprocess
from concurrent.futures import ThreadPoolExecutor
from io import BytesIO
from urllib.parse import quote
from PIL import Image
from zipfile import ZipFile, ZIP_DEFLATED


FLUTTER = "assets/flutter_assets/"
MANIFEST = FLUTTER + "AssetManifest.bin"
# Keep the engine and all translations. Login can open Flutter for verification.
UNUSED_MODULES = set("""
ug_smart_home ug_control_panel ug_music ug_monitor_center ug_netdisk_tool ug_voice_memo
ug_novel ug_media_center ug_hdmi ug_task_manager ug_application_center ug_contact
ug_docker ug_san_manager ug_btrfs ug_hdmi_desktop ug_ai_chat ug_kvm ug_dlna_fileshare
ug_online_doc ug_online_document ug_storage_manager ug_ai_console
""".split())
UNUSED_IMAGES = (
    "uliya_", "app_uliya_", "ebook_", "desktop_", "main_desktop_", "deskptop_",
    "voice_memo_", "smart_home_", "monitor_", "app_music_", "music_", "ota_", "app_ota_",
    "surveillance_", "app_managa_", "app_iscsi_", "img_music_", "hdmi_desktop_",
    "storage_pool_", "storage_volume_", "storage_management_", "dlna_img.",
)
PHOTO_IMAGES = ("album_", "app_album_", "gallery_", "app_gallery_")
UNUSED_ASSETS = (
    "assets/webkit/", "assets/anims/uliya_", "assets/mermaid/", "assets/memo-editor/",
    "assets/markdown-editor-", "assets/mind-map-", "assets/mindmap/", "assets/voice_memo_",
    "assets/monitor_bt_scan_", "assets/firmware_",
)
UNUSED_LIBS = {
    "libCHIPController.so", "libpdfium.so", "libpdfiumandroid.so", "libebook_pdf_text_geometry.so",
    "libmttpdfcore.so", "libmttpdfjni.so", "libchmlib.so",
}
PHOTO_LIBS = {
    "libnasplayer.so", "libug_panorama.so", "libBaiduMapSDK_map_v7_6_5.so",
    "libBaiduMapSDK_base_v7_6_5.so", "liblocSDK8b.so", "libtiny_magic.so",
}
GUIDES = (
    "login_introduce_", "login_init_", "setup_configuring_", "setup_ugreenid_",
    "app_equipment_", "app_public_equipment_", "app_home_equipment_", "welcome_illustrations",
    "ugreen_id_login_pad_bg", "personal_folder_mobile", "shared_folder_mobile",
    "placeholder_storage", "placeholder_local_account", "placeholder_album.",
)


def guide_webp(raw):
    # Keep screen geometry, transparency and colour profile for the layered setup artwork.
    with Image.open(BytesIO(raw)) as image:
        if image.n_frames != 1 or image.mode not in ("RGB", "RGBA"):
            return raw
        output = BytesIO()
        image.save(output, "WEBP", quality=65, method=4, icc_profile=image.info.get("icc_profile", b""))
        return output.getvalue() if output.tell() < len(raw) else raw


def omit(path, names, manga):
    name = path.rsplit("/", 1)[-1]
    if path.startswith("lib/arm64-v8a/"):
        return name in UNUSED_LIBS or (name in PHOTO_LIBS if manga else name == "libimagedecoder.so")
    if path.startswith(UNUSED_ASSETS) or (manga and (path.startswith("assets/cfg/")
            or path in {"assets/resource/train_guide.gif", "assets/lottie_video_spectrum.json"})):
        return True
    if path.startswith(FLUTTER + "packages/"):
        parts = path.split("/")
        module = parts[3]
        if module == "ug_native_images":
            return name.startswith(UNUSED_IMAGES)
        return (module in UNUSED_MODULES or (not manga and module == "ug_comic")) and (
            parts[4:6] in (["assets", "images"], ["assets", "pag"]))
    if path.startswith("assets/mipmap-"):
        if name.startswith(UNUSED_IMAGES) or (manga and name.startswith(PHOTO_IMAGES)):
            return True
        if re.match(r"assets/mipmap-(de|es|fr|it|ja|ko|nl|pt)-", path) or name == "album_open_guide.gif":
            return True
        # The original drawable loader falls back to xxhdpi, then Android resources.
        if "-xxxhdpi/" in path and name.endswith(".webp"):
            return path.replace("-xxxhdpi/", "-xxhdpi/") in names or (
                path.startswith("assets/mipmap-xxxhdpi/") and "res/mipmap-xxhdpi-v4/" + name in names)
    return False


def flutter_index(data, available):
    # Both versions use a StandardMessageCodec map with a single, unscaled variant per key.
    # Fail closed if the format changes instead of publishing references to missing images.
    if data[:2] != b"\x0d\xfe":
        raise ValueError("Unexpected Flutter index")
    pos = 4
    kept = []
    for _ in range(struct.unpack_from("<H", data, 2)[0]):
        key = data[pos:pos+2+data[pos+1]]
        record = key + b"\x0c\x01\x0d\x01\x07\x05asset" + key
        if key[0] != 7 or key[1] >= 254 or not data.startswith(record, pos):
            raise ValueError("Unexpected Flutter asset variant")
        pos += len(record)
        # Flutter stores logical keys here, but ZIP paths are URI-encoded by the engine.
        path = FLUTTER + key[2:].decode()
        if path in available or quote(path) in available:
            kept.append(record)
    if pos != len(data) or len(kept) < 254:
        raise ValueError("Unexpected Flutter asset count")
    return data[:2] + struct.pack("<H", len(kept)) + b"".join(kept)


def ids(aapt, apk):
    dump = subprocess.check_output([aapt, "dump", "resources", "--no-values", apk])
    return {m[2].decode(): int(m[1], 16) for m in re.finditer(rb"resource (0x\w+) ([^\r\n ]+)", dump)}


def resources(source, work, aapt, manga, overrides):
    # Feed AAPT2 only the compiled Android resources. Keep XML references, names, and IDs
    # stable for existing DEX instructions and calls to Resources.getIdentifier.
    original, reduced, config = work/"resources.apk", work/"reduced.apk", work/"resources.cfg"
    candidates, shared = set(), set()
    xml_ids = set()
    with ZipFile(original, "w") as bundle:
        for path in source.namelist():
            if path not in ("AndroidManifest.xml", "resources.arsc") and not path.startswith("res/"):
                continue
            data = overrides[path] if path in overrides else source.read(path)
            bundle.writestr(path, data)
            if path.endswith(".xml"):
                xml_ids.update(v[0] for v in struct.iter_unpack("<I", data))
            if manga and path == "res/raw/gallery_guide_memories_album.json":
                candidates.add("raw/gallery_guide_memories_album")
            if path.startswith(("res/drawable", "res/mipmap")) and path.endswith((".webp", ".png", ".gif")):
                name = path.split("/")[-1]
                # Some small icons named after one module are shared with video notifications
                # or file actions. Keep all variants of those identifiers.
                key = path.split("/")[1].split("-")[0] + "/" + name.split(".")[0]
                if len(data) <= 32768:
                    shared.add(key)
                if name.startswith(UNUSED_IMAGES) or (manga and name.startswith(PHOTO_IMAGES)):
                    candidates.add(key)
    before = ids(aapt, original)
    drop = {key for key in candidates - shared if before[key] not in xml_ids}
    config.write_text("".join(key + "#remove\n" for key in sorted(drop)), encoding="utf-8")
    subprocess.run([aapt, "optimize", "-c", "en,zh,zh-rCN,zh-rHK,zh-rTW", "--enable-sparse-encoding",
                    "--deduplicate-entry-values", "--resources-config-path", config, "-o", reduced, original], check=True)
    after = ids(aapt, reduced)
    if after != {key: value for key, value in before.items() if key not in drop}:
        raise ValueError("Android resource identifiers changed outside the removal list")
    with ZipFile(reduced) as result:
        return result.read("resources.arsc"), {n for n in source.namelist() if n.startswith("res/") and n not in result.NameToInfo}


def write_slim(source, target, work, tools, manga, overrides=None, skip=()):
    # Optimize the patched resources directly so Photos never needs a full intermediate APK.
    changes = dict(overrides or {})
    names = set(source.namelist())
    table, removed = resources(source, work, tools/"aapt2.exe", manga, changes)
    removed.update(path for path in names if omit(path, names, manga))
    changes["resources.arsc"] = table
    changes[MANIFEST] = flutter_index(source.read(MANIFEST), names - removed)
    with ThreadPoolExecutor(max_workers=3) as workers:
        artwork = {}
        for entry in source.infolist():
            path = entry.filename
            if path in removed or not path.endswith(".webp") or not path.rsplit("/", 1)[-1].startswith(GUIDES):
                continue
            if (len(changes[path]) if path in changes else entry.file_size) > 50000:
                artwork[path] = workers.submit(guide_webp, changes[path] if path in changes else source.read(entry))
        for entry in source.infolist():
            path = entry.filename
            if path in removed or path in skip or re.fullmatch(r"META-INF/(?:[^/]+\.(?:SF|RSA|DSA|EC)|MANIFEST\.MF)", path, re.I):
                continue
            if path in artwork:
                data = artwork[path].result()
            else:
                data = changes[path] if path in changes else source.read(entry)
            target.writestr(copy.copy(entry), data, compresslevel=9 if entry.compress_type == ZIP_DEFLATED else None)
    return len(removed)


def shrink(full, unsigned, tools, manga):
    with ZipFile(full) as source:
        names = set(source.namelist())
        required = "classes9.dex" if manga else "classes12.dex"
        if required not in names or "lib/arm64-v8a/libapp.so" not in names:
            raise ValueError("Expected the standalone full build")
        with ZipFile(unsigned, "w") as target:
            removed = write_slim(source, target, unsigned.parent, tools, manga)
    print(f"Removed {removed} files from {full.name}, unsigned size {unsigned.stat().st_size:,} bytes")
