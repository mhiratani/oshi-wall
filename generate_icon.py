"""
Android アイコン生成スクリプト
1. 背景色を自動検出して透過処理
2. コンテンツ部分をトリミング
3. Adaptive Icon 用 foreground (108dp 規格) を生成
4. 各 mipmap サイズの ic_launcher.png / ic_launcher_round.png を生成
"""

from PIL import Image, ImageDraw
import os
import numpy as np

SRC = "a4973b8b-9e29-48de-82b2-1bdc697efe30.png"

# Android mipmap サイズ定義 (px)
MIPMAP_SIZES = {
    "mipmap-mdpi":    48,
    "mipmap-hdpi":    72,
    "mipmap-xhdpi":   96,
    "mipmap-xxhdpi":  144,
    "mipmap-xxxhdpi": 192,
}

# Adaptive icon foreground サイズ (108dp @ xxxhdpi = 432px)
FOREGROUND_SIZE = 432
# safe zone は中央 72/108 = 66.7%
SAFE_ZONE_RATIO = 72 / 108

def remove_background(img: Image.Image, tolerance: int = 30) -> Image.Image:
    """
    四隅のピクセルから背景色を推定し、近似色を透過にする。
    """
    img = img.convert("RGBA")
    data = np.array(img, dtype=np.int32)

    # 四隅のサンプリング (5x5 領域の平均)
    corners = [
        data[:5,   :5,   :3],
        data[:5,   -5:,  :3],
        data[-5:,  :5,   :3],
        data[-5:,  -5:,  :3],
    ]
    bg_color = np.mean([c.mean(axis=(0,1)) for c in corners], axis=0).astype(np.int32)
    print(f"  検出された背景色 (RGB): {bg_color}")

    r, g, b, a = data[:,:,0], data[:,:,1], data[:,:,2], data[:,:,3]
    bg_r, bg_g, bg_b = bg_color

    # 背景色との距離
    dist = np.sqrt(
        (r.astype(np.float32) - bg_r)**2 +
        (g.astype(np.float32) - bg_g)**2 +
        (b.astype(np.float32) - bg_b)**2
    )

    # 背景マスク
    mask = dist < tolerance
    data[:,:,3] = np.where(mask, 0, 255)

    return Image.fromarray(data.astype(np.uint8), "RGBA")


def auto_crop(img: Image.Image, padding_ratio: float = 0.05) -> Image.Image:
    """
    透明でない領域を検出してトリミング（余白付き）。
    """
    bbox = img.getbbox()
    if bbox is None:
        return img
    x0, y0, x1, y1 = bbox
    w, h = x1 - x0, y1 - y0
    pad = int(max(w, h) * padding_ratio)
    x0 = max(0, x0 - pad)
    y0 = max(0, y0 - pad)
    x1 = min(img.width, x1 + pad)
    y1 = min(img.height, y1 + pad)
    cropped = img.crop((x0, y0, x1, y1))

    # 正方形にする
    side = max(cropped.width, cropped.height)
    square = Image.new("RGBA", (side, side), (0, 0, 0, 0))
    ox = (side - cropped.width) // 2
    oy = (side - cropped.height) // 2
    square.paste(cropped, (ox, oy))
    return square


def make_foreground(icon: Image.Image, size: int = FOREGROUND_SIZE) -> Image.Image:
    """
    Adaptive icon foreground 用画像を生成。
    コンテンツは safe zone 内に収める。
    """
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    safe_px = int(size * SAFE_ZONE_RATIO)
    icon_resized = icon.resize((safe_px, safe_px), Image.LANCZOS)
    offset = (size - safe_px) // 2
    canvas.paste(icon_resized, (offset, offset), icon_resized)
    return canvas


def make_round(icon: Image.Image, size: int) -> Image.Image:
    """
    円形マスクを適用したアイコンを生成。
    """
    resized = icon.resize((size, size), Image.LANCZOS)
    mask = Image.new("L", (size, size), 0)
    draw = ImageDraw.Draw(mask)
    draw.ellipse((0, 0, size-1, size-1), fill=255)
    result = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    result.paste(resized, (0, 0), mask)
    return result


def save_png(img: Image.Image, path: str):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path, "PNG", optimize=True)
    print(f"  保存: {path}  ({img.size[0]}x{img.size[1]})")


def main():
    base_res = "app/src/main/res"

    print("=== 1. 元画像読み込み ===")
    src = Image.open(SRC)
    print(f"  サイズ: {src.size}, モード: {src.mode}")

    print("\n=== 2. 背景透過処理 ===")
    transparent = remove_background(src, tolerance=35)

    print("\n=== 3. オートクロップ（正方形化）===")
    icon = auto_crop(transparent, padding_ratio=0.04)
    print(f"  クロップ後サイズ: {icon.size}")

    # 中間ファイルを保存（確認用）
    icon.save("icon_processed.png", "PNG")
    print("  中間ファイル保存: icon_processed.png")

    print("\n=== 4. Adaptive icon foreground 生成 ===")
    foreground = make_foreground(icon, FOREGROUND_SIZE)
    save_png(foreground, f"{base_res}/drawable/ic_launcher_foreground.png")

    print("\n=== 5. 各 mipmap サイズ生成 ===")
    for folder, size in MIPMAP_SIZES.items():
        # 通常アイコン（正方形・白背景合成）
        bg = Image.new("RGBA", (size, size), (255, 255, 255, 255))
        icon_resized = icon.resize((size, size), Image.LANCZOS)
        bg.paste(icon_resized, (0, 0), icon_resized)
        save_png(bg.convert("RGB").convert("RGBA"),
                 f"{base_res}/{folder}/ic_launcher.png")

        # ラウンドアイコン
        round_icon = make_round(icon_resized, size)
        save_png(round_icon,
                 f"{base_res}/{folder}/ic_launcher_round.png")

    print("\n✅ 完了！")


if __name__ == "__main__":
    main()
