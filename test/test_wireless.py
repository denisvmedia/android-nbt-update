"""Every step of wireless.py on logs written with the plug-in's own message formats."""
import types
import unittest

import support  # noqa: F401
import nbt_aa_installer as nbt
import wireless as w

USB = '''USB 0 (EHCI) v1.10, v1.01 DDK, v1.01 HCD

Device Address             : 1
Upstream Host Controller   : 0
Vendor                     : 0x%s
Product                    : 0x%s (802.11ac NIC)
Device Release             : r2.10
Class                      : 0x%s
Configurations             : 1
'''
MA30N = USB % ('2c4e (Realtek)', '010a', '00 (Independant per interface)')
WIFI = '''  100.001 wifi: "BMW 12345", channel 36, country DE (/var/x/wifi.conf)
  101.000 wifi: RTL8812BU found, started in 5 s (after BMW's media launcher has reset it)
  107.000 wifi: access point "BMW 12345" up on channel 36, BSSID 00:11:22:33:44:55, WPA2-PSK (CCMP)
'''
HEAD = '=== capture-%d.log 2026-12-23 15:00:00 UTC, version x (slot-b): ./oneplus_native --wireless-local\n'
LISTEN = HEAD % 1 + 'AA_WIFI_WAITING_FOR_AP\nAA_WIFI_LISTENING port=5277 (also probing leased phone:5277 for Head Unit Server)\n'
REG = LISTEN + 'AA_BT_REGISTERED service=AAW uuid=4de17a00-52cb-11e6-bdf4-0800200c9a66\n'
ASKED = REG + 'AA_BT_SERVICE_REQUEST service=AAW\nAA_BT_CONNECTED handle=1 dev=/dev/AA1\nAA_BT_START_REQUEST_SENT ip=192.168.105.1 port=5277\n'
SENT = ASKED + 'AA_BT_WIFI_INFO_SENT len=60\n'
JOINED = SENT + 'AA_BT_CONNECT_STATUS status=0\nAA_WIFI_PHONE_JOINED mac=00:00:00:00:00:00\nAA_WIFI_PHONE_LEASE ip=192.168.105.10\n'
RUNS = JOINED + 'AA_WIFI_CONNECTED mode=incoming peer=192.168.105.10:4242\n'
ENDED = RUNS + 'AA_WIFI_SESSION_END rc=1\nAA_BT_STOPPED\n'


def data(**more):
    base = dict(slot_info='running=b\nselected=b', version_a='2026.12.15-851a8f1e+CLEAN', version_b='2026.12.21.126-5901f8ab',
                flags='slot-a slot-b wifi-aa wifi.psk', ram='', kept='', persistent='', state='', step='', usb=MA30N,
                conf='', psk='abcdefgh12345678', native='', wifi=WIFI, wifi_before='', btlink='', bt='', captures=[('capture-1.log', REG)])
    return dict(base, **more)


def new_data(**more): return data(**new(**more))


def stop(facts=None, **more):
    result = w.judge(data(**more), facts)
    step = next((s for s in result['steps'] if s['id'] == result['stop']), None)
    if step:
        assert step['advice'], step
        assert step['note'], step
    return (step['id'], step['status']) if step else None


# Builds since 2026-12-22: nbt_btlink has the Bluetooth part in a log of its own
LINK = "AA_BT_REGISTERED service=AAW: yes; the iPhone's iAP: ours\nBTLINK_ACCESS_POINT up\n"
LINK_ASKED = LINK + 'AA_BT_SERVICE_REQUEST service=AAW\nAA_BT_CONNECTED handle=1 dev=/dev/AA1\nAA_BT_START_REQUEST_SENT ip=192.168.105.1 port=5277\n'
LINK_SENT = LINK_ASKED + 'AA_BT_WIFI_INFO_SENT len=60\n'
LINK_FINE = LINK_SENT + 'AA_BT_CONNECT_STATUS status=0\n'
CAPTURE = '=== capture-2.log 2026-12-25 10:00:00 UTC, version x (slot-a): ./oneplus_native --wireless-local\nAA_WIFI_WAITING_FOR_AP\nAA_WIFI_LISTENING port=5277 (also probing leased phone:5277 for Head Unit Server)\n'
LEASED = CAPTURE + 'AA_WIFI_PHONE_JOINED mac=00:00:00:00:00:00\nAA_WIFI_PHONE_LEASE ip=192.168.105.10\n'
STARTED = LEASED + 'AA_WIFI_CONNECTED mode=incoming peer=192.168.105.10:4242\n'
OVER = STARTED + 'AA_WIFI_SESSION_END rc=1\n'


