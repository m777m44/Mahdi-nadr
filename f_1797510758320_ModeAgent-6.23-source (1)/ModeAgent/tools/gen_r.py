#!/usr/bin/env python3
"""يولّد R.java كما يفعل AAPT (للتحقق من الترجمة بدون Android SDK)."""
import re, glob, os, sys, xml.etree.ElementTree as ET

root = sys.argv[1] if len(sys.argv) > 1 else 'app/src/main'
types = ['id','string','layout','drawable','style','color','mipmap','xml',
         'array','dimen','bool','integer','attr','animator','raw']
res = {t: [] for t in types}

for f in glob.glob(root + '/res/values*/*.xml'):
    for ch in ET.parse(f).getroot():
        n = ch.get('name')
        if not n:
            continue
        if ch.tag in res:
            res[ch.tag].append(n)
        if ch.tag == 'item' and ch.get('type') in res:
            res[ch.get('type')].append(n)

for f in glob.glob(root + '/res/layout*/*.xml'):
    res['layout'].append(os.path.basename(f)[:-4])
for f in glob.glob(root + '/res/drawable*/*'):
    res['drawable'].append(os.path.basename(f).split('.')[0])
for f in glob.glob(root + '/res/mipmap*/*'):
    res['mipmap'].append(os.path.basename(f).split('.')[0])
for f in glob.glob(root + '/res/xml*/*'):
    res['xml'].append(os.path.basename(f).split('.')[0])
for f in glob.glob(root + '/res/animator*/*'):
    res['animator'].append(os.path.basename(f).split('.')[0])

for f in glob.glob(root + '/res/layout*/*.xml') + glob.glob(root + '/res/values*/*.xml'):
    for m in re.finditer(r'@\+id/([A-Za-z0-9_]+)', open(f, encoding='utf-8').read()):
        res['id'].append(m.group(1))

def ident(n):
    return re.sub(r'[^A-Za-z0-9_]', '_', n)

out = ['package com.apklive.app;', '', 'public final class R {']
for t in types:
    vals = sorted(set(res[t]))
    if not vals:
        continue
    out.append('    public static final class %s {' % t)
    for i, v in enumerate(vals):
        out.append('        public static final int %s=0x7f%02x%04x;' % (ident(v), types.index(t), i))
    out.append('    }')
out.append('}')
os.makedirs('build/gen/com/apklive/app', exist_ok=True)
open('build/gen/com/apklive/app/R.java', 'w', encoding='utf-8').write('\n'.join(out) + '\n')
print('R.java: %d ids, %d layouts, %d drawables, %d styles' % (
    len(set(res['id'])), len(set(res['layout'])), len(set(res['drawable'])), len(set(res['style']))))
