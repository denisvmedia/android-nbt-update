"""The shared Python part without a head unit: what it reads out of answers, what it sends, and the English texts."""
import ast
import hashlib
import io
import json
import re
import tarfile
import tempfile
import types
import unittest
import zipfile
from pathlib import Path
from unittest import mock

from support import PYTHON, TERMUX, bridge
import about
import access
import english
import nbt
import nbt_aa_installer as installer
import uncoded
import wireless


class _Sink:
    def line(self, text):
        pass


def answering(parts, code=0):
    """A head unit that gives the same answer to everything and remembers what it was asked."""
    sent = []

    def run(command, check=True, **more):
        sent.append(command)
        return code, ''.join('@@%s\n%s\n' % part for part in parts.items()).encode(), b''

    return types.SimpleNamespace(run=run, sent=sent)


class About(unittest.TestCase):
    def test_software(self):
        for text, want in (('NBT_K15072A\n', 'NBT_K15072A'), ('Version: NBT_K15072A (rel)\r\n', 'NBT_K15072A'),
                           ('', None), ('NBTevo_W19354A', None), ('HU_NBT', None), ('NBT_K1507', None)):
            self.assertEqual(about.software(text), want, text)

    def test_is_evo(self):
        for text, want in (('NBTevo_W19354A', True), ('Version: NBTEVO_X (rel)', True), ('NBT_K15072A', False),
                           ('', False), ('HU_NBT', False)):
            self.assertEqual(about.is_evo(text), want, text)

    def test_cluster(self):
        found = '[cluster] detected 6WA (FktIDs=1 C01=0 C04(17)=0, its op 0, after 9 ms)\n'
        for line, layout in (
                ('', None),
                ('[cluster] area 0x15: 286 x 150, the colour HUD layout after 229 ms\n', 'colour'),
                ('[cluster] area 0x15: refused or another size, the plain layout after 80 ms\n', 'plain'),
                ('[cluster] its function list ends in C00-C07: the colour HUD layout\n', 'colour'),
                ('[cluster] cluster-f15-hud-off: the plain layout stays\n', 'plain'),
                ("   9.100 [cluster] the plain layout's fields are refused (3 times): the colour HUD layout from here on\n",
                 'colour')):
            self.assertEqual(about.cluster(found + line), ('6WA', layout), line)
        self.assertEqual(about.cluster(''), (None, None))

    def test_restarts(self):
        listing = ('-rw-r--r-- 1 root root 1 Dec 25 15:50 wd_err_x86_1523815.log\n'
                   '-rw-r--r-- 1 root root 1 Dec 25 15:50 wd_err_x86_344146.log\n'
                   '-rw-r--r-- 1 root root 1 Dec 25 15:49 wd_warn_x86_344146.log\n'
                   '-rw-r--r-- 1 root root 1 Nov  2  2013 wd_err_x86_1.log\n')
        self.assertEqual(about.restarts(listing), ['Dec 25 15:50', 'Nov 2 2013'])

    def test_collect(self):
        unit = answering({'software': 'NBT_K15072A', 'system': 'QNX hu-intel 6.5.0 2013/07/12-16:53:36EDT x86pc x86',
                          'slot': 'running=a', 'a': '2026.12.24.150-31509936', 'b': '2026.12.21.126-5901f8ab',
                          'cluster': '[cluster] detected 6WA (FktIDs=1)', 'dpi': '150',
                          'wifi': ' 1.0 wifi: access point "BMW 12345" up on channel 36, BSSID 02:00:00:00:00:01'})
        known = dict(about.collect(unit))
        self.assertEqual(known, {'nbt': 'NBT_K15072A', 'plugin': '2026.12.24.150-31509936', 'cluster': '6WA',
                                 'spare': '2026.12.21.126-5901f8ab', 'channel': '36', 'dpi': '150',
                                 'system': 'QNX 6.5.0, 2013/07/12'})
        for command in unit.sent:
            self.assertIsNone(installer.refused(command), command)


class Logs(unittest.TestCase):
    def save(self, unit):
        with tempfile.TemporaryDirectory() as folder, \
                mock.patch.object(installer, 'save_logs', lambda unit, log, target: zipfile.ZipFile(target, 'w').close()), \
                mock.patch.object(wireless, 'add_to_zip'):
            target = Path(folder) / 'logs.zip'
            nbt.save_logs(unit, str(target))
            return zipfile.ZipFile(io.BytesIO(target.read_bytes())).read('car.txt').decode()

    def test_facts(self):
        self.assertEqual(self.save(answering({'software': 'NBT_K15072A'})), 'nbt: NBT_K15072A\n')

    def test_without_the_version_file(self):
        text = self.save(answering({'software': '', 'folder': '-rw-r--r-- other_version.txt'}))
        self.assertIn('No NBT version', text)
        self.assertIn('other_version.txt', text)

    def test_link_gone(self):
        with mock.patch.object(wireless, 'read', side_effect=OSError('link gone')):
            self.assertIn('Not read', self.save(answering({})))


