#!/data/data/com.termux/files/usr/bin/bash
# Run once in Termux, at home, with internet access. Installs what the installer needs and checks the package.
set -e
cd "$(dirname "$0")"

# Without this pkg picks a random mirror, and some take half an hour. The default one is a CDN.
export TERMUX_PKG_NO_MIRROR_SELECT=1
pkg update -y
# clang: pip builds cffi with it, Termux has no prebuilt package for that one
pkg install -y --no-install-recommends python python-cryptography python-bcrypt python-pynacl clang openssh
# paramiko 4 dropped ssh-rsa, the only host key type the NBT offers
pip install "paramiko>=3.4,<4"

python nbt.py verify
echo
echo "Готово. Дальше интернет не нужен. В машине запусти:  python ~/nbt-update/nbt.py"
