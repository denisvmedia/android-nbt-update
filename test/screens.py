#!/usr/bin/env python3
"""Pictures of every screen of the app, without a car: test/screens.py FOLDER [FIRST]

Goes through GalleryActivity of the debug APK, in English and light, then in Russian and dark, from page FIRST on. Needs a
running emulator with the debug APK. ADB and SERIAL in the environment choose another adb or device, EDITION=experimental
the other edition.
"""
import re
import sys
from pathlib import Path

from phone import PACKAGE, Phone


def main():
    folder = Path(sys.argv[1])
    first = int(sys.argv[2]) if len(sys.argv) > 2 else 0
    folder.mkdir(parents=True, exist_ok=True)
    phone = Phone()
    phone.prepare()
    count = first + 1      # until the app has said how many there are
    taken = 0
    for code, night in (('en', False), ('ru', True)):
        phone.open('GalleryActivity')
        page = first
        while page < count:
            phone.shell('am start -n %s/dev.nbtupdate.GalleryActivity --ei page %d --ez night %s --es language %s'
                        % (PACKAGE, page, 'true' if night else 'false', code))
            name = '%s-%02d' % (code, page)
            phone.until(lambda: 'shows ' + name in phone.shell('logcat -d -s Gallery'), name, 60)
            count = int(re.search(r'shows %s of (\d+)' % name, phone.shell('logcat -d -s Gallery')).group(1))
            phone.settle(0.5)      # a sheet slides in
            phone.picture(folder / (name + '.png'))
            taken += 1
            page += 1
    phone.no_crash()
    print('%d pictures in %s' % (taken, folder))


if __name__ == '__main__':
    main()
