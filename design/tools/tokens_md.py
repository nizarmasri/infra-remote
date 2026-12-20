#!/usr/bin/env python3
"""Generate DESIGN.md token tables from mockups/tokens.css (single source of truth).

Rewrites the block between <!-- TOKENS:BEGIN --> and <!-- TOKENS:END --> in DESIGN.md.
Also prints WCAG contrast checks and exits 1 if a required pair fails.
"""
import os, re, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from contrast import ratio

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CSS = open(os.path.join(ROOT, 'mockups', 'tokens.css')).read()
CSS_NC = re.sub(r'/\*.*?\*/', lambda m: m.group(0) if '\n' not in m.group(0) else '', CSS, flags=re.S)

def block(selector):
    out = {}
    for m in re.finditer(re.escape(selector) + r"\s*\{([^}]*)\}", CSS, flags=re.S):
        body = m.group(1)
        for line in body.split('\n'):
            for dm in re.finditer(r'(--[\w-]+):\s*([^;]+);\s*(/\*\s*(.*?)\s*\*/)?', line):
                out[dm.group(1)] = (dm.group(2).strip(), (dm.group(4) or '').strip())
    return out

root = block(':root')
dark = block('[data-theme="dark"]')
light = block('[data-theme="light"]')
compact = block('html.compact')

def kt(name):  # css var -> Kotlin-ish name
    parts = name.lstrip('-').split('-')
    return parts[0] + ''.join(p.capitalize() for p in parts[1:])

def hexval(v):
    return v if v.startswith('#') else v

lines = []
A = lines.append
A('### Colour roles')
A('')
A('CSS variable = Kotlin `InfraColors` field (strip `--c-`, camelCase: `--c-key-pressed` -> `keyPressed`).')
A('')
A('| Token | Dark | Light | Role |')
A('|---|---|---|---|')
for k, (v, c) in dark.items():
    if not k.startswith('--c-'):
        continue
    lv = light.get(k, ('', ''))[0]
    A(f'| `{k}` | `{v}` | `{lv}` | {c or ""} |')
A('')
A('### Contrast (WCAG 2.x, computed by tools/tokens_md.py)')
A('')
pairs = [
    ('--c-ink', '--c-bg', 4.5, 'body text'), ('--c-ink', '--c-surface', 4.5, 'text on sheets'), ('--c-ink', '--c-key', 4.5, 'key labels and glyphs'),
    ('--c-ink', '--c-key-pressed', 4.5, 'pressed key labels'),
    ('--c-ink-2', '--c-bg', 4.5, 'secondary text'), ('--c-ink-2', '--c-surface', 4.5, 'secondary text on sheets'), ('--c-ink-2', '--c-key', 4.5, 'secondary on keys'),
    ('--c-ink-3', '--c-bg', 4.5, 'hints, counters, placeholders, micro labels'), ('--c-ink-3', '--c-surface', 4.5, 'same on sheets'),
    ('--c-ink-3', '--c-key', 4.5, 'placeholders in fields, rocker labels (VOL, CH, TEMP)'),
    ('--c-ink-dim', '--c-bg', 3.0, 'disabled (exempt) and the dimmed 168sp AC readout (large text)'),
    ('--c-signal-ink', '--c-bg', 4.5, 'destructive text'), ('--c-signal-ink', '--c-surface', 4.5, 'destructive text on sheets'),
    ('--c-on-signal', '--c-signal', 4.5, 'glyph/text on power key and primary button'),
    ('--c-on-selected', '--c-selected', 4.5, 'selected chip text'),
    ('--c-signal', '--c-bg', 3.0, 'power key / LED against body (non-text)'),
    ('--c-key', '--c-bg', 1.15, 'key face vs body (tonal, not a boundary requirement)'),
]
fails = []
A('| Pair | Dark | Light | Need | Use |')
A('|---|---|---|---|---|')
for fg, bg, need, use in pairs:
    rs = []
    for th in (dark, light):
        r = ratio(th[fg][0], th[bg][0]); rs.append(r)
        if r < need:
            fails.append((fg, bg, th is dark and 'dark' or 'light', round(r, 2), need))
    A(f'| `{fg}` on `{bg}` | {rs[0]:.2f} | {rs[1]:.2f} | {need} | {use} |')
