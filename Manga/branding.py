from io import BytesIO
import re
import struct
from PIL import Image, ImageDraw

COMIC_SOURCE = "assets/flutter_assets/packages/ug_comic/assets/images/light/comic_logo.webp"
BADGE_SOURCE = "assets/mipmap-xxxhdpi/ugreen_pro_icon.webp"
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
    comic = Image.open(BytesIO(source.read(COMIC_SOURCE))).convert("RGBA")
    comic = comic.crop(comic.getbbox())
    comic = comic.resize((59 * scale, round(59 * scale * comic.height / comic.width)), Image.Resampling.LANCZOS)
    foreground.alpha_composite(comic, (24 * scale, 24 * scale))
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
