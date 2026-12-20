#!/usr/bin/env python3
"""Static check of VectorDrawable pathData against what Android's PathParser accepts.
- only SVG path commands MmLlHhVvCcSsQqTtAaZz
- argument counts are whole multiples per command (A=7, C=6, S/Q=4, M/L/T=2, H/V=1)
- arc flags must be standalone 0/1 tokens (compact '011' flags are rejected by older Android parsers)
"""
import glob, os, re, sys
import xml.etree.ElementTree as ET
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
A = '{http://schemas.android.com/apk/res/android}'
ARGS = dict(M=2, L=2, T=2, H=1, V=1, C=6, S=4, Q=4, A=7, Z=0)
NUM = r'[-+]?(?:\d*\.\d+|\d+\.?)(?:[eE][-+]?\d+)?'
bad = []
files = glob.glob(os.path.join(ROOT, 'icons', 'ic_*.xml')) + glob.glob(os.path.join(ROOT, 'icon', 'ic_launcher_*.xml'))
for f in files:
    for p in ET.parse(f).getroot().iter('path'):
        d = p.attrib[A + 'pathData']
        if re.search(r'[^MmLlHhVvCcSsQqTtAaZz0-9eE.,+\-\s]', d):
            bad.append((f, 'illegal char')); continue
        for cmd, args in re.findall(r'([MmLlHhVvCcSsQqTtAaZz])([^MmLlHhVvCcSsQqTtAaZz]*)', d):
            n = ARGS[cmd.upper()]
            if cmd.upper() == 'A':
                # tokenise strictly: rx ry rot flag flag x y; flags must be separated single digits
                toks = re.findall(NUM, args)
                if len(toks) % 7:
                    bad.append((os.path.basename(f), 'arc args %d: %s' % (len(toks), args.strip()[:40])))
                for i in range(0, len(toks) - 6, 7):
                    if toks[i + 3] not in ('0', '1') or toks[i + 4] not in ('0', '1'):
                        bad.append((os.path.basename(f), 'arc flags: ' + ' '.join(toks[i:i + 7])))
            elif n:
                toks = re.findall(NUM, args)
                if not toks or len(toks) % n:
                    bad.append((os.path.basename(f), '%s args %d' % (cmd, len(toks))))
print(f'checked {len(files)} files; problems: {len(bad)}')
for b in bad[:20]:
    print('  ', b)
sys.exit(1 if bad else 0)
