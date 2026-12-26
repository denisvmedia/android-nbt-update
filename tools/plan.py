#!/usr/bin/env python3
"""What the nightly workflow should release: prints version=... and tag=..., and the tag is empty when nothing has changed.

A release belongs to a release of the plug-in, v2026.12.25.161-f2580048. When only the app has changed since then, the next
one gets a number: v2026.12.25.161-f2580048-2. Needs the repository's tags, and gh for its releases.
"""
import re
import subprocess

import release

# What ends up in the APK or in the archive for Termux. A new test or a better README is no reason for a release.
SOURCES = ('app', 'termux', 'build.sh', 'LICENSE', 'NOTICE.md')


def run(*command):
    return subprocess.run(command, check=True, capture_output=True, text=True).stdout


def number(tag, version):
    """1 for v<version>, 2 for v<version>-2, and None for a tag of another version."""
    match = re.fullmatch(r'v%s(?:-(\d+))?' % re.escape(version), tag)
    return match and int(match.group(1) or 1)


def plan(version, tags, published, changed):
    """The tag for a new release, or ''. changed(tag): whether the sources are different from those of that tag."""
    ours = [tag for tag in published if number(tag, version)]
    if ours and not changed(max(ours, key=lambda tag: number(tag, version))):
        return ''
    # A tag without a release is from a run that failed later. It stays with its commit.
    taken = max((number(tag, version) or 0 for tag in tags + published), default=0)
    return 'v%s' % version + ('-%d' % (taken + 1) if taken else '')


def main():
    version = release.find(None)['version']
    published = run('gh', 'release', 'list', '--limit', '1000', '--json', 'tagName', '--jq', '.[].tagName').split()

    def changed(tag):
        return subprocess.run(['git', 'diff', '--quiet', tag, 'HEAD', '--', *SOURCES]).returncode != 0

    print('version=' + version)
    print('tag=' + plan(version, run('git', 'tag').split(), published, changed))


if __name__ == '__main__':
    main()
