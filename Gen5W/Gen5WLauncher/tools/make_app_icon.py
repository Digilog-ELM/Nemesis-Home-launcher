"""App icon: a simplified Home-Launcher screen (music card, speed ring, shortcut tiles, button bar).
Usage: python3 make_app_icon.py <app/res dir> [preview.png]"""
import os, sys
from PIL import Image, ImageDraw

ACCENT, ACCENT2 = (0x6E, 0xA8, 0xFF), (0xB9, 0xD3, 0xFF)
BG_TOP, BG_BOT = (0x12, 0x22, 0x48), (0x05, 0x0A, 0x18)
CARD, CARD_EDGE = (0x16, 0x2A, 0x55), (0x3A, 0x5A, 0x96)
RING_BG = (0x2A, 0x33, 0x48)
S = 1024  # drawn large, then scaled down


def draw():
    m = S // 16  # outer margin
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    # background: rounded square with a vertical gradient
    grad = Image.new("RGBA", (S, S))
    gd = ImageDraw.Draw(grad)
    for y in range(S):
        t = y / (S - 1)
        gd.line([(0, y), (S, y)], fill=tuple(int(BG_TOP[i] + (BG_BOT[i] - BG_TOP[i]) * t) for i in range(3)) + (255,))
    mask = Image.new("L", (S, S), 0)
    ImageDraw.Draw(mask).rounded_rectangle([m, m, S - m, S - m], radius=S // 5, fill=255)
    img.paste(grad, (0, 0), mask)
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([m, m, S - m, S - m], radius=S // 5, outline=ACCENT + (150,), width=S // 64)

    p = S // 7          # inner padding
    L, R, T = p, S - p, int(S * 0.19)
    gap = S // 40
    bar_top = int(S * 0.70)
    w = R - L
    # left: music card with album square and three bars
    lc = [L, T, L + int(w * 0.26), bar_top - gap]
    d.rounded_rectangle(lc, radius=S // 28, fill=CARD, outline=CARD_EDGE, width=S // 128)
    cx0, cw = lc[0] + S // 36, lc[2] - lc[0] - S // 18
    d.rounded_rectangle([cx0, lc[1] + S // 36, cx0 + cw, lc[1] + S // 36 + cw], radius=S // 48, fill=ACCENT)
    by = lc[1] + S // 36 + cw + S // 24
    for i, h in enumerate((0.35, 0.8, 0.55)):
        bw = cw // 5
        x = cx0 + i * (cw - bw) // 2
        d.rounded_rectangle([x, lc[3] - S // 30 - int((lc[3] - S // 30 - by) * h), x + bw, lc[3] - S // 30],
                            radius=bw // 2, fill=ACCENT2)
    # middle: speed ring
    rx0, rx1 = lc[2] + gap, L + int(w * 0.70)
    r = min(rx1 - rx0, bar_top - gap - T) // 2
    ccx, ccy = (rx0 + rx1) // 2, (T + bar_top - gap) // 2
    box = [ccx - r, ccy - r, ccx + r, ccy + r]
    rw = S // 22
    d.arc(box, 0, 360, fill=RING_BG, width=rw)
    d.arc(box, -90, 75, fill=ACCENT, width=rw)
    d.ellipse([ccx - r // 3, ccy - r // 3, ccx + r // 3, ccy + r // 3], fill=ACCENT2)
    # right: 2 x 2 shortcut tiles
    tx0 = rx1 + gap
    tw = (R - tx0 - gap) // 2
    th = (bar_top - gap - T - gap) // 2
    for row in range(2):
        for col in range(2):
            x, y = tx0 + col * (tw + gap), T + row * (th + gap)
            on = (row, col) in ((0, 0), (1, 1))
            d.rounded_rectangle([x, y, x + tw, y + th], radius=S // 40,
                                fill=CARD, outline=ACCENT if on else CARD_EDGE, width=S // 100 if on else S // 128)
            d.ellipse([x + tw // 2 - tw // 6, y + th // 2 - tw // 6, x + tw // 2 + tw // 6, y + th // 2 + tw // 6],
                      fill=ACCENT if on else RING_BG)
    # bottom: button bar (pills)
    n = 4
    pw = (w - gap * (n - 1)) // n
    for i in range(n):
        x = L + i * (pw + gap)
        d.rounded_rectangle([x, bar_top, x + pw, bar_top + int(S * 0.10)], radius=S // 20,
                            fill=CARD, outline=CARD_EDGE, width=S // 128)
        d.ellipse([x + pw // 2 - S // 50, bar_top + int(S * 0.05) - S // 50,
                   x + pw // 2 + S // 50, bar_top + int(S * 0.05) + S // 50], fill=ACCENT2)
    return img


if __name__ == "__main__":
    res = sys.argv[1]
    big = draw()
    for folder, px in (("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144), ("xxxhdpi", 192)):
        out = os.path.join(res, "drawable-" + folder)
        os.makedirs(out, exist_ok=True)
        big.resize((px, px), Image.LANCZOS).save(os.path.join(out, "ic_launcher.png"), optimize=True)
    assert all(os.path.getsize(os.path.join(res, "drawable-" + f, "ic_launcher.png")) > 200
               for f in ("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi"))
    if len(sys.argv) > 2:
        sheet = Image.new("RGBA", (640, 260), (30, 30, 34, 255))
        sheet.paste(big.resize((192, 192), Image.LANCZOS), (20, 34), big.resize((192, 192), Image.LANCZOS))
        x = 240
        for px in (144, 96, 72, 48):
            im = big.resize((px, px), Image.LANCZOS)
            sheet.paste(im, (x, 130 - px // 2), im)
            x += px + 20
        sheet.save(sys.argv[2])
    print("icons written")
