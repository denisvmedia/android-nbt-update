"""The first installation without SSH: an update file for iDrive's Settings > Software update, on a USB stick.

The installer builds the file, exactly as it does on a computer. We only add four small settings to its package, so that
the phone gets in afterwards: the plug-in's own SSH on port 8000 is on from the first start, with a password that nobody
else knows, and the car's Wi-Fi has a password that the phone knows already. The name of that Wi-Fi ends in the last
characters of the VIN, which the phone learns when it is in it.
"""
import secrets

import access
import nbt_aa_installer as nbt

SSID = 'BMW '            # what the name begins with, wifi_conf.c


def secret():
    return ''.join(secrets.choice(access.LETTERS) for _ in range(16))


def build(password='', key='', srm=False):
    """(the file, how to get in). With a password and a key from an earlier stick they stay the same: that one may be
    in the car already. srm: for a head unit without REMOTE_HMI in its coding, see the plug-in's docs/SRM.md."""
    password, key = password or secret(), key or secret()
    settings = {'web-server': ('644', ''), 'ssh-server': ('644', ''), 'wifi.psk': ('600', key + '\n'),
                'remote.conf': ('600', 'password=%s\n' % password)}
    manifest = nbt.load_manifest()
    manifest['files'] += [{'target': '%s/%s' % (nbt.RT_DIR, name), 'mode': mode, 'data': text.encode()}
                          for name, (mode, text) in settings.items()]
    login = {'ssid': SSID, 'named': False, 'key': key, 'host': access.HOST, 'port': int(access.DEFAULT['port']),
             'user': access.DEFAULT['user'], 'password': password}
    return nbt.build_swip_update(manifest, 'auto', srm), login
