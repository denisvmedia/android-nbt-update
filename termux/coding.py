"""Reads the head unit's coding over the ENET cable, to tell whether this app could switch REMOTE_HMI on by itself.

Read only. It talks UDS over HSFZ to the car's gateway, the same way scripts/nbt_read_coding.py and nbt_reset.py in the
plug-in do, and the same thing E-Sys and BimmerCode talk. It never writes: no 2E, no 11 reset. At most it opens a coding
session and asks for a security seed (10 03, 10 41, 27 01), which the head unit forgets by itself and which changes nothing.

What it wants to know (see the research in docs/CAR-CODING.md):
- Is the coding signed? A populated signature block (22 3010) means the head unit checks an RSA signature over its coding at
  every boot, and that signature needs a key that is only in BMW's licensed data. Then an app cannot write coding.
- Does a write need a security unlock (27) with such a key?
If neither, the coding is the old unsigned kind, and switching one bit is within reach of public tools.
"""
import socket
import struct

TESTER = 0xF4           # diagnostic tester address, as nbt_reset.py
HU = 0x63               # head unit
HSFZ_PORT = 6801
IDENT_PORT = 6811

SVK = 0xF101            # software/hardware numbers; carries the bootloader the keys would belong to
SIGNATURE = 0x3010      # the RSA signature over blocks 3000..300F, if the coding is signed
CODING_BLOCKS = tuple(range(0x3000, 0x3010))

NRC = {0x10: 'generalReject', 0x11: 'serviceNotSupported', 0x12: 'subFunctionNotSupported',
       0x13: 'incorrectMessageLength', 0x22: 'conditionsNotCorrect', 0x31: 'requestOutOfRange',
       0x33: 'securityAccessDenied', 0x35: 'invalidKey', 0x36: 'exceedNumberOfAttempts',
       0x7F: 'serviceNotSupportedInActiveSession'}


class CarError(Exception):
    """The gateway or the cable, not the head unit's answer."""


def source():
    """The phone's 169.254.x.x address on the ENET cable, or None."""
    probe = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        probe.connect(('169.254.1.1', 9))
        ip = probe.getsockname()[0]
        return ip if ip.startswith('169.254.') else None
    except OSError:
        return None
    finally:
        probe.close()


def discover(src, timeout=4.0):
    """The gateway's address, from the HSFZ identification broadcast, or None."""
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    s.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
    if src:
        try:
            s.bind((src, 0))
        except OSError:
            pass
    s.settimeout(timeout)
    try:
        s.sendto(struct.pack('>IH', 0, 0x0011), ('169.254.255.255', IDENT_PORT))
        return s.recvfrom(512)[1][0]
    except socket.timeout:
        return None
    finally:
        s.close()


def _recv(sock, n):
    buf = b''
    while len(buf) < n:
        chunk = sock.recv(n - len(buf))
        if not chunk:
            raise CarError('the gateway closed the connection')
        buf += chunk
    return buf


class Uds:
    """One HSFZ connection to the head unit through the gateway."""

    def __init__(self, host, src, timeout=5.0, port=HSFZ_PORT):
        self.timeout = timeout
        self.sock = socket.create_connection((host, port), timeout=timeout,
                                              source_address=(src, 0) if src else None)

    def close(self):
        self.sock.close()

    def ask(self, *request):
        """The UDS answer to these request bytes, as bytes. Raises Refused on a 7F, CarError on a transport problem."""
        import time
        payload = bytes([TESTER, HU, *request])
        self.sock.sendall(struct.pack('>IH', len(payload), 0x0001) + payload)
        deadline = time.time() + self.timeout
        while time.time() < deadline:
            length, ctrl = struct.unpack('>IH', _recv(self.sock, 6))
            body = _recv(self.sock, length)
            if ctrl == 0x0002:                      # the gateway's ack
                continue
            if ctrl != 0x0001 or len(body) < 3 or body[0] != HU or body[1] != TESTER:
                continue                            # not the head unit's answer to us
            uds = body[2:]
            if uds[0] == 0x7F and len(uds) >= 3:
                if uds[2] == 0x78:                  # busy, wait longer
                    deadline = time.time() + self.timeout
                    continue
                raise Refused(uds[1], uds[2])
            return uds
        raise CarError('no answer to %s within %.0f s' % (bytes(request).hex(' '), self.timeout))

    def read(self, did):
        """The data of a 22 <did>, without the echoed identifier."""
        uds = self.ask(0x22, did >> 8, did & 0xFF)
        if uds[:3] != bytes([0x62, did >> 8, did & 0xFF]):
            raise CarError('unexpected answer to 22 %04X: %s' % (did, uds.hex(' ')))
        return uds[3:]


