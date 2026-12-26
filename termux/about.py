"""What a bug report asks about the car, as far as the head unit can tell. No VIN, no addresses, no network names: the
answer is kept on the phone and made to be sent to others."""
import re

import nbt_aa_installer as nbt
import wireless as wifi

# BMW's own software version, the last line of Navigation system version in iDrive
SOFTWARE_FILE = '/opt/sys/etc/nbt_version.txt'
CLUSTER_LOGS = ('/fs/ram3/nbt-cluster.log', nbt.RT_DIR + '/logs/cluster-tail.log')
DATE = r'([A-Z][a-z]{2} [ \d]\d (?:\d\d:\d\d| \d{4}))'


def software(content):
    """'NBT_K15072A' out of the head unit's version file, or None. The two digits after the letter are its year."""
    match = re.search(r'\bNBT_[A-Z]\d{5}[A-Z]\b', content)
    return match.group(0) if match else None


def is_evo(content):
    """True for an NBT EVO (it identifies as NBTevo_...). This app and the plug-in are for the original NBT only."""
    return bool(re.search(r'NBTevo', content, re.I))


def cluster(log):
    """('6WA', 'colour') as nbt_cluster found it at this start, each None while it has not. It may change its mind about
    the layout later in the log."""
    kind = wifi.last(r'\[cluster\] detected (\w+)', log)
    layout = wifi.last(r'\[cluster\] .*the (colour|plain)\b', log)
    return kind and kind.group(1), layout and layout.group(1)


def restarts(listing):
    """When BMW's watchdog restarted the unit: the dates of its reports, in the order of the listing. One restart leaves
    a report for each program that was too slow."""
    dates = re.findall(DATE + r' wd_err_x86_\d+\.log$', listing, re.M)
    return list(dict.fromkeys(' '.join(date.split()) for date in dates))


def collect(unit):
    """[(name, value)] of what is known; a name that is missing could not be read."""
    found = wifi.read(unit, {
        'software': "cat '%s'" % SOFTWARE_FILE, 'system': 'uname -a', 'dump': 'ls -lt /var/dump',
        'slot': "cat '%s'" % nbt.SLOT_INFO, 'a': "cat '%s/slot-a/version'" % nbt.RT_DIR,
        'b': "cat '%s/slot-b/version'" % nbt.RT_DIR, 'dpi': "cat '%s/vid.dpi'" % nbt.RT_DIR,
        'cluster': "grep -e 'detected' -e 'layout' -e 'area 0x15' '%s' | tail -40" % CLUSTER_LOGS[0],
        'cluster_kept': "grep -e 'detected' -e 'layout' -e 'area 0x15' '%s' | tail -40" % CLUSTER_LOGS[1],
        'usb': 'LD_LIBRARY_PATH=/lib:/usr/lib:/opt/sys/lib /usr/bin/usb',
        'wifi': "grep 'access point' '%s/wifi.log' | tail -5" % nbt.NATIVE_DIR,
    })
    running = re.search(r'^running=([ab])', found['slot'], re.M)
    here = running.group(1) if running else None
    kind, layout = cluster(found['cluster'])
    if not kind:
        kind, layout = cluster(found['cluster_kept'])
    sticks = [wifi.STICKS[i] for i, *_ in wifi.usb_devices(found['usb']) if i in wifi.STICKS]
    channel = wifi.last(r'up on channel (\d+)', found['wifi'])
    # "QNX hu-intel 6.5.0 2013/07/12-16:53:36EDT x86pc x86": the build of BMW's system, not of its applications
    system = re.search(r'^QNX \S+ (\S+) (\d{4}/\d\d/\d\d)', found['system'], re.M)
    known = {
        'nbt': software(found['software']),
        'plugin': here and found[here].strip(),
        'spare': here and found['b' if here == 'a' else 'a'].strip(),
        'cluster': kind, 'layout': layout, 'stick': ', '.join(sticks), 'channel': channel and channel.group(1),
        'dpi': found['dpi'].strip(), 'system': system and 'QNX %s, %s' % system.groups(),
        'restarts': ', '.join(restarts(found['dump'])[:3]),
    }
    return [(name, value) for name, value in known.items() if value]


def folder(unit):
    """What is there when the version file is not, to find the right one next time."""
    return wifi.read(unit, {'folder': 'ls -l /opt/sys/etc'})['folder']
