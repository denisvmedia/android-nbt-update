"""How far wireless Android Auto got on the head unit, step by step, from its switches, USB devices and logs.

Only reads. The app, the menu in nbt.py and the saved logs all use examine(). Steps, in the order they happen:
version, switches, stick, network, bluetooth, phone, joined, session. A step is ok, bad (something to fix) or wait
(nothing wrong seen, it has not happened yet).

Builds since 2026-12-22 work differently, see chosen_by_tick(): a phone is ticked in Settings > Connections instead of
the switches of Settings > Wireless, and a program of its own, nbt_btlink, talks to it over Bluetooth.
"""
import re
import zipfile

import nbt_aa_installer as nbt
from english import tr

# The head unit's own service runs this command every 2 seconds (nbt_native_service.c, find_phone), but the installer
# never needs it, so its command guard does not know it.
nbt.READS.add('usb')

LOGS = nbt.RT_DIR + '/logs'                      # session logs while Advanced > Logging is on, else they are in RAM
PERSISTENT = '/fs/ram3/nbt-aa-logging'
AUTOSTART = (2026, 12, 21)                       # the first builds that offer the Wi-Fi over Bluetooth (PR 181)
STICKS = {'2357:011e': 'TP-Link Archer T2U Nano', '2357:012d': 'TP-Link Archer T3U',
          '2357:012e': 'TP-Link Archer T3U Nano', '2c4e:010a': 'Mercusys MA30N'}
DRIVER_DISK = {'0bda:1a2b', '0bda:a192'}         # Realtek sticks that first show up as a CD with Windows drivers
PHONES = {'04e8': 'Samsung', '18d1': 'Android', '05ac': 'iPhone'}
NOT_PHONES = {0x01, 0x02, 0x03, 0x08, 0x09, 0x0e}  # audio, serial, HID, storage, hub, video: as find_phone skips them
CAR_PARTS = {'2239'}                             # Peiker, the car's own telephone module
MENU = 'Settings → Connections → Wireless'
OLD_MENU = 'Settings → Wireless'                  # before 2026-12-22


def read(unit, commands):
    """The output of several commands by name, over one channel: a login shell on the head unit is slow to start."""
    script = '; '.join("echo '@@%s'; %s 2>/dev/null" % (name, command) for name, command in commands.items())
    _, out, _ = unit.run(script, check=False)
    found = dict.fromkeys(commands, '')
    for part in ('\n' + out.decode('utf-8', 'replace')).split('\n@@')[1:]:
        name, _, body = part.partition('\n')
        found[name.strip()] = body.strip('\n')
    return found


def newest_logs(names, kind, count):
    """The newest session logs of a kind, oldest first: <kind>-<session>.log, the session counting up."""
    found = sorted((int(n[len(kind) + 1:-4]), n) for n in names
                   if n.startswith(kind + '-') and n.endswith('.log') and n[len(kind) + 1:-4].isdigit())
    return [n for _, n in found[-count:]]