class Failures(unittest.TestCase):
    """What the app tells the user depends on the kind."""

    def kind(self, error, cause=None, active=True):
        try:
            raise error from cause
        except Exception as raised:
            transport = types.SimpleNamespace(is_active=lambda: active)
            unit = types.SimpleNamespace(client=types.SimpleNamespace(get_transport=lambda: transport))
            return bridge.failure(raised, unit)['kind']

    def test_kinds(self):
        error = bridge.installer.InstallError
        ssh = bridge.installer.paramiko.SSHException
        for want, got in (
                ('dropped', self.kind(EOFError())),
                ('dropped', self.kind(ssh('gone'))),
                ('dropped', self.kind(error('Timeout: cat x'))),
                ('dropped', self.kind(error('The head unit no longer answers (connection closed)'), EOFError())),
                ('dropped', self.kind(error('some other words'), active=False)),
                ('other', self.kind(error('Checksum mismatch: nbt_wifi'))),
                ('unsupported', self.kind(error('Unsupported head unit: no Cinemo'))),
                ('password', self.kind(error('Login failed'), ssh('Authentication failed.'))),
                ('unreachable', self.kind(bridge.nbt.Unreachable('no answer'), OSError()))):
            self.assertEqual(got, want)
        self.assertEqual(bridge.failure(error('before the login'))['kind'], 'other')


class Access(unittest.TestCase):
    AP = 'ssid BMW 12345\npassphrase abcdefgh12345678\nchannel 36\n'

    def unit(self, conf='', flags='', ap=AP, able=True):
        unit = answering({'slot': 'running=a', 'a': 'dropbear' if able else 'x', 'flags': flags, 'conf': conf, 'ap': ap})
        unit.files = {}

        def put(data, target, mode):
            unit.files[target] = data.decode()
            unit.sent.append('PUT ' + target)

        unit.put = put
        return unit

    def test_open(self):
        unit = self.unit(conf='# mine\nfps=2\npassword=admin')
        got = access.open_wifi(unit)
        self.assertEqual((got['ssid'], got['key'], got['user'], got['host'], got['port']),
                         ('BMW 12345', 'abcdefgh12345678', 'admin', '192.168.105.1', 8000))
        self.assertRegex(got['password'], '^[a-z2-9]{16}$')
        self.assertEqual(unit.files[access.CONF], '# mine\nfps=2\npassword=%s\n' % got['password'])
        # The password is in place before the port opens, and never part of a command
        changes = [command for command in unit.sent if command.startswith(('PUT', 'touch'))]
        self.assertEqual(changes[0], 'PUT ' + access.CONF)
        for command in unit.sent:
            self.assertNotIn(got['password'], command)
            if not command.startswith('PUT'):
                self.assertIsNone(installer.refused(command), command)
        self.assertNotEqual(access.open_wifi(self.unit())['password'], got['password'])

    def test_own_password_stays(self):
        unit = self.unit(conf='user=me\npassword=my own=secret\nport=8123\n')
        got = access.open_wifi(unit)
        self.assertEqual((got['user'], got['password'], got['port'], unit.files), ('me', 'my own=secret', 8123, {}))

    def test_refusals(self):
        for unit in (self.unit(able=False), self.unit(ap='')):
            with self.assertRaises(installer.InstallError):
                access.open_wifi(unit)
            self.assertEqual((unit.files, [command for command in unit.sent if 'touch' in command]), ({}, []))

    def test_state(self):
        def state(**more):
            return access.state(dict(dict(able=True, flags='web-server\nssh-server', conf='password=x',
                                          runs='nbt_remote --service', ram='dropbear\nnbt_remote'), **more))
        self.assertEqual(state(), {'able': True, 'open': True, 'live': True})
        self.assertFalse(state(conf='')['open'])
        self.assertFalse(state(flags='web-server')['open'])
        self.assertFalse(state(runs='')['live'])
        self.assertFalse(state(ram='nbt_remote')['live'])

    def test_close(self):
        unit = self.unit()
        access.close_wifi(unit)
        self.assertIsNone(installer.refused(unit.sent[-1]))
        self.assertIn('ssh-server', unit.sent[-1])


