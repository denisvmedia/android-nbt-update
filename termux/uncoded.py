"""Installing over SSH into a head unit that has no REMOTE_HMI in its coding, through SRM (the plug-in's docs/SRM.md).

SRM needs /var/opt/sys/srm.cfg for itself. HU Tool opens SSH on port 31 with that same file, so after such an installation
the port is gone at the next start. prepare() opens another way in before anything else happens: the plug-in's own SSH on
port 8000, over the cable and over the car's Wi-Fi, with a password that the phone knows.
"""
import access
import nbt_aa_installer as nbt
import stick
import wireless as wifi

KEPT = nbt.RT_DIR + '/srm.cfg.before'     # what srm.cfg was, for whoever wants port 31 back


def is_ours(config):
    return nbt.SRM_GUARD in config


def used(unit):
    """Whether the plug-in in this car came in through SRM. Its updates have to as well."""
    return is_ours(wifi.read(unit, {'config': "cat '%s'" % nbt.SRM_CFG})['config'])


def prepare(unit):
    """The other way in, and how to use it. Passwords that are there already stay."""
    found = wifi.read(unit, {'config': "cat '%s'" % nbt.SRM_CFG, 'conf': "cat '%s'" % access.CONF,
                             'ap': "cat '%s/wifi.ap'" % nbt.RT_DIR, 'psk': "cat '%s/wifi.psk'" % nbt.RT_DIR})
    unit.run("mkdir -p '%s'" % nbt.RT_DIR)
    if found['config'].strip() and not is_ours(found['config']):
        unit.run("cp '%s' '%s'" % (nbt.SRM_CFG, KEPT))
    login = access.settings(found['conf'])
    if login['password'] == access.DEFAULT['password']:
        login['password'] = stick.secret()
        # Before the flags: the port must never be open with admin/admin
        unit.put(access.changed(found['conf'], 'password', login['password']).encode(), access.CONF, '600')
    name, key = access.network(found['ap'])
    if not key:
        key = found['psk'].strip()
    if not key:
        key = stick.secret()
        unit.put((key + '\n').encode(), nbt.RT_DIR + '/wifi.psk', '600')
    unit.run('touch ' + ' '.join("'%s/%s'" % (nbt.RT_DIR, flag) for flag in access.FLAGS))
    return {'ssid': name or stick.SSID, 'named': bool(name), 'key': key, 'host': access.HOST,
            'port': int(login['port']), 'user': login['user'], 'password': login['password']}
