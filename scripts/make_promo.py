"""卡密管家 · 宣传图组生成器（方案 A · 极简墨岩白 v2.1.16）

用法：python scripts/make_promo.py <截图目录> <输出目录>
截图命名：light-workbench.png / dark-workbench.png（workbench/inventory/quick/template/me）
"""
import os
import sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont

# 方案 A · 极简墨岩白配色
BRAND = (10, 102, 255)          # #0A66FF 清蓝数据强调
BRAND_DARK_MODE = (94, 160, 255) # #5EA0FF 深色模式清蓝
OBSIDIAN = (20, 23, 31)         # #14171F 深墨黑主色
OBSIDIAN_DEEP = (11, 14, 22)    # #0B0E16 深曜石底
INK = (17, 20, 27)              # #11141B 主文字
MUTED = (102, 112, 133)         # #667085 次文字
SURFACE = (244, 245, 247)       # #F4F5F7 冷灰底
OUTLINE = (230, 232, 238)       # #E6E8EE 描边
DARK_CARD = (21, 25, 34)        # #151922 深色卡片

FONT_BOLD = "C:/Windows/Fonts/msyhbd.ttc"
FONT_REG = "C:/Windows/Fonts/msyh.ttc"

PAGES = [
    ("workbench", "工作台", "打开就是本次发货", "自动选卡 · 一键发货并复制 · 误发可随时撤回放回库存"),
    ("inventory", "库存", "按类型看库存，状态一目了然", "待取出 / 发送中 / 已发货 / 已过期，支持筛选与批量管理"),
    ("quick", "快捷内容", "常发的话术和图片，点一下就好", "整卡点击直接复制，支持置顶与图片文字识别"),
    ("template", "模板", "发货文案统一维护", "通用模板 + 类型逐字段独立设置，改一次全类型生效"),
    ("me", "我的", "数据都在这台手机上", "发货记录随时可查可撤回，支持本地备份导出与恢复"),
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


def phone(path, width, crop_top=88, border=6, frame_color=(226, 229, 236)):
    """把手机截图裁掉状态栏、加圆角边框，返回 RGBA。"""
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


def with_shadow(img, blur=28, opacity=85, offset=(0, 18)):
    pad = blur * 2
    canvas = Image.new("RGBA", (img.width + pad * 2, img.height + pad * 2), (0, 0, 0, 0))
    shadow = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    ImageDraw.Draw(shadow).rounded_rectangle(
        [pad + offset[0], pad + offset[1], pad + offset[0] + img.width, pad + offset[1] + img.height],
        36, fill=(10, 14, 24, opacity))
    canvas.alpha_composite(shadow.filter(ImageFilter.GaussianBlur(blur)))
    canvas.alpha_composite(img, (pad, pad))
    return canvas


def paste_center(canvas, img, center_x, top):
    canvas.alpha_composite(img, (int(center_x - img.width / 2), int(top)))


def logo(size=132, ink=(255, 255, 255), accent=BRAND):
    tile = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(tile)
    d.rounded_rectangle([0, 0, size - 1, size - 1], int(size * 0.28), fill=ink + (255,))
    pad = int(size * 0.23)
    d.rounded_rectangle([pad, int(size * 0.30), size - pad, int(size * 0.70)], int(size * 0.08),
                        outline=OBSIDIAN + (255,), width=max(3, size // 26))
    for i, frac in enumerate((0.40, 0.50, 0.60)):
        line_color = accent if i == 0 else OBSIDIAN
        d.line([int(size * 0.34), int(size * frac), int(size * (0.66 - i * 0.06)), int(size * frac)],
               fill=line_color + (255,), width=max(2, size // 34))
    return tile


def soft_glows(canvas, glows):
    """在独立图层上画柔和光晕再合成。"""
    layer = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    for box, color in glows:
        d.ellipse(box, fill=color)
    canvas.alpha_composite(layer.filter(ImageFilter.GaussianBlur(90)))


def cover(shots, out):
    W, H = 1080, 1920
    canvas = gradient((W, H), (22, 26, 36), (11, 13, 19)).convert("RGBA")
    soft_glows(canvas, [
        ([-260, -280, 620, 600], (10, 102, 255, 58)),
        ([640, 1180, 1440, 1980], (94, 160, 255, 36)),
    ])
    d = ImageDraw.Draw(canvas)

    mark = logo(112)
    canvas.alpha_composite(mark, (88, 96))
    d.text((224, 96), "卡密管家", font=font(70, True), fill=(255, 255, 255))
    d.text((228, 182), "极简墨岩白 · 本机离线卡密发货助手", font=font(28), fill=(166, 178, 200))

    d.text((88, 300), "选好类型，", font=font(50, True), fill=(255, 255, 255))
    d.text((88, 366), "一键发货并复制", font=font(50, True), fill=(255, 255, 255))
    d.text((88, 452), "先到期先出 · 一步直发可撤回 · 文案自动套模板", font=font(28), fill=(180, 198, 228))

    ph = phone(shots["light-workbench"], 500, frame_color=(232, 236, 242))
    sh = with_shadow(ph, blur=30, opacity=140)
    paste_center(canvas, sh, W / 2, 480)

    pills = ["先到期先出", "一步直发可撤回", "纯本地离线"]
    widths = [int(d.textlength(t, font=font(28))) + 56 for t in pills]
    total = sum(widths) + 18 * (len(pills) - 1)
    x = (W - total) / 2
    layer = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    ld = ImageDraw.Draw(layer)
    for w in widths:
        ld.rounded_rectangle([x, 1600, x + w, 1670], 35, fill=(255, 255, 255, 240))
        x += w + 18
    canvas.alpha_composite(layer)
    x = (W - total) / 2
    for t, w in zip(pills, widths):
        d.text((x + w / 2, 1608), t, font=font(28, True), fill=OBSIDIAN, anchor="ma")
        x += w + 18
    d.text((W / 2, 1730), "Android APK 直装 · 数据只存在本机 · 不联网无账号", font=font(24), fill=(154, 164, 184), anchor="ma")
    canvas.convert("RGB").save(out, quality=95)


def feature(shots, key, title, sub, desc, out):
    W, H = 1080, 1350
    canvas = Image.new("RGBA", (W, H), SURFACE + (255,))
    d = ImageDraw.Draw(canvas)
    d.rounded_rectangle([72, 92, 82, 152], 5, fill=BRAND + (255,))
    d.text((104, 84), title, font=font(64, True), fill=INK)
    d.text((74, 178), sub, font=font(34), fill=MUTED)

    light = with_shadow(phone(shots[f"light-{key}"], 400, frame_color=(226, 230, 238)), blur=22, opacity=60, offset=(0, 12))
    dark = with_shadow(phone(shots[f"dark-{key}"], 400, frame_color=(36, 42, 56)), blur=22, opacity=105, offset=(0, 12))
    paste_center(canvas, light, W / 2 - 236, 258)
    paste_center(canvas, dark, W / 2 + 236, 258)

    d.text((W / 2 - 236, 1182), "浅色 · 极简墨岩白", font=font(24), fill=MUTED, anchor="ma")
    d.text((W / 2 + 236, 1182), "深色 · 曜石黑", font=font(24), fill=MUTED, anchor="ma")
    d.rounded_rectangle([72, 1222, W - 72, 1224], 1, fill=OUTLINE + (255,))
    d.text((72, 1252), desc, font=font(28), fill=(52, 60, 76))
    canvas.convert("RGB").save(out, quality=95)


def dark_showcase(shots, out):
    W, H = 1080, 1180
    canvas = gradient((W, H), (20, 24, 34), (11, 13, 18)).convert("RGBA")
    soft_glows(canvas, [([620, -180, 1280, 480], (10, 102, 255, 42))])
    d = ImageDraw.Draw(canvas)
    d.text((72, 86), "深色模式", font=font(64, True), fill=(243, 245, 248))
    d.text((74, 178), "曜石底 + 冰白主按钮，夜间发卡不刺眼", font=font(34), fill=(148, 158, 176))
    keys = ["workbench", "inventory", "quick"]
    xs = [190, 540, 890]
    for k, x in zip(keys, xs):
        ph = with_shadow(phone(shots[f"dark-{k}"], 286, frame_color=(36, 42, 56)), blur=20, opacity=150, offset=(0, 10))
        paste_center(canvas, ph, x, 250)
    d.text((72, 936), "浅色 / 深色跟随系统，碳灰卡片与清蓝数据强调层次分明", font=font(28), fill=(148, 158, 176))
    rows = ["深曜石底配冰白主行动按钮，高对比不刺眼", "卡密高亮、到期提醒与状态标签在深色下同样清楚", "切换即时生效，五页配色全面统一"]
    y = 1000
    for r in rows:
        d.ellipse([74, y + 12, 90, y + 28], fill=BRAND_DARK_MODE + (255,))
        d.text((108, y), r, font=font(28), fill=(214, 220, 232))
        y += 58
    canvas.convert("RGB").save(out, quality=95)


def all_pages(shots, out):
    W, H = 1080, 1640
    canvas = Image.new("RGBA", (W, H), SURFACE + (255,))
    d = ImageDraw.Draw(canvas)
    d.text((72, 78), "五个页面，覆盖发货全流程", font=font(54, True), fill=INK)
    d.text((74, 162), "工作台 · 库存 · 快捷 · 模板 · 我的（v2.1.16 极简墨岩白）", font=font(28), fill=MUTED)
    order = ["workbench", "inventory", "quick", "template", "me"]
    layout = [(215, 228, 246), (540, 228, 246), (865, 228, 246), (355, 806, 300), (725, 806, 300)]
    for key, (x, y, w) in zip(order, layout):
        ph = with_shadow(phone(shots[f"light-{key}"], w, frame_color=(226, 230, 238)), blur=16, opacity=55, offset=(0, 8))
        paste_center(canvas, ph, x, y)
    d.text((72, 1490), "同一套极简界面，发货、库存、话术、模板、记录都在一个离线 App 里", font=font(26), fill=(80, 88, 104))
    canvas.convert("RGB").save(out, quality=95)


def banner(shots, out):
    W, H = 1920, 1080
    canvas = gradient((W, H), (22, 26, 36), (11, 13, 19)).convert("RGBA")
    soft_glows(canvas, [
        ([-220, -260, 680, 640], (10, 102, 255, 62)),
        ([1200, 560, 2060, 1320], (94, 160, 255, 38)),
    ])
    d = ImageDraw.Draw(canvas)
    mark = logo(108)
    canvas.alpha_composite(mark, (110, 114))
    d.text((244, 114), "卡密管家", font=font(58, True), fill=(255, 255, 255))
    d.text((246, 188), "v2.1.16 · 极简墨岩白", font=font(26), fill=(154, 174, 210))

    d.text((110, 280), "选好类型，一键发货并复制", font=font(62, True), fill=(255, 255, 255))
    d.text((110, 368), "先到期先出 · 一步直发可撤回 · 发货文案自动套模板", font=font(30), fill=(182, 196, 222))

    ph1 = with_shadow(phone(shots["light-workbench"], 292, frame_color=(232, 236, 242)), blur=24, opacity=120)
    ph2 = with_shadow(phone(shots["dark-workbench"], 292, frame_color=(36, 42, 56)), blur=24, opacity=150)
    canvas.alpha_composite(ph1, (1120, 136))
    canvas.alpha_composite(ph2, (1476, 256))

    rows = [
        "单次确认一步直发，误发随时撤回放回库存",
        "五个页面覆盖发货、库存、快捷话术、模板与记录",
        "浅色墨岩白 / 深色曜石黑，跟随系统自动切换",
    ]
    y = 472
    for t in rows:
        d.ellipse([114, y + 12, 128, y + 26], fill=BRAND_DARK_MODE + (255,))
        d.text((148, y), t, font=font(30), fill=(224, 230, 242))
        y += 66
    d.text((110, 910), "Android 纯本地离线 · 无需账号 · 不联网同步卡密", font=font(28), fill=(148, 158, 176))
    canvas.convert("RGB").save(out, quality=95)


def main():
    shots_dir = sys.argv[1] if len(sys.argv) > 1 else "."
    out_dir = sys.argv[2] if len(sys.argv) > 2 else "docs/promo"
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
