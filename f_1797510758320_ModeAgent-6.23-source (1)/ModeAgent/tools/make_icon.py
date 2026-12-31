#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""يولّد أيقونة التطبيق (PNG) لكل الكثافات — من غير أي مكتبة خارجية غير Pillow.

التصميم نفسه موجود كـ vector (drawable/ic_launcher_foreground.xml + ic_launcher_background.xml)
للأجهزة الحديثة (Adaptive Icon)، والملف ده بيولّد النسخة القديمة (API 24-25).
"""
import os, math
from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, 'app/src/main/res')

DENS = {'mdpi': 48, 'hdpi': 72, 'xhdpi': 96, 'xxhdpi': 144, 'xxxhdpi': 192}
SS = 8          # supersampling

# ===== لوحة ألوان ثيم Monolith (كهرماني على أسود) =====
BG_TOP    = (10, 14, 20)
BG_BOT    = (26, 34, 48)
GLOW      = (255, 176, 32)
M_DEEP    = (247, 147, 30)
M_LIGHT   = (255, 206, 102)
SPARK     = (103, 232, 249)


def lerp(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


def lerp_img(img, c1, c2):
    """تدرّج قطري على صورة RGBA."""
    w, h = img.size
    grad = Image.new('RGB', (w, h))
    px = grad.load()
    for y in range(h):
        for x in range(w):
            t = (x / max(1, w - 1) * 0.45 + y / max(1, h - 1) * 0.55)
            px[x, y] = lerp(c1, c2, t)
    out = grad.convert('RGBA')
    out.putalpha(img.getchannel('A'))
    return out


def m_points(s):
    """نقاط حرف M بالنسبة (0..1) — نفس مسار الـ vector."""
    return [(0.315 * s, 0.715 * s), (0.315 * s, 0.305 * s), (0.50 * s, 0.535 * s),
            (0.685 * s, 0.305 * s), (0.685 * s, 0.715 * s)]


def draw_m(draw, s, width, color):
    pts = m_points(s)
    draw.line(pts, fill=color, width=width, joint='curve')
    r = width // 2
    for (x, y) in pts:
        draw.ellipse([x - r, y - r, x + r, y + r], fill=color)


def render(size, round_icon=False):
    s = size * SS
    img = Image.new('RGBA', (s, s), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    # ===== الشكل الخلفي: مربع بحواف دائرية (أو دائرة) =====
    radius = int(s * 0.225)
    mask = Image.new('L', (s, s), 0)
    md = ImageDraw.Draw(mask)
    if round_icon:
        md.ellipse([0, 0, s - 1, s - 1], fill=255)
    else:
        md.rounded_rectangle([0, 0, s - 1, s - 1], radius=radius, fill=255)

    bg = Image.new('RGBA', (s, s), BG_TOP + (255,))
    bg = lerp_img(bg, BG_TOP, BG_BOT)

    # ===== توهج دافي في النص =====
    glow = Image.new('RGBA', (s, s), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.ellipse([s * 0.10, s * 0.02, s * 0.90, s * 0.82], fill=GLOW + (60,))
    glow = glow.filter(ImageFilter.GaussianBlur(s * 0.13))
    bg = Image.alpha_composite(bg, glow)

    # ===== حرف M: ظل + توهج + تدرّج + لمعة =====
    m_mask = Image.new('L', (s, s), 0)
    mm = ImageDraw.Draw(m_mask)
    draw_m(mm, s, int(s * 0.115), 255)

    shadow = Image.new('RGBA', (s, s), (0, 0, 0, 0))
    sh = Image.new('L', (s, s), 0)
    ImageDraw.Draw(sh).line([(x, y + s * 0.018) for (x, y) in m_points(s)],
                             fill=255, width=int(s * 0.115), joint='curve')
    sh = sh.filter(ImageFilter.GaussianBlur(s * 0.012))
    shadow.paste((0, 0, 0, 170), (0, 0), sh)
    bg = Image.alpha_composite(bg, shadow)

    halo = Image.new('RGBA', (s, s), (0, 0, 0, 0))
    halo.paste(GLOW + (110,), (0, 0), m_mask.filter(ImageFilter.GaussianBlur(s * 0.035)))
    bg = Image.alpha_composite(bg, halo)

    grad = Image.new('RGBA', (s, s), (0, 0, 0, 0))
    grad.paste(lerp_img(Image.new('RGBA', (s, s), M_DEEP + (255,)), M_DEEP, M_LIGHT)
               .convert('RGBA'), (0, 0), m_mask)
    bg = Image.alpha_composite(bg, grad)

    # لمعة علوية رفيعة (حجم/بعد)
    shine_mask = Image.new('L', (s, s), 0)
    ImageDraw.Draw(shine_mask).line([(x, y - s * 0.012) for (x, y) in m_points(s)],
                                    fill=255, width=int(s * 0.042), joint='curve')
    shine = Image.new('RGBA', (s, s), (0, 0, 0, 0))
    shine.paste((255, 240, 210, 150), (0, 0), shine_mask)
    bg = Image.alpha_composite(bg, shine)

    # ===== شرارة صغيرة (علامة Mode) =====
    cx, cy, rr = s * 0.775, s * 0.245, s * 0.085
    spark = Image.new('RGBA', (s, s), (0, 0, 0, 0))
    sd = ImageDraw.Draw(spark)
    sd.polygon([(cx, cy - rr), (cx + rr * 0.30, cy - rr * 0.30), (cx + rr, cy),
                (cx + rr * 0.30, cy + rr * 0.30), (cx, cy + rr),
                (cx - rr * 0.30, cy + rr * 0.30), (cx - rr, cy),
                (cx - rr * 0.30, cy - rr * 0.30)], fill=SPARK + (235,))
    spark = spark.filter(ImageFilter.GaussianBlur(s * 0.004))
    bg = Image.alpha_composite(bg, spark)

    # ===== لمعة زجاجية علوية =====
    glass = Image.new('RGBA', (s, s), (0, 0, 0, 0))
    ImageDraw.Draw(glass).ellipse([-s * 0.25, -s * 0.55, s * 1.25, s * 0.42],
                                  fill=(255, 255, 255, 26))
    glass = glass.filter(ImageFilter.GaussianBlur(s * 0.06))
    bg = Image.alpha_composite(bg, glass)

    img = Image.new('RGBA', (s, s), (0, 0, 0, 0))
    img.paste(bg, (0, 0), mask)
    return img.resize((size, size), Image.LANCZOS)


def main():
    for dens, size in DENS.items():
        out = os.path.join(RES, 'mipmap-' + dens)
        os.makedirs(out, exist_ok=True)
        render(size).save(os.path.join(out, 'ic_launcher.png'))
        render(size, True).save(os.path.join(out, 'ic_launcher_round.png'))
        print('  mipmap-%s/ic_launcher.png  (%dx%d)' % (dens, size, size))


if __name__ == '__main__':
    main()
