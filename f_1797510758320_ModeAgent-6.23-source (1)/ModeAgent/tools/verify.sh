#!/usr/bin/env bash
# تحقق شامل من مشروع ModeAgent:
#   1) سلامة XML   2) مراجع الموارد   3) ترجمة Java   4) الألوان الثابتة خارج الثيم
set -u
PROJ="${1:-/workspace/ModeAgent}"
ANDROID_JAR="/workspace/.buildtools/android-all.jar"
[ -f "$ANDROID_JAR" ] || ANDROID_JAR="/workspace/tools/android-all.jar"
cd "$PROJ" || exit 1
FAIL=0

echo "===== 1) سلامة XML ====="
python3 - <<'PY'
import glob, xml.etree.ElementTree as ET, sys
bad = []
files = glob.glob('app/src/main/res/**/*.xml', recursive=True) + ['app/src/main/AndroidManifest.xml']
for f in files:
    try:
        ET.parse(f)
    except Exception as e:
        bad.append((f, str(e)))
if bad:
    for f, e in bad:
        print('  XML ERROR:', f, e)
    sys.exit(1)
print('  %d ملف XML — كلها سليمة' % len(files))
PY
[ $? -ne 0 ] && FAIL=1

echo "===== 2) مراجع الموارد (Java + XML) ====="
python3 - <<'PY'
import re, glob, os, sys, xml.etree.ElementTree as ET
root = 'app/src/main'
types = ['id','string','layout','drawable','style','color','mipmap','xml','array','dimen','bool','integer','attr','animator','raw']
defs = {t: set() for t in types}
for f in glob.glob(root + '/res/values*/*.xml'):
    for ch in ET.parse(f).getroot():
        n = ch.get('name')
        if not n: continue
        if ch.tag in defs: defs[ch.tag].add(n)
        if ch.tag == 'item' and ch.get('type') in defs: defs[ch.get('type')].add(n)
for f in glob.glob(root + '/res/layout*/*.xml'): defs['layout'].add(os.path.basename(f)[:-4])
for f in glob.glob(root + '/res/drawable*/*'): defs['drawable'].add(os.path.basename(f).split('.')[0])
for f in glob.glob(root + '/res/mipmap*/*'): defs['mipmap'].add(os.path.basename(f).split('.')[0])
for f in glob.glob(root + '/res/xml*/*'): defs['xml'].add(os.path.basename(f).split('.')[0])
for f in glob.glob(root + '/res/animator*/*'): defs['animator'].add(os.path.basename(f).split('.')[0])
for f in glob.glob(root + '/res/layout*/*.xml') + glob.glob(root + '/res/values*/*.xml'):
    for m in re.finditer(r'@\+id/([A-Za-z0-9_]+)', open(f, encoding='utf-8').read()):
        defs['id'].add(m.group(1))
bad = []
for f in glob.glob(root + '/java/com/apklive/app/*.java'):
    txt = open(f, encoding='utf-8').read()
    for m in re.finditer(r'(?<![A-Za-z0-9_.\$])R\.(\w+)\.([A-Za-z0-9_]+)', txt):
        t, n = m.group(1), m.group(2)
        if t in defs and n not in defs[t]:
            bad.append('%s:%d R.%s.%s' % (os.path.basename(f), txt[:m.start()].count('\n') + 1, t, n))
for f in glob.glob(root + '/res/layout*/*.xml') + glob.glob(root + '/res/values*/*.xml') + [root + '/AndroidManifest.xml']:
    txt = open(f, encoding='utf-8').read()
    for m in re.finditer(r'@(drawable|mipmap|layout|string|style|color|xml|animator|array|dimen|bool|integer)/([A-Za-z0-9_.]+)', txt):
        t, n = m.groups()
        if n not in defs.get(t, set()):
            bad.append('%s -> @%s/%s' % (os.path.basename(f), t, n))
# كل ?attr/ في XML لازم يكون معرّف في attrs.xml
attrs = set()
for f in glob.glob(root + '/res/values/attrs.xml'):
    for ch in ET.parse(f).getroot():
        if ch.get('name'): attrs.add(ch.get('name'))
for f in glob.glob(root + '/res/layout*/*.xml') + glob.glob(root + '/res/drawable*/*.xml') + glob.glob(root + '/res/values*/*.xml'):
    txt = open(f, encoding='utf-8').read()
    for m in re.finditer(r'\?attr/([A-Za-z0-9_]+)', txt):
        if m.group(1) not in attrs:
            bad.append('%s -> ?attr/%s (غير معرّف)' % (os.path.basename(f), m.group(1)))
if bad:
    for b in sorted(set(bad)): print('  MISSING:', b)
    sys.exit(1)
print('  كل المراجع محلولة ✓ (%d attr معرّف)' % len(attrs))
PY
[ $? -ne 0 ] && FAIL=1

echo "===== 3) ترجمة Java ====="
rm -rf build/gen build/classes && mkdir -p build/gen build/classes
GEN_R="tools/gen_r.py"; [ -f "$GEN_R" ] || GEN_R="/workspace/tools/gen_r.py"
python3 "$GEN_R" app/src/main
javac -nowarn -encoding UTF-8 -source 17 -target 17 -cp "$ANDROID_JAR" -d build/classes \
      $(find app/src/main/java build/gen -name '*.java') 2>&1 | grep -v '^Note:' | head -40
if [ -f build/classes/com/apklive/app/MainActivity.class ]; then
  echo "  الترجمة نجحت ✓  ($(ls build/classes/com/apklive/app/*.class | wc -l) class)"
else
  echo "  ✗ فشلت الترجمة"; FAIL=1
fi

echo "===== 4) الألوان الثابتة خارج نظام الثيم ====="
python3 - <<'PY'
import re, glob, os
hits = []
THEMED = ('themeColor(', 'UiKit.color(', 'color(a,', 'withAlpha(', 'readableOn(',
          'boxColor', 'Color.WHITE', 'Color.BLACK', '0x00FFFFFF',
          'DARK_TEXT', 'LIGHT_TEXT')
for f in glob.glob('app/src/main/java/com/apklive/app/*.java'):
    lines = open(f, encoding='utf-8').read().split('\n')
    for i, line in enumerate(lines):
        s = line.strip()
        if not s or s.startswith('//') or s.startswith('*') or s.startswith('/*'): continue
        ctx = ' '.join(lines[max(0, i-2):i+1])
        if any(k in ctx for k in THEMED): continue
        for m in re.finditer(r'(Color\.parseColor\("?#|0x[0-9A-Fa-f]{8}\b)', line):
            hits.append('%s:%d  %s' % (os.path.basename(f), i + 1, s[:96]))
if hits:
    print('  ألوان ثابتة خارج نظام الثيم:')
    for h in hits: print('   ', h)
else:
    print('  لا توجد ألوان ثابتة خارج نظام الثيم ✓')
PY

echo
if [ $FAIL -eq 0 ]; then echo "✅ كل الفحوصات نجحت"; else echo "❌ توجد إخفاقات"; fi
exit $FAIL
