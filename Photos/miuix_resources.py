"""MIUIX light/dark surfaces for the pinned 1.22.0 Photos host."""

from hashlib import sha256
from io import BytesIO
import struct
from zipfile import ZipFile

from PIL import Image, ImageOps


# Dense color tables in the original APK, before aapt2 optimization. The table
# digest guards both the resource IDs and the offsets of the two configurations.
_TABLE_SHA256 = "5d55686f2bcaf23a1f32d439207f2a9c85c6daa0440ccebc95a1ddd64a332b7d"
_COLOR_CHUNKS = (0x4C1FC8, 0x4CBDC4)
_BACKGROUND = (0xFFF7F7F7, 0xFF000000)
_CARD = (0xFFFFFFFF, 0xFF242424)
_VARIANT = (0xFFF0F0F0, 0xFF3F3F3F)
_PRIMARY = (0xFF3482FF, 0xFF277AF7)
_ACCENT_SURFACE = (0xFFEAF2FF, 0xFF2B3B54)
_TEXT = (0xFF000000, 0xFFF2F2F2)

# Keys are the low 16 bits of 0x7f06xxxx. None leaves an absent night
# qualifier alone. Keep the full-screen photo and video backdrops unchanged.
_COLORS = {
    0x01E: _CARD,              # album_card_item_bg
    0x021: _ACCENT_SURFACE,    # folder placeholder
    0x022: _CARD,              # shared upload item
    0x024: _BACKGROUND,        # preview shell
    0x028: _CARD,              # similar photos
    0x029: _CARD,              # similar photo task
    0x02E: (0xCCF7F7F7, 0xCC242424),  # timeline selector
    0x02F: (0x1F000000, 0x26FFFFFF),
    0x030: _CARD,              # toolbox
    0x031: _BACKGROUND,
    0x032: _ACCENT_SURFACE,
    0x071: _PRIMARY,           # colorMain
    0x07E: _PRIMARY,           # color_0055ff
    0x0BF: _BACKGROUND,        # shared grouped-list background
    0x0C0: _VARIANT,           # edit button
    0x0C1: _VARIANT,
    0x0C2: _CARD,              # dialogs
    0x0C3: _VARIANT,
    0x0CB: _PRIMARY,           # color_FF0055FF
    0x0EA: _CARD,              # bottom sheets
    0x0EB: _CARD,
    0x0EC: _CARD,
    0x0EE: _ACCENT_SURFACE,
    0x10A: _CARD,              # cards
    0x10B: _CARD,
    0x10C: _CARD,              # dialogs
    0x10D: _VARIANT,
    0x111: _BACKGROUND,        # title bar
    0x113: _BACKGROUND,        # compose_background
    0x114: _BACKGROUND,        # compose_dialog
    0x115: _CARD,              # compose_dialog_bg
    0x116: _CARD,              # compose_ffffffff
    0x118: (_PRIMARY[0], None),
    0x119: (0x403482FF, None),  # disabled primary
    0x11C: _TEXT,              # compose_text_black90
    0x212: _BACKGROUND,        # gallery shell
    0x216: _BACKGROUND,
    0x24D: _ACCENT_SURFACE,    # login hint
    0x252: _BACKGROUND,        # login splash
    0x253: _TEXT,              # splash wordmark
    0x771: _BACKGROUND,        # windowBackground
    0x772: _BACKGROUND,        # windowBackgroundGray
}


def _palette(raw: bytes) -> bytes:
    if sha256(raw).hexdigest() != _TABLE_SHA256:
        raise ValueError("Unsupported Photos resource table, expected UGREEN 1.22.0")
    data = bytearray(raw)
    for mode, chunk in enumerate(_COLOR_CHUNKS):
        header_size = struct.unpack_from("<H", data, chunk + 2)[0]
        entries_start = struct.unpack_from("<I", data, chunk + 16)[0]
        for index, pair in _COLORS.items():
            color = pair[mode]
            if color is None:
                continue
            offset = struct.unpack_from("<I", data, chunk + header_size + index * 4)[0]
            entry = chunk + entries_start + offset
            if (offset == 0xFFFFFFFF or struct.unpack_from("<HH", data, entry) != (8, 0)
                    or data[entry + 11] not in (0x1C, 0x1D)):
                raise ValueError(f"Expected simple color 0x7f06{index:04x} in mode {mode}")
            struct.pack_into("<I", data, entry + 12, color)
    return bytes(data)


