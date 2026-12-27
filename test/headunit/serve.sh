#!/bin/bash
# The two ways in: BMW's SSH server on the ENET port, with the only algorithms it knows, and the plug-in's on port 8000.
. /headunit/paths.sh
/headunit/wifi_access.sh &
closed() { [ -e "$STATE/down" ] || { [ -e "$STATE/hutool" ] && ! grep -q libsrm /var/opt/sys/srm.cfg; }; }
while :; do
  closed || /usr/sbin/sshd -D -e -p 31 -o UsePAM=no -o PermitRootLogin=yes -o PasswordAuthentication=yes \
    -o HostKeyAlgorithms=ssh-rsa -o KexAlgorithms=diffie-hellman-group14-sha1 -o Ciphers=aes128-cbc -o MACs=hmac-sha1
  sleep 0.5
done
