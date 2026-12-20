import os
#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成启动图标：果蝇头 + 脑网络。"""
import math, random
from PIL import Image, ImageDraw, ImageFilter

S = 512
img = Image.new('RGBA', (S, S), (0, 0, 0, 0))
d = ImageDraw.Draw(img)

# 背景圆角方块 + 深色渐变
bg = Image.new('RGBA', (S, S), (0, 0, 0, 0))
bd = ImageDraw.Draw(bg)
for y in range(S):
    t = y / S
    r = int(18 + 10 * t); g = int(26 + 18 * t); b = int(38 + 30 * t)
    bd.line([(0, y), (S, y)], fill=(r, g, b, 255))
mask = Image.new('L', (S, S), 0)
ImageDraw.Draw(mask).rounded_rectangle([0, 0, S - 1, S - 1], radius=110, fill=255)
img.paste(bg, (0, 0), mask)

random.seed(11)
# 脑网络：半球内随机点 + 连线
pts = []
for i in range(90):
    a = random.uniform(0, math.pi * 2)
    rr = random.uniform(0.15, 1.0) ** 0.6
    x = 256 + math.cos(a) * 150 * rr
    y = 250 + math.sin(a) * 128 * rr
    pts.append((x, y))

lines = Image.new('RGBA', (S, S), (0, 0, 0, 0))
ld = ImageDraw.Draw(lines)
for i, p in enumerate(pts):
    for q in pts[i + 1:]:
        dd = math.hypot(p[0] - q[0], p[1] - q[1])
        if dd < 62:
            a = int(70 * (1 - dd / 62))
            ld.line([p, q], fill=(80, 200, 220, a), width=2)
lines = lines.filter(ImageFilter.GaussianBlur(1.2))
img.alpha_composite(lines)

for p in pts:
    r = random.choice([3, 4, 5])
    c = random.choice([(120, 235, 255), (150, 255, 220), (255, 210, 140)])
    d.ellipse([p[0] - r, p[1] - r, p[0] + r, p[1] + r], fill=c + (235,))

# 中央发光
glow = Image.new('RGBA', (S, S), (0, 0, 0, 0))
gd = ImageDraw.Draw(glow)
gd.ellipse([176, 170, 336, 330], fill=(120, 220, 255, 60))
glow = glow.filter(ImageFilter.GaussianBlur(40))
img.alpha_composite(glow)

# 果蝇剪影（头+胸+腹），压在脑网络上方
fx, fy = 256, 400
shadow = Image.new('RGBA', (S, S), (0, 0, 0, 0))
sd = ImageDraw.Draw(shadow)
sd.ellipse([fx - 34, fy - 26, fx + 34, fy + 44], fill=(240, 190, 120, 255))
sd.ellipse([fx - 20, fy - 16, fx + 20, fy + 30], fill=(250, 215, 160, 255))
sd.ellipse([fx - 14, fy - 46, fx + 14, fy - 18], fill=(230, 175, 110, 255))
# 翅膀
sd.ellipse([fx - 96, fy - 40, fx - 18, fy + 6], fill=(190, 225, 240, 150))
sd.ellipse([fx + 18, fy - 40, fx + 96, fy + 6], fill=(190, 225, 240, 150))
img.alpha_composite(shadow)

img.save(os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'fly2d', 'src', 'main', 'res', 'mipmap-xxxhdpi', 'ic_launcher.png'))
print('icon ok')
