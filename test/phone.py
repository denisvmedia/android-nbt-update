"""The emulator, through adb. It presses buttons by the text on them, as a user finds them."""
import os
import re
import subprocess
import time
import xml.etree.ElementTree as ET

EDITION = os.environ.get('EDITION', 'stable')
PACKAGE = 'dev.nbtupdate.experimental.debug' if EDITION == 'experimental' else 'dev.nbtupdate.debug'
DUMP = '/data/local/tmp/screen.xml'


class Phone:
    def __init__(self):
        self.adb = [os.environ.get('ADB', 'adb')] + (['-s', os.environ['SERIAL']] if os.environ.get('SERIAL') else [])
        # The tests install, uninstall and switch the network off: never on somebody's own phone
        assert self.shell('getprop ro.boot.qemu; getprop ro.kernel.qemu').split()[:1] == ['1'], 'not an emulator'

    def run(self, *arguments, seconds=120):
        return subprocess.run(self.adb + list(arguments), capture_output=True, timeout=seconds)

    def shell(self, command, seconds=120):
        return self.run('shell', command, seconds=seconds).stdout.decode('utf-8', 'replace')

    def prepare(self):
        self.until(lambda: self.shell('getprop sys.boot_completed').strip() == '1', 'the start', 300)
        self.until(lambda: 'auncher' in self.shell('input keyevent KEYCODE_WAKEUP KEYCODE_HOME') + self.focus(),
                   'the home screen', 300)
        self.shell('settings put global hide_error_dialogs 1; settings put global window_animation_scale 0; settings put global transition_animation_scale 0; '
                   'settings put global animator_duration_scale 0; svc power stayon true; input keyevent KEYCODE_WAKEUP; '
                   'wm dismiss-keyguard; settings put secure immersive_mode_confirmations confirmed')
        self.run('logcat', '-b', 'all', '-c')

    def settle(self, seconds):
        time.sleep(seconds)

    def until(self, done, what, seconds):
        end = time.time() + seconds
        while time.time() < end:
            if done():
                return
            time.sleep(0.3)
        raise AssertionError('Waited %d s for %s. In front: %s' % (seconds, what, self.focus()))

    def focus(self):
        return ' '.join(line for line in self.shell('dumpsys window').splitlines() if 'mCurrentFocus' in line)

    def open(self, activity):
        """Starts the app anew. A slow emulator may miss the first try."""
        self.shell('am force-stop ' + PACKAGE)
        for _ in range(3):
            self.shell('am start -n %s/dev.nbtupdate.%s' % (PACKAGE, activity))
            try:
                return self.until(lambda: PACKAGE in self.focus(), activity, 60)
            except AssertionError as error:
                print(error, flush=True)
        raise AssertionError(activity + ' does not open')

    def picture(self, path):
        data = self.run('exec-out', 'screencap', '-p').stdout
        assert data.startswith(b'\x89PNG'), 'no picture for %s' % path
        path.write_bytes(data)

    def screen(self):
        """[(text, class, middle)] of everything with a text or a description."""
        text = self.shell('uiautomator dump %s > /dev/null 2>&1; cat %s; rm -f %s' % (DUMP, DUMP, DUMP))
        if '<?xml' not in text:
            return []
        found = []
        for node in ET.fromstring(text[text.index('<?xml'):]).iter('node'):
            left, top, right, bottom = map(int, re.findall(r'\d+', node.get('bounds')))
            name = node.get('text') or node.get('content-desc') or ''
            if name or node.get('class').endswith('EditText'):
                found.append((name, node.get('class'), ((left + right) // 2, (top + bottom) // 2)))
        return found

    def texts(self):
        return [name for name, _, _ in self.screen() if name]

    def wait(self, *names, seconds=90):
        """The first of these texts that shows up, by how it begins."""
        end = time.time() + seconds
        seen = []
        while time.time() < end:
            seen = self.screen() or seen
            for item in seen:
                if item[0].startswith(names):
                    return item
            time.sleep(0.5)
        raise AssertionError('Waited %d s for %s. On the screen: %s' % (seconds, names, [item[0] for item in seen]))

    def tap(self, name, seconds=60, whole=False):
        """Scrolls down to it when it is not on the screen. whole: the text is no more than that."""
        end = time.time() + seconds
        while time.time() < end:
            seen = self.screen()
            hits = [item for item in seen if item[0] == name or not whole and item[0].startswith(name)]
            if hits:
                self.shell('input tap %d %d' % hits[-1][2])
                return
            self.shell('input swipe 500 1500 500 900 200')
        raise AssertionError('No "%s" on the screen: %s' % (name, self.texts()))

    def fill(self, values):
        """Types into the fields from the top, and puts the keyboard away."""
        for index, value in enumerate(values):
            fields = []

            def found():
                fields[:] = [item for item in self.screen() if item[1].endswith('EditText')]
                return len(fields) > index

            self.until(found, 'field %d' % (index + 1), 60)      # a busy emulator does not always answer
            self.shell('input tap %d %d' % fields[index][2])
            time.sleep(0.5)
            self.shell('input keyevent KEYCODE_MOVE_END; input keyevent %s; input text %s' % ('KEYCODE_DEL ' * 20, value))
        # Without a keyboard on the screen "back" would close the page
        if 'mInputShown=true' in self.shell('dumpsys input_method'):
            self.shell('input keyevent KEYCODE_BACK')

    def no_crash(self):
        crash = self.shell('logcat -b crash -d')
        assert 'dev.nbtupdate' not in crash, crash
