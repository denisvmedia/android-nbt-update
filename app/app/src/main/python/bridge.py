"""The app's side of nbt.py: every call returns JSON, the installer's output goes line by line to the app's log.

The installer is not part of the app's code. Each release brings its own next to its package, and the two are only tested
together, so prepare() loads it from the release that is going to be installed.
"""
import contextlib
import hashlib
import importlib
import inspect
import io
import json
import shutil
import sys
import time
import zipfile
from pathlib import Path
from types import SimpleNamespace

import english
from english import tr

# The installer and the modules on top of it. They keep the installer they were imported with, so they are loaded together.
MODULES = ('nbt_aa_installer', 'wireless', 'about', 'access', 'stick', 'uncoded', 'nbt')
installer = wifi = about = access = stick = uncoded = nbt = None

# What these modules need from the installer. A release that lacks any of it needs a newer app.
NAMES = ('InstallError', 'DEFAULT_HOST', 'NATIVE_DIR', 'READS', 'RT_DIR', 'SLOT_INFO', 'SLOT_MARK', 'SLOT_PROVEN',
         'UPDATE_DIR', 'SLOT_FILE', 'SRM_CFG', 'SRM_GUARD', 'paramiko')
CALLS = {'load_manifest': '()', 'staged_entries': '(manifest, slot, srm)', 'bootstrap_entries': '(manifest, srm)',
         'slot_state': '(unit)', 'listing': '(unit, folder)', 'install': '(unit, log, srm=)', 'save_logs': '(unit, log, target)',
         'reboot': '(unit, log, host=)', 'uninstall': '(unit, log)', 'Nbt': '(host, port, user, password=, log=)'}
# Only for the USB stick, an update works without them
STICK_NAMES = ('USB_BIN',)
STICK_CALLS = {'build_swip_update': '(manifest, slot, srm)'}


class Lines(io.TextIOBase):
    """A text stream that hands complete lines to a function."""

    def __init__(self, emit):
        self.emit, self.rest = emit, ''

    def write(self, text):
        *lines, self.rest = (self.rest + text).split('\n')
        for line in lines:
            self.emit(line)
        return len(text)


# -1 is paramiko's "the server never sent an exit status", a command itself ends with 0..255
DROPPED = ('Timeout', 'No connection', 'SSH error', 'Command failed (-1)')


def dropped(exc, unit):
    """Whether the link went away in the middle. The installer words that differently from release to release, so the
    connection itself and the errors behind its message count too."""
    if str(exc).startswith(DROPPED):
        return True
    while exc:
        if isinstance(exc, (installer.paramiko.SSHException, EOFError, OSError)):
            return True
        exc = exc.__cause__ or exc.__context__
    transport = unit and unit.client.get_transport()
    return bool(transport) and not transport.is_active()


def failure(exc, unit=None):
    """What went wrong, in the terms the app has a screen for."""
    detail = str(exc) or type(exc).__name__
    if isinstance(exc, nbt.Unreachable):
        kind = 'unreachable'
    elif 'Login failed' in detail or 'Anmeldung fehlgeschlagen' in detail:
        kind = 'password'
    elif 'Unsupported head unit' in detail or 'not a QNX head unit' in detail:
        kind = 'unsupported'
    elif not isinstance(exc, installer.InstallError) or dropped(exc, unit):
        kind = 'dropped'
    else:
        kind = 'other'
    return {'ok': False, 'kind': kind, 'detail': detail}


def session(work, host, port, user, password, emit):
    """work(unit) over one SSH connection, as JSON."""
    unit = None
    with contextlib.redirect_stdout(Lines(emit)):
        try:
            nbt.probe(SimpleNamespace(host=host, port=port))
            unit = installer.Nbt(host, port, user, password=password or nbt.STOCK_PASSWORD, log=emit)
            return json.dumps(dict(work(unit) or {}, ok=True))
        except Exception as exc:
            emit(tr('ОШИБКА: %s: %s') % (type(exc).__name__, exc))
            return json.dumps(failure(exc, unit))
        finally:
            if unit:
                unit.close()


