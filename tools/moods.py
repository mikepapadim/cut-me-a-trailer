#!/usr/bin/env python3
"""Asks for a trailer for each of 20 wishes and counts what is good. The demo must be running. moods.py [sheet.jpg]"""
import json, sys, time, urllib.parse, urllib.request
WISHES = ['a horror film', 'a comedy', 'a love story', 'an action film', 'a nature documentary', 'a war film', 'a film for small children', 'a science fiction film', 'a musical', 'a sad drama',
          'a disaster film', 'a cooking show', 'a crime thriller', 'an epic fantasy', 'a holiday advertisement', 'a film about loneliness', 'a sports film', 'a mystery', 'a film noir', 'make the mushrooms the heroes']
ok = shots = titled = repeated = 0
rows, times, first, lines = [], [], [], []
for wish in WISHES:
    all = json.load(urllib.request.urlopen('http://localhost:8101/api/direct?' + urllib.parse.urlencode({'wish': wish})))
    got = [m for m in all if m['kind'] == 'shot']
    says = [m['shot']['say'] for m in got if m['shot']['say']]
    end = next(m for m in all if m['kind'] == 'cut')
    times.append(end['millis']); first.append(got[0]['millis'] if got else 0)
    lines += says
    good = len(got) == 10 and len(says) == 5 and len(set(says)) == len(says) and bool(got[-1]['shot']['say'])
    ok += good; shots += len(got); repeated += len(says) - len(set(says))
    fit = sum(m['shot']['fit'] for m in got) / max(1, len(got))
    print(f"{'ok ' if good else 'BAD'} {wish}: {len(got)} shots, fit {fit:.1f}, first {first[-1]:.0f} ms, all {times[-1]:.0f} ms | {' / '.join(says)}")
    rows.append((wish, got))
times.sort(); first.sort()
used = [m['shot']['still'] // 10 for _, got in rows for m in got]
print(f'{len(set(used))} different places in the film for {len(used)} shots')
print(f'{len(set(lines))} different titles of {len(lines)}')
print(f'{ok} of {len(WISHES)} complete, {repeated} repeated titles, median first shot {first[10]:.0f} ms, whole trailer {times[10]:.0f} ms')
if len(sys.argv) > 1:
    from PIL import Image, ImageDraw
    import os
    stills = os.path.join(os.path.dirname(__file__), '../src/main/resources/META-INF/resources/stills/sprite-fright')
    page = Image.new('RGB', (10 * 160, len(rows) * 84)); pen = ImageDraw.Draw(page); sheets = {}
    for y, (wish, got) in enumerate(rows):
        for x, m in enumerate(got):
            s = m['shot']['still'] + m['shot']['stills'] // 2
            sheet = sheets.setdefault(s // 100, None) or Image.open(f'{stills}/{s // 100 + 1:02d}.jpg'); sheets[s // 100] = sheet
            i = s % 100; page.paste(sheet.crop((i % 10 * 320, i // 10 * 134, i % 10 * 320 + 320, i // 10 * 134 + 134)).resize((160, 67)), (x * 160, y * 84 + 16))
            pen.text((x * 160 + 2, y * 84 + 2), (m['shot']['say'] or m['shot']['see'])[:26], fill='orange' if m['shot']['say'] else 'white')
    page.save(sys.argv[1])