def collect(unit):
    """Everything examine() looks at, as text."""
    first = read(unit, {
        'slot_info': "cat '%s'" % nbt.SLOT_INFO, 'flags': "ls '%s'" % nbt.RT_DIR,
        'version_a': "cat '%s/slot-a/version'" % nbt.RT_DIR, 'version_b': "cat '%s/slot-b/version'" % nbt.RT_DIR,
        'ram': "ls '%s'" % nbt.NATIVE_DIR, 'kept': "ls '%s'" % LOGS, 'persistent': "ls '%s'" % PERSISTENT,
        'state': "cat '/fs/ram3/nbt-aa-state'", 'step': "cat '/fs/ram3/nbt-aa-step'",
        'usb': 'LD_LIBRARY_PATH=/lib:/usr/lib:/opt/sys/lib /usr/bin/usb',
        'bt': "ls '%s/bt'" % nbt.RT_DIR, 'conf': "cat '%s/wifi.conf'" % nbt.RT_DIR,
        'psk': "cat '%s/wifi.psk'" % nbt.RT_DIR,
    })
    # native_service puts a session's log where Advanced > Logging says; nbt_wifi's own log always stays in RAM
    folder, names = (LOGS, first['kept']) if first['persistent'] else (nbt.NATIVE_DIR, first['ram'])
    captures = newest_logs(names.split(), 'capture', 4)
    more = {'native': "grep -e wireless -e 'Wi-Fi' -e 'USB' '%s/native.log' | tail -80" % folder,
            # without the line of counters every 30 s
            'wifi': "grep -v -e 'frames in' -e 'transfers in' '%s/wifi.log' | tail -300" % nbt.NATIVE_DIR,
            # without the line of every 30 s while it waits; always in RAM too
            'btlink': "grep AA_BT_ '%s/btlink.log' | grep -v AA_BT_SERVICE_RENEWED | tail -200" % nbt.NATIVE_DIR,
            'wifi_before': "grep -v -e 'frames in' -e 'transfers in' '%s/wifi.log.1' | tail -60" % nbt.NATIVE_DIR}
    for name in captures:
        more[name] = "grep -e '^===' -e AA_BT_ -e AA_WIFI_ '%s/%s' | tail -200" % (folder, name)
    second = read(unit, more)
    first['captures'] = [(name, second.pop(name)) for name in captures]
    return dict(first, **second)


def usb_devices(text):
    """[('2c4e:010a', class, 'names')] from the QNX usb tool."""
    devices = []
    for line in text.splitlines():
        field = re.match(r'\s*(Device Address|Vendor|Product|Class)\s*:\s*(?:0x)?([0-9a-fA-F]+)\s*(?:\((.*)\))?', line)
        if not field:
            continue
        key, value, name = field.groups()
        if key == 'Device Address':
            devices.append({'names': []})
        elif devices:
            devices[-1].setdefault(key, int(value, 16))   # the first Class is the device's, later ones its interfaces'
            if name and key != 'Class':
                devices[-1]['names'].append(name.strip())
    return [('%04x:%04x' % (d['Vendor'], d['Product']), d.get('Class', 0), ' '.join(d['names']))
            for d in devices if 'Vendor' in d and 'Product' in d]


def last(pattern, text):
    """The last match in text, or None."""
    found = None
    for found in re.finditer(pattern, text, re.M):
        pass
    return found


def network_of(data):
    """(name, password) of the head unit's Wi-Fi, each None while unknown. wifi.conf wins, as in nbt_wifi."""
    conf = dict((k.strip(), v.strip()) for k, _, v in
                (line.partition('=') for line in data['conf'].splitlines() if '=' in line and line.lstrip()[:1] != '#'))
    logs = data['wifi_before'] + '\n' + data['wifi']
    named = last(r'wifi: (?:access point )?"([^"]+)"', logs)
    return (conf.get('ssid') or (named and named.group(1)) or None,
            conf.get('passphrase') or data['psk'].strip() or None)


def chosen_by_tick(data):
    """The build that runs has nbt_btlink: boot.sh copies it into RAM next to native_service."""
    return 'nbt_btlink' in data['ram'].split()


def check_version(data, facts):
    info = dict(line.split('=', 1) for line in data['slot_info'].splitlines() if '=' in line)
    version = data.get('version_' + info.get('running', ''), '').strip()
    date = re.match(r'(\d{4})\.(\d\d)\.(\d\d)', version)
    if not date:
        return 'bad', tr('Плагин не запущен.'), tr('Загрузчик не запустил ни один слот. Перезагрузи голову.')
    if tuple(map(int, date.groups())) < AUTOSTART:
        return ('bad', tr('Работает %s, она ещё не умеет подключать телефон сама.') % version,
                tr('Нужна сборка от 21.12.2026 или новее. Если она уже в другом слоте, выбери его в Settings → About.'))
    return 'ok', version, ''


