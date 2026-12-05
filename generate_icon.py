#!/usr/bin/env python3
"""Generate Spawn Lock's mod menu icon: a player shut in the pen at the spawn, its
world-border walls round him and a padlock on the corner.

Steve stands whole on a slab of grass, cut from the default skin's front faces,
inside a box of the world border's own wall: the game's forcefield stripes in
its blue, on every face of the box, see-through so he shows inside, its edges
lit. That wall is how the mod draws the edge of the pen, seen here from outside
and made small. A padlock, the game's own from the cartography table, hangs on
the front corner, shut until the password is said. Night behind it all, so the
wall glows the way the border does in the dark.

Cabinet oblique, not isometric: the front faces are flat at one texel scale,
so Steve and the padlock stay true, and the top and right side recede up and to
the right five texels. A 43 pixel grid drawn at x3, the last column and row cut
to fit 128.

Pure stdlib PNG reader and writer (zlib + struct) so it runs without Pillow,
the same script generated art approach as the rest of the suite. Deterministic:
re-running produces identical bytes. Source pixels are read straight out of the
vanilla Minecraft jar and scaled nearest neighbour, never smoothed.

Usage: python3 generate_icon.py [path/to/minecraft.jar]
"""

import glob
import os
import struct
import sys
import zipfile
import zlib

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "src/main/resources/assets/spawn-lock-justfatlard/icon.png")

CLEAR = (0, 0, 0, 0)
_JAR = None


def minecraft_version():
    """The version this mod targets, so the icon is cut from the same jar the
    mod is built against rather than whatever happens to be cached."""
    path = os.path.join(HERE, "gradle.properties")
    if not os.path.exists(path):
        return None
    for line in open(path):
        key, sep, value = line.partition("=")
        if sep and key.strip() == "minecraft_version":
            return value.strip()
    return None


def find_jar():
    """Loom caches the remapped Minecraft jars after a build; that is where the
    vanilla art comes from. Override with an argument or $MINECRAFT_JAR."""
    global _JAR
    if _JAR:
        return _JAR
    if len(sys.argv) > 1:
        _JAR = sys.argv[1]
        return _JAR
    if os.environ.get("MINECRAFT_JAR"):
        _JAR = os.environ["MINECRAFT_JAR"]
        return _JAR
    cache = os.path.expanduser("~/.gradle/caches/fabric-loom")
    names = ("minecraft-merged.jar", "minecraft-client.jar")
    found = []
    version = minecraft_version()
    if version:
        for name in names:
            found += glob.glob(os.path.join(cache, version, name))
    if not found:
        for name in names:
            found += glob.glob(os.path.join(cache, "*", name))
    if not found:
        sys.exit("no cached Minecraft jar found: build the mod once, "
                 "or pass a jar path as the first argument")
    _JAR = max(found, key=os.path.getmtime)
    return _JAR


def vanilla(name):
    """Read assets/minecraft/textures/<name> out of the vanilla jar."""
    with zipfile.ZipFile(find_jar()) as jar:
        return decode_png(jar.read("assets/minecraft/textures/" + name))


