"""Compose launcher and splash artwork from the locally supplied original assets."""
from io import BytesIO
import re
import struct
from PIL import Image, ImageDraw

ALBUM_SOURCE = "assets/mipmap-xxxhdpi/app_album_icon.webp"
BADGE_SOURCE = "assets/mipmap-xxxhdpi/ugreen_pro_icon.webp"
SPLASH_ZH_NATIVE = "res/drawable-zh/login_splash_native_icon.xml"
SPLASH_ZH_LOGO = "res/drawable-zh/login_splash_logo.xml"

# Geometric sans-serif vector contours for "相" and "册", sized to align with the
# official "绿联云" splash vector baseline (x=[0..108], y=[0..36]).
_XIANG_PATH = (
    "M112.50,21.69Q115.70,16.50 117.07,11.77L112.84,11.77L112.84,7.10"
    "L117.19,7.10L117.19,0.50L121.68,0.50L121.68,7.10L125.45,7.10"
    "L125.45,11.77L121.68,11.77L121.68,14.95Q124.02,16.31 126.06,17.66"
    "L124.06,21.73Q122.90,20.77 121.68,19.82L121.68,35.36L117.19,35.36"
    "L117.19,21.23Q115.75,24.69 113.76,27.97Q113.15,24.62 112.50,21.69Z"
    "M126.37,2.25L145.00,2.25L145.00,35.50L140.31,35.50L140.31,33.72"
    "L131.06,33.72L131.06,35.50L126.37,35.50Z"
    "M140.31,6.81L131.06,6.81L131.06,11.24L140.31,11.24Z"
    "M131.06,20.16L140.31,20.16L140.31,15.73L131.06,15.73Z"
    "M131.06,29.15L140.31,29.15L140.31,24.65L131.06,24.65Z"
)
_CE_PATH = (
    "M148.20,14.02L151.16,14.02L151.16,0.54L162.67,0.54L162.67,14.02"
    "L165.70,14.02L165.70,0.50L177.47,0.50L177.47,14.02L180.50,14.02"
    "L180.50,18.81L177.47,18.81L177.47,29.97Q177.47,32.07 176.73,33.30"
    "Q175.98,34.52 174.47,34.68Q172.95,34.84 170.09,34.87"
    "Q169.83,32.48 169.15,29.94Q170.77,30.08 171.77,30.08"
    "Q173.38,30.08 173.38,27.87L173.38,18.81L169.78,18.81"
    "Q169.62,30.38 166.61,35.50Q164.79,33.81 162.83,32.55"
    "Q165.54,28.67 165.68,18.81L162.67,18.81L162.67,29.61"
    "Q162.67,31.58 162.00,32.71Q161.32,33.84 160.13,34.16"
    "Q158.93,34.47 155.71,34.47Q155.22,31.08 154.77,29.57"
    "Q155.97,29.72 156.96,29.72Q158.57,29.72 158.57,27.51"
    "L158.57,18.81L155.24,18.81Q155.08,30.12 152.03,35.46"
    "Q150.05,33.81 148.00,32.52Q150.96,27.60 151.14,18.81L148.20,18.81Z"
    "M173.38,4.99L169.80,4.99L169.80,14.02L173.38,14.02Z"
    "M158.57,5.03L155.25,5.03L155.25,14.02L158.57,14.02Z"
)

_SVG_TOKEN = re.compile(r"[MLHVQCZ]|[-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?")


def _transform_svg_path(path_data, scale, ox=0.0, oy=0.0):
    """Uniformly scale and offset an absolute SVG pathData string."""
    tokens = _SVG_TOKEN.findall(path_data)
    out = []
    i = 0
    cmd = ""
    def fmt(v):
        s = f"{v:.3f}".rstrip("0").rstrip(".")
        return "0" if s in ("", "-0") else s
    def nf():
        nonlocal i
        v = float(tokens[i]); i += 1; return v
    while i < len(tokens):
        if tokens[i].isalpha():
            cmd = tokens[i]; i += 1
            out.append(cmd)
            if cmd == "Z":
                continue
        if cmd in ("M", "L"):
            x, y = nf(), nf()
            out.append(f"{fmt(x * scale + ox)},{fmt(y * scale + oy)}")
            if cmd == "M":
                cmd = "L"
        elif cmd == "H":
            out.append(fmt(nf() * scale + ox))
        elif cmd == "V":
            out.append(fmt(nf() * scale + oy))
        elif cmd == "Q":
            x1, y1, x2, y2 = nf(), nf(), nf(), nf()
            out.append(f"{fmt(x1 * scale + ox)},{fmt(y1 * scale + oy)} {fmt(x2 * scale + ox)},{fmt(y2 * scale + oy)}")
        elif cmd == "C":
            x1, y1, x2, y2, x3, y3 = nf(), nf(), nf(), nf(), nf(), nf()
            out.append(
                f"{fmt(x1 * scale + ox)},{fmt(y1 * scale + oy)} "
                f"{fmt(x2 * scale + ox)},{fmt(y2 * scale + oy)} "
                f"{fmt(x3 * scale + ox)},{fmt(y3 * scale + oy)}"
            )
        else:
            raise ValueError(f"Unsupported SVG path command: {cmd}")
    return "".join(out)


