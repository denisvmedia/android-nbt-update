#!/usr/bin/env python3
"""The whole way through the app: install the build inside, then find a newer one, download it, and install that.

test/e2e.py ARCHIVE APK FOLDER    FOLDER gets a picture of every step and the phone's log

Needs an emulator and the stand-in for the head unit, see phone.py and support.py. The APK is a debug build that looks for
releases at http://10.0.2.2:8099/releases.json: this script answers there in GitHub's place. HEADUNIT_PORT is the port of
the stand-in on this computer, which the emulator knows as 10.0.2.2.
"""
import hashlib
import http.server
import json
import os
import re
import sys
import threading
import time
import zipfile
from pathlib import Path

ARCHIVE, APK, FOLDER = map(Path, sys.argv[1:4])
os.environ['ARCHIVE'] = str(ARCHIVE)

from phone import PACKAGE, Phone  # noqa: E402
from support import PACK, PORT, headunit  # noqa: E402

GITHUB = 8099
NEXT = '2099.01.01.999-0badcafe'
NOTES = """**The next build.**

## \U0001f4e6 Install or update
Run the installer.

## \U0001f527 What's fixed
- **Arrows** are back, see the [changelog](https://example.org).
"""


def next_archive(target):
    """The same release under a higher version."""
    with zipfile.ZipFile(ARCHIVE) as source, zipfile.ZipFile(target, 'w', zipfile.ZIP_DEFLATED) as copy:
        for item in source.infolist():
            data = source.read(item)
            if item.filename.endswith('payload/manifest.json'):
                data = re.sub(rb'("version": *")[^"]+', rb'\g<1>' + NEXT.encode(), data)
            copy.writestr(item, data)
    return target


class GitHub(http.server.ThreadingHTTPServer):
    """Has the releases that are published here."""

    def __init__(self):
        self.releases, self.files = [], {}
        super().__init__(('0.0.0.0', GITHUB), Answer)
        threading.Thread(target=self.serve_forever, daemon=True).start()

    def publish(self, version, archive, notes, preview=False, digest=None):
        data = archive.read_bytes()
        self.files['/%s.zip' % version] = data
        self.releases = [release for release in self.releases if release['tag_name'] != 'v' + version] + [{
            'tag_name': 'v' + version, 'prerelease': preview, 'draft': False, 'body': notes,
            'html_url': 'https://example.org/' + version,
            'assets': [{'name': 'NBT-AndroidAuto-Installer-%s-python.zip' % version, 'size': len(data),
                        'browser_download_url': 'http://10.0.2.2:%d/%s.zip' % (GITHUB, version),
                        'digest': 'sha256:' + (digest or hashlib.sha256(data).hexdigest())}]}]


class Answer(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        data = json.dumps(self.server.releases).encode() if self.path == '/releases.json' else self.server.files.get(self.path)
        self.send_response(200 if data else 404)
        self.send_header('Content-Length', str(len(data or b'')))
        self.end_headers()
        self.wfile.write(data or b'')

    def log_message(self, *arguments):
        pass


class Way:
    def __init__(self):
        self.phone, self.count, self.start = Phone(), 0, time.time()

    def step(self, name):
        """A picture of where we are."""
        self.count += 1
        self.phone.picture(FOLDER / ('%02d-%s.png' % (self.count, name)))
        print('%4.0f s  %s' % (time.time() - self.start, name), flush=True)

    def open(self):
        self.phone.open('MainActivity')

    def connect(self):
        """To the stand-in, in place of the cable."""
        self.phone.tap('Connection settings')
        self.phone.wait('Head unit address')
        self.phone.fill(['10.0.2.2', PORT])
        self.phone.tap('Connect', whole=True)

    def update(self, name, version, slot):
        """From the versions to "Done", and the head unit has to agree."""
        phone = self.phone
        phone.wait('Ready to update')
        self.step(name + '-ready')
        phone.tap('Install')
        phone.wait('Sending the files')
        self.step(name + '-sending')
        phone.wait('Now restart the head unit', seconds=300)
        self.step(name + '-sent')
        phone.tap('Restart the head unit')
        phone.wait('The head unit is starting')
        self.step(name + '-restarting')
        phone.wait('The new version is running', 'Done', seconds=120)
        phone.wait('Done', seconds=120)
        self.step(name + '-done')
        found = headunit('cat "$RT/slot-%s/version"; sed -n "s/^running=//p" "$INFO"; ls "$RT/slot-%s"' % (slot, slot)).split()
        assert found[:2] == [version, slot] and 'proven' in found, found


def main():
    FOLDER.mkdir(parents=True, exist_ok=True)
    own = PACK['version'].partition('+')[0]
    build = 'build ' + own.split('.')[3].split('-')[0]
    github = GitHub()
    github.publish(own, ARCHIVE, 'What is in the app.')
    headunit('TIMES="6 4 10" /headunit/car.sh')

    way = Way()
    phone = way.phone
    phone.prepare()
    phone.shell('pm uninstall ' + PACKAGE)
    result = phone.run('install', '-r', str(APK), seconds=300)
    assert b'Success' in result.stdout, result
    try:
        way.open()
        phone.tap('Switch to English')
        phone.wait('In the app')
        assert build in phone.texts(), phone.texts()
        way.step('start')
        # A fresh phone with no saved profile can reach the Wi-Fi login and return to the cable.
        phone.tap('Connect over Wi-Fi')
        phone.wait('Head unit password')
        assert {'admin', '8000'} <= set(phone.texts()), phone.texts()
        way.step('manual-wifi')
        phone.fill(['admin', '8000', 'example-only'])
        phone.tap('Connect', whole=True)
        phone.wait('Turn Bluetooth off', "Joining the car's Wi-Fi")
        phone.tap('Use the cable')
        phone.wait('Connect over Wi-Fi')
        way.connect()
        way.update('own', PACK['version'], 'b')

        # A newer build whose file does not match its checksum, then the same one repaired
        newer = next_archive(FOLDER / 'next.zip')
        github.publish(NEXT, newer, NOTES, preview=True, digest='0' * 64)
        way.open()
        phone.tap("Versions and what's new")
        phone.tap('Check')
        phone.wait('build 999')
        shown = phone.texts()
        assert "What's fixed" in shown and 'pre-release' in shown and 'Run the installer.' not in shown, shown
        way.step('versions')
        phone.tap('Download')
        phone.wait('That did not work: the file arrived damaged')
        way.step('damaged')
        github.publish(NEXT, newer, NOTES, preview=True)
        phone.tap('Check')
        phone.settle(2)
        phone.tap('Download')
        phone.wait('The app now has build 999')
        way.step('downloaded')
        way.connect()
        way.update('next', NEXT, 'a')
        phone.tap('Save logs')
        phone.wait('Saved to Downloads')
        way.step('logs')
        assert 'nbt-logs-' in phone.shell('ls /sdcard/Download')

        # Without internet the choice and the list are still there
        phone.shell('svc wifi disable; svc data disable')
        way.open()
        phone.wait('build 999')
        phone.tap("Versions and what's new")
        phone.wait('In the app')
        way.step('offline')
        phone.tap('Put back into the app')
        phone.wait('The app now has ' + build)
        way.step('put-back')
        phone.no_crash()
    except BaseException:
        phone.picture(FOLDER / 'failed.png')
        raise
    finally:
        phone.shell('svc wifi enable; svc data enable')
        (FOLDER / 'logcat.txt').write_bytes(phone.run('logcat', '-d', '-v', 'time').stdout)
        (FOLDER / 'next.zip').unlink(missing_ok=True)
    print('PASS')


if __name__ == '__main__':
    main()
