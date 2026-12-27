#!/usr/bin/env python3
"""The experimental app and a head unit that never had the plug-in: from a USB stick, and over the cable without coding.

EDITION=experimental test/e2e_stick.py ARCHIVE APK FOLDER    as e2e.py, FOLDER gets the pictures

The emulator gets a virtual removable drive in place of a stick, so it has to let adb be root. The file that the app wrote is
taken from there and given to the stand-in for the head unit. Its port 8000 has to be 8000 here too.
"""
import io
import json
import os
import sys
import tarfile
import time
from pathlib import Path

ARCHIVE, APK, FOLDER = map(Path, sys.argv[1:4])
os.environ['ARCHIVE'] = str(ARCHIVE)

from phone import PACKAGE, Phone  # noqa: E402
from support import HOST, PACK, PORT, WIFI_PORT, bridge, give, headunit  # noqa: E402

NAME = 'UPD12345.BIN'


def drive(phone):
    """A new virtual drive, formatted by Android. The name of its folder."""
    phone.run('root')
    phone.run('wait-for-device')
    phone.until(lambda: phone.shell('id -u').strip() == '0', 'adb as root', 60)

    def disks():
        return phone.shell('sm list-disks').split()

    def volumes():
        return [line.split() for line in phone.shell('sm list-volumes public').splitlines() if line.startswith('public')]

    if not disks():
        phone.shell('sm set-virtual-disk true')
    phone.until(disks, 'the virtual disk', 60)
    if not volumes():
        phone.shell('sm partition %s public' % disks()[0])
    phone.until(volumes, 'the volume', 60)
    if volumes()[0][1] != 'mounted':
        phone.shell('sm format %s; sm mount %s' % (volumes()[0][0], volumes()[0][0]))
    phone.until(lambda: volumes()[0][1] == 'mounted', 'the volume to mount', 60)
    return volumes()[0][2]


def password(data):
    """The one that the app has put into the file."""
    with tarfile.open(fileobj=io.BytesIO(data)) as archive:
        item = next(item for item in archive if item.name.endswith('/rt/remote.conf'))
        return archive.extractfile(item).read().decode().strip().partition('=')[2]


def main():
    FOLDER.mkdir(parents=True, exist_ok=True)
    phone, start, count = Phone(), time.time(), 0

    def step(name):
        nonlocal count
        count += 1
        phone.picture(FOLDER / ('%02d-%s.png' % (count, name)))
        print('%4.0f s  %s' % (time.time() - start, name), flush=True)

    phone.prepare()
    folder = '/mnt/media_rw/' + drive(phone)
    phone.shell('rm -f %s/%s' % (folder, NAME))
    phone.shell('pm uninstall ' + PACKAGE)
    result = phone.run('install', '-r', str(APK), seconds=300)
    assert b'Success' in result.stdout, result
    try:
        phone.open('MainActivity')
        phone.tap('Switch to English')
        phone.wait('experimental')
        phone.tap('Install from a USB stick')
        phone.wait('An experiment: nobody has tried this')
        step('warning')
        phone.tap('Write to the stick')
        phone.wait('SAVE', 'Save')
        step('where')
        phone.tap('SAVE')
        phone.wait('Written and checked')
        step('written')
        first = phone.run('exec-out', 'cat %s/%s' % (folder, NAME)).stdout
        assert phone.shell('ls ' + folder).split().count(NAME) == 1, phone.shell('ls ' + folder)

        # For a car that is not coded: the same place again, without a question, and the same password
        phone.tap('REMOTE_HMI is not coded')
        phone.wait('This is SRM')
        phone.tap('Write to the stick')
        phone.wait('Written and checked')
        step('uncoded')
        second = phone.run('exec-out', 'cat %s/%s' % (folder, NAME)).stdout
        names = tarfile.open(fileobj=io.BytesIO(second)).getnames()
        assert any(name.endswith('/opt/sys/srm.cfg') for name in names), 'no SRM in the file'
        assert password(first) == password(second)

        for car, data in (('bare', first), ('uncoded', second)):
            headunit('/headunit/car.sh ' + car)
            assert give('/headunit/update.sh', data), 'iDrive does not take the file'
            headunit('/fs/ram3/nbt-aa-slot/nbt_reset')
            login = (HOST, WIFI_PORT, 'admin', password(data))
            phone.until(lambda: json.loads(bridge.state(*login)).get('running') == 'a', 'the plug-in in a car: ' + car, 90)
            now = json.loads(bridge.state(*login))
            assert now['slots']['a']['version'] == PACK['version'], now
            print('%4.0f s  runs in the car: %s' % (time.time() - start, car), flush=True)

        # The app knows the way in now
        phone.shell('input keyevent KEYCODE_BACK')
        phone.wait('Connect over Wi-Fi')
        step('ready')

        # Over the cable into a car that is not coded and whose port 31 is from HU Tool. That port is gone after the
        # restart, and the app has to find the other one by itself.
        headunit('/headunit/car.sh uncoded hutool')
        phone.open('MainActivity')
        phone.tap('Connection settings')
        phone.wait('Head unit address')
        phone.fill(['10.0.2.2', PORT])
        phone.tap('Connect', whole=True)
        phone.wait('Ready to update')
        phone.tap('REMOTE_HMI is not coded')
        phone.wait('This is SRM')
        step('cable-uncoded')
        phone.tap('Install', whole=True)
        phone.wait('Now restart the head unit', seconds=300)
        phone.tap('Restart the head unit')
        phone.wait('Done', seconds=180)
        step('cable-done')
        assert not json.loads(bridge.state(HOST, PORT, 'root', ''))['ok'], 'port 31 should be closed'
        assert headunit('sed -n "s/^running=//p" "$INFO"').strip() == 'a'
        phone.no_crash()
    except BaseException:
        phone.picture(FOLDER / 'failed.png')
        raise
    finally:
        phone.shell('sm set-virtual-disk false')
        (FOLDER / 'logcat.txt').write_bytes(phone.run('logcat', '-d', '-v', 'time').stdout)
    print('PASS')


if __name__ == '__main__':
    main()