def _read_axml_len(data, offset, utf8):
    if utf8:
        v = data[offset]
        if v & 128:
            return ((v & 127) << 8) | data[offset + 1], offset + 2
        return v, offset + 1
    v = struct.unpack_from("<H", data, offset)[0]
    if v & 0x8000:
        return ((v & 0x7FFF) << 16) | struct.unpack_from("<H", data, offset + 2)[0], offset + 4
    return v, offset + 2


def _write_axml_len(value, utf8):
    if utf8:
        return bytes([value]) if value < 128 else bytes([(value >> 8) | 128, value & 255])
    return struct.pack("<H", value) if value < 0x8000 else struct.pack("<HH", (value >> 16) | 0x8000, value & 65535)


def _patch_vector_axml(data, transform_path, translate_xy=None):
    """Replace pathData string (and optional group translateX/Y floats) in compiled vector AXML."""
    chunks = []
    offset = 8
    while offset < len(data):
        size = struct.unpack_from("<I", data, offset + 4)[0]
        chunks.append(bytearray(data[offset:offset + size]))
        offset += size
    pool_idx = next(i for i, c in enumerate(chunks) if struct.unpack_from("<H", c)[0] == 1)
    pool = chunks[pool_idx]
    count, style_count, flags, strings_start, styles_start = struct.unpack_from("<IIIII", pool, 8)
    header_size = struct.unpack_from("<H", pool, 2)[0]
    utf8 = bool(flags & 256)
    strings = []
    for i in range(count):
        pos = strings_start + struct.unpack_from("<I", pool, header_size + 4 * i)[0]
        length, pos = _read_axml_len(pool, pos, utf8)
        if utf8:
            byte_len, pos = _read_axml_len(pool, pos, True)
            strings.append(bytes(pool[pos:pos + byte_len]).decode("utf-8"))
        else:
            strings.append(bytes(pool[pos:pos + 2 * length]).decode("utf-16le"))

    replaced = 0
    for c in chunks:
        if struct.unpack_from("<H", c)[0] != 0x102:
            continue
        tag = strings[struct.unpack_from("<I", c, 20)[0]]
        attr_start, attr_size, attr_count = struct.unpack_from("<HHH", c, 24)
        for i in range(attr_count):
            at = 16 + attr_start + attr_size * i
            name_idx = struct.unpack_from("<I", c, at + 4)[0]
            name = strings[name_idx]
            if tag == "path" and name == "pathData":
                raw_idx = struct.unpack_from("<I", c, at + 8)[0]
                strings[raw_idx] = transform_path(strings[raw_idx])
                replaced += 1
            elif tag == "group" and translate_xy is not None and name in ("translateX", "translateY"):
                val = translate_xy[0] if name == "translateX" else translate_xy[1]
                struct.pack_into("<f", c, at + 16, val)
    if replaced != 1:
        raise ValueError(f"Expected 1 vector pathData, patched {replaced}")

    body = bytearray()
    offsets = []
    for text in strings:
        offsets.append(len(body))
        enc16 = text.encode("utf-16le")
        if utf8:
            enc8 = text.encode("utf-8")
            body += _write_axml_len(len(enc16) // 2, True) + _write_axml_len(len(enc8), True) + enc8 + b"\0"
        else:
            body += _write_axml_len(len(enc16) // 2, False) + enc16 + b"\0\0"
    body += b"\0" * (-len(body) % 4)
    style_offsets = pool[header_size + count * 4:header_size + (count + style_count) * 4]
    styles = pool[styles_start:] if styles_start else b""
    new_start = header_size + 4 * len(strings) + len(style_offsets)
    new_pool = bytearray(pool[:header_size])
    struct.pack_into("<IIIII", new_pool, 8, len(strings), style_count, flags & ~1, new_start, new_start + len(body) if styles else 0)
    new_pool += struct.pack(f"<{len(offsets)}I", *offsets) + style_offsets + body + styles
    struct.pack_into("<I", new_pool, 4, len(new_pool))
    chunks[pool_idx] = new_pool
    out = bytearray(data[:8]) + b"".join(chunks)
    struct.pack_into("<I", out, 4, len(out))
    return bytes(out)


def splash_overrides(source):
    """Customize the Chinese splash vector logo from '绿联云' to '绿联云相册'."""
    overrides = {}
    if SPLASH_ZH_NATIVE in source.namelist():
        # Full wordmark is 180.5 x 36. Scale by 0.88 -> 158.84 x 31.68, dead-centered in 288x288
        # (well inside the 192dp Android 12+ circular splash mask).
        scale = 0.88
        tx = (288.0 - 180.5 * scale) / 2.0
        ty = (288.0 - 36.0 * scale) / 2.0
        overrides[SPLASH_ZH_NATIVE] = _patch_vector_axml(
            source.read(SPLASH_ZH_NATIVE),
            lambda orig: _transform_svg_path(orig + _XIANG_PATH + _CE_PATH, scale),
            translate_xy=(tx, ty),
        )
    if SPLASH_ZH_LOGO in source.namelist():
        # Fallback logo viewport is 108 x 36. Keep uniform aspect ratio centered vertically.
        scale = 108.0 / 180.5
        oy = (36.0 - 36.0 * scale) / 2.0
        overrides[SPLASH_ZH_LOGO] = _patch_vector_axml(
            source.read(SPLASH_ZH_LOGO),
            lambda orig: _transform_svg_path(orig + _XIANG_PATH + _CE_PATH, scale, 0.0, oy),
        )
    return overrides


def _white_background(data):
    """Preserve binary XML and resource IDs; change the two launcher gradient colors."""
    result = bytearray(data)
    offset = 8
    changed = 0
    while offset < len(result):
        kind, _, size = struct.unpack_from("<HHI", result, offset)
        if kind == 0x102:
            start, width, count = struct.unpack_from("<HHH", result, offset + 24)
            for i in range(count):
                at = offset + 16 + start + i * width
                if 0x1C <= result[at + 15] <= 0x1F and struct.unpack_from("<I", result, at + 16)[0] in (0xFF2E2E2F, 0xFF1F1F1F):
                    struct.pack_into("<I", result, at + 16, 0xFFFFFFFF)
                    changed += 1
        offset += size
    if changed != 2:
        raise ValueError("Unexpected original launcher background")
    return bytes(result)


def launcher_overrides(source, preview_path):
    # The 108dp adaptive layer includes 18dp overscan on each side. The album
    # and badge both fit the central 72dp viewport, including a circular mask.
    scale = 8
    foreground = Image.new("RGBA", (108 * scale, 108 * scale))
    album = Image.open(BytesIO(source.read(ALBUM_SOURCE))).convert("RGBA")
    album = album.crop(album.getbbox())
    album = album.resize((59 * scale, round(59 * scale * album.height / album.width)), Image.Resampling.LANCZOS)
    foreground.alpha_composite(album, (24 * scale, 24 * scale))
    draw = ImageDraw.Draw(foreground)
    draw.ellipse((60 * scale, 60 * scale, 82 * scale, 82 * scale), fill="white")
    badge = Image.open(BytesIO(source.read(BADGE_SOURCE))).convert("RGBA")
    badge = badge.resize((19 * scale, 19 * scale), Image.Resampling.LANCZOS)
    foreground.alpha_composite(badge, (round(61.5 * scale), round(61.5 * scale)))
    square = Image.new("RGBA", foreground.size, "white")
    square.alpha_composite(foreground)
    square = square.crop((18 * scale, 18 * scale, 90 * scale, 90 * scale))

    def masked(round_icon):
        image = square.copy()
        mask = Image.new("L", image.size)
        pen = ImageDraw.Draw(mask)
        box = (0, 0, image.width - 1, image.height - 1)
        if round_icon:
            pen.ellipse(box, fill=255)
        else:
            pen.rounded_rectangle(box, radius=14 * scale, fill=255)
        image.putalpha(mask)
        return image

    legacy, circular = masked(False), masked(True)
    legacy.resize((512, 512), Image.Resampling.LANCZOS).save(preview_path)
    overrides = {}
    for entry in source.infolist():
        name = entry.filename
        if not name.startswith("res/mipmap-"):
            continue
        leaf = name.rsplit("/", 1)[-1]
        if leaf not in ("ic_launcher.webp", "ic_launcher_round.webp", "ic_launcher_foreground.webp"):
            continue
        original = Image.open(BytesIO(source.read(entry)))
        image = foreground if leaf == "ic_launcher_foreground.webp" else circular if leaf == "ic_launcher_round.webp" else legacy
        output = BytesIO()
        image.resize(original.size, Image.Resampling.LANCZOS).save(output, "WEBP", lossless=True, method=6)
        overrides[name] = output.getvalue()
    if len(overrides) != 15:
        raise ValueError("Unexpected launcher density variants")
    background = "res/drawable/ic_launcher_background.xml"
    overrides[background] = _white_background(source.read(background))
    return overrides
