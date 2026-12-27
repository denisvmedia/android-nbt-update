#!/usr/bin/env python3
"""Phone front end for nbt_aa_installer.py: one password prompt and a menu instead of long command lines.
The Android app uses the same functions through app/app/src/main/python/bridge.py.

All work on the head unit goes through the original installer's functions, including its command guard.
Usage: python nbt.py [verify|check|install|reboot|wireless|logs|open-wifi|close-wifi] [--host IP] [--port N] [--user NAME]
"""
import argparse
import getpass
import socket
import sys
import time
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
if (HERE / 'installer').is_dir():  # in the app the installer is a module next to this one
    sys.path.insert(0, str(HERE / 'installer'))
import nbt_aa_installer as nbt  # noqa: E402
import about  # noqa: E402
import coding as codingmod  # noqa: E402
import access  # noqa: E402
import uncoded  # noqa: E402
import wireless as wifi  # noqa: E402
from english import tr  # noqa: E402

# The stock root password, published in the project's docs/SSH-ACCESS-SERIAL.md
STOCK_PASSWORD = 'ts&SK412'


class Unreachable(nbt.InstallError):
    """Nothing answers at the head unit's address and port."""


def local_address(host):
    """The phone's address on the route to host, or None."""
    probe = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        probe.connect((host, 9))
        return probe.getsockname()[0]
    except OSError:
        return None
    finally:
        probe.close()


def verify():
    manifest = nbt.load_manifest()
    print('Пакет %s: %d файлов, контрольные суммы совпали' % (manifest['version'], len(manifest['files'])))
    print('paramiko %s' % nbt.paramiko.__version__)


def probe(args):
    try:
        socket.create_connection((args.host, args.port), timeout=5).close()
    except OSError as exc:
        raise Unreachable(tr('%s:%d не отвечает (%s). Кабель, зажигание, IP?') % (args.host, args.port, exc))


def network(args):
    source = local_address(args.host)
    print('Адрес телефона в сторону NBT: %s' % (source or 'нет маршрута'))
    if args.host.startswith('169.254.') and not (source or '').startswith('169.254.'):
        print('  Нужен адрес 169.254.x.x. Проверь статический IP на Ethernet, режим полета, выключенные Wi-Fi и VPN.')
    probe(args)
    print('Порт %s:%d открыт' % (args.host, args.port))


def connect(args):
    network(args)
    if args.password is None:
        args.password = getpass.getpass('Пароль %s (Enter = стандартный): ' % args.user) or STOCK_PASSWORD
    return nbt.Nbt(args.host, args.port, args.user, password=args.password)


def text(unit, path):
    code, out, _ = unit.run("cat '%s'" % path, check=False)
    return out.decode('utf-8', 'replace').strip() if code == 0 else None


def read_state(unit):
    """What the head unit runs. booted: the slot its loader was told to start at this boot; selected: the slot for the
    next one; running differs from booted when the loader fell back. staged: the version the loader moves into the free
    slot at the next start. ticked: a phone is chosen in Settings > Connections, without one nothing connects."""
    info = dict(line.split('=', 1) for line in (text(unit, nbt.SLOT_INFO) or '').splitlines() if '=' in line)
    running, selected = nbt.slot_state(unit)
    slots = {}
    for slot in 'ab':
        folder = '%s/slot-%s' % (nbt.RT_DIR, slot)
        slots[slot] = {'version': text(unit, folder + '/version'),
                       # left by the plug-in once this version has run for 2 minutes
                       'proven': unit.run("test -e '%s/%s'" % (folder, nbt.SLOT_PROVEN), check=False)[0] == 0}
    flags = [n for n in nbt.listing(unit, nbt.RT_DIR) if n.startswith(('hud', 'cluster-', 'guidance', 'wifi'))]
    more = wifi.read(unit, {'request': "cat '%s/request'" % nbt.UPDATE_DIR,
                            'staged': "cat '%s/slot/version'" % nbt.UPDATE_DIR,
                            'software': "cat '%s'" % about.SOFTWARE_FILE, 'srm': "cat '%s'" % nbt.SRM_CFG,
                            'bt': "ls '%s/bt'" % nbt.RT_DIR, 'usb': "ls '%s/usb'" % nbt.RT_DIR})
    return {'software': about.software(more['software']), 'evo': about.is_evo(more['software']),
            'running': running, 'booted': info.get('selected'),
            'srm': uncoded.is_ours(more['srm']),
            'selected': selected, 'slots': slots, 'flags': flags, 'access': access.state(access.look(unit)),
            'staged': more['staged'].strip() if more['request'].startswith('install ') else None,
            'ticked': any(name.endswith('.on') for name in (more['bt'] + '\n' + more['usb']).split())}


def check(args):
    unit = connect(args)
    try:
        _, out, _ = unit.run('uname -s; uname -r', check=False)
        print('Система: ' + ' '.join(out.decode('utf-8', 'replace').split()))
        state = read_state(unit)
        print('Версия NBT: ' + (state['software'] or 'не нашлась'))
        for slot, content in state['slots'].items():
            marks = [name for name, on in (('работает сейчас', slot == state['running']),
                                           ('выбран для запуска', slot == state['selected'])) if on]
            print('Слот %s: %s%s' % (slot.upper(), content['version'] or 'пусто',
                                     ' (%s)' % ', '.join(marks) if marks else ''))
        if state['staged']:
            print('Ждёт перезагрузки: %s' % state['staged'])
        print('Флаги: ' + (', '.join(state['flags']) or 'нет'))
    finally:
        unit.close()


