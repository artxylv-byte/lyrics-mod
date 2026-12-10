"""Draws Artlyrics' "ARTLYRICS EDITION" title badge: blocky stone letters with a dark side and a black outline,
in the spirit of the game's own title lettering (the glyphs are drawn here, not taken from the game).

    python3 tools/make_edition.py src/main/resources/assets/artlyrics/textures/gui/title/edition.png
"""
import random
import sys

from PIL import Image

GLYPHS = {
    "A": [".####.", "######", "##..##", "##..##", "######", "######", "##..##", "##..##"],
    "R": ["#####.", "######", "##..##", "######", "#####.", "##.##.", "##..##", "##..##"],
    "T": ["######", "######", "..##..", "..##..", "..##..", "..##..", "..##..", "..##.."],
    "L": ["##....", "##....", "##....", "##....", "##....", "##....", "######", "######"],
    "Y": ["##..##", "##..##", "##..##", "######", ".####.", "..##..", "..##..", "..##.."],
    "I": ["##", "##", "##", "##", "##", "##", "##", "##"],
    "C": [".#####", "######", "##....", "##....", "##....", "##....", "######", ".#####"],
    "S": [".#####", "######", "##....", "#####.", ".#####", "....##", "######", "#####."],
    "E": ["######", "######", "##....", "#####.", "#####.", "##....", "######", "######"],
    "D": ["#####.", "######", "##..##", "##..##", "##..##", "##..##", "######", "#####."],
    "O": [".####.", "######", "##..##", "##..##", "##..##", "##..##", "######", ".####."],
    "N": ["##...##", "###..##", "####.##", "##.####", "##..###", "##...##", "##...##", "##...##"],
}
TEXT = "ARTLYRICS EDITION"
S = 4          # texture pixels per GUI pixel
FACE_H = 8
SIDE = 2       # height of the dark side under the letters, in GUI pixels
TOP = 1        # outline room above

FACE = (208, 197, 192)
FACE_LIGHT = (232, 223, 220)
FACE_SHADE = (186, 176, 172)
SIDE_COL = (61, 57, 56)
SIDE_DARK = (45, 42, 42)


def layout():
    cells = set()
    x = 1
    for ch in TEXT:
        if ch == " ":
            x += 3
            continue
        rows = GLYPHS[ch]
        for gy, row in enumerate(rows):
            for gx, c in enumerate(row):
                if c == "#":
                    cells.add((x + gx, TOP + gy))
        x += len(rows[0]) + 1
    return cells, x


def main(out):
    cells, width = layout()
    w1, h1 = width + 1, 16
    W, H = w1 * S, h1 * S
    face = [[False] * W for _ in range(H)]
    for (cx, cy) in cells:
        for py in range(S):
            for px in range(S):
                face[cy * S + py][cx * S + px] = True
    # Cut the outer corners of each letter at 45 degrees, one GUI pixel across, as carved stone.
    for (cx, cy) in cells:
        for dx, dy in ((-1, -1), (1, -1), (-1, 1), (1, 1)):
            if (cx + dx, cy) in cells or (cx, cy + dy) in cells or (cx + dx, cy + dy) in cells:
                continue
            for py in range(S):
                for px in range(S):
                    ix = px if dx < 0 else S - 1 - px
                    iy = py if dy < 0 else S - 1 - py
                    if ix + iy < S - 1:
                        face[cy * S + py][cx * S + px] = False
    side = [[False] * W for _ in range(H)]
    for y in range(H):
        for x in range(W):
            if face[y][x]:
                for k in range(1, SIDE * S + 1):
                    if y + k < H and not face[y + k][x]:
                        side[y + k][x] = True
    solid = [[face[y][x] or side[y][x] for x in range(W)] for y in range(H)]
    img = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    px = img.load()
    r = S  # outline thickness
    for y in range(H):
        for x in range(W):
            if solid[y][x]:
                continue
            near = False
            for oy in range(-r, r + 1):
                for ox in range(-r, r + 1):
                    if ox * ox + oy * oy > r * r + 1:
                        continue
                    yy, xx = y + oy, x + ox
                    if 0 <= yy < H and 0 <= xx < W and solid[yy][xx]:
                        near = True
                        break
                if near:
                    break
            if near:
                px[x, y] = (0, 0, 0, 240)
    rnd = random.Random(7)
    for y in range(H):
        for x in range(W):
            if face[y][x]:
                up = y - 2 >= 0 and face[y - 2][x]
                down = y + 2 < H and face[y + 2][x]
                left = x - 2 >= 0 and face[y][x - 2]
                if not up:
                    col = FACE_LIGHT
                elif not down:
                    col = FACE_SHADE
                elif not left:
                    col = FACE_LIGHT
                else:
                    col = FACE
                    if rnd.random() < 0.05:
                        col = tuple(c - 9 for c in FACE)
                px[x, y] = col + (255,)
            elif side[y][x]:
                below = y + 2 < H and side[y + 2][x]
                px[x, y] = (SIDE_COL if below else SIDE_DARK) + (255,)
    img.save(out)
    print(out, "gui size", w1, "x", h1)


if __name__ == "__main__":
    main(sys.argv[1])