def new(**more):
    base = dict(slot_info='running=a\nselected=a', version_a='2026.12.24.150-31509936', flags='bt slot-a slot-b usb wifi.psk',
                ram='btlink.log native.log nbt_btlink nbt_wifi wifi.log', bt='a1b2c3d4e5f6.on', btlink=LINK, captures=[])
    return dict(base, **more)


CAR = {'bluetooth': True, 'android_auto': '18', 'cars': [{'name': 'BMW 12345', 'wireless': False}]}


class Steps(unittest.TestCase):
    def test_runs(self): self.assertIsNone(stop(captures=[('capture-1.log', RUNS)]))
    def test_old_slot(self): self.assertEqual(stop(slot_info='running=a\nselected=a'), ('version', 'bad'))
    def test_no_slot(self): self.assertEqual(stop(slot_info='running=none'), ('version', 'bad'))
    def test_no_info(self): self.assertEqual(stop(slot_info=''), ('version', 'bad'))
    def test_iphone_mode(self): self.assertEqual(stop(flags='slot-a wifi.psk'), ('switches', 'bad'))
    def test_off(self): self.assertEqual(stop(flags='wifi-aa wifi.off'), ('switches', 'bad'))
    def test_empty_usb(self): self.assertEqual(stop(usb='USB 0 (EHCI) v1.10'), ('stick', 'bad'))
    def test_usb_unreadable(self): self.assertEqual(stop(usb=''), ('phone', 'wait'))
    def test_car_only(self): self.assertEqual(stop(usb=USB % ('2239', '0001', 'ff')), ('stick', 'bad'))
    def test_driver_disk(self): self.assertIn('диск', w.judge(data(usb=USB % ('0bda', '1a2b', '08')))['steps'][2]['note'])
    def test_other_stick(self): self.assertIn('0bda:c811', w.judge(data(usb=USB % ('0bda', 'c811', '00')))['steps'][2]['note'])
    def test_phone_on_cable(self): self.assertEqual(stop(usb=MA30N + USB % ('04e8', '6860', '00')), ('stick', 'bad'))
    def test_samsung_storage(self): self.assertEqual(stop(usb=MA30N + USB % ('04e8', '61f5', '08')), ('phone', 'wait'))
    def test_no_log(self): self.assertEqual(stop(wifi='', captures=[]), ('network', 'wait'))
    def test_starting(self): self.assertEqual(stop(wifi='\n'.join(WIFI.splitlines()[:2]), captures=[]), ('network', 'wait'))
    def test_start_failed(self): self.assertEqual(stop(wifi=WIFI + "  110.000 wifi: the chip's start failed (-5)\n"), ('network', 'bad'))
    def test_up_again(self): self.assertEqual(stop(wifi="  90.0 wifi: the chip's start failed (-5)\n" + WIFI), ('phone', 'wait'))
    def test_not_listening(self): self.assertEqual(stop(captures=[]), ('bluetooth', 'wait'))
    def test_wired_log(self): self.assertEqual(stop(captures=[('capture-1.log', '=== capture-1.log x: ./oneplus_native --capture-video 1 2')]), ('bluetooth', 'wait'))
    def test_no_bluetooth(self): self.assertEqual(stop(captures=[('c', LISTEN + 'AA_BT_UNAVAILABLE path=/dev/scp_pss errno=2 (x)')]), ('bluetooth', 'bad'))
    def test_not_asked(self): self.assertEqual(stop(), ('phone', 'wait'))
    def test_phone_list_lacks_the_service(self): self.assertEqual(stop(CAR), ('phone', 'wait'))
    def test_new_pairing(self): self.assertEqual(stop(dict(CAR, cars=[{'name': 'BMW 12345', 'wireless': True}])), ('phone', 'wait'))
    def test_not_paired(self): self.assertEqual(stop(dict(CAR, cars=[])), ('phone', 'bad'))
    def test_phone_bluetooth_off(self): self.assertEqual(stop({'bluetooth': False}), ('phone', 'bad'))
    def test_no_android_auto(self): self.assertEqual(stop({'android_auto': None}), ('phone', 'bad'))
    def test_asked(self): self.assertEqual(stop(captures=[('c', ASKED)]), ('phone', 'wait'))
    def test_connect_failed(self): self.assertEqual(stop(captures=[('c', REG + 'AA_BT_SERVICE_REQUEST service=AAW\nAA_BT_CONNECT_FAILED\n')]), ('phone', 'bad'))
    def test_info_sent(self): self.assertEqual(stop(captures=[('c', SENT)]), ('joined', 'wait'))
    def test_refused(self): self.assertEqual(stop(captures=[('c', SENT + 'AA_BT_CONNECT_STATUS status=-3\n')]), ('joined', 'bad'))
    def test_left(self): self.assertEqual(stop(captures=[('c', JOINED + 'AA_WIFI_PHONE_LEFT\n')]), ('joined', 'bad'))
    def test_wrong_password(self): self.assertEqual(stop(wifi=WIFI + '  1.0 wifi: 00:11 handshake message 2: wrong MIC (the iPhone has another passphrase?)\n', captures=[('c', SENT)]), ('joined', 'bad'))
    def test_joined(self): self.assertEqual(stop(captures=[('c', JOINED)]), ('session', 'wait'))
    def test_by_hand(self): self.assertIsNone(stop(CAR, captures=[('c', REG + 'AA_WIFI_PHONE_LEASE ip=1.2.3.4\nAA_WIFI_CONNECTED mode=headunit-server peer=1.2.3.4:5277\n')]))
    def test_ended(self): self.assertEqual(stop(captures=[('c', ENDED)]), ('session', 'bad'))
    def test_ended_then_new_log(self): self.assertEqual(stop(captures=[('c', ENDED), ('d', REG)]), ('session', 'bad'))
    def test_second_try_in_one_log(self): self.assertEqual(stop(captures=[('c', SENT + 'AA_BT_CONNECT_STATUS status=-3\n' + ASKED[len(REG):] + 'AA_BT_WIFI_INFO_SENT len=60\n')]), ('joined', 'wait'))

    def test_new_waits(self): self.assertEqual(stop(**new()), ('phone', 'wait'))
    def test_new_not_ticked(self): self.assertEqual(stop(**new(bt='')), ('switches', 'bad'))
    def test_new_old_switches_do_not_matter(self): self.assertEqual(stop(**new(flags='wifi.off carplay.off')), ('phone', 'wait'))
    def test_new_no_btlink(self): self.assertEqual(stop(**new(btlink='')), ('bluetooth', 'wait'))
    def test_new_not_registered(self): self.assertEqual(stop(**new(btlink=LINK.replace('yes', 'NO'))), ('bluetooth', 'wait'))
    def test_new_registered_later(self): self.assertEqual(stop(**new(btlink=LINK.replace('yes', 'NO') + 'AA_BT_REGISTERED again\n')), ('phone', 'wait'))
    def test_new_no_bluetooth(self): self.assertEqual(stop(**new(btlink='AA_BT_UNAVAILABLE path=/dev/scp_pss errno=2 (x)\n')), ('bluetooth', 'bad'))
    def test_new_other_phone(self): self.assertEqual(stop(**new(btlink=LINK + 'AA_BT_SERVICE_REQUEST_IGNORED reason=not-ticked-for-wireless\n')), ('phone', 'bad'))
    def test_new_asked(self): self.assertEqual(stop(**new(btlink=LINK_ASKED)), ('phone', 'wait'))
    def test_new_connect_failed(self): self.assertEqual(stop(**new(btlink=LINK + 'AA_BT_SERVICE_REQUEST service=AAW\nAA_BT_CONNECT_FAILED err=ERROR_DEFAULT\n')), ('phone', 'bad'))
    def test_new_sent(self): self.assertEqual(stop(**new(btlink=LINK_SENT, captures=[('c', CAPTURE)])), ('joined', 'wait'))
    def test_new_refused(self): self.assertEqual(stop(**new(btlink=LINK_SENT + 'AA_BT_CONNECT_STATUS status=-11\n', captures=[('c', CAPTURE)])), ('joined', 'bad'))
    def test_new_leased(self): self.assertEqual(stop(**new(btlink=LINK_FINE, captures=[('c', LEASED)])), ('session', 'wait'))
    def test_new_runs(self): self.assertIsNone(stop(CAR, **new(btlink=LINK_FINE, captures=[('c', STARTED)])))
    def test_new_ended(self): self.assertEqual(stop(**new(btlink=LINK_FINE, captures=[('c', OVER)])), ('session', 'bad'))
    def test_new_second_ask_fails(self): self.assertEqual(stop(**new(btlink=LINK_FINE + 'AA_BT_SERVICE_REQUEST service=AAW\nAA_BT_CONNECT_FAILED err=x\n', captures=[('c', OVER)])), ('phone', 'bad'))
    def test_new_own_module(self):
        native = "[native] local wireless: with the head unit's own Wi-Fi module"
        self.assertEqual(stop(**new(usb='USB 0 (EHCI) v1.10', native=native)), ('phone', 'wait'))
        self.assertEqual(stop(**new(usb='USB 0 (EHCI) v1.10', native=native + '\n[native] local wireless: with the USB Wi-Fi stick')), ('stick', 'bad'))
    def test_new_no_advice_by_hand(self):
        for more in (dict(btlink=LINK_SENT), dict(btlink=LINK_FINE, captures=[('c', LEASED)]), dict(btlink='AA_BT_GCF_INIT_FAILED step=REGS')):
            self.assertNotRegex(' '.join(s['advice'] for s in w.judge(new_data(**more))['steps']), 'вручную|head unit server')

    def test_network(self):
        self.assertEqual(w.network_of(data()), ('BMW 12345', 'abcdefgh12345678'))
        self.assertEqual(w.network_of(data(conf='ssid=NBT-AA\npassphrase=a=b c\n')), ('NBT-AA', 'a=b c'))
        self.assertEqual(w.network_of(data(wifi='', psk='')), (None, None))
        self.assertEqual(w.network_of(data(conf='# ssid=no\nchannel=36')), ('BMW 12345', 'abcdefgh12345678'))

    def test_password_not_in_report(self):
        for conf in ('', 'ssid=X\n passphrase = my own secret\n'):
            d = data(conf=conf, native='key abcdefgh12345678 my own secret')
            result = dict(w.judge(d, CAR), data=d, facts=CAR)
            text = w.evidence(result)
            self.assertNotIn(result['password'], text)
            self.assertIn('AA_BT_REGISTERED', text)
            self.assertIn(result['password'], w.as_text(result, password=True))

    def test_guard(self):
        sent = []
        unit = types.SimpleNamespace(run=lambda c, check: (sent.append(c), (0, b"@@ram\ncapture-3.log\ncapture-12.log\nnative.log\n@@persistent\n", b''))[1])
        found = w.collect(unit)
        self.assertEqual([n for n, _ in found['captures']], ['capture-3.log', 'capture-12.log'])
        for command in sent:
            self.assertIsNone(nbt.refused(command), command)
            self.assertNotIn('>', command.replace('2>/dev/null', ''))
        self.assertIsNotNone(nbt.refused('rm -rf /'))


if __name__ == '__main__':
    unittest.main()
