"""卡密管家 · 宣传图组生成器

用法：python scripts/make_promo.py <截图目录> <输出目录>
截图命名：light-workbench.png / dark-workbench.png（workbench/inventory/quick/template/me）
"""
import os
import sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont

BRAND = (79, 70, 229)
BRAND_DEEP = (49, 43, 167)
BRAND_LIGHT = (124, 116, 245)
INK = (17, 19, 24)
MUTED = (107, 114, 128)
SURFACE = (247, 247, 249)
DARK_BG = (11, 13, 18)
DARK_CARD = (23, 26, 33)

FONT_BOLD = "C:/Windows/Fonts/msyhbd.ttc"
FONT_REG = "C:/Windows/Fonts/msyh.ttc"

PAGES = [
    ("workbench", "工作台", "打开就是本次发货", "自动选卡 · 一键取出并复制 · 标记发货后自动切下一张"),
    ("inventory", "库存", "按类型看库存，状态一目了然", "待取出 / 待确认 / 已发货 / 过期，四种状态分开管理"),
    ("quick", "快捷内容", "常发的话术和图片，点一下就好", "整卡点击直接复制，图片自动识别文字"),
    ("template", "模板", "发货文案统一维护", "通用模板 + 类型单独设置，改一次全类型生效"),
    ("me", "我的", "数据都在这台手机上", "发货记录可查，支持导出备份与恢复"),
]


def font(size, bold=False):
    return ImageFont.truetype(FONT_BOLD if bold else FONT_REG, size)


def gradient(size, top, bottom):
    w, h = size
    img = Image.new("RGB", (1, h))
    d = ImageDraw.Draw(img)
    for y in range(h):
        t = y / max(1, h - 1)
        d.point((0, y), tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(3)))
    return img.resize((w, h))


def rounded(img, radius):
    mask = Image.new("L", img.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, img.size[0] - 1, img.size[1] - 1], radius, fill=255)
    out = img.convert("RGBA")
    out.putalpha(mask)
    return out


def phone(path, width, crop_top=92, border=6, frame_color=(228, 231, 236)):
    """把手机截图裁掉状态栏、加圆角边框和阴影，返回 RGBA。"""
    shot = Image.open(path).convert("RGB")
    shot = shot.crop((0, crop_top, shot.width, shot.height))
    height = int(shot.height * width / shot.width)
    shot = shot.resize((width, height), Image.LANCZOS)
    body = rounded(shot, radius=int(width * 0.075))
    framed = Image.new("RGBA", (width + border * 2, height + border * 2), (0, 0, 0, 0))
    frame = Image.new("RGBA", framed.size, frame_color + (255,))
    frame = rounded(frame, radius=int(width * 0.075) + border)
    framed.alpha_composite(frame)
    framed.alpha_composite(body, (border, border))
    return framed


def with_shadow(img, blur=28, opacity=90, offset=(0, 18)):
    pad = blur * 2
    canvas = Image.new("RGBA", (img.width + pad * 2, img.height + pad * 2), (0, 0, 0, 0))
    shadow = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    ImageDraw.Draw(shadow).rounded_rectangle(
        [pad + offset[0], pad + offset[1], pad + offset[0] + img.width, pad + offset[1] + img.height],
        36, fill=(23, 20, 60, opacity))
    canvas.alpha_composite(shadow.filter(ImageFilter.GaussianBlur(blur)))
    canvas.alpha_composite(img, (pad, pad))
    return canvas


def paste_center(canvas, img, center_x, top):
    canvas.alpha_composite(img, (int(center_x - img.width / 2), int(top)))


