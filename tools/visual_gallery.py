"""Build a review index from real framebuffers and device captures, never mockups."""
from pathlib import Path
from html import escape
from PIL import Image, ImageDraw, ImageFont
import json

root = Path(__file__).resolve().parents[1] / 'build' / 'visual-qa'
font_path = Path('C:/Windows/Fonts/segoeui.ttf')
font = ImageFont.truetype(str(font_path), 16)
groups = {}
motion = root / 'chart-motion'
manifest = motion / 'frames.json'
if manifest.exists():
    metadata = json.loads(manifest.read_text(encoding='utf-8'))
    frames = [motion / frame['file'] for frame in metadata['frames']]
    if frames and all(path.exists() for path in frames):
        # Encode only actual captured frames. A shared palette avoids palette
        # flicker; no frames are painted, interpolated, or composited here.
        samples = [Image.open(frames[index]).convert('RGB') for index in
                   range(0, len(frames), max(1, len(frames) // 6))]
        palette_source = Image.new('RGB', (400, 270 * len(samples)))
        for index, image in enumerate(samples):
            palette_source.paste(image.resize((400, 270)), (0, 270 * index))
            image.close()
        palette = palette_source.quantize(colors=256)
        encoded = []
        for path in frames:
            with Image.open(path) as image:
                encoded.append(image.convert('RGB').quantize(palette=palette, dither=Image.Dither.NONE))
        # GIF delays have 10ms precision: 30,30,40ms retains the 30fps average.
        durations = [round((i + 1) * 100 / metadata['fps']) * 10
                     - round(i * 100 / metadata['fps']) * 10 for i in range(len(encoded))]
        encoded[0].save(motion / 'chart-motion.gif', save_all=True, append_images=encoded[1:],
                        duration=durations, loop=0, disposal=2, optimize=False)
        for image in encoded:
            image.close()
        palette.close()
        palette_source.close()
for path in sorted(root.rglob('*.png')):
    if path.name.startswith('contact-') or path.stem.endswith('-contact'):
        continue
    if path.stem.endswith('-FAILED'):
        continue  # Preserve failed diagnostics without presenting them as accepted captures.
    relative = path.relative_to(root)
    if 'fixtures' in relative.parts:
        continue  # Generated input assets are not framebuffer captures.
    if relative.parts[:2] == ('chart-motion', 'frames'):
        continue  # Continuous frames have their own player/index, below.
    group = relative.parent.as_posix() if len(relative.parts) > 1 else 'other'
    groups.setdefault(group, []).append(path)

for group, paths in groups.items():
    cols, tw, th = 3, 480, 350
    for offset in range(0, len(paths), 12):
        page = paths[offset:offset+12]
        sheet = Image.new('RGB', (cols*tw, ((len(page)+cols-1)//cols)*th), '#e8ebf0')
        draw = ImageDraw.Draw(sheet)
        for i, path in enumerate(page):
            x, y = (i%cols)*tw, (i//cols)*th
            image = Image.open(path).convert('RGB')
            image.thumbnail((tw-12, th-38), Image.Resampling.LANCZOS)
            sheet.paste(image, (x+(tw-image.width)//2, y+6))
            draw.text((x+10, y+th-27), path.stem, font=font, fill='#1f2937')
        sheet.save(root / f'contact-{group.replace("/", "-")}-{offset//12+1:02d}.jpg', quality=93)

sections = []
for group, paths in groups.items():
    cards = []
    for path in paths:
        rel = path.relative_to(root).as_posix()
        label = rel.removesuffix('.png')
        cards.append(f'<a class="shot" href="{escape(rel)}" target="_blank"><img loading="lazy" src="{escape(rel)}"><span>{escape(label)}</span></a>')
    sections.append(f'<section><h2>{escape(group)} · {len(paths)} captures</h2><div class="grid">{"".join(cards)}</div></section>')
html = '''<!doctype html><html lang="zh-CN"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>GdxUI — 实际 GL 截图验收</title><style>
*{box-sizing:border-box}body{margin:0;background:#f3f5f9;color:#202633;font:15px/1.6 system-ui,sans-serif}header,main{max-width:1660px;margin:auto;padding:28px}header{padding-bottom:0}h1{font-size:28px;margin:0 0 8px}p{color:#667085;margin:0 0 18px}input{width:min(560px,100%);padding:12px 16px;border:1px solid #d4dae4;border-radius:9px;font:inherit}h2{font-size:20px;margin:26px 0 14px}.grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(390px,1fr));gap:20px}.shot{display:block;border:1px solid #dce1ea;border-radius:10px;overflow:hidden;background:white;color:inherit;text-decoration:none;box-shadow:0 3px 12px #12203308}.shot img{width:100%;height:auto;display:block}.shot span{display:block;padding:12px 16px;font-size:13px}.shot:hover{border-color:#7357e8}.shot.hidden{display:none}@media(max-width:500px){.grid{grid-template-columns:1fr}main,header{padding:18px}}</style>
<header><h1>GdxUI · 实际渲染截图</h1><p>图片来自实际应用：桌面 OpenGL framebuffer、android-ui-performance 目录下的 Android EGL framebuffer，或 mobile-android 目录下的 Android 系统截图。点击图片查看原始分辨率。mobile-input 是桌面 GL 安全区几何回归；具体设备、输入法和验证范围见对应报告。失败诊断截图不计入验收。</p><input id="filter" placeholder="筛选：chart / color / native / markdown / vector / mobile…"></header><main>'''
if (motion / 'chart-motion.gif').exists():
    html += '<section><h2>图表真实动画 · 120 帧 / 4 秒</h2><p>入场、数据更新、点击图例、悬停反馈。每一帧均来自 GL；<a href="chart-motion/index.html">查看原始帧与断言</a>。</p><img style="max-width:800px;width:100%;height:auto" src="chart-motion/chart-motion.gif"></section>'
html += ''.join(sections)
reports = sorted(root.rglob('*-report.txt'))
if reports:
    html += '<section><h2>Interaction and renderer reports</h2><ul>'
    for report in reports:
        rel = report.relative_to(root).as_posix()
        html += f'<li><a href="{escape(rel)}">{escape(rel)}</a></li>'
    html += '</ul></section>'
html += '''</main><script>document.querySelector('#filter').addEventListener('input',e=>{const q=e.target.value.toLowerCase();document.querySelectorAll('.shot').forEach(a=>a.classList.toggle('hidden',!a.textContent.toLowerCase().includes(q)))})</script></html>'''
(root / 'index.html').write_text(html, encoding='utf-8')
print(f'{sum(map(len,groups.values()))} captures indexed in {root / "index.html"}')
if manifest.exists():
    print(f'{len(frames)} native motion frames encoded in {motion / "chart-motion.gif"}')
