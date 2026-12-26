"""Whether the app still fits this release: its installer's functions, its package, and the texts of its programs."""
import ast
import json
import re
import shutil
import tempfile
import unittest
import zipfile
from pathlib import Path

import support
from support import ARCHIVE, FOLDER, PACK, PAYLOAD, PYTHON, TERMUX, bridge


def content(*names):
    return b'\n'.join((PAYLOAD / name).read_bytes() for name in names).decode('latin-1')


class Installer(unittest.TestCase):
    def test_has_what_the_app_calls(self):
        self.assertEqual(bridge.lacks(bridge.installer), [])
        self.assertEqual(bridge.lacks(bridge.installer, bridge.STICK_NAMES, bridge.STICK_CALLS), [])

    def test_the_list_of_calls_is_complete(self):
        """bridge.NAMES and CALLS against the code itself, so that lacks() cannot miss a change."""
        used = set()
        for path in [TERMUX / (name + '.py') for name in bridge.MODULES[1:]] + [PYTHON / 'bridge.py']:
            tree = ast.parse(path.read_text())
            alias = 'installer' if path.name == 'bridge.py' else 'nbt'
            used |= {node.attr for node in ast.walk(tree) if isinstance(node, ast.Attribute)
                     and isinstance(node.value, ast.Name) and node.value.id == alias}
        listed = [*bridge.NAMES, *bridge.CALLS, *bridge.STICK_NAMES, *bridge.STICK_CALLS]
        self.assertEqual(used - {'refused'}, set(listed))

    def test_guard_still_refuses(self):
        for command in ('rm -rf /', 'rm -rf /var/opt/hmi', 'mount -uw /fs/sda0', 'shutdown'):
            self.assertIsNotNone(bridge.installer.refused(command), command)


class Package(unittest.TestCase):
    def test_version_is_the_archives(self):
        self.assertIn(PACK['version'].partition('+')[0], ARCHIVE.name)

    def test_progress_covers_every_file(self):
        self.assertGreater(PACK['files'], 40)
        files = [path for path in PAYLOAD.rglob('*') if path.is_file()]
        self.assertGreater(len(files), 40)

    def test_loader_knows_the_waiting_package(self):
        """What test/headunit/reboot.sh does is only worth something while the real loader does the same."""
        loader = content('plugin/libNbtAndroidAuto.so')
        for word in ('/NbtAndroidAutoUpdate/request', '/NbtAndroidAutoUpdate/slot/version', 'install ',
                     '%s/slot-%c/unproven', '/fs/ram3/nbt-aa-slot-info', 'aa_svc_skip_redundant_install'):
            self.assertTrue(word in loader, word)

    def test_programs_write_what_the_app_reads(self):
        for program, words in {
            'slot/nbt_cluster': ['[cluster] detected %s', 'the colour HUD layout', 'the plain layout'],
            'slot/nbt_wifi': ['access point "%s" up on channel', 'wrong MIC'],
            'slot/nbt_btlink': ['AA_BT_REGISTERED', 'AA_BT_SERVICE_REQUEST service=', 'AA_BT_WIFI_INFO_SENT',
                                'AA_BT_CONNECT_STATUS status=', 'not-ticked-for-wireless'],
            'slot/oneplus_native': ['AA_WIFI_LISTENING', 'AA_WIFI_PHONE_LEASE', 'AA_WIFI_CONNECTED mode=',
                                    'AA_WIFI_SESSION_END'],
            'slot/native_service': ['local wireless: with %s'],
            'slot/nbt_remote': ['remote.conf', 'ssh-server'],
        }.items():
            text = content(program)
            for word in words:
                self.assertTrue(word in text, '%s does not have "%s"' % (program, word))


class Switching(unittest.TestCase):
    """The app goes from one release to another while it runs, and keeps the old one when the new one is no good."""

    def setUp(self):
        self.folder = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.folder, True)
        self.addCleanup(bridge.prepare, str(ARCHIVE), str(FOLDER))

    def repack(self, name, change):
        """A copy of the archive with change(path in the archive, bytes) -> bytes or None."""
        target = self.folder / name
        with zipfile.ZipFile(ARCHIVE) as source, zipfile.ZipFile(target, 'w') as copy:
            for item in source.infolist():
                data = change(item.filename, source.read(item))
                if data is not None:
                    copy.writestr(item, data)
        return str(target)

    def refuse(self, archive):
        before = bridge.installer, bridge.nbt, bridge.wifi
        with self.assertRaises(Exception) as caught:
            bridge.prepare(archive, str(FOLDER))
        self.assertEqual((bridge.installer, bridge.nbt, bridge.wifi), before)
        import nbt
        self.assertIs(nbt, bridge.nbt)
        self.assertEqual(bridge.installer.load_manifest()['version'], PACK['version'])
        return str(caught.exception)

    def test_newer(self):
        def newer(path, data):
            return re.sub(rb'("version": *")[^"]+', rb'\g<1>2099.01.01.999-0badcafe', data) \
                if path.endswith('payload/manifest.json') else data
        before = bridge.installer
        answer = json.loads(bridge.prepare(self.repack('newer.zip', newer), str(FOLDER)))
        self.assertEqual(answer, {'version': '2099.01.01.999-0badcafe', 'files': PACK['files']})
        self.assertIsNot(bridge.installer, before)
        self.assertIs(bridge.nbt.nbt, bridge.installer)
        self.assertIs(bridge.access.wifi, bridge.wifi)
        self.assertEqual([path.name for path in FOLDER.iterdir()], ['newer'])

    def test_damaged_file(self):
        self.assertIn('nbt_wifi', self.refuse(self.repack(
            'damaged.zip', lambda path, data: data[:-1] + b'?' if path.endswith('/nbt_wifi') else data)))

    def test_missing_file(self):
        self.refuse(self.repack('missing.zip', lambda path, data: None if path.endswith('/nbt_wifi') else data))

    def test_changed_installer(self):
        for old, new, name in ((b'def install(nbt, log, ', b'def install(nbt, log, car, ', 'install'),
                               (b'SLOT_PROVEN', b'SLOT_FINE', 'SLOT_PROVEN'), (b'def slot_state(', b'def slots(', 'slot_state')):
            changed = self.repack('changed.zip', lambda path, data: data.replace(old, new)
                                  if path.endswith('nbt_aa_installer.py') else data)
            self.assertIn(name, self.refuse(changed))

    def test_not_an_archive(self):
        (self.folder / 'broken.zip').write_bytes(b'PK\x03\x04 cut off')
        self.refuse(str(self.folder / 'broken.zip'))


if __name__ == '__main__':
    unittest.main()
