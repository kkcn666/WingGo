# -*- coding: utf-8 -*-
"""生成两套前端共用的本地静态占位图（无外网依赖）。"""
from pathlib import Path
import html

ROOT = Path(__file__).resolve().parents[1]
DISHES = [
    ("香煎鸡胸能量碗", "#0f766e", "#14b8a6", "鸡胸 · 糙米 · 时蔬"),
    ("牛油果三文鱼碗", "#155e75", "#22d3ee", "三文鱼 · 牛油果 · 藜麦"),
    ("黑椒牛肉卷饼", "#9a3412", "#fb923c", "黑椒牛肉 · 彩椒 · 全麦"),
    ("藤椒鸡丝卷饼", "#3f6212", "#a3e635", "藤椒鸡丝 · 生菜"),
    ("羽衣甘蓝青柠汁", "#166534", "#4ade80", "羽衣甘蓝 · 青柠 · 苹果"),
    ("厚切牛油果奶昔", "#4d7c0f", "#bef264", "牛油果 · 酸奶"),
    ("双人轻食拼盘", "#7c2d12", "#f59e0b", "双拼轻食 · 两人分享"),
    ("黑松露菌菇饭", "#44403c", "#a8a29e", "黑松露 · 菌菇 · 杂粮饭"),
    ("芝士焗红薯", "#9f1239", "#fb7185", "红薯 · 马苏里拉"),
    ("招牌卤鸡腿", "#7f1d1d", "#ef4444", "老卤慢炖"),
    ("香辣卤鸭翅", "#881337", "#fb7185", "香辣入味"),
    ("卤肉饭", "#78350f", "#facc15", "卤肉 · 米饭 · 时蔬"),
    ("酸梅汤", "#581c87", "#c084fc", "古法熬制 · 冰镇"),
    ("卤味拼盘", "#713f12", "#fbbf24", "卤味四拼"),
]
MERCHANTS = [
    ("云栈轻食", "东区店", "#0f766e", "#22d3ee", "轻食碗 · 卷饼 · 鲜榨"),
    ("巷口热卤", "西区店", "#9a3412", "#fb923c", "招牌热卤 · 卤味主食"),
]


def dish_svg(idx: int, name: str, c1: str, c2: str, sub: str) -> str:
    return f'''<svg xmlns="http://www.w3.org/2000/svg" width="640" height="420" viewBox="0 0 640 420" role="img" aria-label="{html.escape(name)} 占位图">
  <defs>
    <linearGradient id="bg" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="{c1}"/><stop offset="1" stop-color="{c2}"/></linearGradient>
    <radialGradient id="glow" cx="72%" cy="20%" r="70%"><stop offset="0" stop-color="#ffffff" stop-opacity=".38"/><stop offset="1" stop-color="#ffffff" stop-opacity="0"/></radialGradient>
  </defs>
  <rect width="640" height="420" rx="28" fill="url(#bg)"/><rect width="640" height="420" rx="28" fill="url(#glow)"/>
  <circle cx="110" cy="330" r="150" fill="#ffffff" opacity=".08"/><circle cx="560" cy="80" r="90" fill="#ffffff" opacity=".10"/>
  <g opacity=".9" transform="translate(78 86)">
    <circle cx="36" cy="78" r="52" fill="#fff" opacity=".9"/><circle cx="36" cy="78" r="36" fill="{c1}" opacity=".85"/>
    <circle cx="88" cy="78" r="52" fill="#fff" opacity=".75"/><circle cx="88" cy="78" r="36" fill="{c2}" opacity=".9"/>
    <path d="M22 152 h96" stroke="#fff" stroke-width="8" stroke-linecap="round" opacity=".7"/>
  </g>
  <text x="250" y="126" font-family="Microsoft YaHei, PingFang SC, sans-serif" font-size="22" fill="#ffffff" opacity=".82" letter-spacing="5">WINGGO · 本地占位图</text>
  <text x="248" y="190" font-family="Microsoft YaHei, PingFang SC, sans-serif" font-size="46" font-weight="700" fill="#ffffff">{html.escape(name)}</text>
  <text x="250" y="240" font-family="Microsoft YaHei, PingFang SC, sans-serif" font-size="23" fill="#ffffff" opacity=".86">{html.escape(sub)}</text>
  <g transform="translate(250 290)">
    <rect width="112" height="40" rx="20" fill="#ffffff" opacity=".2"/><text x="56" y="27" text-anchor="middle" font-family="Microsoft YaHei, sans-serif" font-size="18" fill="#fff">菜品 {idx:02d}</text>
  </g>
  <path d="M0 386 Q 160 350 320 384 T 640 372 V 420 H 0 Z" fill="#000000" opacity=".10"/>
</svg>
'''


