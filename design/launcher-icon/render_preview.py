"""Render the Android vector geometry as an SVG and a browser preview (stdlib only)."""
from pathlib import Path
import subprocess
import itertools
import re
import xml.etree.ElementTree as ET

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
ANDROID = "{http://schemas.android.com/apk/res/android}"
source = ET.parse(ROOT / "app/src/main/res/drawable/ic_launcher_foreground.xml")
defs = ['<linearGradient id="bg" x1="0" y1="0" x2="1" y2="1"><stop stop-color="#315E50"/><stop offset=".5" stop-color="#224A40"/><stop offset="1" stop-color="#173D35"/></linearGradient>']
paths = []
mono = []
ids = itertools.count()
for i, path in enumerate(source.getroot().findall("path")):
    gradient = path.find(".//gradient")
    attrs = " ".join(f'{svg}="{gradient.get(ANDROID + android)}"' for svg, android in (
        ("x1", "startX"), ("y1", "startY"), ("x2", "endX"), ("y2", "endY")))
    stops = "".join(f'<stop offset="{item.get(ANDROID + "offset")}" stop-color="{item.get(ANDROID + "color")}"/>' for item in gradient)
    defs.append(f'<linearGradient id="g{i}" gradientUnits="userSpaceOnUse" {attrs}>{stops}</linearGradient>')
    geometry = path.get(ANDROID + "pathData")
    paths.append(f'<path fill="url(#g{i})" d="{geometry}"/>')
    mono.append(f'<path fill="#264B40" d="{geometry}"/>')


def svg(mask="rounded", themed=False):
    clip = '<circle cx="54" cy="54" r="36"/>' if mask == "circle" else '<rect x="18" y="18" width="72" height="72" rx="18"/>'
    background = "#D6E7D5" if themed else "url(#bg)"
    markup = ('<svg xmlns="http://www.w3.org/2000/svg" viewBox="18 18 72 72">'
            f'<defs>{"".join(defs)}<clipPath id="mask">{clip}</clipPath></defs>'
            f'<g clip-path="url(#mask)"><rect width="108" height="108" fill="{background}"/>'
            f'{"".join(mono if themed else paths)}</g></svg>')
    prefix = f"icon{next(ids)}-"
    return re.sub(r'(id="|url\(#)([\w-]+)', lambda m: m[1] + prefix + m[2], markup)


(HERE / "yanxu-icon.svg").write_text(svg(), encoding="utf-8")
scratch = ROOT / "_review/launcher-icon"
scratch.mkdir(parents=True, exist_ok=True)
cards = "".join(f'<div class="card"><div class="sample">{svg(mask, themed)}</div><p>{label}</p></div>' for mask, themed, label in (
    ("rounded", False, "圆角图标"), ("circle", False, "圆形图标"), ("rounded", True, "系统主题图标")))
small = "".join(f'<div class="small"><div style="width:{size}px;height:{size}px">{svg()}</div><span>{size}px</span></div>' for size in (64, 48, 32))
html = '''<!doctype html><meta charset="utf-8"><style>
*{box-sizing:border-box}body{margin:0;background:#F4F2EB;color:#24483D;font-family:"Microsoft YaHei",sans-serif}
main{padding:60px 76px;width:1200px}header{display:flex;justify-content:space-between;align-items:center}
h1{font-size:40px;letter-spacing:5px;margin:0}header p{font-size:17px;color:#728076;margin:12px 0 0}
.badge{font-size:12px;letter-spacing:3px;color:#798579}.cards{display:flex;gap:26px;margin-top:48px}
.card{width:332px;padding:40px 0 22px;text-align:center;border-radius:26px;background:#FCFBF7;border:1px solid #E4E5DB}
.sample{width:176px;height:176px;margin:auto}.card p{font-size:14px;margin:28px 0 0;color:#67776B}
svg{display:block;width:100%;height:100%}.sizes{display:flex;align-items:center;gap:48px;margin-top:34px;padding:24px 32px;background:#E8ECE1;border-radius:22px}
.sizes>p{margin-right:auto;font-size:14px;color:#67776B}.small{display:flex;align-items:center;gap:14px;font-size:12px;color:#67776B}
footer{margin-top:27px;font-size:13px;color:#8A9487}
</style><main><header><div><h1>研序</h1><p>把今天，学扎实。</p></div><span class="badge">LAUNCHER ICON / 2026</span></header>
<div class="cards">''' + cards + '</div><div class="sizes"><p>桌面小尺寸 · 同一矢量图形</p>' + small + '</div><footer>深松绿 · 暖白书页 · 金色折页</footer></main>'
page = scratch / "preview.html"
page.write_text(html, encoding="utf-8")
edge = Path(r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe")
subprocess.run([str(edge), "--headless", "--disable-gpu", "--hide-scrollbars", "--no-first-run",
                "--disable-extensions", "--disable-background-networking", "--force-device-scale-factor=1",
                f"--user-data-dir={scratch / 'edge-profile'}", f"--screenshot={HERE / 'preview.png'}",
                "--window-size=1200,720", page.as_uri()], check=True, timeout=45,
               stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
               creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
print(HERE / "preview.png")
standalone = scratch / "icon.html"
standalone.write_text('<!doctype html><style>html,body{margin:0;width:512px;height:512px}svg{display:block;width:512px;height:512px}</style>' + svg(), encoding="utf-8")
subprocess.run([str(edge), "--headless", "--disable-gpu", "--hide-scrollbars", "--no-first-run",
                "--force-device-scale-factor=1", f"--user-data-dir={scratch / 'edge-export-profile'}",
                f"--screenshot={HERE / 'yanxu-icon.png'}", "--window-size=512,512", standalone.as_uri()],
               check=True, timeout=45, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
               creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
print(HERE / "yanxu-icon.png")
