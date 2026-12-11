"""앱 아이콘 생성기. 원본(source.webp)에서 헬멧 쓴 캐릭터 얼굴을 잘라 적응형 아이콘 앞면을 만든다.

실행: python -I android/icon/make_icons.py   (저장소 루트에서)
결과: android/app/src/main/res/mipmap-*/ic_launcher_foreground.png, ic_launcher_monochrome.png,
      android/app/src/main/res/drawable-nodpi/widget_rider.png
      android/app/src/main/res/values/ic_launcher_background.xml
생성물이므로 PNG 를 손으로 고치지 않는다. 구도를 바꾸려면 CROP 을 고치고 다시 실행한다.
"""
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageOps

HERE = Path(__file__).resolve().parent
RES = HERE.parent / "app" / "src" / "main" / "res"
SOURCE = HERE / "source.webp"

# 원본(1536x1024)에서 헬멧 쓴 얼굴과 바이크 앞부분(탱크·헤드라이트), 바다가 함께 들어가는 정사각형.
CROP = (560, 30, 1190, 660)  # 얼굴 중심이 배지 가운데 오도록 왼쪽으로 40px 옮김
SKY = "#B9E2FD"  # 원본 하늘색 표본(300, 60)

# 적응형 아이콘: 108dp 캔버스, 런처 마스크는 가운데 72dp 안쪽을 보여 준다.
CANVAS_DP = 108
BADGE_DP = 64      # 원형 배지 지름(흰 테두리 포함). 삼성 둥근 사각형 마스크에서도 테두리가 잘리지 않는 크기
RING_DP = 2.2
DENSITIES = {"mdpi": 1.0, "hdpi": 1.5, "xhdpi": 2.0, "xxhdpi": 3.0, "xxxhdpi": 4.0}


def circle_mask(size: int, scale: int = 4) -> Image.Image:
    big = Image.new("L", (size * scale, size * scale), 0)
    ImageDraw.Draw(big).ellipse((0, 0, size * scale - 1, size * scale - 1), fill=255)
    return big.resize((size, size), Image.LANCZOS)


def foreground(px_per_dp: float, art: Image.Image) -> Image.Image:
    canvas = round(CANVAS_DP * px_per_dp)
    badge = round(BADGE_DP * px_per_dp)
    ring = max(1, round(RING_DP * px_per_dp))
    out = Image.new("RGBA", (canvas, canvas), (0, 0, 0, 0))

    # 은은한 그림자
    shadow = Image.new("RGBA", (canvas, canvas), (0, 0, 0, 0))
    off = (canvas - badge) // 2
    ImageDraw.Draw(shadow).ellipse((off, off + ring, off + badge, off + badge + ring), fill=(20, 40, 60, 70))
    out.alpha_composite(shadow.filter(ImageFilter.GaussianBlur(ring * 1.5)))

    # 흰 테두리
    white = Image.new("RGBA", (badge, badge), (255, 255, 255, 255))
    out.paste(white, (off, off), circle_mask(badge))

    # 캐릭터
    inner = badge - ring * 2
    pic = art.resize((inner, inner), Image.LANCZOS).convert("RGBA")
    out.paste(pic, (off + ring, off + ring), circle_mask(inner))
    return out


def monochrome(fg: Image.Image) -> Image.Image:
    """테마 아이콘(Android 13+)용 단색 층: 배지 모양만 남긴다."""
    alpha = fg.getchannel("A")
    gray = ImageOps.grayscale(fg.convert("RGB"))
    # 밝은 얼굴은 진하게, 어두운 헬멧 테두리는 옅게 보이도록 뒤집어 알파에 곱한다
    shade = ImageOps.autocontrast(ImageOps.invert(gray))
    mono = Image.new("RGBA", fg.size, (255, 255, 255, 0))
    mono.putalpha(Image.composite(shade, Image.new("L", fg.size, 0), alpha))
    return mono


RIDER = HERE / "rider-cutout.webp"  # 배경을 지운 라이더 그림(사용자 제공)
RIDER_HEIGHT_PX = 300  # 위젯에 약 72dp 로 그린다(xxxhdpi 4배 ≈ 288px)


def widget_rider() -> None:
    """위젯 오른쪽 아래에 올릴 라이더 그림: 투명 여백을 잘라 내고 높이를 줄인다."""
    im = Image.open(RIDER).convert("RGBA")
    im = im.crop(im.getchannel("A").getbbox())
    w = round(im.size[0] * RIDER_HEIGHT_PX / im.size[1])
    out = RES / "drawable-nodpi"
    out.mkdir(parents=True, exist_ok=True)
    im.resize((w, RIDER_HEIGHT_PX), Image.LANCZOS).save(out / "widget_rider.png", optimize=True)


def main() -> None:
    widget_rider()
    art = Image.open(SOURCE).convert("RGB").crop(CROP)
    for name, scale in DENSITIES.items():
        d = RES / f"mipmap-{name}"
        d.mkdir(parents=True, exist_ok=True)
        fg = foreground(scale, art)
        fg.save(d / "ic_launcher_foreground.png", optimize=True)
        monochrome(fg).save(d / "ic_launcher_monochrome.png", optimize=True)
    (RES / "values").mkdir(parents=True, exist_ok=True)
    (RES / "values" / "ic_launcher_background.xml").write_text(
        '<?xml version="1.0" encoding="utf-8"?>\n<!-- 생성물: android/icon/make_icons.py -->\n'
        f'<resources>\n    <color name="ic_launcher_background">{SKY}</color>\n</resources>\n',
        encoding="utf-8",
    )
    # 확인용 미리보기(저장소 밖으로 내보내지 않음): 원형·둥근 사각형 마스크
    prev = foreground(4.0, art)
    bg = Image.new("RGBA", prev.size, SKY)
    bg.alpha_composite(prev)
    s = prev.size[0]
    v0, v1 = round(s * 18 / 108), round(s * 90 / 108)  # 가운데 72dp
    view = bg.crop((v0, v0, v1, v1))
    m = Image.new("L", view.size, 0)
    ImageDraw.Draw(m).rounded_rectangle((0, 0, view.size[0] - 1, view.size[1] - 1), radius=view.size[0] // 4, fill=255)
    sheet = Image.new("RGBA", (view.size[0] * 2 + 40, view.size[1] + 20), (40, 44, 52, 255))
    sheet.paste(view, (10, 10), circle_mask(view.size[0]))
    sheet.paste(view, (view.size[0] + 30, 10), m)
    sheet.save(HERE / "preview.png")
    print("ok", RES)


if __name__ == "__main__":
    main()