def merchant_svg(idx: int, name: str, branch: str, c1: str, c2: str, sub: str) -> str:
    return f'''<svg xmlns="http://www.w3.org/2000/svg" width="640" height="360" viewBox="0 0 640 360" role="img" aria-label="{html.escape(name + branch)} 占位图">
  <defs><linearGradient id="bg" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="{c1}"/><stop offset="1" stop-color="{c2}"/></linearGradient></defs>
  <rect width="640" height="360" rx="30" fill="url(#bg)"/>
  <circle cx="560" cy="40" r="170" fill="#fff" opacity=".10"/><circle cx="70" cy="320" r="130" fill="#000" opacity=".08"/>
  <g transform="translate(56 76)" fill="none" stroke="#fff" stroke-width="9" stroke-linejoin="round">
    <path d="M12 54 L82 6 L152 54" opacity=".9"/><rect x="28" y="54" width="108" height="74" rx="10" fill="#fff" fill-opacity=".16"/>
    <path d="M50 128 v-38 h34 v38 M104 84 h22 v22 h-22 z" opacity=".95"/>
  </g>
  <text x="250" y="116" font-family="Microsoft YaHei, PingFang SC, sans-serif" font-size="21" fill="#fff" opacity=".82" letter-spacing="5">WINGGO · 校园无人机外卖</text>
  <text x="248" y="186" font-family="Microsoft YaHei, PingFang SC, sans-serif" font-size="54" font-weight="700" fill="#fff">{html.escape(name)}<tspan font-size="30" font-weight="400" dx="12">{html.escape(branch)}</tspan></text>
  <text x="250" y="240" font-family="Microsoft YaHei, PingFang SC, sans-serif" font-size="24" fill="#fff" opacity=".86">{html.escape(sub)}</text>
  <rect x="250" y="274" width="132" height="42" rx="21" fill="#fff" opacity=".2"/><text x="316" y="302" text-anchor="middle" font-family="Microsoft YaHei, sans-serif" font-size="18" fill="#fff">商家 {idx:02d}</text>
</svg>
'''


for front in ("winggo-pc-web", "winggo-mobile-web"):
    d = ROOT / front / "public" / "images"
    d.mkdir(parents=True, exist_ok=True)
    for i, (name, c1, c2, sub) in enumerate(DISHES, start=1):
        (d / f"dish-{i:02d}.svg").write_text(dish_svg(i, name, c1, c2, sub), encoding="utf-8")
    for i, (name, branch, c1, c2, sub) in enumerate(MERCHANTS, start=1):
        (d / f"merchant-{i:02d}.svg").write_text(merchant_svg(i, name, branch, c1, c2, sub), encoding="utf-8")
    # favicon
    (d.parent / "favicon.svg").write_text(
        '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 64 64"><rect width="64" height="64" rx="16" fill="#0f766e"/><path d="M12 34h40M32 12v40M18 20l28 28M46 20L18 48" stroke="#fff" stroke-width="4" stroke-linecap="round" opacity=".25"/><path d="M32 14l14 30-14-7-14 7z" fill="#fff"/></svg>',
        encoding="utf-8",
    )
print("placeholder images generated")
