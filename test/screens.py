#!/usr/bin/env python3
"""Pictures of every screen of the app, without a car: test/screens.py FOLDER

Goes through GalleryActivity of the debug APK, in English and light, then in Russian and dark. Needs a running emulator with
the debug APK. ADB and SERIAL in the environment choose another adb or device.
"""
import re
import sys
from pathlib import Path

from phone import PACKAGE, Phone

ROOT = Path(__file__).resolve().parent.parent
GALLERY = ROOT / 'app/app/src/debug/java/dev/nbtupdate/GalleryActivity.kt'


def pages():
    """How many pages there are: the entries of its list."""
    source = GALLERY.read_text()
    listed = source[source.index('val pages get() = listOf('):source.index('val sheets = ')]
    return len(re.findall(r'^            (?:inCar|onAir)\.copy\(', listed, re.M))


def main():
    folder = Path(sys.argv[1])
    folder.mkdir(parents=True, exist_ok=True)
    phone = Phone()
    phone.prepare()
    count = pages()
    for code, night in (('en', False), ('ru', True)):
        phone.open('GalleryActivity')
        for page in range(count):
            phone.shell('am start -n %s/dev.nbtupdate.GalleryActivity --ei page %d --ez night %s --es language %s'
                        % (PACKAGE, page, 'true' if night else 'false', code))
            name = '%s-%02d' % (code, page)
            phone.until(lambda: 'shows ' + name in phone.shell('logcat -d -s Gallery'), name, 60)
            phone.settle(0.5)      # a sheet slides in
            phone.picture(folder / (name + '.png'))
    phone.no_crash()
    print('%d pictures in %s' % (2 * count, folder))


if __name__ == '__main__':
    main()