def transfers(srm=False):
    """How many files an install writes: the package, then the loader and its manifest once more in their own place, or
    with SRM the guard and its config."""
    manifest = installer.load_manifest()
    return len(installer.staged_entries(manifest, 'auto', srm)) + len(installer.bootstrap_entries(manifest, srm))


def lacks(module, names=NAMES, calls=CALLS):
    """What the installer does not have or does not take any more, as names."""
    missing = [name for name in names if not hasattr(module, name)]
    for name, arguments in calls.items():
        words = [word.strip() for word in arguments.strip('()').split(',') if word.strip()]
        try:
            inspect.signature(getattr(module, name)).bind(
                *[None for word in words if not word.endswith('=')], **{word[:-1]: None for word in words if word.endswith('=')})
        except (AttributeError, TypeError):
            missing.append(name)
    return missing


def load(home):
    """The modules of MODULES, with the installer from this folder."""
    for name in MODULES:
        sys.modules.pop(name, None)
    sys.path.insert(0, str(home))
    importlib.invalidate_caches()
    try:
        module = importlib.import_module(MODULES[0])
        missing = lacks(module)
        if missing:
            raise ValueError(tr('Этой сборке нужно приложение новее. В установщике изменилось: %s') % ', '.join(missing))
        return {name: importlib.import_module(name) for name in MODULES}
    finally:
        sys.path.remove(str(home))


def prepare(archive, folder):
    """Unpack a release, check it, and work with it from now on. If it is no good, the one before stays in use.
    Its version and the number of files to write."""
    global installer, wifi, about, access, stick, uncoded, nbt
    home = Path(folder) / Path(archive).stem
    before = {name: sys.modules.get(name) for name in MODULES}, (installer, wifi, about, access, stick,
                                                                    uncoded, nbt)
    try:
        shutil.rmtree(home, ignore_errors=True)
        with zipfile.ZipFile(archive) as release:
            release.extractall(home)
        found = next(home.rglob('nbt_aa_installer.py'), None)
        if not found:
            raise ValueError(tr('В архиве нет установщика.'))
        loaded = load(found.parent)
        installer, wifi, about, access, stick, uncoded, nbt = (loaded[name] for name in MODULES)
        answer = {'version': installer.load_manifest()['version'], 'files': transfers()}
    except Exception:
        for name, module in before[0].items():
            sys.modules.pop(name, None)
            if module:
                sys.modules[name] = module
        installer, wifi, about, access, stick, uncoded, nbt = before[1]
        shutil.rmtree(home, ignore_errors=True)
        raise
    for other in home.parent.iterdir():
        if other != home:
            shutil.rmtree(other, ignore_errors=True)
    return json.dumps(answer)


def speak(code):
    english.speak(code)


def state(host, port, user, password):
    """Quiet: the app asks again and again while it waits for the head unit."""
    return session(nbt.read_state, host, port, user, password, lambda line: None)


def install(host, port, user, password, sink, without_coding=False):
    """without_coding: the first installation into a head unit that has no REMOTE_HMI. The answer then has a way in that
    is still there after the restart. Later updates find out by themselves that they have to go through SRM."""
    total = transfers(without_coding)
    done = 0

    def emit(line):
        nonlocal done
        if line.startswith(('  write ', '  same ')):
            sink.progress(done, total, line.split()[1])
            done += 1
        sink.line(line)

    def work(unit):
        login = uncoded.prepare(unit) if without_coding else None
        nbt.update(unit, without_coding or uncoded.used(unit))
        return {'access': login}

    return session(work, host, port, user, password, emit)


def reboot(host, port, user, password, sink):
    return session(lambda unit: installer.reboot(unit, print, host=host), host, port, user, password, sink.line)


def wireless(host, port, user, password, facts):
    """How far Android Auto over Wi-Fi got. facts: the phone's side, from PhoneFacts.kt. Quiet, as it repeats."""
    def work(unit):
        return wifi.judge(wifi.collect(unit), json.loads(facts))

    return session(work, host, port, user, password, lambda line: None)


def car(host, port, user, password):
    """For the phone's own record of the car, so that it can be read far away from it."""
    return session(lambda unit: {'known': about.collect(unit)}, host, port, user, password, lambda line: None)


