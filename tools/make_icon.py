from PIL import Image, ImageDraw

S = 1024
img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
grad = Image.new("RGBA", (S, S))
gd = grad.load()
c1 = (58, 120, 255)
c2 = (127, 184, 255)
for y in range(S):
    for x in range(S):
        t = (x + y) / (2 * (S - 1))
        gd[x, y] = (
            int(c1[0] + (c2[0] - c1[0]) * t),
            int(c1[1] + (c2[1] - c1[1]) * t),
            int(c1[2] + (c2[2] - c1[2]) * t),
            255,
        )

mask = Image.new("L", (S, S), 0)
md = ImageDraw.Draw(mask)
md.rounded_rectangle([0, 0, S - 1, S - 1], radius=int(S * 0.22), fill=255)
img.paste(grad, (0, 0), mask)

d = ImageDraw.Draw(img)
# fish body
d.ellipse([S * 0.16, S * 0.36, S * 0.72, S * 0.64], fill=(255, 255, 255, 255))
# tail
d.polygon([(S * 0.66, S * 0.50), (S * 0.90, S * 0.32), (S * 0.90, S * 0.68)], fill=(255, 255, 255, 255))
# top fin
d.polygon([(S * 0.36, S * 0.40), (S * 0.46, S * 0.26), (S * 0.52, S * 0.40)], fill=(255, 255, 255, 255))
# eye
d.ellipse([S * 0.29, S * 0.45, S * 0.35, S * 0.51], fill=(47, 107, 255, 255))

img = img.resize((256, 256), Image.LANCZOS)
img.save("resources/sfish.png")
img.save("resources/sfish.ico", sizes=[(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)])
print("ok")