def check_switches(data, facts):
    flags = data['flags'].split()
    if chosen_by_tick(data):
        ticked = sum(name.endswith('.on') for name in data['bt'].split())
        return (('ok', tr('Отмечено телефонов: %d.') % ticked, '') if ticked else
                ('bad', tr('Телефон не отмечен для беспроводного режима.'),
                 tr('%s: отметь свой телефон. Его нет в списке? Сначала спарь его с машиной по Bluetooth.') % MENU))
    if 'wifi.off' in flags:
        return 'bad', tr('Беспроводной режим выключен.'), tr('%s: включи «Wireless CarPlay / Android Auto».') % OLD_MENU
    if 'wifi-aa' not in flags:
        return ('bad', tr('Голова ждёт iPhone, а не Android.'), tr('%s: включи «Android Auto instead of CarPlay».') % OLD_MENU)
    if 'carplay.off' in flags:
        return ('bad', tr('На голове лежит файл carplay.off, с ним беспроводной режим не запускается.'),
                tr('Его когда-то создали вручную. Если он не нужен, удали его.'))
    return 'ok', tr('Всё включено.'), ''


def check_stick(data, facts):
    devices = [d for d in usb_devices(data['usb']) if d[0][:4] not in CAR_PARTS and d[1] != 0x09]
    ids = [d[0] for d in devices]
    seen = ', '.join(('%s %s' % (d[0], d[2])).strip() for d in devices)
    phone = next((d for d in devices if d[0][:4] in PHONES and d[1] not in NOT_PHONES), None)
    if phone:
        return ('bad', tr('К USB подключён телефон (%s).') % PHONES[phone[0][:4]],
                tr('Пока телефон на кабеле, голова не включает беспроводной режим. Отключи его от USB машины.'))
    stick = next((i for i in ids if i in STICKS), None)
    if stick:
        return 'ok', '%s (%s)' % (STICKS[stick], stick), ''
    source = last(r'local wireless: with (.*)', data['native'])
    if (source and 'own Wi-Fi' in source.group(1)) if chosen_by_tick(data) else 'wifi-onboard.on' in data['flags'].split():
        return ('ok', tr('Свистка нет, работает встроенный Wi-Fi головы. Без своей антенны он слабый.') +
                (tr(' На USB: %s.') % seen if seen else ''), '')
    if DRIVER_DISK.intersection(ids):
        return ('bad', tr('Свисток показался голове как диск с драйвером для Windows (%s).') % seen,
                tr('Вынь его на 10 секунд и вставь снова. Если не поможет, отправь отчёт: плагин такого режима не знает.'))
    if not data['usb']:
        found = last(r'wifi: (\S+) found, started', data['wifi'])
        return ('ok', tr('Найден %s.') % found.group(1), '') if found else (
            'wait', tr('Голова не показала список USB.'), tr('Проверь, что свисток вставлен до упора.'))
    if seen:
        return ('bad', tr('Поддерживаемого свистка нет. На USB: %s.') % seen,
                tr('Подходят Mercusys MA30N и TP-Link Archer T2U Nano, T3U, T3U Nano. Если твой из них, отправь отчёт.'))
    return ('bad', tr('На USB ничего нет.'), tr('Вставь свисток в USB подлокотника без удлинителей и хабов. '
                                         'Уже вставлен? Вынь на 10 секунд и вставь снова.'))


