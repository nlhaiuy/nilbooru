#!/usr/bin/env python3
"""生成三张合成测试图到 app/src/main/assets/。

图案目的：中心区埋细棋盘格/同心圆/放射线/文字，放大后锐度可测；
全图细网格让分块加载与否在任何位置都可辨。JPEG q92。
"""
import math
import os
import sys

from PIL import Image, ImageDraw, ImageFont

OUT = sys.argv[1] if len(sys.argv) > 1 else "app/src/main/assets"
os.makedirs(OUT, exist_ok=True)


def font(size):
    for path in (
        "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",
        "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
    ):
        if os.path.exists(path):
            return ImageFont.truetype(path, size)
    try:
        return ImageFont.load_default(size=size)
    except TypeError:
        return ImageFont.load_default()


def make(name, w, h):
    img = Image.new("RGB", (w, h), (240, 240, 235))
    d = ImageDraw.Draw(img)
    # 大色块背景（分块边界可见）
    block = 1000
    colors = [(235, 220, 200), (205, 225, 240), (220, 240, 210), (240, 210, 220)]
    for by in range(0, h, block):
        for bx in range(0, w, block):
            c = colors[((bx // block) + (by // block)) % len(colors)]
            d.rectangle([bx, by, min(bx + block, w), min(by + block, h)], fill=c)
    # 全图细网格：64px 粗线 + 8px 细线（仅中心带，避免文件过大）
    for x in range(0, w, 64):
        d.line([(x, 0), (x, h)], fill=(120, 120, 120), width=1)
    for y in range(0, h, 64):
        d.line([(0, y), (w, y)], fill=(120, 120, 120), width=1)
    cx, cy = w // 2, h // 2
    band = min(w, h)
    for x in range(cx - band // 2, cx + band // 2, 8):
        d.line([(x, cy - band // 2), (x, cy + band // 2)], fill=(170, 170, 170), width=1)
    for y in range(cy - band // 2, cy + band // 2, 8):
        d.line([(cx - band // 2, y), (cx + band // 2, y)], fill=(170, 170, 170), width=1)
    # 中心棋盘格：6px 格，1600x1600（锐度分析主靶）
    cell = 6
    half = 800
    for yy in range(cy - half, cy + half, cell):
        row = (yy - (cy - half)) // cell
        for xx in range(cx - half, cx + half, cell):
            col = (xx - (cx - half)) // cell
            if (row + col) % 2 == 0:
                d.rectangle([xx, yy, xx + cell - 1, yy + cell - 1], fill=(20, 20, 20))
    # 同心圆 + 放射线（压在棋盘格上，测斜边/曲线锐度）
    for r in range(100, 900, 100):
        d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=(200, 30, 30), width=3)
    for deg in range(0, 360, 15):
        rad = math.radians(deg)
        d.line(
            [(cx, cy), (cx + int(880 * math.cos(rad)), cy + int(880 * math.sin(rad)))],
            fill=(30, 60, 200),
            width=2,
        )
    # 文字：多档字号，散布全图
    f_big = font(160)
    f_mid = font(64)
    f_small = font(28)
    d.text((cx - 700, cy - 1100), f"{name} {w}x{h}", fill=(0, 0, 0), font=f_big)
    for yy in range(200, h - 200, 1000):
        for xx in range(100, w - 600, 1200):
            d.text((xx, yy), f"({xx},{yy}) sharpness test 0123456789", fill=(40, 40, 40), font=f_mid)
            d.text((xx, yy + 90), "fine text abcdefg ABCDEFG", fill=(60, 60, 60), font=f_small)
    path = os.path.join(OUT, name)
    img.save(path, "JPEG", quality=92)
    print(path, w, h, os.path.getsize(path))


make("huge.jpg", 8000, 12000)
make("long.jpg", 3000, 12000)
make("normal.jpg", 2400, 3200)