def update(unit, srm=False):
    """Hand the package over: the head unit's loader moves it into the free slot at the next start. srm: for a head unit
    without REMOTE_HMI in its coding, see uncoded.py."""
    version = nbt.load_manifest()['version']
    running, _ = nbt.slot_state(unit)
    for slot in 'ab':
        folder = '%s/slot-%s' % (nbt.RT_DIR, slot)
        if slot != running and text(unit, folder + '/version') == version:
            # This version did not last 2 minutes here, and the loader throws away a package it has already failed
            # with. Without the mark it tries again; iDrive's About page does the same when a slot is chosen.
            unit.run("rm -f '%s/%s'" % (folder, nbt.SLOT_MARK))
    nbt.install(unit, print, srm=srm)


def install(args):
    unit = connect(args)
    try:
        update(unit)
        print('\nПЕРЕДАНО. Теперь перезагрузи голову: она сама установит пакет. Потом 2 минуты ничего не трогай.')
    finally:
        unit.close()


def reboot(args):
    unit = connect(args)
    try:
        nbt.reboot(unit, print, host=args.host)
        print('Не выключай зажигание и не перезагружай голову еще минимум 2 минуты после ее старта.')
        print('Потом отметь телефон в iDrive: удерживай BACK, OPTION, %s.' % wifi.MENU)
    finally:
        unit.close()


def wireless(args):
    unit = connect(args)
    try:
        print(wifi.as_text(wifi.examine(unit), password=True))
    finally:
        unit.close()


def save_logs(unit, target, facts=None):
    """The installer's log archive plus car.txt (what bug reports ask about the car) and wireless.txt."""
    nbt.save_logs(unit, print, target)
    try:
        known = dict(about.collect(unit))
        text = ''.join('%s: %s\n' % item for item in known.items())
        if 'nbt' not in known:
            text += '\nNo NBT version in %s. /opt/sys/etc:\n%s\n' % (about.SOFTWARE_FILE, about.folder(unit))
    except Exception as exc:  # the logs are worth having without it
        text = 'Not read: %s: %s\n' % (type(exc).__name__, exc)
    with zipfile.ZipFile(target, 'a', zipfile.ZIP_DEFLATED) as archive:
        archive.writestr('car.txt', wifi.scrubbed(text))
    wifi.add_to_zip(unit, target, facts)


def open_wifi(args):
    unit = connect(args)
    try:
        found = access.open_wifi(unit)
        print('Доступ по Wi-Fi включён, заработает через минуту после перезагрузки головы.')
        print('Сеть: %(ssid)s, пароль сети: %(key)s' % found)
        print('Bluetooth на телефоне выключи. Вход: --host %(host)s --port %(port)d --user %(user)s, '
              'пароль %(password)s' % found)
    finally:
        unit.close()


def close_wifi(args):
    unit = connect(args)
    try:
        access.close_wifi(unit)
        print('Доступ по Wi-Fi выключен, перестанет работать после перезагрузки головы.')
    finally:
        unit.close()


def coding(args):
    src = codingmod.source()
    host = args.host if args.host != nbt.DEFAULT_HOST else (codingmod.discover(src) or args.host)
    unit = codingmod.Uds(host, src)
    try:
        found = codingmod.examine(unit)
    finally:
        unit.close()
    verdict, headline, detail = codingmod.judge(found)
    print(headline)
    print(detail)
    print()
    print(codingmod.report_text(found, verdict))


def logs(args):
    folder = Path.home() / 'storage' / 'downloads'
    target = (folder if folder.is_dir() else Path.home()) / time.strftime('nbt-logs-%Y%m%d-%H%M%S.zip')
    unit = connect(args)
    try:
        save_logs(unit, str(target))
    finally:
        unit.close()


ACTIONS = {'verify': verify, 'check': check, 'install': install, 'reboot': reboot, 'wireless': wireless, 'logs': logs,
           'open-wifi': open_wifi, 'close-wifi': close_wifi, 'coding': coding}
MENU = [('check', 'Проверить связь и версии (ничего не меняет)'), ('install', 'Установить новую версию'),
        ('reboot', 'Перезагрузить голову'), ('wireless', 'Проверить Android Auto по Wi-Fi (ничего не меняет)'),
        ('logs', 'Сохранить логи в Загрузки'), ('open-wifi', 'Включить доступ по Wi-Fi, без кабеля'),
        ('coding', 'Прочитать кодировку машины (ничего не меняет)')]


def perform(action, args):
    """True when the action succeeded."""
    try:
        verify() if action == 'verify' else ACTIONS[action](args)
        return True
    except nbt.InstallError as exc:
        print('ОШИБКА: %s' % exc)
        if 'Login failed' in str(exc):
            args.password = None
    except Exception as exc:  # a dropped link raises paramiko, socket and EOF errors alike
        print('ОШИБКА: %s: %s' % (type(exc).__name__, exc))
    return False


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('action', nargs='?', choices=list(ACTIONS))
    parser.add_argument('--host', default=nbt.DEFAULT_HOST)
    parser.add_argument('--port', type=int, default=31)
    parser.add_argument('--user', default='root')
    args = parser.parse_args()
    args.password = None
    if args.action:
        sys.exit(0 if perform(args.action, args) else 1)
    while True:
        print('\n=== BMW NBT, %s:%d ===' % (args.host, args.port))
        for number, (_, title) in enumerate(MENU, 1):
            print('%d. %s' % (number, title))
        print('0. Выход')
        choice = input('> ').strip()
        if choice == '0':
            return
        if choice in [str(number) for number in range(1, len(MENU) + 1)]:
            perform(MENU[int(choice) - 1][0], args)


if __name__ == '__main__':
    main()