def check_network(data, facts):
    log = data['wifi']
    up = last(r'wifi: access point "([^"]+)" up on channel (\d+)', log)
    down = last(r'wifi: (?:access point down|stopped|exiting|the chip.s start failed|the chip did not answer).*', log)
    if up and not (down and down.start() > up.start()):
        return 'ok', tr('«%s», канал %s.') % up.groups(), ''
    if not log.strip():
        return ('wait', tr('Программа Wi-Fi ещё не запускалась.'),
                tr('Она стартует сама, когда видит свисток. Подожди полминуты, потом вынь и вставь его снова.'))
    if 'VIN' in log.splitlines()[-1]:
        return 'wait', tr('Голова ещё не получила VIN, из него делается имя сети.'), tr('Подожди минуту с включённым зажиганием.')
    if 'found, started in' in log.splitlines()[-1]:
        return 'wait', tr('Свисток найден, запускается.'), tr('Подожди несколько секунд.')
    return ('bad', tr('Сеть не поднялась: %s') % re.sub(r'^\s*[\d.]+\s+(wifi: )?', '', (down.group(0) if down else log.splitlines()[-1])),
            tr('Вынь свисток на 10 секунд и вставь снова. Если не поможет, отправь отчёт.'))


def wireless_logs(data):
    """The logs of wireless sessions, oldest first. A wired session writes capture-<n>.log too."""
    return [text for _, text in data['captures'] if '--wireless-local' in text or 'AA_WIFI_' in text]


def check_bluetooth(data, facts):
    logs = [data['btlink']] if chosen_by_tick(data) else wireless_logs(data)
    if not any(logs):
        return ('wait', tr('Голова ещё не начала ждать телефон.'),
                tr('Обычно это происходит через несколько секунд после появления сети. Открой в iDrive страницу Android Auto.'))
    registered = last(r'AA_BT_REGISTERED (?!.*: NO;)', logs[-1])
    trouble = last(r'AA_BT_(?:UNAVAILABLE|GCF_INIT_FAILED|REGISTER_EVENTS_FAILED|UUID_REGISTER_FAILED|SCP_READ_FAILED).*',
                   logs[-1])
    if trouble and not (registered and registered.start() > trouble.start()):
        return ('bad', tr('Bluetooth головы отказал: %s') % trouble.group(0),
                tr('Перезагрузи голову. Если повторится, отправь отчёт: это к авторам плагина.') +
                ('' if chosen_by_tick(data) else tr(' Пока можно подключиться вручную, см. имя сети и пароль ниже.')))
    if registered:
        return 'ok', tr('Голова предлагает телефону Android Auto.'), ''
    if len(logs) > 1 and 'AA_BT_REGISTERED' in logs[-2]:
        return 'ok', tr('Предлагала в прошлый раз, сейчас запускается заново.'), ''
    return 'wait', tr('Служба запускается.'), tr('Подожди несколько секунд.')


def asked_over_bluetooth(data):
    """nbt_btlink's log since the phone last asked."""
    asked = last(r'AA_BT_SERVICE_REQUEST service=', data['btlink'])
    return data['btlink'][asked.start():] if asked else ''


def attempt(data):
    """What the logs say since the phone last asked for the service; failing that, the newest log."""
    logs = wireless_logs(data)
    if chosen_by_tick(data):
        # The session has a log of its own. It starts once the phone has asked, so the newest one belongs to that.
        return '\n'.join([asked_over_bluetooth(data)] + logs[-1:])
    for text in reversed(logs):
        asked = last(r'AA_BT_SERVICE_REQUEST service=', text)
        if asked:
            return text[asked.start():]
        if re.search(r'AA_WIFI_(PHONE_|CONNECTED mode)', text):
            return text
    return logs[-1] if logs else ''