# Only these drawable corner attributes are replaced. Reuse the host's existing
# dp resources so its screen-width qualifiers still apply on smaller devices.
_DP = {8: 0x7F070208, 10: 0x7F07009C, 12: 0x7F0700B3, 16: 0x7F0700DF, 20: 0x7F07010C}
_CORNERS = {
    # old dp, new dp, number of corner references per drawable
    (8, 12, 1): ("album_folder_no_cover_item_bg",),
    (8, 16, 1): (
        "album_card_r8_sl_ffffff", "album_custom_path_list_bg", "album_friend_upload_item",
        "album_similar_r8_sl_ffffff", "album_similar_task_item", "album_smart_model_update_bg",
        "album_toolbox_item_bg", "login_r8_sl_0a0055ff", "login_shape_bg_r8_f8f8f8_0055ff",
        "login_shape_bg_r8_white_0055ff", "login_shape_bg_white6", "login_shape_r8_f8f8f8",
    ),
    (8, 16, 2): ("album_similar_bottom_r8_sl_white", "album_similar_top_r8_sl_white"),
    (8, 20, 1): ("album_r8_sl_dialog_f8f8f8", "login_shape_r8_0055ff"),
    (8, 20, 2): (
        "album_r8_bottom_sl_dialog_f8f8f8", "album_r8_top_sl_dialog_f8f8f8",
        "album_r8_button_bg_selector", "gallery_bg_btn",
    ),
    (10, 20, 1): ("gallery_btn_primary",),
}


def _corners(source: ZipFile) -> dict[str, bytes]:
    out = {}
    for (old, new, count), names in _CORNERS.items():
        ref = struct.pack("<HBBI", 8, 0, 1, _DP[old])
        replacement = struct.pack("<HBBI", 8, 0, 1, _DP[new])
        for name in names:
            path = f"res/drawable/{name}.xml"
            raw = source.read(path)
            if raw.count(ref) != count:
                raise ValueError(f"Unexpected drawable corner specification in {path}")
            out[path] = raw.replace(ref, replacement)
    return out


def _login_art(raw: bytes, night: bool) -> bytes:
    # Retain the original highlight contours and transparency of the phone and
    # tablet artwork. The neutral end matches the login window background.
    with Image.open(BytesIO(raw)) as image:
        gray = image.convert("L")
        lo, hi = gray.getextrema()
        if night:
            dark, light = "#000000", "#2b3b54"
        else:
            dark, light = "#d9e8ff", "#f7f7f7"
        tinted = ImageOps.colorize(gray, dark, light, blackpoint=lo, whitepoint=hi)
        if "A" in image.getbands():
            tinted.putalpha(image.getchannel("A"))
        buffer = BytesIO()
        tinted.save(buffer, "WEBP", quality=90, icc_profile=image.info.get("icc_profile", b""))
        return buffer.getvalue()


def theme_overrides(source: ZipFile) -> dict[str, bytes]:
    out = {"resources.arsc": _palette(source.read("resources.arsc"))}
    out.update(_corners(source))
    flutter = "assets/flutter_assets/packages"
    backgrounds = {
        "res/mipmap-xxhdpi-v4/login_bg.webp": False,
        "assets/mipmap-night-xxhdpi/login_bg.webp": True,
        f"{flutter}/ug_native_images/assets/images/login_bg.webp": False,
    }
    for mode in ("dark", "light"):
        for name in ("ugreen_id_login_bg", "ugreen_id_login_pad_bg"):
            backgrounds[f"{flutter}/ug_ugreen_id/assets/images/{mode}/{name}.webp"] = mode == "dark"
    for path, night in backgrounds.items():
        out[path] = _login_art(source.read(path), night)
    return out
