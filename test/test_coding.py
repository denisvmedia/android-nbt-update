"""The read-only coding probe against a fake gateway that speaks HSFZ like the car's does."""
import socket
import struct
import threading
import unittest

import support  # noqa: F401
import coding


class Gateway:
    """A tiny HSFZ gateway on localhost. answers: {(service, *sub): uds-response-bytes}; a 7F tuple sends a refusal."""

    def __init__(self, answers):
        self.answers = answers
        self.sock = socket.socket()
        self.sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        self.sock.bind(('127.0.0.1', 0))
        self.sock.listen(1)
        self.port = self.sock.getsockname()[1]
        self.thread = threading.Thread(target=self._serve, daemon=True)
        self.thread.start()

    def _serve(self):
        try:
            conn, _ = self.sock.accept()
        except OSError:
            return
        with conn:
            while True:
                head = self._recv(conn, 6)
                if not head:
                    return
                length, _ = struct.unpack('>IH', head)
                body = self._recv(conn, length)
                if len(body) < 3:
                    return
                src, tgt, request = body[0], body[1], body[2:]
                conn.sendall(struct.pack('>IH', 2, 0x0002) + bytes([tgt, src]))   # ack
                key = (request[0],) if request[0] == 0x22 else tuple(request[:2])
                if request[0] == 0x22:
                    key = (0x22, request[1], request[2])
                answer = self.answers.get(key)
                if answer is None:
                    answer = bytes([0x7F, request[0], 0x31])      # requestOutOfRange
                reply = bytes([coding.HU, coding.TESTER]) + answer
                conn.sendall(struct.pack('>IH', len(reply), 0x0001) + reply)

    @staticmethod
    def _recv(conn, n):
        buf = b''
        while len(buf) < n:
            chunk = conn.recv(n - len(buf))
            if not chunk:
                return buf
            buf += chunk
        return buf

    def close(self):
        self.sock.close()


def positive(did, data):
    return (0x22, did >> 8, did & 0xFF), bytes([0x62, did >> 8, did & 0xFF]) + data


class Probe(unittest.TestCase):
    def examine(self, answers):
        gateway = Gateway(answers)
        self.addCleanup(gateway.close)
        unit = coding.Uds('127.0.0.1', None, timeout=3.0, port=gateway.port)
        self.addCleanup(unit.close)
        return coding.examine(unit)

    def test_feasible(self):
        """No signature, no security: the app could write it."""
        answers = dict([
            positive(0xF101, bytes.fromhex('00 00 10 20 30')),
            positive(0x3000, bytes.fromhex('01 02 00 04 00 06')),
            (0x3010,) and ((0x22, 0x30, 0x10), bytes([0x7F, 0x22, 0x31])),
            ((0x10, 0x03), bytes([0x50, 0x03])),
            ((0x10, 0x41), bytes([0x50, 0x41])),
            ((0x27, 0x01), bytes([0x7F, 0x27, 0x12])),   # subFunctionNotSupported: no security
            ((0x10, 0x01), bytes([0x50, 0x01])),
        ])
        found = self.examine(answers)
        self.assertEqual(coding.judge(found)[0], 'feasible')
        self.assertEqual(coding.remote_hmi(found), '01 02 00 04 00 06')
        self.assertFalse(found['security'])

    def test_signed(self):
        """A populated 3010: signed like NBT EVO, not feasible from a phone."""
        answers = dict([
            positive(0xF101, b'\x01\x02'),
            positive(0x3000, b'\x01\x00'),
            positive(0x3010, bytes(range(1, 65))),
            ((0x10, 0x03), bytes([0x50, 0x03])),
            ((0x10, 0x41), bytes([0x50, 0x41])),
            ((0x27, 0x01), bytes([0x67, 0x01]) + bytes(8)),
            ((0x10, 0x01), bytes([0x50, 0x01])),
        ])
        self.assertEqual(coding.judge(self.examine(answers))[0], 'signed')

    def test_locked(self):
        """No signature, but a non-zero seed: a key is needed, not feasible."""
        answers = dict([
            positive(0x3000, b'\x01\x00'),
            ((0x22, 0x30, 0x10), bytes([0x7F, 0x22, 0x31])),
            ((0x10, 0x03), bytes([0x50, 0x03])),
            ((0x10, 0x41), bytes([0x50, 0x41])),
            ((0x27, 0x01), bytes([0x67, 0x01]) + bytes([1, 2, 3, 4, 5, 6, 7, 8])),
            ((0x10, 0x01), bytes([0x50, 0x01])),
        ])
        found = self.examine(answers)
        self.assertTrue(found['security'])
        self.assertEqual(coding.judge(found)[0], 'locked')

    def test_nothing_read(self):
        found = self.examine({})
        self.assertEqual(coding.judge(found)[0], 'unknown')

    def test_never_writes(self):
        """The probe must send no 2E and no 11 reset."""
        sent = []

        class Spy(coding.Uds):
            def __init__(self):
                pass

            def ask(self, *request):
                sent.append(request[0])
                if request[0] == 0x22:
                    raise coding.Refused(0x22, 0x31)
                if request == (0x27, 0x01):
                    raise coding.Refused(0x27, 0x12)
                return bytes([0x40 + request[0], request[1] if len(request) > 1 else 0])

            def read(self, did):
                return coding.Uds.read(self, did)

        coding.examine(Spy())
        self.assertNotIn(0x2E, sent)
        self.assertNotIn(0x11, sent)


if __name__ == '__main__':
    unittest.main()
