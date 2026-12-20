#!/usr/bin/env python3
"""Build Infra glyphs.

icons-src/*.svg (Lucide ISC copies + custom)  ->  icons/ic_<name>.xml (Android VectorDrawable)
                                              ->  mockups/glyphs.js (inline SVG symbols for mockups)
                                              ->  icons/contact-sheet.html (rendered FROM the XML)

All stroked geometry is normalised to STROKE (dp on a 24dp grid), round caps and joins.
circle / ellipse / rect / line / polyline / polygon are converted to path data.
"""
import os, re, sys, json, xml.etree.ElementTree as ET

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, 'icons-src')
OUT = os.path.join(ROOT, 'icons')
MOCK = os.path.join(ROOT, 'mockups')
STROKE = 1.75

REQUIRED = """power vol_up vol_down mute channel_up channel_down chevron_up chevron_down chevron_left chevron_right back home menu input
settings keypad play pause play_pause stop rewind fast_forward previous next record info guide exit subtitle
plus minus search close check more edit delete drag_handle cool heat dry fan auto swing_vertical swing_horizontal
timer device_tv device_ac device_box device_projector device_soundbar device_speaker device_fan arrow_back""".split()

def f(v):
    return float(v)

def fmt(n):
    s = ('%.3f' % n).rstrip('0').rstrip('.')
    return '0' if s in ('-0', '') else s

NUM = r'[-+]?(?:\d*\.\d+|\d+\.?)(?:[eE][-+]?\d+)?'

def absolutise_start(d):
    """A path's leading 'm' is absolute in SVG, but becomes relative once paths are concatenated.
    Rewrite 'm x y rest' as 'M x y l rest' (implicit pairs after m are relative linetos)."""
    m = re.match(r'\s*m\s*(' + NUM + r')[\s,]*(' + NUM + r')(.*)$', d, flags=re.S)
    if not m:
        return d
    x, y, rest = m.group(1), m.group(2), m.group(3)
    if re.match(r'[\s,]*' + NUM, rest):
        rest = 'l' + rest.lstrip(' ,')
    return f'M{x} {y}{rest}'

def el_to_d(el):
    tag = el.tag.split('}')[-1]
    a = el.attrib
    if tag == 'path':
        return absolutise_start(a['d'])
    if tag in ('circle', 'ellipse'):
        cx, cy = f(a.get('cx', 0)), f(a.get('cy', 0))
        rx = f(a.get('r', a.get('rx', 0))); ry = f(a.get('r', a.get('ry', rx)))
        return (f"M{fmt(cx-rx)} {fmt(cy)}a{fmt(rx)} {fmt(ry)} 0 1 0 {fmt(2*rx)} 0"
                f"a{fmt(rx)} {fmt(ry)} 0 1 0 {fmt(-2*rx)} 0z")
    if tag == 'rect':
        x, y, w, h = f(a.get('x', 0)), f(a.get('y', 0)), f(a['width']), f(a['height'])
        rx = f(a.get('rx', a.get('ry', 0))); ry = f(a.get('ry', rx))
        rx = min(rx, w/2); ry = min(ry, h/2)
        if rx == 0:
            return f"M{fmt(x)} {fmt(y)}h{fmt(w)}v{fmt(h)}h{fmt(-w)}z"
        return (f"M{fmt(x+rx)} {fmt(y)}h{fmt(w-2*rx)}a{fmt(rx)} {fmt(ry)} 0 0 1 {fmt(rx)} {fmt(ry)}"
                f"v{fmt(h-2*ry)}a{fmt(rx)} {fmt(ry)} 0 0 1 {fmt(-rx)} {fmt(ry)}h{fmt(-(w-2*rx))}"
                f"a{fmt(rx)} {fmt(ry)} 0 0 1 {fmt(-rx)} {fmt(-ry)}v{fmt(-(h-2*ry))}"
                f"a{fmt(rx)} {fmt(ry)} 0 0 1 {fmt(rx)} {fmt(-ry)}z")
    if tag == 'line':
        return f"M{fmt(f(a['x1']))} {fmt(f(a['y1']))}L{fmt(f(a['x2']))} {fmt(f(a['y2']))}"
    if tag in ('polyline', 'polygon'):
        pts = [float(p) for p in re.split(r'[\s,]+', a['points'].strip())]
        pairs = list(zip(pts[0::2], pts[1::2]))
        d = 'M' + ' L'.join(f"{fmt(px)} {fmt(py)}" for px, py in pairs)
        return d + ('z' if tag == 'polygon' else '')
    raise ValueError('unsupported element ' + tag)

def parse(path):
    txt = open(path).read()
    txt = re.sub(r'<!--.*?-->', '', txt, flags=re.S)
    root = ET.fromstring(txt)
    root_fill = root.attrib.get('fill', 'none')
    strokes, fills = [], []
    for el in root.iter():
        tag = el.tag.split('}')[-1]
        if tag in ('svg', 'g', 'title', 'desc'):
            continue
        d = el_to_d(el)
        fill = el.attrib.get('fill', root_fill)
        stroke = el.attrib.get('stroke', 'currentColor')
        if fill not in ('none', None) and stroke == 'none':
            fills.append(d)
        else:
            strokes.append(d)
    return strokes, fills

