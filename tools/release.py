#!/usr/bin/env python3
"""Finds and downloads releases of the plug-in, https://github.com/valinet/nbt-aacp, pre-releases included.

release.py newest           prints the newest version, like 2026.12.25.161-f2580048
release.py fetch [VERSION]  downloads the installer archive into downloads/, checks it, and prints its path
release.py info VERSION     prints what GitHub knows about it as JSON
"""
import hashlib
import json
import os
import re
import sys
import urllib.request
from pathlib import Path

RELEASES = 'https://api.github.com/repos/valinet/nbt-aacp/releases?per_page=30'
DOWNLOADS = Path(__file__).resolve().parent.parent / 'downloads'


def ask(url):
    headers = {'User-Agent': 'android-nbt-update'}
    if url.startswith('https://api.github.com/') and os.environ.get('GITHUB_TOKEN'):
        headers['Authorization'] = 'Bearer ' + os.environ['GITHUB_TOKEN']
    with urllib.request.urlopen(urllib.request.Request(url, headers=headers), timeout=60) as answer:
        return answer.read()


def order(version):
    """2026.12.25.161 comes after 2026.12.25.154, whatever the commit behind it is called."""
    return [int(number) for number in re.findall(r'\d+', version.partition('-')[0])]


def releases():
    """The published ones that have an archive for Python, the newest first."""
    found = []
    for release in json.loads(ask(RELEASES)):
        archive = next((a for a in release['assets'] if a['name'].endswith('-python.zip')), None)
        if archive and not release['draft']:
            found.append({'version': release['tag_name'].removeprefix('v'), 'preview': release['prerelease'],
                          'page': release['html_url'], 'archive': archive['browser_download_url'],
                          'name': archive['name'], 'sha256': (archive.get('digest') or '').removeprefix('sha256:')})
    return sorted(found, key=lambda release: order(release['version']), reverse=True)


def find(version):
    match = next((r for r in releases() if version in (None, r['version'])), None)
    if not match:
        sys.exit('No release %s with an archive for Python' % (version or ''))
    return match


def fetch(release):
    target = DOWNLOADS / release['name']
    if not target.exists() or hashlib.sha256(target.read_bytes()).hexdigest() != release['sha256']:
        content = ask(release['archive'])
        if hashlib.sha256(content).hexdigest() != release['sha256']:
            sys.exit('%s: the checksum is not the one on GitHub' % release['name'])
        DOWNLOADS.mkdir(exist_ok=True)
        target.write_bytes(content)
    return target


def main():
    action, version = (sys.argv[1:] + [None, None])[:2]
    if action == 'newest':
        print(find(None)['version'])
    elif action == 'fetch':
        print(fetch(find(version)))
    elif action == 'info' and version:
        print(json.dumps(find(version)))
    else:
        sys.exit(__doc__)


if __name__ == '__main__':
    main()
