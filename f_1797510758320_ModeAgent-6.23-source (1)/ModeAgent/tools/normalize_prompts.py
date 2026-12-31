#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""تنظيف ملفات البرومبت: بادئات زايدة، حروف صينية، أسطر مكررة، وتوحيد الشكل."""
import io, os, re, sys, glob

PROMPTS = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), 'prompts')

# بادئات زايدة ظهرت من أدوات توليد النص
BAD_PREFIX = re.compile(r'^-(Citations|Sources?|Note|Notes|Ref|Refs|Citation):\s*')

# بدائل عربية لحروف صينية شائعة
CJK_FIX = {
    '\u9879\u76ee': 'المشروع',        # 项目
    '\u4e2d': 'في',                    # 中
    '\u6587\u4ef6': 'ملف',             # 文件
    '\u5e94\u7528': 'تطبيق',           # 应用
    '\u7f51\u9875': 'صفحة ويب',        # 网页
    '\u63d0\u793a': 'البرومبت',        # 提示
    '\u8bed\u8a00': 'اللغة',           # 语言
}

def clean_line(s):
    s = s.rstrip()
    prev = None
    while prev != s:
        prev = s
        s = BAD_PREFIX.sub('', s)
    s = s.strip()
    for k, v in CJK_FIX.items():
        s = s.replace(k, v)
    # إزالة أي حRemaining صينية/كورية متبقية
    s = ''.join(ch for ch in s
                if not (0x3000 <= ord(ch) <= 0x9FFF or 0xAC00 <= ord(ch) <= 0xD7AF))
    return s

def main():
    total = 0
    report = []
    for p in sorted(glob.glob(os.path.join(PROMPTS, '*.txt'))):
        name = os.path.basename(p)
        lines = io.open(p, encoding='utf-8').read().split('\n')
        out = []
        seen = set()
        fixed = 0
        for raw in lines:
            s = clean_line(raw)
            if s == '':
                continue
            if s.startswith('## '):
                out.append(s); continue
            if s.startswith('# '):
                continue
            if not s.startswith('- '):
                s = '- ' + s
                fixed += 1
            if s in seen:
                continue
            seen.add(s)
            out.append(s)
        io.open(p, 'w', encoding='utf-8').write('\n'.join(out) + '\n')
        n = len(out)
        total += n
        report.append('  %-14s %4d lines  (fixed %d, dedup done)' % (name, n, fixed))
    print('\n'.join(report))
    print('  TOTAL: %d lines' % total)

if __name__ == '__main__':
    main()
