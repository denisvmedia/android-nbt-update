"""The way to the head unit without the cable: SSH on port 8000, over the car's own Wi-Fi.

The plug-in has both parts, switched off (Developer Options in iDrive): a web page and SSH, with admin/admin as the login
of root. open_wifi() switches them on once over the cable, with a random password instead. nbt_carplay passes port 8000
on to the phones' network only until a phone asks for Android Auto, so the phone's Bluetooth has to be off, and only
while the web page is on as well.
"""
import re
import secrets

import nbt_aa_installer as nbt
import wireless as wifi
from english import tr

HOST = '192.168.105.1'                           # fixed in nbt_wifi
CONF = nbt.RT_DIR + '/remote.conf'
FLAGS = ('web-server', 'ssh-server')
DEFAULT = {'user': 'admin', 'password': 'admin', 'port': '8000'}
LETTERS = 'abcdefghijkmnpqrstuvwxyz23456789'     # none that look alike: the web page asks for the password too
IN_RAM = '/fs/ram3/nbt-web-server'


def settings(text):
    """remote.conf over its defaults, as src/remote/remote_conf.hpp reads it."""
    found = dict(DEFAULT)
    for line in text.splitlines():
        key, equals, value = line.strip().partition('=')
        if equals and not key.startswith('#') and key.strip() in found:
            found[key.strip()] = value.strip()
    return found


def changed(text, key, value):
    """The text with one setting changed: its line replaced, or added at the end."""
    lines = [line for line in text.splitlines() if line.strip().partition('=')[0].strip() != key]
    return '\n'.join(lines + ['%s=%s' % (key, value)]) + '\n'


def network(text):
    """(name, password) out of wifi.ap, which nbt_wifi keeps from the last time its network was up."""
    found = dict(line.partition(' ')[::2] for line in text.splitlines())
    return found.get('ssid') or None, found.get('passphrase') or None


def look(unit):
    found = wifi.read(unit, {
        'flags': "ls '%s'" % nbt.RT_DIR, 'conf': "cat '%s'" % CONF, 'ap': "cat '%s/wifi.ap'" % nbt.RT_DIR,
        'ram': "ls '%s'" % IN_RAM, 'runs': 'pidin -p nbt_remote arg', 'slot': "cat '%s'" % nbt.SLOT_INFO,
        'a': "ls '%s/slot-a'" % nbt.RT_DIR, 'b': "ls '%s/slot-b'" % nbt.RT_DIR,
    })
    running = re.search(r'^running=([ab])', found['slot'], re.M)
    return dict(found, able=bool(running) and 'dropbear' in found[running.group(1)].split())


def state(found):
    """open: switched on, with a password of its own. live: it runs already, without waiting for the next start."""
    on = all(name in found['flags'].split() for name in FLAGS)
    own = settings(found['conf'])['password'] != DEFAULT['password']
    return {'able': found['able'], 'open': on and own,
            'live': on and own and 'nbt_remote' in found['runs'] and 'dropbear' in found['ram'].split()}


def open_wifi(unit):
    """Switch it on. A password the user has set on the web page stays. What the phone needs to come in."""
    found = look(unit)
    if not found['able']:
        raise nbt.InstallError(tr('Версия, которая сейчас работает на голове, не умеет входить по Wi-Fi. '
                               'Обнови голову по кабелю и включи доступ после этого.'))
    name, key = network(found['ap'])
    if not name or not key:
        name, key = wifi.network_of(wifi.collect(unit))
    if not name or not key:
        raise nbt.InstallError(tr('Голова ещё ни разу не включала свой Wi-Fi. Вставь свисток, отметь телефон в %s, '
                               'подожди минуту и повтори.') % wifi.MENU)
    login = settings(found['conf'])
    if login['password'] == DEFAULT['password']:
        login['password'] = ''.join(secrets.choice(LETTERS) for _ in range(16))
        # Before the flags: the port must never be open with admin/admin
        unit.put(changed(found['conf'], 'password', login['password']).encode(), CONF, '600')
    unit.run('touch ' + ' '.join("'%s/%s'" % (nbt.RT_DIR, name) for name in FLAGS))
    return {'ssid': name, 'key': key, 'user': login['user'], 'password': login['password'], 'host': HOST,
            'port': int(login['port'])}


def close_wifi(unit):
    """Switch it off, from the next start of the head unit. The password stays for the next time."""
    unit.run('rm -f ' + ' '.join("'%s/%s'" % (nbt.RT_DIR, name) for name in FLAGS))
