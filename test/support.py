"""Loads a release the way the app does. ARCHIVE is the installer archive to test, by default the newest in downloads/."""
import json
import logging
import os
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PYTHON = ROOT / 'app/app/src/main/python'
TERMUX = ROOT / 'termux'
sys.path[:0] = [str(PYTHON), str(TERMUX), str(ROOT / 'tools')]

import bridge  # noqa: E402
import release  # noqa: E402

# paramiko reports every try during a restart
logging.getLogger('paramiko').setLevel(logging.CRITICAL)

archives = sorted((ROOT / 'downloads').glob('NBT-AndroidAuto-Installer-*-python.zip'),
                  key=lambda path: release.order(path.name.removeprefix('NBT-AndroidAuto-Installer-')))
ARCHIVE = Path(os.environ.get('ARCHIVE') or (archives[-1] if archives else 'no-archive'))
FOLDER = Path(tempfile.mkdtemp(prefix='nbt-test-'))

PACK = json.loads(bridge.prepare(str(ARCHIVE), str(FOLDER)))
PAYLOAD = next(FOLDER.rglob('payload'))

# The stand-in from test/headunit
CONTAINER = os.environ.get('HEADUNIT', 'nbt-headunit')
HOST = os.environ.get('HEADUNIT_HOST', '127.0.0.1')
PORT = int(os.environ.get('HEADUNIT_PORT', '3131'))
WIFI_PORT = int(os.environ.get('HEADUNIT_WIFI_PORT', '8000'))


def headunit(command):
    """The output of a command inside the stand-in, past the installer."""
    return subprocess.run(['docker', 'exec', CONTAINER, 'bash', '-c', '. /headunit/paths.sh; ' + command],
                          check=True, capture_output=True, text=True).stdout


def give(command, data):
    """Hands bytes to a command inside the stand-in. Whether it was content with them."""
    return subprocess.run(['docker', 'exec', '-i', CONTAINER, 'bash', '-c', command], input=data, capture_output=True).returncode == 0


class Sink:
    """Collects what the app would show."""

    def __init__(self):
        self.lines, self.steps = [], []

    def line(self, text):
        self.lines.append(text)

    def progress(self, done, total, name):
        self.steps.append((done, total, name))