def to_vd(strokes, fills):
    out = ['<?xml version="1.0" encoding="utf-8"?>',
           '<!-- Infra glyph. 24dp grid, stroke %sdp, round caps/joins. Tint at use site. -->' % fmt(STROKE),
           '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
           '    android:width="24dp"', '    android:height="24dp"',
           '    android:viewportWidth="24"', '    android:viewportHeight="24">']
    if strokes:
        out += ['    <path', '        android:fillColor="#00000000"',
                '        android:strokeColor="#FF000000"',
                f'        android:strokeWidth="{fmt(STROKE)}"',
                '        android:strokeLineCap="round"', '        android:strokeLineJoin="round"',
                f'        android:pathData="{" ".join(strokes)}" />']
    for d in fills:
        out += ['    <path', '        android:fillColor="#FF000000"', f'        android:pathData="{d}" />']
    out.append('</vector>')
    return '\n'.join(out) + '\n'

ANS = '{http://schemas.android.com/apk/res/android}'

def vd_to_svg_inner(xml_path):
    """Read a VectorDrawable back and emit SVG children (proves the XML is what we review)."""
    root = ET.parse(xml_path).getroot()
    parts = []
    for p in root.iter('path'):
        d = p.attrib[ANS + 'pathData']
        sw = p.attrib.get(ANS + 'strokeWidth')
        fc = p.attrib.get(ANS + 'fillColor', '#00000000')
        if sw:
            parts.append(f'<path d="{d}" fill="none" stroke="currentColor" stroke-width="{sw}" '
                         f'stroke-linecap="round" stroke-linejoin="round"/>')
        elif fc != '#00000000':
            parts.append(f'<path d="{d}" fill="currentColor"/>')
    return ''.join(parts)

def main():
    os.makedirs(OUT, exist_ok=True)
    names = sorted(os.path.splitext(n)[0] for n in os.listdir(SRC) if n.endswith('.svg'))
    symbols = {}
    for n in names:
        strokes, fills = parse(os.path.join(SRC, n + '.svg'))
        xml_path = os.path.join(OUT, f'ic_{n}.xml')
        open(xml_path, 'w').write(to_vd(strokes, fills))
        symbols[n] = vd_to_svg_inner(xml_path)
    missing = [r for r in REQUIRED if r not in names]
    if missing:
        print('MISSING REQUIRED GLYPHS:', missing); sys.exit(1)
    # mockup symbol library
    js = ('// generated by tools/build_icons.py from icons/*.xml. Do not edit.\n'
          'window.GLYPHS=' + json.dumps(symbols) + ';\n'
          '(function(){function r(){document.querySelectorAll("i[data-g]").forEach(function(e){'
          'var n=e.getAttribute("data-g");var s=window.GLYPHS[n];if(!s){e.style.outline="2px solid red";return;}'
          'e.innerHTML=\'<svg viewBox="0 0 24 24" width="100%" height="100%" aria-hidden="true">\'+s+\'</svg>\';});}'
          'if(document.readyState==="loading"){document.addEventListener("DOMContentLoaded",r);}else{r();}})();\n')
    open(os.path.join(MOCK, 'glyphs.js'), 'w').write(js)
    # contact sheet from XML
    cells = ''.join(
        f'<div class="c"><svg viewBox="0 0 24 24">{symbols[n]}</svg><svg class="s" viewBox="0 0 24 24">{symbols[n]}</svg><span>ic_{n}</span></div>'
        for n in names)
    html = f'''<!doctype html><html><head><meta charset="utf-8"><style>
@font-face{{font-family:Host;src:url(../fonts/HostGrotesk-Variable.ttf);font-weight:300 800}}
body{{margin:0;background:#0B0B0C;color:#F3F2EE;font-family:Host;padding:24px}}
h1{{font-size:20px;font-weight:600;margin:0 0 4px}} p{{margin:0 0 20px;color:#A1A1A6;font-size:13px}}
.g{{display:grid;grid-template-columns:repeat(7,1fr);gap:8px}}
.c{{background:#212124;border-radius:16px;height:112px;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:6px}}
.c svg{{width:48px;height:48px}} .c svg.s{{width:24px;height:24px;color:#A1A1A6}}
.c span{{font-size:10px;color:#A1A1A6;letter-spacing:.02em}}
.light{{background:#F5F4F0;color:#131313}} .light .c{{background:#E7E6E1}}
</style></head><body><h1>Infra glyphs ({len(names)})</h1>
<p>Rendered from icons/*.xml. 24dp grid, stroke {fmt(STROKE)}dp, round caps and joins. Large = 48px (2x), small = 24px (1x). Lucide (ISC) + custom.</p>
<div class="g">{cells}</div></body></html>'''
    open(os.path.join(OUT, 'contact-sheet.html'), 'w').write(html)
    print(f'built {len(names)} glyphs; required ok')

if __name__ == '__main__':
    main()
