#!/usr/bin/env python3
"""Validate and stage the public catalog and artwork."""
import argparse
import hashlib
import json
import re
import shutil
import sys
import subprocess
from pathlib import Path
import voice

ROOT = Path(__file__).resolve().parent

def profile():
    path = ROOT / 'local/profile.json'
    data = json.loads(path.read_text()) if path.exists() else {}
    if not isinstance(data, dict) or set(data) - {'name', 'album_details'}:
        raise ValueError('profile accepts only name and album_details')
    name = data.get('name', '')
    if isinstance(name, str) and not name.strip(): name = 'Mixtape'
    details = data.get('album_details', True)
    if not isinstance(name, str) or not re.fullmatch(r'[A-Za-z][A-Za-z0-9_-]{0,15}', name) or type(details) is not bool:
        raise ValueError('Invalid profile name or album_details')
    return name, details

def catalog():
    source = ROOT / 'local/catalog.tsv'
    if not source.exists(): source = ROOT / 'example/catalog.tsv'
    rows = []
    covers = set()
    tracks = set()
    path_by_id = {}
    for n, line in enumerate(source.read_text(encoding='utf-8').splitlines(), 1):
        row = line.split('\t')
        if len(row) != 6 or row[0] not in ('C', 'T') or not all(row[:5]) or row[5] != '-':
            raise ValueError('Invalid catalog row %d' % n)
        if not re.fullmatch(r'[A-Za-z0-9_-]+', row[1]) or (row[0] == 'T' and not re.fullmatch(r'[A-Za-z0-9_-]+', row[2])):
            raise ValueError('Invalid identifier on row %d' % n)
        if row[0] == 'C':
            if row[1] in covers or row[4] not in ('story', 'night', 'mix', 'album'):
                raise ValueError('Duplicate collection or unsupported kind on row %d' % n)
            covers.add(row[1])
            art = row[3]
            parts = art.split('/')
            if len(parts) != 2 or (parts[0] == 'ui' and parts[1] not in ('eagle.png', 'skate.png', 'microphone.png', 'headphones-blocked.png', 'big-bolt.png')) or parts[0] not in ('ui', 'covers') or parts[1] in ('', '.', '..') or not parts[1].lower().endswith('.png' if parts[0] == 'ui' else '.jpg') or '\\' in art:
                raise ValueError('Unsafe artwork path on row %d' % n)
        else:
            path = row[4]
            track_key = (row[1], row[2])
            if track_key in tracks: raise ValueError('Duplicate track on row %d' % n)
            tracks.add(track_key)
            if row[1] not in covers or not path.startswith(('Music/', 'Audiobooks/')) or not path.lower().endswith(('.mp3', '.m4a')) or '\\' in path or any(p in ('', '.', '..') for p in path.split('/')):
                raise ValueError('Unsafe track path on row %d' % n)
            if path_by_id.setdefault(row[2], path) != path:
                raise ValueError(f'Conflicting path on row {n}. Track ID {row[2]} already refers to {path_by_id[row[2]]}')
        rows.append(row)
    if not rows: raise ValueError('Empty catalog')
    return rows

def clean_title(title):
    stack, result = [], []
    pairs = {')': '(', '）': '（'}
    for char in title:
        if char in ('(', '（'):
            stack.append(char)
        elif char in pairs:
            if stack and stack[-1] == pairs[char]: stack.pop()
        elif not stack:
            result.append(char)
    return re.sub(r'\s+', ' ', ''.join(result)).strip() or 'Untitled'

def resize(src, dest, size, jpeg=False):
    args = ['/usr/bin/sips', '--resampleHeightWidthMax', str(size)]
    if jpeg: args += ['-s', 'format', 'jpeg', '-s', 'formatOptions', '85']
    subprocess.run(args + [str(src), '--out', str(dest)], check=True, stdout=subprocess.DEVNULL)

def stage(target, speech=False, firmware=False):
    target = Path(target)
    for part in ('assets', 'res'):
        if (target / part).exists(): raise ValueError('Output already exists: ' + part)
    name, details = profile()
    rows = catalog()
    assets = target / 'assets'
    (assets / 'ui').mkdir(parents=True)
    startup = ROOT / 'local/startup.png'
    cassette = not startup.is_file()
    if cassette: startup = ROOT / 'assets/ui/cassette.png'
    elif not startup.resolve().is_relative_to((ROOT / 'local').resolve()): raise ValueError('Unsafe startup image')
    resize(startup, assets / 'ui/startup.png', 416 if cassette else 320)
    for filename in ('skate.png', 'microphone.png', 'headphones-blocked.png', 'big-bolt.png',
                     'headphones-wired.png', 'headphones-wired-small.png'):
        shutil.copyfile(ROOT / 'assets/ui' / filename, assets / 'ui' / filename)
    for row in rows:
        if row[0] == 'C':
            art = row[3]
            src = ROOT / ('local' if art.startswith('covers/') else 'assets') / art
            if not src.is_file() or not src.resolve().is_relative_to((ROOT / ('local' if art.startswith('covers/') else 'assets')).resolve()):
                raise ValueError('Missing or unsafe artwork: ' + art)
            dst = assets / art
            dst.parent.mkdir(parents=True, exist_ok=True)
            if not dst.exists():
                if art.startswith('covers/'):
                    resize(src, dst, 192, jpeg=True)
                elif art == 'ui/eagle.png':
                    resize(src, dst, 240)
                else: shutil.copyfile(src, dst)
        title_index = 2 if row[0] == 'C' else 3
        row[title_index] = clean_title(row[title_index])
        row[5] = ''
        if speech:
            title = row[title_index]
            key = hashlib.sha256(title.encode()).hexdigest()[:16]
            row[5] = 'voice/' + key + '.mp3'
            voice.render(title, assets / row[5], ROOT / 'local/voice-cache')
    (assets / 'catalog.tsv').write_text(''.join('\t'.join(row) + '\n' for row in rows), encoding='utf-8')
    if speech:
        prompts = {'home0': 'Short Stories', 'home1': 'Music', 'home2': 'Nighttime Stories', 'home3': 'Audiobooks', 'home4': 'Audio Output', **{'battery' + str(n): name + ', tell your parents that the battery is at ' + str(n) + ' percent.' for n in (20, 10, 5)}}
        for device, label in {'player': 'Y one speaker', 'headphones': 'Headphones', 'car': 'Car',
                              'earbuds': 'Earbuds', 'speaker': 'Speaker', 'aux': 'Aux cable'}.items():
            prompts['output-' + device] = label + ' connected.'
        for key, text in prompts.items(): voice.render(text, assets / 'voice' / (key + '.mp3'), ROOT / 'local/voice-cache')
    icon = target / 'res/drawable-nodpi/startup.png'
    icon.parent.mkdir(parents=True, exist_ok=True)
    resize(startup, icon, 96)
    generated = target / 'generated/app/mixtape/y1/Profile.java'
    generated.parent.mkdir(parents=True, exist_ok=True)
    generated.write_text('package app.mixtape.y1; public final class Profile { public static final String NAME = "' + name + '"; public static final boolean ALBUM_DETAILS = ' + str(details).lower() + '; public static final boolean CASSETTE = ' + str(cassette).lower() + '; }\n')
    manifest = (ROOT / ('firmware/AndroidManifest.xml' if firmware else 'AndroidManifest.xml')).read_text().replace('__OWNER__', name)
    (target / 'AndroidManifest.xml').write_text(manifest)

if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('output')
    parser.add_argument('--speech', action='store_true')
    parser.add_argument('--firmware', action='store_true')
    args = parser.parse_args()
    stage(args.output, args.speech, args.firmware)
