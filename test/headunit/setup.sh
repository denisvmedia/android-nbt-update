#!/bin/bash
# Makes the container pass for a head unit: what the installer looks at before it touches anything.
set -e
. /headunit/paths.sh
chmod +x /headunit/*.sh /headunit/bin/*
# The stock root password, published in the plug-in's docs/SSH-ACCESS-SERIAL.md
echo 'root:ts&SK412' | chpasswd
mkdir -p /var/opt/sys /run/sshd /etc/dropbear /opt/mm/bin /opt/mm/lib/cinemo /opt/sys/lib /opt/sys/etc /var/dump \
    /var/opt/hmi/data/rw/Plugins /fs/ram3/nbt-aa-slot "$NATIVE" "$STATE"
printf '#!/bin/sh\n' > /opt/mm/bin/NmeCmdLine && chmod +x /opt/mm/bin/NmeCmdLine
touch /opt/mm/lib/cinemo/cinemo_classes.xml /opt/sys/lib/libsys_dsi_colibry.so.3
echo NBT_K15072A > /opt/sys/etc/nbt_version.txt
rm -f /etc/ssh/ssh_host_*
ssh-keygen -q -t rsa -b 2048 -N '' -f /etc/ssh/ssh_host_rsa_key
mv /headunit/bin/uname /headunit/bin/pidin /headunit/bin/usb /usr/bin/
mv /headunit/bin/nbt_reset /fs/ram3/nbt-aa-slot/
/headunit/car.sh