A('')
A('### App shortcut swatches (10dp rounded square on the key face; need >= 3:1 against `--c-key`)')
A('')
A('| Service | Label (short) | Dark | Light | vs key (D / L) |')
A('|---|---|---|---|---|')
labels = {'netflix': ('Netflix', 'Netflix'), 'youtube': ('YouTube', 'YouTube'), 'prime': ('Prime Video', 'Prime'),
          'disney': ('Disney+', 'Disney+'), 'hulu': ('Hulu', 'Hulu'), 'max': ('HBO Max', 'Max'), 'appletv': ('Apple TV', 'Apple TV'),
          'spotify': ('Spotify', 'Spotify'), 'paramount': ('Paramount+', 'Paramount+'), 'peacock': ('Peacock', 'Peacock'),
          'rakuten': ('Rakuten TV', 'Rakuten'), 'twitch': ('Twitch', 'Twitch'), 'crunchyroll': ('Crunchyroll', 'Crunchy'),
          'shahid': ('Shahid', 'Shahid'), 'osn': ('OSN+', 'OSN+'), 'plex': ('Plex', 'Plex'), 'generic': ('(any other app)', '')}
for k, (v, c) in dark.items():
    if not k.startswith('--app-'):
        continue
    key = k[len('--app-'):]
    lv = light[k][0]
    rd, rl = ratio(v, dark['--c-key'][0]), ratio(lv, light['--c-key'][0])
    flag = '' if (rd >= 3 and rl >= 3) or key in ('generic',) else ' (below 3:1; name carries meaning)'
    lab = labels.get(key, (key, key))
    A(f'| {lab[0]} | {lab[1]} | `{v}` | `{lv}` | {rd:.1f} / {rl:.1f}{flag} |')
A('')
A('### Colour keys (22x6dp bar on a neutral key)')
A('')
A('| Token | Dark | Light |')
A('|---|---|---|')
for k in ('--c-key-red', '--c-key-green', '--c-key-yellow', '--c-key-blue'):
    A(f'| `{k}` | `{dark[k][0]}` | `{light[k][0]}` |')
A('')
A('### Type scale (Host Grotesk; size and line height in sp, tracking in em)')
A('')
A('| Role | Size | Line | Weight | Tracking | Use |')
A('|---|---|---|---|---|---|')
uses = {'readout': 'AC temperature', 'display': 'Empty state / no-IR headline', 'title': 'Screen titles in flows, Settings, Remotes',
        'heading': 'Remote name pill, sheet titles, dialog titles, tile labels', 'body-lg': 'List row titles, field text, intro copy',
        'body': 'Secondary paragraphs, snackbar', 'label': 'Buttons, app keys', 'key': 'Labelled keys, chips, segments',
        'caption': 'Row subtitles, hints, step counter', 'micro': 'UPPERCASE section labels, rocker labels', 'digit': 'Number pad digits'}
for role in ['readout', 'display', 'title', 'heading', 'body-lg', 'body', 'label', 'key', 'caption', 'micro', 'digit']:
    g = lambda p: root[f'--t-{role}-{p}'][0].replace('px', '')
    A(f'| `{role}` | {g("size")} | {g("line")} | {g("weight")} | {g("track")} | {uses[role]} |')
A('')
A('### Spacing, radius, sizes (dp)')
A('')
A('| Token | Value | Note |')
A('|---|---|---|')
for k, (v, c) in root.items():
    if k.startswith(('--s-', '--r-', '--z-', '--hairline', '--glyph')):
        A(f'| `{k}` | `{v.replace("px", "")}` | {c} |')
A('')
A('Compact width (< 380dp) overrides: ' + ', '.join(f'`{k}` = {v[0].replace("px", "")}' for k, v in compact.items()) + '.')
A('')
A('### Motion tokens (ms)')
A('')
A('| Token | Value | Note |')
A('|---|---|---|')
for k, (v, c) in root.items():
    if k.startswith('--m-'):
        A(f'| `{k}` | {v.replace("ms", "")} | {c} |')

text = '\n'.join(lines)
md_path = os.path.join(ROOT, 'DESIGN.md')
if os.path.exists(md_path):
    md = open(md_path).read()
    new = re.sub(r'<!-- TOKENS:BEGIN -->.*?<!-- TOKENS:END -->', '<!-- TOKENS:BEGIN -->\n' + text.replace('\\', '\\\\') + '\n<!-- TOKENS:END -->', md, flags=re.S)
    open(md_path, 'w').write(new)
    print('DESIGN.md token block updated')
else:
    print(text)
for fl in fails:
    print('CONTRAST FAIL', fl)
sys.exit(1 if fails else 0)