def check_phone(data, facts):
    log = asked_over_bluetooth(data) if chosen_by_tick(data) else attempt(data)
    failed = last(r'AA_BT_(?:CONNECT_FAILED|DEV_OPEN_FAILED|TX_FAILED).*', log)
    sent = last(r'AA_BT_WIFI_INFO_SENT', log)
    if sent:
        return 'ok', tr('Телефон получил имя сети и пароль.'), ''
    if re.search(r'AA_WIFI_(PHONE_|CONNECTED mode)', log):
        return 'ok', tr('Телефон подключился к сети без Bluetooth.'), ''
    if failed:
        return ('bad', tr('Телефон отозвался, но связь по Bluetooth сорвалась: %s') % failed.group(0),
                tr('Выключи и включи Bluetooth на телефоне. Если повторится, отправь отчёт.'))
    if 'AA_BT_SERVICE_REQUEST service=' in log:
        return 'wait', tr('Телефон отозвался, сеть ещё не запросил.'), tr('Подожди несколько секунд и разблокируй телефон.')
    if 'reason=not-ticked-for-wireless' in data['btlink']:
        return ('bad', tr('Телефон просит Android Auto, но отмечен другой телефон.'), tr('%s: отметь этот.') % MENU)
    if facts.get('bluetooth') is False:
        return 'bad', tr('На телефоне выключен Bluetooth.'), tr('Включи его.')
    if facts.get('android_auto', True) is None:
        return 'bad', tr('На телефоне нет Android Auto.'), tr('Установи или включи его.')
    cars = facts.get('cars')
    if cars == []:
        return 'bad', tr('Телефон не спарен с машиной.'), tr('Спарь их по Bluetooth.')
    # car['wireless'] only goes into the report. The phone's list of the car's services is no proof: on one phone it
    # lacked this one after Android Auto had already run over Wi-Fi.
    return ('wait', tr('Телефон ещё не спрашивал про Android Auto.'),
            tr('Подожди минуту и разблокируй телефон. Не помогло? Выключи и включи на нём Bluetooth и проверь, что в '
            'настройках Android Auto включено беспроводное подключение. Если и это не поможет, удали пару на телефоне '
            'и в машине и спарь заново.'))


def check_joined(data, facts):
    log = attempt(data)
    lease, left = last(r'AA_WIFI_PHONE_LEASE', log), last(r'AA_WIFI_PHONE_LEFT', log)
    if last(r'AA_WIFI_CONNECTED mode', log) or (lease and not (left and left.start() > lease.start())):
        return 'ok', tr('Подключён, адрес получил.'), ''
    if last(r'wrong MIC', data['wifi']):
        return ('bad', tr('Телефон вошёл с неверным паролем.'),
                tr('Удали сеть машины из списка Wi-Fi на телефоне и подключись ещё раз.'))
    refusal = last(r'AA_BT_(CONNECT_STATUS|START_RESPONSE) status=(-?\d+)', log)
    if refusal and refusal.group(2) != '0':
        return ('bad', tr('Телефон не смог войти в сеть (%s, код %s).') % refusal.groups(),
                tr('Включи Wi-Fi на телефоне, выключи точку доступа и VPN, попробуй ещё раз.'))
    if left:
        return 'bad', tr('Телефон вошёл в сеть и вышел из неё.'), tr('Включи Wi-Fi на телефоне, выключи точку доступа и VPN.')
    return ('wait', tr('Телефон ещё не вошёл в сеть машины.'),
            tr('Проверь, что Wi-Fi на телефоне включён.') +
            ('' if chosen_by_tick(data) else tr(' Можно войти вручную: имя сети и пароль ниже.')))


def check_session(data, facts):
    log = attempt(data)
    started = last(r'AA_WIFI_CONNECTED mode=(\S+)', log)
    ended = last(r'AA_WIFI_SESSION_END rc=(-?\d+)', log)
    if started and not (ended and ended.start() > started.start()):
        return 'ok', tr('Работает.'), ''
    if started:
        return ('bad', tr('Запустился и закончился (код %s).') % ended.group(1),
                tr('Если ты сам его закрыл, всё в порядке. Если нет, отправь отчёт.'))
    return ('wait', tr('Телефон подключился, но Android Auto не открыл.') if last(r'AA_WIFI_PHONE_LEASE', log) else tr('Ещё не запускался.'),
            tr('Разблокируй телефон и открой в iDrive страницу Android Auto.') +
            ('' if chosen_by_tick(data) else tr(' Если не поможет: Android Auto на телефоне → Настройки → '
                                             'режим разработчика → Start head unit server.')))