def decode_png(data):
    """Minimal PNG reader: no interlacing, every colour type and bit depth
    vanilla actually ships. Returns rows of RGBA tuples."""
    pos = 8
    idat = b""
    width = height = depth = ctype = None
    palette = trns = None
    while pos < len(data):
        (length,) = struct.unpack(">I", data[pos:pos + 4])
        tag = data[pos + 4:pos + 8]
        body = data[pos + 8:pos + 8 + length]
        pos += 12 + length
        if tag == b"IHDR":
            width, height, depth, ctype, _, _, interlace = struct.unpack(">IIBBBBB", body)
            assert interlace == 0, "interlaced PNG not supported"
        elif tag == b"PLTE":
            palette = body
        elif tag == b"tRNS":
            trns = body
        elif tag == b"IDAT":
            idat += body
        elif tag == b"IEND":
            break

    channels = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}[ctype]
    stride = (width * channels * depth + 7) // 8
    step = max(1, (channels * depth) // 8)
    raw = zlib.decompress(idat)
    out = bytearray(stride * height)
    prev = bytearray(stride)
    p = 0
    for y in range(height):
        filt = raw[p]
        p += 1
        line = bytearray(raw[p:p + stride])
        p += stride
        if filt == 1:
            for i in range(step, stride):
                line[i] = (line[i] + line[i - step]) & 0xFF
        elif filt == 2:
            for i in range(stride):
                line[i] = (line[i] + prev[i]) & 0xFF
        elif filt == 3:
            for i in range(stride):
                a = line[i - step] if i >= step else 0
                line[i] = (line[i] + ((a + prev[i]) >> 1)) & 0xFF
        elif filt == 4:
            for i in range(stride):
                a = line[i - step] if i >= step else 0
                b = prev[i]
                c = prev[i - step] if i >= step else 0
                pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
                pr = a if (pa <= pb and pa <= pc) else (b if pb <= pc else c)
                line[i] = (line[i] + pr) & 0xFF
        out[y * stride:(y + 1) * stride] = line
        prev = line

    pixels = []
    if depth < 8:
        per = 8 // depth
        mask = (1 << depth) - 1
        for y in range(height):
            base = y * stride
            row = []
            for x in range(width):
                i = x * channels
                value = (out[base + i // per] >> (8 - depth * (i % per + 1))) & mask
                if ctype == 3:
                    r, g, b = palette[value * 3:value * 3 + 3]
                    a = trns[value] if trns and value < len(trns) else 255
                    row.append((r, g, b, a))
                else:
                    v = value * 255 // mask
                    row.append((v, v, v, 255))
            pixels.append(row)
        return pixels

    for y in range(height):
        base = y * stride
        row = []
        for x in range(width):
            i = base + x * channels
            if ctype == 6:
                row.append(tuple(out[i:i + 4]))
            elif ctype == 2:
                row.append((out[i], out[i + 1], out[i + 2], 255))
            elif ctype == 4:
                row.append((out[i], out[i], out[i], out[i + 1]))
            elif ctype == 0:
                row.append((out[i], out[i], out[i], 255))
            else:
                r, g, b = palette[out[i] * 3:out[i] * 3 + 3]
                a = trns[out[i]] if trns and out[i] < len(trns) else 255
                row.append((r, g, b, a))
        pixels.append(row)
    return pixels


def write_png(path, pixels):
    """pixels: rows of RGBA tuples."""
    height = len(pixels)
    width = len(pixels[0])
    raw = b"".join(b"\x00" + b"".join(bytes(px) for px in row) for row in pixels)

    def chunk(tag, body):
        c = tag + body
        return struct.pack(">I", len(body)) + c + struct.pack(">I", zlib.crc32(c))

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    png = (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr)
           + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(png)
    print("wrote %s (%dx%d)" % (path, width, height))


def scale(pixels, n):
    """Nearest neighbour only: these are pixel textures, never smooth them."""
    return [[px for px in row for _ in range(n)] for row in pixels for _ in range(n)]


def paste(canvas, sprite, left, top):
    """Lay a sprite on the canvas, its transparent pixels left out."""
    for y, row in enumerate(sprite):
        for x, px in enumerate(row):
            if px[3] > 0 and 0 <= top + y < len(canvas) and 0 <= left + x < len(canvas[0]):
                canvas[top + y][left + x] = px


def crop(pixels, left, top, width, height):
    return [row[left:left + width] for row in pixels[top:top + height]]


def solid(width, height, colour):
    return [[colour] * width for _ in range(height)]


def outline(canvas, colour):
    """A one pixel rim round everything opaque, so a shape holds its edge when
    the mod menu draws the icon at 32px."""
    h, w = len(canvas), len(canvas[0])
    out = [row[:] for row in canvas]
    for y in range(h):
        for x in range(w):
            if canvas[y][x][3]:
                continue
            if any(0 <= y + dy < h and 0 <= x + dx < w and canvas[y + dy][x + dx][3]
                   for dy, dx in ((-1, 0), (1, 0), (0, -1), (0, 1))):
                out[y][x] = colour
    return out




def layered(skin, base, over, width, height):
    """A face of a player skin with its outer layer laid over it."""
    face = crop(skin, base[0], base[1], width, height)
    paste(face, crop(skin, over[0], over[1], width, height), 0, 0)
    return face


NIGHT = (0x14, 0x18, 0x2A, 0xFF)
RIM = (0x1A, 0x1A, 0x1E, 0xFF)
BORDER = (0x20, 0xA0, 0xFF)          # the world border's colour while it stands still
STRIPE = (0xC8, 0xEC, 0xFF, 0xFF)
EDGE = (0x9F, 0xDD, 0xFF, 0xFF)
GRASS = (0x79, 0xC0, 0x5A)           # plains grass tint
N = 43          # the picture's grid, drawn at x3
W, H, D = 26, 35, 5                  # the box: front width and height, depth
X0 = (N - (W + D)) // 2              # the box front's left column
YB = N - 3                           # the box front's bottom, on the grass slab
Y0 = YB - H                          # the box front's top
PLAYER = X0 + 4                      # the player's left column
LOCK = (26, 23)                      # the padlock's top left, over the front right edge

_cache = {}


def texture(name):
    if name not in _cache:
        _cache[name] = vanilla(name)
    return _cache[name]


def blend(dst, src, a):
    return tuple((src[i] * a + dst[i] * (255 - a)) // 255 for i in range(3)) + (255,)


def multiply(px, colour):
    return (px[0] * colour[0] // 255, px[1] * colour[1] // 255, px[2] * colour[2] // 255, 255)


def player(fig):
    """Steve front-on, arms at his sides, feet on the slab."""
    skin = texture("entity/player/wide/steve.png")
    x, top = PLAYER, YB - 33
    paste(fig, layered(skin, (8, 8), (40, 8), 8, 8), x + 4, top)
    paste(fig, layered(skin, (20, 20), (20, 36), 8, 12), x + 4, top + 8)
    paste(fig, layered(skin, (44, 20), (44, 36), 4, 12), x, top + 8)
    paste(fig, layered(skin, (36, 52), (52, 52), 4, 12), x + 12, top + 8)
    paste(fig, layered(skin, (4, 20), (4, 36), 4, 12), x + 4, top + 20)
    paste(fig, layered(skin, (20, 52), (4, 52), 4, 12), x + 8, top + 20)


def slab(canvas):
    """The grass under the box: its top receding, its front the grass side, its right side
    the grass side in shadow."""
    top, side = texture("block/grass_block_top.png"), texture("block/grass_block_side.png")
    for k in range(D, 0, -1):
        y = YB - k
        for x in range(X0 + k, X0 + k + W):
            canvas[y][x] = multiply(top[y % 16][x % 16], GRASS)
    for y in range(YB, N):
        for x in range(X0, X0 + W):
            canvas[y][x] = side[y - YB][x % 16]
    for y in range(YB - D, N):
        for x in range(X0 + W, X0 + W + D):
            k = x - (X0 + W) + 1
            if YB - k <= y < N - k:
                px = side[(y - (YB - k)) % 16][x % 16]
                canvas[y][x] = (px[0] * 6 // 10, px[1] * 6 // 10, px[2] * 6 // 10, 255)


def back(x, y):
    return X0 + D <= x < X0 + D + W and Y0 - D <= y < YB - D


def right(x, y):
    k = x - X0 - W
    return 0 <= k < D and Y0 - k - 1 <= y < YB - k - 1


def front(x, y):
    return X0 <= x < X0 + W and Y0 <= y < YB


def lid(x, y):
    return Y0 - D <= y < Y0 and X0 + (Y0 - y) <= x < X0 + (Y0 - y) + W


def wall(canvas, inside, stripes, wash, shift):
    """One face of the border: a thin blue wash, and the forcefield's stripes laid over it
    as bright as the texture is, shifted so neighbouring faces do not line up."""
    field = texture("misc/forcefield.png")
    for y in range(N):
        for x in range(N):
            if inside(x, y):
                c = blend(canvas[y][x], BORDER, wash)
                px = field[y % 16][(x + shift) % 16]
                if px[3]:
                    c = blend(c, STRIPE, stripes * px[0] // 255)
                canvas[y][x] = c


def edges(canvas):
    pts = []
    for x in range(X0, X0 + W):
        pts += [(x, Y0), (x, YB - 1)]
    for y in range(Y0, YB):
        pts += [(X0, y), (X0 + W - 1, y)]
    for k in range(D + 1):
        pts += [(X0 + W - 1 + k, Y0 - k), (X0 + k, Y0 - k), (X0 + W - 1 + k, YB - 1 - k)]
    for x in range(X0 + D, X0 + D + W):
        pts.append((x, Y0 - D))
    for y in range(Y0 - D, YB - D):
        pts.append((X0 + W - 1 + D, y))
    for x, y in pts:
        canvas[y][x] = EDGE


def with_rim(canvas, draw):
    fig = solid(N, N, CLEAR)
    draw(fig)
    paste(canvas, outline(fig, RIM), 0, 0)


def build_icon():
    canvas = solid(N, N, NIGHT)
    slab(canvas)
    # the far faces, then him, then the near ones over him
    wall(canvas, back, 140, 40, 0)
    wall(canvas, right, 140, 60, 3)
    with_rim(canvas, player)
    wall(canvas, front, 120, 30, 7)
    wall(canvas, lid, 150, 90, 1)
    edges(canvas)
    with_rim(canvas, lambda fig: paste(
        fig, texture("gui/sprites/container/cartography_table/locked.png"), *LOCK))
    return [row[:128] for row in scale(canvas, 3)[:128]]


if __name__ == "__main__":
    icon = build_icon()
    assert len(icon) == 128 and len(icon[0]) == 128, "mod menu icons are 128x128"
    write_png(OUT, icon)
