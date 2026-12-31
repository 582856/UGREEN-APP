import struct


PACKAGE = "zephyr.ugmanga"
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


def patch_manifest(data):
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
    detail_at = None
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
                value = "com.ugreen.pro.ProApplication"
            elif tag == "application" and ns == ANDROID and name == "label":
                value = "绿联漫画"
            elif tag == "activity-alias" and name == "name" and raw == "com.ugreen.pro.ui.Splash":
                value = PACKAGE + ".Splash"
            elif tag == "activity" and name == "name" and raw == "com.ugreen.modulesbase.base.flutter.FlutterBridgeActivity":
                detail_at = chunks.index(c)
                detail_name = at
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

    # Keep the same non-exported, hardware-accelerated configuration for the detail host.
    if detail_at is None or u32(chunks[detail_at + 1], 20) != u32(chunks[detail_at], 20) or struct.unpack_from("<H", chunks[detail_at + 1])[0] != 0x103:
        raise ValueError("Unexpected Flutter activity declaration")
    detail = bytearray(chunks[detail_at])
    detail_id = intern(PACKAGE + ".MangaDetailActivity")
    p32(detail, detail_name + 8, detail_id)
    p32(detail, detail_name + 16, detail_id)
    chunks[detail_at+2:detail_at+2] = [detail, bytearray(chunks[detail_at+1])]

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
