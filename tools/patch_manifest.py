import zipfile, struct, sys, io

SRC = sys.argv[1]
DST = sys.argv[2]
NEW_CODE = int(sys.argv[3])
NEW_NAME = sys.argv[4]

data = zipfile.ZipFile(SRC).read("AndroidManifest.xml")
orig = bytearray(data)

# ---- 解析 string pool ----
def parse_pool(buf, base):
    typ, hsize, size = struct.unpack_from("<HHI", buf, base)
    assert typ == 0x0001, hex(typ)
    count, styles, flags, strings_start, styles_start = struct.unpack_from("<IIIII", buf, base+8)
    utf8 = bool(flags & 0x100)
    offsets = [struct.unpack_from("<I", buf, base+28+4*i)[0] for i in range(count)]
    strings = []
    for off in offsets:
        p = base + strings_start + off
        if utf8:
            # u8len, u16len (each 1 or 2 bytes)
            def read_len(p):
                v = buf[p]
                if v & 0x80:
                    return ((v & 0x7f) << 8) | buf[p+1], p+2
                return v, p+1
            _, p = read_len(p)
            ln, p = read_len(p)
            strings.append(bytes(buf[p:p+ln]).decode("utf-8"))
        else:
            ln = struct.unpack_from("<H", buf, p)[0]
            p += 2
            strings.append(bytes(buf[p:p+ln*2]).decode("utf-16-le"))
    return dict(base=base, size=size, count=count, utf8=utf8, strings=strings)

# ---- 重建 string pool ----
def build_pool(pool):
    count = pool["count"]
    strings = pool["strings"]
    assert len(strings) == count
    body = bytearray()
    offsets = []
    for s in strings:
        offsets.append(len(body))
        if pool["utf8"]:
            raw = s.encode("utf-8")
            def enc_len(n):
                if n > 0x7f:
                    return bytes([0x80 | (n >> 8), n & 0xff])
                return bytes([n])
            body += enc_len(len(raw)) + enc_len(len(s.encode("utf-16-le"))//2) + raw + b"\x00"
        else:
            raw = s.encode("utf-16-le")
            body += struct.pack("<H", len(raw)//2) + raw + b"\x00\x00"
    while len(body) % 4:
        body += b"\x00"
    offsets_blob = b"".join(struct.pack("<I", o) for o in offsets)
    while len(offsets_blob) % 4:
        offsets_blob += b"\x00"
    strings_start = 28 + len(offsets_blob)
    total = strings_start + len(body)
    chunk = bytearray()
    chunk += struct.pack("<HHI", 0x0001, 28, total)
    chunk += struct.pack("<IIIII", count, 0, 0x100 if pool["utf8"] else 0, strings_start, 0)
    chunk += offsets_blob + body
    while len(chunk) % 4:
        chunk += b"\x00"
    return bytes(chunk)

pool = parse_pool(orig, 8)
print("pool count", pool["count"], "utf8", pool["utf8"])

# ---- 定位 manifest 属性 ----
resmap = {}
off = 8 + len(build_pool(pool)) if False else None
off = 8 + pool["size"]
resmap_off = off
typ, hsize, size = struct.unpack_from("<HHI", orig, off)
assert typ == 0x0180, hex(typ)
n = (size - hsize)//4
ids = [struct.unpack_from("<I", orig, resmap_off+hsize+4*i)[0] for i in range(n)]

def attr_rid(name_idx):
    return ids[name_idx] if name_idx < len(ids) else None

vc_attr = vn_attr = None
off = 8 + pool["size"] + size  # after resource map
target_tag = None
while off < len(orig):
    ctyp, chs, csz = struct.unpack_from("<HHI", orig, off)
    if ctyp == 0x0102:
        ns, name = struct.unpack_from("<II", orig, off+16)
        attr_start, attr_size, attr_count = struct.unpack_from("<HHH", orig, off+24)
        if pool["strings"][name] == "manifest":
            for i in range(attr_count):
                a = off + 16 + attr_start + i*attr_size
                ns_i, name_i, raw_i = struct.unpack_from("<III", orig, a)
                dv = struct.unpack_from("<HBBI", orig, a+12)
                rid = attr_rid(name_i)
                if rid == 0x0101021b:
                    vc_attr = (a, dv)
                elif rid == 0x0101021c:
                    vn_attr = (a, dv)
            break
    if csz <= 0:
        break
    off += csz

print("versionCode attr", vc_attr, "versionName attr", vn_attr)
assert vc_attr and vn_attr

# ---- 修改属性值 ----
out = bytearray(orig)
a, dv = vc_attr
struct.pack_into("<HBBI", out, a+12, dv[0], dv[1], 0x10, NEW_CODE)
a, dv = vn_attr
name_idx = dv[3]

pool["strings"][name_idx] = NEW_NAME
new_pool = build_pool(pool)

# 拼回：header + new pool + 后续所有 chunk
tail = bytes(out[8+pool["size"]:])
result = bytearray(struct.pack("<HHI", 0x0003, 8, 8 + len(new_pool) + len(tail)))
result += new_pool + tail
print("new manifest", len(result))

# ---- 替换 APK 中的 AndroidManifest.xml 并重签 ----
zin = zipfile.ZipFile(SRC)
zout = zipfile.ZipFile(DST, "w", zipfile.ZIP_DEFLATED)
for item in zin.infolist():
    n = item.filename
    if n.startswith("META-INF/") and (n.endswith(".SF") or n.endswith(".RSA") or n.endswith(".MF")):
        continue
    if n == "AndroidManifest.xml":
        zout.writestr(item, bytes(result))
    else:
        zout.writestr(item, zin.read(n))
zout.close()
print("written", DST)
