"""The release's real installer against the stand-in head unit, through the same functions the app calls.

Needs the container of test/headunit, see support.py for its name and ports. Takes about two minutes.
"""
import hashlib
import json
import tempfile
import threading
import time
import unittest
import zipfile
from pathlib import Path

from support import HOST, PACK, PAYLOAD, PORT, WIFI_PORT, Sink, bridge, give, headunit

OLD = '2026.12.24.150-31509936'
LOGIN = (HOST, PORT, 'root', '')
FACTS = json.dumps({'bluetooth': True, 'android_auto': '18', 'cars': [{'name': 'BMW 12345', 'wireless': True}]})


def state(login=LOGIN):
    return json.loads(bridge.state(*login))


def files(folder):
    """{path: sha256} of a folder in the stand-in."""
    lines = headunit('cd "%s" 2>/dev/null && find . -type f -exec sha256sum {} +; true' % folder).splitlines()
    return {line[66:].removeprefix('./'): line[:64] for line in lines}


def shipped(part):
    return {str(path.relative_to(PAYLOAD / part)): hashlib.sha256(path.read_bytes()).hexdigest()
            for path in (PAYLOAD / part).rglob('*') if path.is_file()}


class HeadUnit(unittest.TestCase):
    maxDiff = 2000

    def setUp(self):
        self.wait(lambda: headunit('pgrep -f "[r]eboot.sh" || true').strip() == '', 'the last start to end')
        headunit('/headunit/car.sh')
        self.wait(lambda: state()['ok'], 'the stand-in')

    def wait(self, done, what, seconds=60):
        end = time.time() + seconds
        while time.time() < end:
            if done():
                return
            time.sleep(0.5)
        self.fail('Waited %d s for %s' % (seconds, what))

    def install(self):
        sink = Sink()
        answer = json.loads(bridge.install(*LOGIN, sink))
        self.assertTrue(answer['ok'], answer)
        self.assertEqual([step[0] for step in sink.steps], list(range(PACK['files'])), 'the progress skips or repeats')
        self.assertEqual({step[1] for step in sink.steps}, {PACK['files']})
        return sink

    def boots(self):
        return headunit('cat "$STATE/boots" 2>/dev/null || echo 0').strip()

    def reboot_cycle(self):
        """Reboot and wait until the stand-in has really cycled, past the second the old boot still answers."""
        before = self.boots()
        self.assertTrue(json.loads(bridge.reboot(*LOGIN, Sink()))['ok'])
        self.wait(lambda: self.boots() != before, 'the restart', 90)

    def restart(self):
        """The states the app sees until the new version is settled."""
        self.assertTrue(json.loads(bridge.reboot(*LOGIN, Sink()))['ok'])
        seen = []

        def settled():
            now = state()
            if not now['ok']:
                return False
            seen.append(now)
            running = now['running']
            return running in ('a', 'b') and now['booted'] and not now['staged'] and (
                now['slots'][running]['proven'] or running != now['booted'])

        self.wait(settled, 'the new version')
        return seen

    def test_state(self):
        now = state()
        self.assertEqual((now['running'], now['booted'], now['selected'], now['staged']), ('a', 'a', 'a', None))
        self.assertEqual(now['slots']['a'], {'version': OLD, 'proven': True})
        self.assertEqual((now['software'], now['ticked']), ('NBT_K15072A', True))
        self.assertEqual(now['access'], {'able': True, 'open': False, 'live': False})

    def test_wrong_password(self):
        answer = json.loads(bridge.state(HOST, PORT, 'root', 'not this one'))
        self.assertEqual((answer['ok'], answer['kind']), (False, 'password'))

    def test_nobody_there(self):
        answer = json.loads(bridge.state(HOST, 1, 'root', ''))
        self.assertEqual((answer['ok'], answer['kind']), (False, 'unreachable'))

    def test_update(self):
        running = files('$RT/slot-a')
        self.install()
        # Handed over: every file has arrived and nothing of the running version has changed
        self.assertEqual(state()['staged'], PACK['version'])
        self.assertEqual(files('$RT/slot-a'), running)
        waiting = files('$UPDATE/slot')
        waiting.pop('version')
        self.assertEqual(waiting, shipped('slot'))
        self.assertEqual(files('$UPDATE/plugin'), shipped('plugin'))

        now = self.restart()[-1]
        self.assertEqual((now['running'], now['booted'], now['selected']), ('b', 'b', 'b'))
        self.assertEqual(now['slots']['b'], {'version': PACK['version'], 'proven': True})
        self.assertEqual(now['slots']['a'], {'version': OLD, 'proven': True})
        self.assertEqual(files('$RT/slot-a'), running)
        installed = files('$RT/slot-b')
        for name in ('version', 'proven'):
            installed.pop(name)
        self.assertEqual(installed, shipped('slot'))
        self.assertTrue(now['ticked'], 'the settings are gone')

    def test_cut_off(self):
        """The link breaks in the middle: the car stays as it is, and the next try works."""
        def cut():
            self.wait(lambda: headunit('ls "$UPDATE/slot" 2>/dev/null | wc -l').strip() not in ('', '0'), 'the first file')
            headunit('pkill -9 -f "[s]shd: root"; true')

        cutter = threading.Thread(target=cut)
        cutter.start()
        answer = json.loads(bridge.install(*LOGIN, Sink()))
        cutter.join()
        self.assertEqual((answer['ok'], answer.get('kind')), (False, 'dropped'), answer)
        now = state()
        self.assertEqual((now['running'], now['selected'], now['staged']), ('a', 'a', None))
        self.install()
        self.assertEqual(state()['staged'], PACK['version'])

    def test_crash(self):
        """A new version that does not last: back to the old one, and it can be tried again."""
        headunit('echo crash > "$STATE/mode"')
        self.install()
        now = self.restart()[-1]
        self.assertEqual((now['running'], now['booted']), ('a', 'b'))
        self.assertEqual(now['slots']['b'], {'version': PACK['version'], 'proven': False})
        headunit('echo ok > "$STATE/mode"')
        self.install()
        now = self.restart()[-1]
        self.assertEqual((now['running'], now['slots']['b']['proven']), ('b', True))

    def test_go_back(self):
        """Switch to the other slot and restart, as iDrive's About does."""
        self.assertEqual(state()['running'], 'a')
        self.assertTrue(json.loads(bridge.select_slot(*LOGIN, 'b', Sink()))['ok'])
        self.reboot_cycle()
        now = state()
        self.assertEqual(now['running'], 'b')
        self.assertEqual(now['slots']['b']['version'], '2026.12.21.126-5901f8ab')
        self.assertEqual(now['slots']['a']['version'], OLD)

    def test_uninstall(self):
        """Queue the removal, restart, and the plug-in is gone; the other slot's files go too."""
        self.assertTrue(json.loads(bridge.uninstall(*LOGIN, Sink()))['ok'])
        self.reboot_cycle()
        now = state()
        self.assertTrue(now['ok'] and now['running'] is None, now)
        self.assertEqual((now['slots']['a']['version'], now['slots']['b']['version']), (None, None))
        self.assertEqual(headunit('ls "$RT" 2>/dev/null | wc -l').strip(), '0')

    def test_settings(self):
        """Audio gain and persistent logging as files under NbtAndroidAutoRT."""
        self.assertEqual(json.loads(bridge.settings(*LOGIN)), {'ok': True, 'gain': 0, 'logging': False})
        self.assertTrue(json.loads(bridge.set_gain(*LOGIN, 6, Sink()))['ok'])
        self.assertTrue(json.loads(bridge.set_logging(*LOGIN, True, Sink()))['ok'])
        now = json.loads(bridge.settings(*LOGIN))
        self.assertEqual((now['gain'], now['logging']), (6, True))
        self.assertEqual(headunit('cat "$RT/audio-gain"').strip(), '6')
        self.assertEqual(headunit('cat "$RT/session-logs" | wc -c').strip(), '0')
        # 0 dB and logging off remove the files
        self.assertTrue(json.loads(bridge.set_gain(*LOGIN, 0, Sink()))['ok'])
        self.assertTrue(json.loads(bridge.set_logging(*LOGIN, False, Sink()))['ok'])
        self.assertEqual(json.loads(bridge.settings(*LOGIN)), {'ok': True, 'gain': 0, 'logging': False})
        self.assertEqual(headunit('ls "$RT/audio-gain" "$RT/session-logs" 2>/dev/null | wc -l').strip(), '0')

    def test_logs(self):
        headunit('/headunit/wireless.sh running')
        with tempfile.TemporaryDirectory() as folder:
            answer = json.loads(bridge.logs(*LOGIN, folder, FACTS, Sink()))
            self.assertTrue(answer['ok'], answer)
            with zipfile.ZipFile(answer['file']) as archive:
                self.assertIsNone(archive.testzip())
                names = archive.namelist()
                everything = b''.join(archive.read(name) for name in names)
                self.assertIn('nbt: NBT_K15072A', archive.read('car.txt').decode())
        self.assertIn('wireless.txt', names)
        self.assertTrue(any(name.endswith('wifi.log') for name in names), names)
        self.assertNotIn(b'abcdefgh12345678', everything, 'the Wi-Fi password is in the logs')

    def test_wireless(self):
        for how, stop in (('unticked', 'switches'), ('waiting', 'phone'), ('running', None)):
            headunit('/headunit/wireless.sh ' + how)
            answer = json.loads(bridge.wireless(*LOGIN, FACTS))
            self.assertEqual((answer['ok'], answer.get('stop')), (True, stop), how)

    def test_car(self):
        headunit('/headunit/wireless.sh running')
        known = dict(json.loads(bridge.car(*LOGIN))['known'])
        self.assertEqual({name: known.get(name) for name in ('nbt', 'plugin', 'cluster', 'layout', 'stick', 'channel')},
                         {'nbt': 'NBT_K15072A', 'plugin': OLD, 'cluster': '6WA', 'layout': 'colour',
                          'stick': 'Mercusys MA30N', 'channel': '36'})

    def test_access_over_wifi(self):
        found = json.loads(bridge.open_wifi(*LOGIN, Sink()))
        self.assertTrue(found['ok'], found)
        login = (HOST, WIFI_PORT, found['user'], found['password'])
        self.wait(lambda: state(login)['ok'], 'port %d' % WIFI_PORT)
        self.assertEqual(state(login)['access'], {'able': True, 'open': True, 'live': True})
        self.assertEqual(json.loads(bridge.state(HOST, WIFI_PORT, 'admin', 'admin'))['kind'], 'password')
        self.assertTrue(json.loads(bridge.close_wifi(*LOGIN, Sink()))['ok'])
        self.wait(lambda: not state(login)['ok'], 'port %d to close' % WIFI_PORT)

    def test_manual_wifi_logs(self):
        """The owner enabled the two services in iDrive. No cable setup or update on the phone."""
        headunit('/headunit/wireless.sh running; touch "$RT/web-server" "$RT/ssh-server"; '
                 'printf "user=admin\\npassword=local-test-only\\n" > "$RT/remote.conf"')
        login = (HOST, WIFI_PORT, 'admin', 'local-test-only')
        self.wait(lambda: state(login)['ok'], 'the existing Wi-Fi login')
        with tempfile.TemporaryDirectory() as folder:
            answer = json.loads(bridge.logs(*login, folder, FACTS, Sink()))
            self.assertTrue(answer['ok'], answer)
            with zipfile.ZipFile(answer['file']) as archive:
                self.assertIsNone(archive.testzip())
                self.assertIn('wireless.txt', archive.namelist())
                self.assertIn(OLD, archive.read('car.txt').decode())
                for name in archive.namelist():
                    self.assertNotIn(login[3].encode(), archive.read(name))
        after = state(login)
        self.assertEqual(after['slots']['a']['version'], OLD)
        self.assertIsNone(after['staged'])
        self.assertEqual(self.boots(), '0')

    def stick(self, srm=False):
        """The update file for a USB stick and the login that comes with it."""
        with tempfile.TemporaryDirectory() as folder:
            target = Path(folder) / 'stick.bin'
            access = json.loads(bridge.update_file(str(target), '', '', srm))['access']
            return target.read_bytes(), (HOST, WIFI_PORT, access['user'], access['password']), access

    def test_stick(self):
        """A car that never had the plug-in: from the USB stick to a phone that is in over Wi-Fi."""
        headunit('/headunit/car.sh bare')
        data, login, access = self.stick()
        self.assertTrue(give('/headunit/update.sh', data))
        self.assertEqual(files('$UPDATE/slot').keys() - {'version'}, shipped('slot').keys())
        self.assertFalse(state(login)['ok'], 'open before the restart')
        headunit('/fs/ram3/nbt-aa-slot/nbt_reset')
        self.wait(lambda: state(login).get('running') and state(login)['slots']['a']['proven'], 'the plug-in')
        now = state(login)
        self.assertEqual((now['running'], now['booted'], now['selected'], now['staged']), ('a', 'a', 'a', None))
        self.assertEqual(now['slots'], {'a': {'version': PACK['version'], 'proven': True}, 'b': {'version': None, 'proven': False}})
        self.assertEqual(now['access'], {'able': True, 'open': True, 'live': True})
        self.assertEqual(json.loads(bridge.state(HOST, WIFI_PORT, 'admin', 'admin'))['kind'], 'password')
        installed = files('$RT/slot-a')
        self.assertEqual({name: installed.get(name) for name in shipped('slot')}, shipped('slot'))
        # nbt_wifi takes the key from the stick and keeps the network's name
        headunit('printf "ssid BMW 12345\\npassphrase %s\\nchannel 36\\n" "$(cat "$RT/wifi.psk")" > "$RT/wifi.ap"')
        found = json.loads(bridge.network(*login))
        self.assertEqual((found['ssid'], found['key']), ('BMW 12345', access['key']))
        # From here on the app updates like in any other car
        self.assertTrue(json.loads(bridge.install(*login, Sink()))['ok'])
        self.assertEqual(state(login)['staged'], PACK['version'])

    def test_stick_without_coding(self):
        """Without REMOTE_HMI nothing happens at first, and a second stick with SRM brings the plug-in."""
        headunit('/headunit/car.sh uncoded')
        for srm in (False, True):
            data, login, _ = self.stick(srm)
            self.assertTrue(give('/headunit/update.sh', data))
            headunit('/fs/ram3/nbt-aa-slot/nbt_reset')
            if srm:
                self.wait(lambda: state(login).get('running') == 'a', 'the plug-in')
            else:
                self.wait(lambda: headunit('pgrep -f "[r]eboot.sh" || true').strip() == '', 'the start to end')
                self.assertFalse(state(login)['ok'])
        self.assertEqual(state(login)['slots']['a']['version'], PACK['version'])

    def test_install_without_coding(self):
        """Over SSH into a car without REMOTE_HMI whose port 31 is from HU Tool. SRM takes that port away, so the way in
        that the app gets has to work after the restart, and the next update has to go through SRM by itself."""
        headunit('/headunit/car.sh uncoded hutool')
        before = headunit('cat /var/opt/sys/srm.cfg')
        sink = Sink()
        answer = json.loads(bridge.install(*LOGIN, sink, True))
        self.assertTrue(answer['ok'], answer)
        total = bridge.transfers(True)
        self.assertEqual([step[:2] for step in sink.steps], [(done, total) for done in range(total)])
        self.assertEqual(headunit('cat "$RT/srm.cfg.before"'), before)
        self.assertNotIn(answer['access']['password'], '\n'.join(sink.lines))
        login = (HOST, WIFI_PORT, answer['access']['user'], answer['access']['password'])
        self.reboot_cycle()
        self.wait(lambda: state(login)['ok'], 'port %d' % WIFI_PORT)
        now = state(login)
        self.assertEqual((now['running'], now['slots']['a']), ('a', {'version': PACK['version'], 'proven': True}))
        self.assertFalse(state()['ok'], 'port 31 should be closed')

        sink = Sink()
        self.assertTrue(json.loads(bridge.install(*login, sink))['ok'])
        self.assertIn('srm.cfg', files('$UPDATE/sys'))

    def test_stick_pulled_out_early(self):
        headunit('/headunit/car.sh bare')
        data, login, _ = self.stick()
        give('/headunit/update.sh', data[:len(data) // 2])
        self.assertNotIn('request', files('$UPDATE'))
        headunit('/fs/ram3/nbt-aa-slot/nbt_reset')
        self.wait(lambda: headunit('pgrep -f "[r]eboot.sh" || true').strip() == '', 'the start to end')
        self.assertEqual(files('$RT/slot-a'), {})
        self.assertFalse(state(login)['ok'])

    def test_stick_in_a_car_that_has_it(self):
        """The version that runs stays in its slot, as with an update."""
        running = files('$RT/slot-a')
        data, login, _ = self.stick()
        self.assertTrue(give('/headunit/update.sh', data))
        now = self.restart()[-1]
        self.assertEqual((now['running'], now['slots']['b']['version']), ('b', PACK['version']))
        self.assertEqual(files('$RT/slot-a'), running)
        self.wait(lambda: state(login)['ok'], 'port %d' % WIFI_PORT)


if __name__ == '__main__':
    unittest.main()