class Stick(unittest.TestCase):
    """The update file for a USB stick: the installer's own, with our four settings."""

    def build(self, *login):
        with tempfile.TemporaryDirectory() as folder:
            answer = json.loads(bridge.update_file(str(Path(folder) / 'stick.bin'), *(login or ('', ''))))
            data = (Path(folder) / 'stick.bin').read_bytes()
        self.assertEqual(hashlib.sha256(data).hexdigest(), answer['sha256'])
        self.assertRegex(answer['name'], r'^UPD\d{5}\.BIN$')
        archive = tarfile.open(fileobj=io.BytesIO(data))
        return answer['access'], archive, {
            item.name.partition('/423/114/')[2]: archive.extractfile(item).read() for item in archive if '/423/114/' in item.name}

    def test_content(self):
        login, archive, files = self.build()
        plain = tarfile.open(fileobj=io.BytesIO(installer.build_swip_update(installer.load_manifest(), 'auto')))
        settings = 'opt/hmi/data/rw/NbtAndroidAutoUpdate/rt/'
        ours = {settings + name for name in ('web-server', 'ssh-server', 'wifi.psk', 'remote.conf')}
        names, before = [item.name for item in archive], [item.name for item in plain]
        self.assertEqual({name.partition('/423/114/')[2] for name in set(names) - set(before)}, ours)
        # iDrive follows the link into /var, and the request comes last: a file cut short is never installed
        self.assertEqual((names[0], archive.getmembers()[0].linkname, names[-1]), (before[0], '/var', before[-1]))
        self.assertEqual(files['opt/hmi/data/rw/NbtAndroidAutoUpdate/request'], b'install auto\n')
        self.assertEqual(files[settings + 'wifi.psk'].decode(), login['key'] + '\n')
        self.assertEqual(access.settings(files[settings + 'remote.conf'].decode())['password'], login['password'])
        modes = {item.name.rpartition('/')[2]: item.mode for item in archive}
        self.assertEqual((modes['wifi.psk'], modes['remote.conf']), (0o600, 0o600))

    def test_without_coding(self):
        """SRM's two files on top, and nothing else is different."""
        login, _, files = self.build()
        srm = self.build(login['password'], login['key'], True)[2]
        added = {name for name in srm if name not in files}
        self.assertEqual({name.rpartition('/')[2] for name in added}, {'srm.cfg', 'libnbt_aa_guard.so'})
        self.assertIn('opt/sys/srm.cfg', added)

    def test_login(self):
        one, other = self.build()[0], self.build()[0]
        for name in ('password', 'key'):
            self.assertRegex(one[name], '^[a-z2-9]{16}$')
            self.assertNotEqual(one[name], other[name])
        self.assertNotEqual(one['password'], one['key'])
        self.assertEqual({name: one[name] for name in ('ssid', 'named', 'host', 'port', 'user')},
                         {'ssid': 'BMW ', 'named': False, 'host': '192.168.105.1', 'port': 8000, 'user': 'admin'})
        # A second stick for the same car
        again = self.build(one['password'], one['key'])[0]
        self.assertEqual((again['password'], again['key']), (one['password'], one['key']))

    def test_the_package_is_not_changed(self):
        self.build()
        self.assertNotIn('remote.conf', str([entry['target'] for entry in installer.load_manifest()['files']]))


class Settings(unittest.TestCase):
    """Reading and writing the audio gain and the persistent-logging flag, as files under NbtAndroidAutoRT."""

    def unit(self, gain='', logging=False):
        files, sent = {}, []

        def run(command, check=True, **more):
            sent.append(command)
            if command.startswith('rm '):
                for name in (bridge.GAIN_FILE, bridge.SESSION_LOGS):
                    files.pop(name, None) if name in command else None
                return 0, b'', b''
            out = '@@gain\n%s\n@@logging\n%s\n' % (gain, 'x' if logging else '')
            return 0, out.encode(), b''

        def put(data, target, mode):
            files[target.rsplit('/', 1)[1]] = data.decode()
            sent.append('PUT ' + target)

        return types.SimpleNamespace(run=run, put=put, files=files, sent=sent)

    @staticmethod
    def _session(unit):
        def run(work, *a):
            try:
                return json.dumps(dict(work(unit) or {}, ok=True))
            except Exception as exc:
                return json.dumps({'ok': False, 'kind': 'other', 'detail': str(exc)})
        return run

    def read(self, unit):
        with mock.patch.object(bridge, 'installer', installer), mock.patch.object(bridge, 'wifi', wireless), \
                mock.patch.object(bridge, 'session', self._session(unit)):
            return json.loads(bridge.settings('h', 1, 'root', ''))

    def act(self, name, unit, *args):
        with mock.patch.object(bridge, 'installer', installer), mock.patch.object(bridge, 'session', self._session(unit)):
            return json.loads(getattr(bridge, name)('h', 1, 'root', '', *args, _Sink()))

    def test_read(self):
        self.assertEqual(self.read(self.unit(gain='6')), {'ok': True, 'gain': 6, 'logging': False})
        self.assertEqual(self.read(self.unit(gain='', logging=True))['gain'], 0)
        self.assertTrue(self.read(self.unit(logging=True))['logging'])
        self.assertEqual(self.read(self.unit(gain='bad'))['gain'], 0)

    def test_set_gain(self):
        unit = self.unit()
        self.assertEqual(self.act('set_gain', unit, 6)['gain'], 6)
        self.assertEqual(unit.files[bridge.GAIN_FILE], '6\n')
        self.act('set_gain', unit, 0)
        self.assertNotIn(bridge.GAIN_FILE, unit.files)
        for bad in (1, 25, -30):
            self.assertFalse(self.act('set_gain', unit, bad)['ok'])
        for command in unit.sent:
            if not command.startswith('PUT'):
                self.assertIsNone(installer.refused(command), command)

    def test_set_logging(self):
        unit = self.unit()
        self.act('set_logging', unit, True)
        self.assertEqual(unit.files[bridge.SESSION_LOGS], '')
        self.act('set_logging', unit, False)
        self.assertNotIn(bridge.SESSION_LOGS, unit.files)