def open_wifi(host, port, user, password, sink):
    """Not in the log: the answer holds two passwords."""
    return session(access.open_wifi, host, port, user, password, sink.line)


def close_wifi(host, port, user, password, sink):
    return session(access.close_wifi, host, port, user, password, sink.line)


def network(host, port, user, password):
    """The full name of the car's Wi-Fi: after an installation from a USB stick the phone only knows how it begins."""
    def work(unit):
        name, key = access.network(access.look(unit)['ap'])
        return {'ssid': name, 'key': key}

    return session(work, host, port, user, password, lambda line: None)


def update_file(target, password, key, srm=False):
    """The update file for a USB stick, written to target, and how to get in after it."""
    missing = lacks(installer, STICK_NAMES, STICK_CALLS)
    if missing:
        raise ValueError(tr('Этой сборке нужно приложение новее. В установщике изменилось: %s') % ', '.join(missing))
    data, login = stick.build(password, key, srm)
    Path(target).write_bytes(data)
    return json.dumps({'name': installer.USB_BIN, 'sha256': hashlib.sha256(data).hexdigest(), 'access': login})


def uninstall(host, port, user, password, sink):
    """Queue the plug-in's removal; it is gone after the next restart. The installer's own uninstall."""
    return session(lambda unit: installer.uninstall(unit, print) or {}, host, port, user, password, sink.line)


def select_slot(host, port, user, password, slot, sink):
    """Choose which slot the head unit starts next: 'a' or 'b'. The restart is a separate step, as for an install."""
    def work(unit):
        if slot not in ('a', 'b'):
            raise ValueError('slot must be a or b')
        unit.put(('%s\n' % slot).encode('ascii'), installer.SLOT_FILE, '644')
        return {'slot': slot}

    return session(work, host, port, user, password, sink.line)


GAIN_FILE = 'audio-gain'          # NbtAndroidAutoRT/audio-gain: dB, multiples of 3 in -24..24; absent = 0 dB
SESSION_LOGS = 'session-logs'     # an empty flag file; present = persistent logging on (needs a restart)


def settings(host, port, user, password):
    """The plug-in settings the app can change: audio gain (dB) and persistent logging. Read only."""
    def work(unit):
        found = wifi.read(unit, {'gain': "cat '%s/%s'" % (installer.RT_DIR, GAIN_FILE),
                                 'logging': "ls '%s/%s'" % (installer.RT_DIR, SESSION_LOGS)})
        try:
            gain = max(-24, min(24, int(found['gain'].strip() or '0')))
        except ValueError:
            gain = 0
        return {'gain': gain, 'logging': bool(found['logging'].strip())}

    return session(work, host, port, user, password, lambda line: None)


def set_gain(host, port, user, password, db, sink):
    """Set the audio gain. 0 removes the file (the default); otherwise a multiple of 3 in -24..24. Live, no restart."""
    def work(unit):
        step = int(db)
        if step % 3 or step < -24 or step > 24:
            raise ValueError('gain must be a multiple of 3 between -24 and 24')
        path = "%s/%s" % (installer.RT_DIR, GAIN_FILE)
        if step == 0:
            unit.run("rm -f '%s'" % path)
        else:
            unit.put(('%d\n' % step).encode('ascii'), path, '644')
        return {'gain': step}

    return session(work, host, port, user, password, sink.line)


def set_logging(host, port, user, password, on, sink):
    """Turn persistent logging on (an empty flag file) or off. Takes effect after the head unit restarts."""
    def work(unit):
        path = "%s/%s" % (installer.RT_DIR, SESSION_LOGS)
        if on:
            unit.put(b'', path, '644')
        else:
            unit.run("rm -f '%s'" % path)
        return {'logging': bool(on)}

    return session(work, host, port, user, password, sink.line)


def logs(host, port, user, password, folder, facts, sink):
    target = Path(folder) / time.strftime('nbt-logs-%Y%m%d-%H%M%S.zip')

    def work(unit):
        nbt.save_logs(unit, str(target), json.loads(facts))
        return {'file': str(target)}

    return session(work, host, port, user, password, sink.line)
