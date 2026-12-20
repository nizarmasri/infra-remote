#!/usr/bin/env python3
"""Infra launcher icon: the "sent dot".

A lowercase-i made of a warm-white stem (the remote) and a vermilion dot (the infrared signal)
that has left the stem, up and to the right. Same colours as the app: graphite body, warm-white
ink, one vermilion signal.

Writes into icon/:
  infra-icon.svg               master, 108x108 grid, full-bleed background (unmasked)
  infra-mark.svg               mark only, transparent (for in-app use / docs)
  ic_launcher_background.xml   adaptive layer (VectorDrawable 108dp)
  ic_launcher_foreground.xml   adaptive layer (VectorDrawable 108dp), artwork inside the 66dp safe zone
  ic_launcher_monochrome.xml   themed-icon layer (single colour, alpha only)
  ic_launcher.xml              <adaptive-icon> for res/mipmap-anydpi-v26/
  previews.html                rendered by tools/render_icon.sh
"""
import math, os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, 'icon')
BG, INK, SIGNAL = '#161618', '#F3F2EE', '#FF4D1F'

# ---- geometry, designed around the icon centre (54,54), then fitted to the safe zone ----
STEM_W, STEM_H = 19.0, 38.0          # stem is a stadium (the remote)
DOT_R = 8.0                           # the signal: smaller than the stem so it never reads as a head
DOT_OFFSET = (26.0, -26.0)           # dot centre relative to the stem's top cap centre: 45 deg up-right, 'sent'
SAFE_R = 28.0                         # artwork fits a 56dp circle (inside the 66dp safe zone) for breathing room

def layout():
    # raw coordinates with stem top-cap centre at origin
    cap = (0.0, 0.0)
    stem_bottom_cap = (0.0, STEM_H - STEM_W)
    dot = DOT_OFFSET
    # optical centring: bbox centre, nudged 1.2dp right because the stem carries most of the mass
    xs = [-STEM_W / 2, STEM_W / 2, dot[0] - DOT_R, dot[0] + DOT_R]
    ys = [-STEM_W / 2, STEM_H - STEM_W / 2, dot[1] - DOT_R, dot[1] + DOT_R]
    cx = (min(xs) + max(xs)) / 2 - 1.2
    cy = (min(ys) + max(ys)) / 2
    circles = [(cap, STEM_W / 2), (stem_bottom_cap, STEM_W / 2), (dot, DOT_R)]
    reach = max(math.hypot(c[0] - cx, c[1] - cy) + r for c, r in circles)
    s = min(1.0, SAFE_R / reach)
    def T(p):
        return (54 + (p[0] - cx) * s, 54 + (p[1] - cy) * s)
    top = T(cap); bot = T(stem_bottom_cap); d = T(dot)
    sw = STEM_W * s; dr = DOT_R * s
    stem = (top[0] - sw / 2, top[1] - sw / 2, sw, (bot[1] - top[1]) + sw)
    return stem, d, dr, s

def f(n):
    return ('%.2f' % n).rstrip('0').rstrip('.')

def stem_path(x, y, w, h):
    r = w / 2
    return (f"M{f(x + r)},{f(y)} A{f(r)},{f(r)} 0 0 1 {f(x + w)},{f(y + r)} L{f(x + w)},{f(y + h - r)} "
            f"A{f(r)},{f(r)} 0 0 1 {f(x)},{f(y + h - r)} L{f(x)},{f(y + r)} A{f(r)},{f(r)} 0 0 1 {f(x + r)},{f(y)} Z")

def dot_path(c, r):
    return (f"M{f(c[0] - r)},{f(c[1])} A{f(r)},{f(r)} 0 1 0 {f(c[0] + r)},{f(c[1])} "
            f"A{f(r)},{f(r)} 0 1 0 {f(c[0] - r)},{f(c[1])} Z")

def vd(paths):
    body = '\n'.join(f'    <path\n        android:fillColor="{col}"\n        android:pathData="{d}" />' for col, d in paths)
    return ('<?xml version="1.0" encoding="utf-8"?>\n'
            '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            '    android:width="108dp"\n    android:height="108dp"\n'
            '    android:viewportWidth="108"\n    android:viewportHeight="108">\n' + body + '\n</vector>\n')