def logo(size=132, ink=(255, 255, 255)):
    tile = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(tile)
    d.rounded_rectangle([0, 0, size - 1, size - 1], int(size * 0.28), fill=ink + (255,))
    # 卡片 + 卡密短线
    pad = int(size * 0.24)
    d.rounded_rectangle([pad, int(size * 0.30), size - pad, int(size * 0.70)], int(size * 0.08),
                        outline=BRAND + (255,), width=max(3, size // 26))
    for i, frac in enumerate((0.40, 0.50, 0.60)):
        d.line([int(size * 0.34), int(size * frac), int(size * (0.66 - i * 0.06)), int(size * frac)],
               fill=BRAND + (255,), width=max(2, size // 34))
    return tile


def soft_circles(canvas, circles):
    """在独立图层上画半透明圆形再合成，避免直接盖白。"""
    layer = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    for box, alpha in circles:
        d.ellipse(box, fill=(255, 255, 255, alpha))
    canvas.alpha_composite(layer.filter(ImageFilter.GaussianBlur(60)))


def cover(shots, out):
    W, H = 1080, 1920
    canvas = gradient((W, H), (86, 74, 240), (49, 40, 160)).convert("RGBA")
    soft_circles(canvas, [([-320, -380, 520, 460], 34), ([760, 1200, 1400, 1840], 26)])
    d = ImageDraw.Draw(canvas)

    mark = logo(112)
    canvas.alpha_composite(mark, (88, 96))
    d.text((224, 96), "卡密管家", font=font(70, True), fill=(255, 255, 255))
    d.text((228, 182), "本机卡密 · 发货助手", font=font(28), fill=(224, 224, 255))

    d.text((88, 300), "选好类型，", font=font(50, True), fill=(255, 255, 255))
    d.text((88, 366), "一步取出并复制", font=font(50, True), fill=(255, 255, 255))
    d.text((88, 452), "先到期先出 · 发货文案自动套模板", font=font(28), fill=(219, 219, 255))

    ph = phone(shots["light-workbench"], 500)
    sh = with_shadow(ph, blur=26, opacity=110)
    paste_center(canvas, sh, W / 2, 480)

    pills = ["先到期先出", "一键复制发货", "深色模式"]
    widths = [int(d.textlength(t, font=font(28))) + 56 for t in pills]
    total = sum(widths) + 18 * (len(pills) - 1)
    x = (W - total) / 2
    layer = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    ld = ImageDraw.Draw(layer)
    for w in widths:
        ld.rounded_rectangle([x, 1600, x + w, 1670], 35, fill=(255, 255, 255, 235))
        x += w + 18
    canvas.alpha_composite(layer)
    x = (W - total) / 2
    for t, w in zip(pills, widths):
        d.text((x + w / 2, 1608), t, font=font(28, True), fill=BRAND_DEEP, anchor="ma")
        x += w + 18
    d.text((W / 2, 1730), "APK 直装 · 数据只存在本机 · 不联网同步卡密", font=font(24), fill=(214, 214, 250), anchor="ma")
    canvas.convert("RGB").save(out, quality=95)


def feature(shots, key, title, sub, desc, out):
    W, H = 1080, 1350
    canvas = Image.new("RGBA", (W, H), SURFACE + (255,))
    d = ImageDraw.Draw(canvas)
    d.text((72, 86), title, font=font(64, True), fill=INK)
    d.text((74, 178), sub, font=font(34), fill=MUTED)

    light = with_shadow(phone(shots[f"light-{key}"], 400), blur=22, opacity=70, offset=(0, 12))
    dark = with_shadow(phone(shots[f"dark-{key}"], 400, frame_color=(38, 41, 50)), blur=22, opacity=110,
                       offset=(0, 12))
    paste_center(canvas, light, W / 2 - 236, 258)
    paste_center(canvas, dark, W / 2 + 236, 258)

    d.text((W / 2 - 236 - 30, 1180), "浅色", font=font(26), fill=MUTED)
    d.text((W / 2 + 236 - 30, 1180), "深色", font=font(26), fill=MUTED)
    d.rounded_rectangle([72, 1218, W - 72, 1220], 1, fill=(228, 231, 236))
    d.text((72, 1248), desc, font=font(28), fill=(70, 76, 92))
    canvas.convert("RGB").save(out, quality=95)


def dark_showcase(shots, out):
    W, H = 1080, 1180
    canvas = gradient((W, H), (18, 20, 30), (9, 10, 14)).convert("RGBA")
    d = ImageDraw.Draw(canvas)
    d.text((72, 86), "深色模式", font=font(64, True), fill=(255, 255, 255))
    d.text((74, 178), "晚上躺着发卡密，不刺眼", font=font(34), fill=(150, 154, 170))
    keys = ["workbench", "inventory", "quick"]
    xs = [190, 540, 890]
    for k, x in zip(keys, xs):
        ph = with_shadow(phone(shots[f"dark-{k}"], 286, frame_color=(38, 41, 50)), blur=18, opacity=140,
                         offset=(0, 10))
        paste_center(canvas, ph, x, 250)
    d.text((72, 936), "浅色 / 深色跟随系统，标题、数字、按钮都单独调过对比度", font=font(28), fill=(150, 154, 170))
    rows = ["夜间自动切换，不刺眼", "卡密高亮、到期提醒在深色下同样清楚", "切换即时生效，无需重启"]
    y = 1000
    for r in rows:
        d.ellipse([74, y + 12, 90, y + 28], fill=(124, 116, 245))
        d.text((108, y), r, font=font(28), fill=(196, 199, 214))
        y += 58
    canvas.convert("RGB").save(out, quality=95)


def all_pages(shots, out):
    W, H = 1080, 1640
    canvas = Image.new("RGBA", (W, H), (241, 242, 247, 255))
    d = ImageDraw.Draw(canvas)
    d.text((72, 78), "五个页面，覆盖发货全流程", font=font(54, True), fill=INK)
    d.text((74, 162), "工作台 · 库存 · 快捷 · 模板 · 我的", font=font(30), fill=MUTED)
    order = ["workbench", "inventory", "quick", "template", "me"]
    layout = [(215, 228, 246), (540, 228, 246), (865, 228, 246), (355, 806, 300), (725, 806, 300)]
    for key, (x, y, w) in zip(order, layout):
        ph = with_shadow(phone(shots[f"light-{key}"], w), blur=16, opacity=60, offset=(0, 8))
        paste_center(canvas, ph, x, y)
    d.text((72, 1490), "同一套界面，发货、库存、话术、模板、记录都在一个 App 里", font=font(26), fill=(90, 96, 112))
    canvas.convert("RGB").save(out, quality=95)


def banner(shots, out):
    W, H = 1920, 1080
    canvas = gradient((W, H), (86, 74, 240), (42, 34, 150)).convert("RGBA")
    soft_circles(canvas, [([-260, -300, 620, 580], 30)])
    d = ImageDraw.Draw(canvas)
    mark = logo(112)
    canvas.alpha_composite(mark, (110, 118))
    d.text((248, 118), "卡密管家", font=font(58, True), fill=(255, 255, 255))
    d.text((110, 268), "选好类型，一步取出并复制", font=font(64, True), fill=(255, 255, 255))
    d.text((110, 356), "先到期先出 · 发货文案自动套模板 · 记录可查", font=font(30), fill=(222, 222, 255))
    ph1 = with_shadow(phone(shots["light-workbench"], 292), blur=20, opacity=90)
    ph2 = with_shadow(phone(shots["dark-workbench"], 292, frame_color=(38, 41, 50)), blur=20, opacity=120)
    canvas.alpha_composite(ph1, (1124, 148))
    canvas.alpha_composite(ph2, (1478, 268))
    rows = ["五个页面覆盖发货全流程", "先到期先出，文案自动套模板", "浅色 / 深色跟随系统"]
    y = 456
    for t in rows:
        d.ellipse([114, y + 12, 128, y + 26], fill=(190, 188, 255))
        d.text((148, y), t, font=font(30), fill=(232, 232, 255))
        y += 62
    d.text((110, 900), "Android · 本机存储 · 无需账号", font=font(28), fill=(208, 208, 250))
    canvas.convert("RGB").save(out, quality=95)


def main():
    shots_dir = sys.argv[1] if len(sys.argv) > 1 else "."
    out_dir = sys.argv[2] if len(sys.argv) > 2 else "dist/promo"
    os.makedirs(out_dir, exist_ok=True)
    shots = {f[:-4]: os.path.join(shots_dir, f) for f in os.listdir(shots_dir) if f.endswith(".png")}

    cover(shots, os.path.join(out_dir, "01-cover.png"))
    for i, (key, title, sub, desc) in enumerate(PAGES, start=2):
        feature(shots, key, title, sub, desc, os.path.join(out_dir, f"0{i}-{key}.png"))
    dark_showcase(shots, os.path.join(out_dir, "07-dark-mode.png"))
    all_pages(shots, os.path.join(out_dir, "08-all-pages.png"))
    banner(shots, os.path.join(out_dir, "09-banner.png"))
    print("done ->", out_dir)


if __name__ == "__main__":
    main()
