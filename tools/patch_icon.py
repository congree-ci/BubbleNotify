import zipfile, struct, sys

def parse_pool(buf, base):
    typ, hsize, size = struct.unpack_from("<HHI", buf, base)
    assert typ == 1
    count, styles, flags, strings_start, _ = struct.unpack_from("<IIIII", buf, base+8)
    utf8 = bool(flags & 0x100)
    offs = [struct.unpack_from("<I", buf, base+28+4*i)[0] for i in range(count)]
    out = []
    for off in offs:
        p = base + strings_start + off
        if utf8:
            def rl(p):
                v = buf[p]
                return (((v & 0x7f) << 8) | buf[p+1], p+2) if v & 0x80 else (v, p+1)
            _, p = rl(p); ln, p = rl(p)
            out.append(bytes(buf[p:p+ln]).decode("utf-8"))
        else:
            ln = struct.unpack_from("<H", buf, p)[0]; p += 2
            out.append(bytes(buf[p:p+ln*2]).decode("utf-16-le"))
    return count, utf8, out

def build_pool(count, utf8, strings):
    count = len(strings)
    body = bytearray(); offs = []
    for s in strings:
        offs.append(len(body))
        if utf8:
            raw = s.encode("utf-8")
            def el(n):
                return bytes([0x80 | (n >> 8), n & 0xff]) if n > 0x7f else bytes([n])
            body += el(len(raw)) + el(len(s.encode("utf-16-le"))//2) + raw + b"\x00"
        else:
            raw = s.encode("utf-16-le")
            body += struct.pack("<H", len(raw)//2) + raw + b"\x00\x00"
    while len(body) % 4: body += b"\x00"
    ob = b"".join(struct.pack("<I", o) for o in offs)
    while len(ob) % 4: ob += b"\x00"
    ss = 28 + len(ob)
    chunk = struct.pack("<HHI", 1, 28, ss + len(body)) + \
            struct.pack("<IIIII", count, 0, 0x100 if utf8 else 0, ss, 0) + ob + body
    while len(chunk) % 4: chunk += b"\x00"
    return chunk

def iter_attrs(buf, pool_size, base=8):
    off = base + pool_size
    t, h, sz = struct.unpack_from("<HHI", buf, off)
    ids = [struct.unpack_from("<I", buf, off+h+4*i)[0] for i in range((sz-h)//4)]
    off += sz
    while off < len(buf):
        ct, ch, cs = struct.unpack_from("<HHI", buf, off)
        if ct == 0x0102:
            ns, name = struct.unpack_from("<II", buf, off+16)
            astart, asize, acount = struct.unpack_from("<HHH", buf, off+24)
            for i in range(acount):
                a = off + 16 + astart + i*asize
                nsi, ni, raw = struct.unpack_from("<III", buf, a)
                dv = struct.unpack_from("<HBBI", buf, a+12)
                rid = ids[ni] if ni < len(ids) else None
                yield a, rid, dv, ni
        if cs <= 0: break
        off += cs

def patch(data, colors=None, strings=None, floats=None,
          color_seq=None, string_seq=None, refs=None):
    buf = bytearray(data)
    count, utf8, strs = parse_pool(buf, 8)
    pool_size = struct.unpack_from("<I", buf, 12)[0]
    attrs = list(iter_attrs(buf, pool_size))
    counters = {}
    for a, rid, dv, ni in attrs:
        order = counters.get(rid, 0)
        counters[rid] = order + 1
        if color_seq and rid in color_seq and order < len(color_seq[rid]):
            struct.pack_into("<HBBI", buf, a+12, dv[0], dv[1], 0x1c, color_seq[rid][order])
        if string_seq and rid in string_seq and order < len(string_seq[rid]):
            # 原有多个属性可能共用同一个字符串条目，必须追加新条目而不是改写共用项
            strs.append(string_seq[rid][order])
            struct.pack_into("<I", buf, a+16, len(strs) - 1)  # typed value 的 data 字段
        if refs and rid in refs:
            struct.pack_into("<HBBI", buf, a+12, dv[0], dv[1], 0x01, refs[rid])
        if colors and rid in colors:
            struct.pack_into("<HBBI", buf, a+12, dv[0], dv[1], 0x1c, colors[rid])
        if floats and rid in floats:
            bits = struct.unpack("<I", struct.pack("<f", float(floats[rid])))[0]
            struct.pack_into("<HBBI", buf, a+12, dv[0], dv[1], 0x04, bits)
        if strings and rid in strings:
            idx = dv[3]
            strs[idx] = strings[rid]
    new_pool = build_pool(count, utf8, strs)
    tail = bytes(buf[8+pool_size:])
    out = bytearray(struct.pack("<HHI", 3, 8, 8 + len(new_pool) + len(tail)))
    out += new_pool + tail
    return bytes(out)

if __name__ == "__main__":
    apk_in, apk_out = sys.argv[1], sys.argv[2]
    WHITE = 0xFFFFFFFF
    BLUE = 0xFF1A73E8
    # 108dp 画布、72dp 安全区；圆形气泡 + 左下尾巴
    def circle_path(cx, cy, r):
        return "M%d,%da%d,%d 0 1,0 0,%da%d,%d 0 1,0 0,-%dz" % (
            cx, cy - r, r, r, r * 2, r, r, r * 2)
    # 三个浮动小气泡 + 一个小点
    BUBBLE = circle_path(45, 45, 16)
    BUBBLE2 = circle_path(73, 58, 11)
    BUBBLE3 = circle_path(52, 72, 8)
    DOT4 = circle_path(74, 74, 4)
    # 三个镂空感圆点（同蓝底，视觉上是挖空）
    DOTS = BUBBLE2
    zin = zipfile.ZipFile(apk_in)
    zout = zipfile.ZipFile(apk_out, "w", zipfile.ZIP_DEFLATED)
    for item in zin.infolist():
        n = item.filename
        if n.startswith("META-INF/") and (n.endswith(".SF") or n.endswith(".RSA") or n.endswith(".MF")):
            continue
        data = zin.read(n)
        if n.endswith("ic_bubble_monochrome.xml"):
            # 单色层：气泡纯白，圆点透明（系统会染色）
            data = patch(data,
                         color_seq={0x1010404: [0xB3FFFFFF, 0xCCFFFFFF, 0xE6FFFFFF, 0xFFFFFFFF],
                                    0x1010406: [0x00000000, 0x00000000, 0x00000000]},
                         string_seq={0x1010405: [BUBBLE, BUBBLE2, BUBBLE3, DOT4]},
                         floats={0x1010324: 1.0, 0x1010325: 1.0, 0x1010326: 0.0})
        elif n.endswith("ic_bubble_foreground.xml"):
            data = patch(data,
                         color_seq={0x1010404: [0xB3FFFFFF, 0xCCFFFFFF, 0xE6FFFFFF, 0xFFFFFFFF],
                                    0x1010406: [0x00000000, 0x00000000, 0x00000000]},
                         string_seq={0x1010405: [BUBBLE, BUBBLE2, BUBBLE3, DOT4]},
                         floats={0x1010324: 1.0, 0x1010325: 1.0, 0x1010326: 0.0})
        elif n.endswith("ic_bubble_background.xml"):
            # Monet：system_accent1_600（0x0106003f），比原 200 更深，白色气泡对比更好
            data = patch(data, refs={0x10101a5: 0x0106003f})
        zout.writestr(item, data)
    zout.close()
    print("patched icon xmls")
