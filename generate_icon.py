#!/usr/bin/env python3
"""Generate Fridge Hub launcher icons: fridge + calendar, orange/paper.
Legacy PNG mipmaps (ChromeOS IconUtil needs decodable bitmaps — the old
layer-list drawable icon failed to decode) + adaptive-icon foreground."""
from PIL import Image, ImageDraw
import os

S = 1024  # design canvas, supersampled then downscaled
PAPER = (250, 247, 242, 255)
ORANGE = (249, 115, 22, 255)
ORANGE_D = (234, 88, 12, 255)
CHAR = (38, 50, 56, 255)
CREAM = (255, 253, 244, 255)
TEAL = (13, 148, 136, 255)
RED = (220, 38, 38, 255)
GREY = (176, 190, 197, 255)

def rr(d, box, r, **kw):
    d.rounded_rectangle(box, radius=r, **kw)

def draw_motif(d, ox, oy, w, h):
    """Fridge left, calendar page overlapping lower-right. Box = motif bounds."""
    # fridge body
    fx0, fy0 = ox + w*0.08, oy + h*0.04
    fx1, fy1 = ox + w*0.62, oy + h*0.96
    rr(d, [fx0, fy0, fx1, fy1], w*0.07, fill=CREAM, outline=CHAR, width=int(w*0.028))
    # freezer split line
    sy = fy0 + (fy1-fy0)*0.34
    d.line([fx0+w*0.02, sy, fx1-w*0.02, sy], fill=CHAR, width=int(w*0.024))
    # handles (right side, both doors)
    hx = fx1 - w*0.085
    rr(d, [hx, fy0+h*0.07, hx+w*0.035, sy-h*0.045], w*0.017, fill=ORANGE)
    rr(d, [hx, sy+h*0.045, hx+w*0.035, sy+h*0.20], w*0.017, fill=ORANGE)
    # magnet dots on fridge door
    for (mx, my, c) in [(0.20,0.16,TEAL),(0.30,0.22,RED),(0.22,0.50,ORANGE)]:
        r = w*0.028
        cx, cy = ox+w*mx, oy+h*my
        d.ellipse([cx-r, cy-r, cx+r, cy+r], fill=c)
    # calendar page overlapping lower right
    cx0, cy0 = ox + w*0.42, oy + h*0.40
    cx1, cy1 = ox + w*0.96, oy + h*0.94
    rr(d, [cx0, cy0, cx1, cy1], w*0.045, fill=(255,255,255,255), outline=CHAR, width=int(w*0.026))
    # orange header band (clipped look: rounded top via overlay rect + band)
    hh = (cy1-cy0)*0.24
    d.rounded_rectangle([cx0, cy0, cx1, cy0+hh+w*0.045], radius=w*0.045, fill=ORANGE)
    d.rectangle([cx0, cy0+hh, cx1, cy0+hh+w*0.045], fill=(255,255,255,255))
    d.line([cx0+w*0.01, cy0+hh+w*0.045, cx1-w*0.01, cy0+hh+w*0.045], fill=CHAR, width=int(w*0.014))
    # binder rings
    for rx in (0.55, 0.70, 0.85):
        x = ox + w*rx
        rr(d, [x-w*0.016, cy0-h*0.035, x+w*0.016, cy0+h*0.055], w*0.016, fill=CHAR)
    # day grid dots 4 cols x 3 rows, one orange "today"
    gx0, gy0 = cx0 + (cx1-cx0)*0.16, cy0 + hh + (cy1-cy0)*0.22
    gdx, gdy = (cx1-cx0)*0.23, (cy1-cy0)*0.20
    for row in range(3):
        for col in range(4):
            cx, cy = gx0+col*gdx, gy0+row*gdy
            r = w*0.030
            if (row, col) == (1, 2):
                rr(d, [cx-r*1.5, cy-r*1.5, cx+r*1.5, cy+r*1.5], r*0.7, fill=ORANGE)
            else:
                d.ellipse([cx-r, cy-r, cx+r, cy+r], fill=GREY)

def legacy(size):
    img = Image.new("RGBA", (S, S), PAPER)
    d = ImageDraw.Draw(img)
    # orange wave along bottom
    d.pieslice([-S*0.3, S*0.72, S*0.75, S*1.45], 180, 360, fill=ORANGE)
    d.pieslice([S*0.35, S*0.80, S*1.35, S*1.5], 180, 360, fill=ORANGE_D)
    draw_motif(d, S*0.06, S*0.05, S*0.88, S*0.88)
    return img.resize((size, size), Image.LANCZOS)

def foreground(size):
    # adaptive foreground: transparent, motif inside 66% safe zone
    img = Image.new("RGBA", (S, S), (0,0,0,0))
    d = ImageDraw.Draw(img)
    m = S*0.17
    draw_motif(d, m, m, S-2*m, S-2*m)
    return img.resize((size, size), Image.LANCZOS)

base = os.path.join(os.path.dirname(os.path.abspath(__file__)), "app/src/main/res")
for folder, size in [("mipmap-mdpi",48),("mipmap-hdpi",72),("mipmap-xhdpi",96),
                     ("mipmap-xxhdpi",144),("mipmap-xxxhdpi",192)]:
    os.makedirs(os.path.join(base, folder), exist_ok=True)
    legacy(size).save(os.path.join(base, folder, "ic_launcher.png"))
    legacy(size).save(os.path.join(base, folder, "ic_launcher_round.png"))
os.makedirs(os.path.join(base, "drawable"), exist_ok=True)
foreground(432).save(os.path.join(base, "drawable", "ic_launcher_foreground.png"))
# preview for Matthew
legacy(512).save(os.path.join(os.path.dirname(os.path.abspath(__file__)), "icon-preview.png"))
print("icons written")
