#!/usr/bin/env python3
"""Lists German UI texts that have no row in app/src/main/resources/avio/i18n.tsv yet.

Run from the repository root:  python3 tools/i18n_missing.py
Heuristic: string literals in the UI code that look like German text. New rows
go into i18n.tsv as: German<TAB>English<TAB>Italian<TAB>Spanish<TAB>Turkish<TAB>Arabic<TAB>French
"""
import os, re, sys

ROOT = 'app/src/main/java/com/avio/player'
TSV = 'app/src/main/resources/avio/i18n.tsv'
SCAN = ('ui/', 'MainActivity.kt', 'playback/MediaPlayback.kt', 'playback/PlaybackDiagnostics.kt', 'data/ParentalControl.kt')
SKIP_FILES = ('AzIcons', 'PlayerIcons', 'AvioLogo', 'LegalPanels', 'FontSetting', 'I18n')
LIT = re.compile(r'"((?:[^"\\$]|\\.|\$(?!\{|[A-Za-z_]))*)"')

have = {l.split('\t')[0] for l in open(TSV, encoding='utf-8') if l.strip()}
missing = {}
for d, _, files in os.walk(ROOT):
    for f in files:
        path = os.path.join(d, f)
        rel = os.path.relpath(path, ROOT)
        if not f.endswith('.kt') or not rel.startswith(SCAN) or any(s in f for s in SKIP_FILES):
            continue
        for n, line in enumerate(open(path, encoding='utf-8'), 1):
            st = line.strip()
            if st.startswith(('//', '*', '@Preview')) or 'AppLog.' in line:
                continue
            for m in LIT.finditer(line):
                s = m.group(1)
                if len(s) < 2 or not re.search(r'[A-Za-zÄÖÜäöüß]', s):
                    continue
                if re.match(r'^[a-z0-9_.:/\-]+$', s) or re.match(r'^[A-Z0-9_]+$', s) or '://' in s:
                    continue
                if ' ' not in s and '/' in s:
                    continue
                if re.match(r'^M[\d ]', s) or re.search(r'\\b|\{|\}|©|\.txt$', s):
                    continue
                if not (re.search(r'[ÄÖÜäöüß]', s) or ' ' in s or re.match(r'^[A-ZÄÖÜ][a-zäöüß]+', s)):
                    continue
                if s not in have:
                    missing.setdefault(s, f'{rel}:{n}')
for s, where in sorted(missing.items(), key=lambda x: x[1]):
    print(f'{where}\t{s}')
print(f'{len(missing)} text(s) without translation (some may be names or not shown).', file=sys.stderr)