def main():
    stem, dot, dr, s = layout()
    sp, dp = stem_path(*stem), dot_path(dot, dr)
    os.makedirs(OUT, exist_ok=True)
    open(os.path.join(OUT, 'infra-icon.svg'), 'w').write(
        f'<svg xmlns="http://www.w3.org/2000/svg" width="108" height="108" viewBox="0 0 108 108">\n'
        f'  <!-- Infra launcher icon master. 108 grid; safe zone = circle r33 at (54,54). -->\n'
        f'  <rect width="108" height="108" fill="{BG}"/>\n  <path d="{sp}" fill="{INK}"/>\n  <path d="{dp}" fill="{SIGNAL}"/>\n</svg>\n')
    mx0, my0 = min(stem[0], dot[0] - dr), min(stem[1], dot[1] - dr)
    mx1, my1 = max(stem[0] + stem[2], dot[0] + dr), max(stem[1] + stem[3], dot[1] + dr)
    open(os.path.join(OUT, 'infra-mark.svg'), 'w').write(
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{f(mx0)} {f(my0)} {f(mx1 - mx0)} {f(my1 - my0)}">\n'
        f'  <path d="{sp}" fill="{INK}"/>\n  <path d="{dp}" fill="{SIGNAL}"/>\n</svg>\n')
    open(os.path.join(OUT, 'ic_launcher_background.xml'), 'w').write(vd([('#FF161618', 'M0,0h108v108h-108z')]))
    open(os.path.join(OUT, 'ic_launcher_foreground.xml'), 'w').write(vd([('#FFF3F2EE', sp), ('#FFFF4D1F', dp)]))
    open(os.path.join(OUT, 'ic_launcher_monochrome.xml'), 'w').write(vd([('#FFFFFFFF', sp), ('#FFFFFFFF', dp)]))
    open(os.path.join(OUT, 'ic_launcher.xml'), 'w').write(
        '<?xml version="1.0" encoding="utf-8"?>\n<!-- res/mipmap-anydpi-v26/ic_launcher.xml (also use as ic_launcher_round.xml) -->\n'
        '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
        '    <background android:drawable="@drawable/ic_launcher_background" />\n'
        '    <foreground android:drawable="@drawable/ic_launcher_foreground" />\n'
        '    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />\n</adaptive-icon>\n')
    # previews page
    def svg(size, mask, bg=BG, ink=INK, sig=SIGNAL, extra=''):
        clips = {'circle': '<circle cx="54" cy="54" r="54"/>',
                 'squircle': '<path d="M54 0C9.7 0 0 9.7 0 54s9.7 54 54 54 54-9.7 54-54S98.3 0 54 0z"/>',
                 'square': '<rect width="108" height="108"/>',
                 'rounded': '<rect x="0" y="0" width="108" height="108" rx="24"/>'}
        # launchers show the inner 72dp of the 108dp layers: crop viewBox to 18..90
        vb = '0 0 108 108' if mask == 'square' else '18 18 72 72'
        clip = clips.get(mask, '')
        if mask == 'circle': clip = '<circle cx="54" cy="54" r="36"/>'
        if mask == 'squircle':
            clip = '<path d="M54 18C27 18 18 27 18 54s9 36 36 36 36-9 36-36-9-36-36-36z"/>'
        if mask == 'rounded':
            clip = '<rect x="18" y="18" width="72" height="72" rx="16"/>'
        if mask == 'inner':   # Play Store: full-bleed square of what the launcher shows; Play rounds it
            clip = '<rect x="18" y="18" width="72" height="72"/>'
        uid = f'{mask}{size}{abs(hash(bg + ink + sig + extra)) % 99999}'
        return (f'<svg width="{size}" height="{size}" viewBox="{vb}"><defs><clipPath id="c{uid}">{clip}</clipPath></defs>'
                f'<g clip-path="url(#c{uid})"><rect width="108" height="108" fill="{bg}"/>{extra}'
                f'<path d="{sp}" fill="{ink}"/><path d="{dp}" fill="{sig}"/></g></svg>')
    safe = '<circle cx="54" cy="54" r="33" fill="none" stroke="#33AAFF" stroke-width="0.5" stroke-dasharray="2 2"/>'
    html = f'''<!doctype html><html><head><meta charset="utf-8"><style>
@font-face{{font-family:Host;src:url(../fonts/HostGrotesk-Variable.ttf);font-weight:300 800}}
body{{margin:0;width:1200px;background:#2a2a2a;font-family:Host;color:#ddd;padding:24px;box-sizing:border-box}}
h2{{font-weight:600;font-size:16px;margin:0 0 12px}} .row{{display:flex;gap:24px;align-items:flex-end;margin-bottom:28px}}
.cap{{font-size:11px;color:#999;margin-top:6px;text-align:center}}
.wp{{display:flex;gap:28px;padding:22px 26px;border-radius:18px;align-items:center}}
.wp .app{{display:flex;flex-direction:column;align-items:center;gap:6px;font-size:11px}}
.dark{{background:linear-gradient(160deg,#1b2433,#0d1117)}} .light{{background:linear-gradient(160deg,#efe9df,#d9d2c6)}} .light .app{{color:#222}}
.photo{{background:linear-gradient(160deg,#6f8f6a,#2f4a3a)}} .themeA{{background:#dfe3f0}} .themeB{{background:#2b2622}}
.fake{{width:48px;height:48px;border-radius:50%}}
</style></head><body>
<h2>512 px under launcher masks (inner 72 dp of the 108 dp layers)</h2>
<div class="row"><div>{svg(256,'circle')}<div class="cap">circle</div></div><div>{svg(256,'squircle')}<div class="cap">squircle</div></div>
<div>{svg(256,'rounded')}<div class="cap">rounded square</div></div><div>{svg(256,'square', extra=safe)}<div class="cap">full 108 dp layer, safe zone dashed</div></div></div>
<h2>48 px on wallpapers</h2>
<div class="row">
<div class="wp dark"><div class="app">{svg(48,'circle')}Infra</div><div class="app"><div class="fake" style="background:#3b7"></div>Phone</div><div class="app">{svg(48,'squircle')}Infra</div><div class="app"><div class="fake" style="background:#fff"></div>Photos</div></div>
<div class="wp light"><div class="app">{svg(48,'circle')}Infra</div><div class="app"><div class="fake" style="background:#36f"></div>Files</div><div class="app">{svg(48,'squircle')}Infra</div><div class="app"><div class="fake" style="background:#e33"></div>Video</div></div>
<div class="wp photo"><div class="app" style="color:#fff">{svg(48,'circle')}Infra</div><div class="app" style="color:#fff">{svg(48,'squircle')}Infra</div></div>
</div>
<h2>Themed (monochrome layer tinted by the system)</h2>
<div class="row">
<div class="wp themeA"><div class="app" style="color:#223">{svg(48,'circle',bg='#C9D3EE',ink='#26324F',sig='#26324F')}Infra</div><div class="app" style="color:#223">{svg(96,'circle',bg='#C9D3EE',ink='#26324F',sig='#26324F')}</div></div>
<div class="wp themeB"><div class="app" style="color:#eee">{svg(48,'circle',bg='#4A3B30',ink='#F3D9C6',sig='#F3D9C6')}Infra</div><div class="app">{svg(96,'circle',bg='#4A3B30',ink='#F3D9C6',sig='#F3D9C6')}</div></div>
</div>
</body></html>'''
    open(os.path.join(OUT, 'previews.html'), 'w').write(html)
    store = f'''<!doctype html><html><head><style>html,body{{margin:0;width:512px;height:512px;overflow:hidden}}</style></head><body>{svg(512,'inner')}</body></html>'''
    open(os.path.join(OUT, 'store.html'), 'w').write(store)
    print('scale', round(s, 3), 'stem', [round(v, 2) for v in stem], 'dot', [round(v, 2) for v in dot], round(dr, 2))

if __name__ == '__main__':
    main()
