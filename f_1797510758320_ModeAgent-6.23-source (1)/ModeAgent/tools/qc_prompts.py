#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""فحص جودة ملفات البرومبت: حروف صينية، أسطر مش قياسية، تكرار، طول، رموز غريبة."""
import io, os, re, glob

PROMPTS = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), 'prompts')
CJK = re.compile('[\u3000-\u9FFF\uAC00-\uD7AF\uFF00-\uFFEF\u0400-\u04FF\u0370-\u03FF\u0530-\u058F\u0900-\u097F\u0E00-\u0E7F\u1100-\u11FF]')
AR = re.compile('[\u0600-\u06FF]')
LAT = re.compile('[A-Za-z]')
ODD = re.compile('(Citations?:|Sources?:|\uFFFD|```|\\[\\d+\\]\\s*$)')

def main():
    grand = 0
    for p in sorted(glob.glob(os.path.join(PROMPTS, '*.txt'))):
        name = os.path.basename(p)
        raw = io.open(p, encoding='utf-8').read()
        lines = raw.split('\n')
        bad_cjk = [i+1 for i,l in enumerate(lines) if CJK.search(l)]
        bad_fmt = [i+1 for i,l in enumerate(lines)
                   if l.strip() and not l.startswith('## ') and not l.startswith('# ') and not l.startswith('- ')]
        dup = {}
        for i,l in enumerate(lines):
            l = l.strip()
            if l.startswith('- '):
                dup.setdefault(l, []).append(i+1)
        dups = dict((k,v) for k,v in dup.items() if len(v) > 1)
        odd = [i+1 for i,l in enumerate(lines) if ODD.search(l)]
        longl = [(i+1,len(l)) for i,l in enumerate(lines) if len(l) > 420]
        empty = sum(1 for l in lines if not l.strip())
        rules = sum(1 for l in lines if l.strip().startswith('- '))
        heads = sum(1 for l in lines if l.startswith('## '))
        ar_only = sum(1 for l in lines if l.strip().startswith('- ') and AR.search(l) and not LAT.search(l))
        print('%-14s lines=%4d rules=%4d heads=%2d cjk=%d badfmt=%d dup=%d odd=%d long=%d blank=%d ar-only=%d%%'
              % (name, len(lines), rules, heads, len(bad_cjk), len(bad_fmt), len(dups),
                 len(odd), len(longl), empty, 100.0*ar_only/max(1,rules)))
        if bad_cjk: print('    CJK lines:', bad_cjk[:12])
        if bad_fmt: print('    bad format lines:', bad_fmt[:12])
        if dups: print('    dups:', [(k[:60], v) for k,v in list(dups.items())[:5]])
        if odd: print('    odd lines:', odd[:12])
        if longl: print('    long lines:', longl[:6])
        grand += rules
    print('TOTAL rules: %d' % grand)

if __name__ == '__main__':
    main()
