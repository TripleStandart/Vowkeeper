# Draws Vowkeeper's pixel-art textures (16x16) and the mod icon. Run: python3 make_textures.py <resources dir>
import sys, os
from PIL import Image

res = sys.argv[1]
tex = os.path.join(res, "assets/vowkeeper/textures")
os.makedirs(tex + "/item", exist_ok=True)
os.makedirs(tex + "/block", exist_ok=True)

def img(rows, pal):
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch in pal:
                im.putpixel((x, y), pal[ch])
    return im

# the Vowbook: dark plum leather, gold corners and clasp, a gold sigil
book = [
    "................",
    "..GLLLLLLLLLLG..",
    "..LddddddddddLp.",
    "..LdddGGGGdddLp.",
    "..LddG....GddLp.",
    "..LdG.gYYg.GdLp.",
    "..LdG.YddY.GdLp.",
    "..LdG.gYYg.GdLC.",
    "..LdG..Yd..GdLC.",
    "..LddG.Yd.GddLp.",
    "..LdddGGGGdddLp.",
    "..LddddddddddLp.",
    "..LddddddddddLp.",
    "..GLLLLLLLLLLGp.",
    "...ppppppppppp..",
    "................",
]
pal = {
    "L": (74, 36, 58, 255), "d": (98, 48, 78, 255), "G": (230, 186, 92, 255), "g": (176, 130, 60, 255),
    "Y": (255, 222, 120, 255), "p": (236, 226, 200, 255), "C": (230, 186, 92, 255),
}
img(book, pal).save(tex + "/item/vowbook.png")

# the altar's top: blackstone with a golden ring and a gem
top = [
    "SSSSSSSSSSSSSSSS",
    "SsssssssssssssSS",
    "SsTTTTTTTTTTTTsS",
    "SsT..........TsS",
    "SsT...GGGG...TsS",
    "SsT..G....G..TsS",
    "SsT.G..ee..G.TsS",
    "SsT.G.eEEe.G.TsS",
    "SsT.G.eEEe.G.TsS",
    "SsT.G..ee..G.TsS",
    "SsT..G....G..TsS",
    "SsT...GGGG...TsS",
    "SsT..........TsS",
    "SsTTTTTTTTTTTTsS",
    "SssssssssssssssS",
    "SSSSSSSSSSSSSSSS",
]
tpal = {
    "S": (36, 32, 38, 255), "s": (52, 46, 54, 255), "T": (176, 130, 60, 255), ".": (44, 40, 46, 255),
    "G": (240, 196, 100, 255), "e": (90, 160, 255, 255), "E": (180, 225, 255, 255),
}
img(top, tpal).save(tex + "/block/vow_altar_top.png")

# side: carved blackstone with a gold band
side = []
for y in range(16):
    row = ""
    for x in range(16):
        if y in (0, 15):
            row += "S"
        elif y == 3 or y == 12:
            row += "T"
        elif (x + y) % 7 == 0:
            row += "s"
        else:
            row += "."
    side.append(row)
img(side, tpal).save(tex + "/block/vow_altar_side.png")

# mod icon: the book, scaled up on a dark disc with a gold ring
icon = Image.new("RGBA", (128, 128), (0, 0, 0, 0))
from PIL import ImageDraw
d = ImageDraw.Draw(icon)
d.ellipse((2, 2, 125, 125), fill=(184, 146, 90, 255))
d.ellipse((7, 7, 120, 120), fill=(28, 23, 18, 255))
b = Image.open(tex + "/item/vowbook.png").resize((96, 96), Image.NEAREST)
icon.alpha_composite(b, (16, 18))
os.makedirs(os.path.join(res, "assets/vowkeeper"), exist_ok=True)
icon.save(os.path.join(res, "assets/vowkeeper/icon.png"))
print("textures written")

# the Flow Glass: an hourglass in a wooden frame
glass = [
    "................",
    "..WWWWWWWWWWWW..",
    "..WwwwwwwwwwwW..",
    "...WGGGGGGGGW...",
    "...WGSSSSSSGW...",
    "...WGgSSSSgGW...",
    "...W.GgSSgG.W...",
    "...W..GgsG..W...",
    "...W..GgsG..W...",
    "...W.Gg.sgG.W...",
    "...WGg..s.gGW...",
    "...WG.sSSs.GW...",
    "...WGSSSSSSGW...",
    "..WwwwwwwwwwwW..",
    "..WWWWWWWWWWWW..",
    "................",
]
gpal = {"W": (92, 62, 30), "w": (150, 108, 58), "G": (150, 200, 220), "g": (205, 235, 245), "S": (240, 200, 90), "s": (255, 226, 130)}
img(glass, gpal).save(tex + "/item/flow_glass.png")