class Uncoded(unittest.TestCase):
    """The way in that is opened before SRM takes srm.cfg."""
    HUTOOL = '<SRM-config><ToolSpec><Name>/../var/opt/sys/libsrm</Name></ToolSpec></SRM-config>'

    def prepare(self, **parts):
        unit = answering(dict(dict(config='', conf='', ap='', psk=''), **parts))
        unit.files = {}

        def put(data, target, mode):
            unit.files[target.rpartition('/')[2]] = (data.decode(), mode)
            unit.sent.append('PUT ' + target)

        unit.put = put
        login = uncoded.prepare(unit)
        for command in unit.sent:
            self.assertNotIn(login['password'], command)
            if not command.startswith('PUT'):
                self.assertIsNone(installer.refused(command), command)
        return unit, login

    def test_fresh_car(self):
        unit, login = self.prepare(config=self.HUTOOL)
        self.assertEqual((login['ssid'], login['named'], login['port'], login['user']), ('BMW ', False, 8000, 'admin'))
        self.assertEqual(unit.files, {'remote.conf': ('password=%s\n' % login['password'], '600'),
                                      'wifi.psk': (login['key'] + '\n', '600')})
        changes = [command.split()[0] for command in unit.sent if command.startswith(('cp', 'PUT', 'touch'))]
        self.assertEqual((changes[0], changes[-1]), ('cp', 'touch'), 'the port opens before its password is there')

    def test_what_is_there_stays(self):
        unit, login = self.prepare(conf='password=mine\n', ap='ssid BMW 12345\npassphrase abcdefgh12345678\n')
        self.assertEqual((login['ssid'], login['named'], login['key'], login['password'], unit.files),
                         ('BMW 12345', True, 'abcdefgh12345678', 'mine', {}))

    def test_no_copy_of_our_own_config(self):
        ours = '<Value>%s</Value>' % installer.SRM_GUARD
        self.assertFalse([command for command in self.prepare(config=ours)[0].sent if command.startswith('cp')])
        self.assertTrue(uncoded.used(answering({'config': ours})))
        self.assertFalse(uncoded.used(answering({'config': self.HUTOOL})))


class English(unittest.TestCase):
    """The app shows these texts in both languages. The menu of nbt.py is Russian only."""

    def test_every_text(self):
        unwrapped = set()
        for path in (TERMUX / 'wireless.py', TERMUX / 'access.py', PYTHON / 'bridge.py'):
            tree = ast.parse(path.read_text())
            docs = {id(node.body[0].value) for node in ast.walk(tree)
                    if isinstance(node, (ast.Module, ast.FunctionDef)) and node.body and isinstance(node.body[0], ast.Expr)}
            inside = {id(part) for node in ast.walk(tree) if isinstance(node, ast.Call)
                      and getattr(node.func, 'id', '') == 'tr' for part in ast.walk(node)}
            for node in ast.walk(tree):
                if isinstance(node, ast.Constant) and isinstance(node.value, str) and id(node) not in docs \
                        and re.search('[А-Яа-яЁё]', node.value):
                    self.assertIn(node.value, english.ENGLISH, path.name)
                    if id(node) not in inside:
                        unwrapped.add(node.value)
        self.assertEqual(unwrapped, {title for _, title, _ in wireless.STEPS if re.search('[А-Яа-яЁё]', title)})

    def test_formats_match(self):
        for russian, translated in english.ENGLISH.items():
            self.assertEqual(re.findall('%[sd]', russian), re.findall('%[sd]', translated), russian)
            self.assertNotRegex(translated, '[А-Яа-яЁё]')


if __name__ == '__main__':
    unittest.main()