class Refused(Exception):
    """The head unit said 7F: service, nrc."""

    def __init__(self, service, nrc):
        self.service, self.nrc = service, nrc
        super().__init__('7F %02X %02X (%s)' % (service, nrc, NRC.get(nrc, '?')))


def _try_read(unit, did):
    try:
        return unit.read(did), None
    except Refused as exc:
        return None, exc


def examine(unit):
    """What the head unit says about its coding, read only. A dict for judge()."""
    svk, _ = _try_read(unit, SVK)
    signature, sig_refused = _try_read(unit, SIGNATURE)
    blocks = {}
    for did in CODING_BLOCKS:
        data, _ = _try_read(unit, did)
        if data is not None:
            blocks[did] = data
    found = {'svk': svk, 'signature': signature, 'signature_refused': sig_refused is not None, 'blocks': blocks}
    # A seed is only asked for to learn whether a write would need a key. No key is ever sent back, nothing is written.
    try:
        unit.ask(0x10, 0x03)
        try:
            unit.ask(0x10, 0x41)
            found['coding_session'] = True
        except Refused:
            found['coding_session'] = False
        try:
            seed = unit.ask(0x27, 0x01)
            found['seed'] = bytes(seed[2:])
            found['security'] = any(found['seed'])     # a non-zero seed means a key is required
        except Refused as exc:
            found['security'] = exc.nrc != 0x12        # subFunctionNotSupported: no security at all
        unit.ask(0x10, 0x01)                           # back to the default session; writes nothing
    except (Refused, CarError):
        pass
    return found


def judge(found):
    """(verdict, headline, detail). verdict: 'feasible', 'signed', 'locked', 'unknown'."""
    signed = bool(found.get('signature')) and any(found['signature'])
    security = found.get('security')
    if signed:
        return ('signed',
                'This head unit signs its coding.',
                'Block 3010 holds a signature that the head unit checks at every start. Changing the coding needs that '
                'signature made again, with a key that is only in BMW\'s licensed data. An app cannot do it. Code it with '
                'E-Sys or BimmerCode, or install the plug-in with the SRM option, which needs no coding.')
    if security:
        return ('locked',
                'This head unit locks coding behind a key.',
                'Writing coding needs a security unlock whose key is not public. An app cannot do it on its own. Use '
                'E-Sys or BimmerCode, or the SRM option, which needs no coding.')
    if not found['blocks']:
        return ('unknown',
                'The coding could not be read.',
                'Check the ENET cable and the ignition. The gateway answered, but not with the coding. Try again, or send '
                'the saved report.')
    if security is None:
        return ('unknown',
                'The coding is not signed, but the lock is unclear.',
                'Block 3010 is empty, so there is no signature. Whether a write needs a key could not be checked. Send the '
                'saved report; coding from the phone may still be possible.')
    return ('feasible',
            'This head unit does not sign or lock its coding.',
            'No signature in block 3010, and a write needs no key. Switching REMOTE_HMI from the phone looks possible. It '
            'is not built yet; the saved report helps us add it safely.')


def remote_hmi(found):
    """The bytes of block 3000, where REMOTE_HMI and the other plug-in bits live, as hex, or None."""
    data = found['blocks'].get(0x3000)
    return data.hex(' ') if data else None


def report_text(found, verdict):
    """A report to share with the project, so coding from the phone can be added. The coding blocks are feature bytes;
    the SVK and anything that could name the car are left out."""
    if found.get('signature'):
        signature = '%d bytes' % len(found['signature'])
    elif found.get('signature_refused'):
        signature = 'refused'
    else:
        signature = 'empty'
    lines = ['coding probe: %s' % verdict,
             'signature block 3010: %s' % signature,
             'coding session (10 41): %s' % found.get('coding_session', '?'),
             'security needed (27 01): %s' % found.get('security', '?')]
    for did in sorted(found['blocks']):
        lines.append('block %04X: %s' % (did, found['blocks'][did].hex(' ')))
    return '\n'.join(lines) + '\n'