STEPS = [('version', 'Версия плагина', check_version), ('switches', 'Настройки в iDrive', check_switches),
         ('stick', 'Свисток', check_stick), ('network', 'Сеть Wi-Fi', check_network),
         ('bluetooth', 'Bluetooth головы', check_bluetooth), ('phone', 'Ответ телефона', check_phone),
         ('joined', 'Телефон в сети', check_joined), ('session', 'Android Auto', check_session)]


def judge(data, facts=None):
    """The steps and the first one that is not ok. facts: what the app knows about the phone, see PhoneFacts.kt."""
    facts = facts or {}
    steps = [dict(zip(('status', 'note', 'advice'), check(data, facts)), id=key, title=tr(title))
             for key, title, check in STEPS]
    reached = {step['id']: step['status'] == 'ok' for step in steps}
    if reached['session']:
        # It runs, so whatever an earlier check could not see is fine too
        for step in steps:
            if step['status'] != 'ok':
                step.update(status='ok', advice='')
    stop = next((step for step in steps if step['status'] != 'ok'), None)
    # What comes after the first obstacle says nothing on its own
    for step in steps[steps.index(stop) + 1:] if stop else []:
        if step['status'] != 'ok':
            step.update(status='wait', note='', advice='')
    ssid, password = network_of(data)
    return {'steps': steps, 'stop': stop and stop['id'], 'ssid': ssid, 'password': password}


def examine(unit, facts=None):
    data = collect(unit)
    return dict(judge(data, facts), data=data, facts=facts or {})


def as_text(result, password=False):
    """For a terminal, or with the evidence for the report. The password only where its owner reads it."""
    marks = {'ok': '[ok]', 'bad': '[!!]', 'wait': '[..]'}
    lines = ['%s %s: %s' % (marks[s['status']], s['title'], s['note'] or tr('ещё не дошло')) for s in result['steps']]
    stop = next((s for s in result['steps'] if s['id'] == result['stop']), None)
    lines += ['', tr('Что делать: %s') % stop['advice'] if stop else tr('Всё работает.')]
    lines += ['', tr('Сеть Wi-Fi: %s') % (result['ssid'] or tr('имя пока неизвестно'))]
    if password:
        lines += [tr('Пароль: %s') % (result['password'] or tr('появится после первого запуска сети'))]
    else:
        lines += [tr('Пароль: %s') % (tr('есть, в отчёт не включён') if result['password'] else tr('ещё не создан'))]
    return '\n'.join(lines)


def evidence(result):
    """What the verdict rests on, without the password."""
    data = dict(result['data'])
    data.pop('psk')
    data['conf'] = re.sub(r'(?m)^(\s*passphrase\s*=).*', r'\1 (removed)', data['conf'])
    parts = list(data.pop('captures')) + list(data.items())
    text = '\n\n'.join('--- %s\n%s' % part for part in parts)
    if result['password']:
        text = text.replace(result['password'], '(removed)')
    phone = '\n'.join('%s: %s' % item for item in result['facts'].items())
    return '\n\n'.join(filter(None, [as_text(result), phone and '--- phone\n' + phone, text])) + '\n'


def scrubbed(text):
    """Without personal data, by the rules the installer has for its own files. Releases before 2026-12-26 have none."""
    scrub = getattr(nbt, 'scrub', None)
    return scrub(text.encode())[0].decode() if scrub else text


def add_to_zip(unit, target, facts=None):
    """wireless.txt into the saved logs. The logs are worth having without it, so a failure here only leaves a note."""
    try:
        text = evidence(examine(unit, facts))
    except Exception as exc:
        text = tr('Проверка не удалась: %s: %s\n') % (type(exc).__name__, exc)
    with zipfile.ZipFile(target, 'a', zipfile.ZIP_DEFLATED) as archive:
        archive.writestr('wireless.txt', scrubbed(text))
