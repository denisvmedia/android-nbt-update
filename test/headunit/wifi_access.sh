#!/bin/bash
# What nbt_remote does with web-server, ssh-server and remote.conf: SSH on port 8000 with the login from the file.
. /headunit/paths.sh
last=
while :; do
  if [ -e "$RT/web-server" ] && [ -e "$RT/ssh-server" ] && [ -e "$STATE/wifi" ] && [ ! -e "$STATE/down" ]; then
    user=$(sed -n 's/^user=//p' "$RT/remote.conf" 2>/dev/null)
    password=$(sed -n 's/^password=//p' "$RT/remote.conf" 2>/dev/null)
    user=${user:-admin}
    password=${password:-admin}
    grep -q "^$user:" /etc/passwd || echo "$user:x:0:0::/root:/bin/sh" >> /etc/passwd
    grep -q "^$user:" /etc/shadow || echo "$user:*:19000:0:99999:7:::" >> /etc/shadow
    if [ "$user:$password" != "$last" ]; then
      last="$user:$password"
      echo "$last" | chpasswd -c SHA512
    fi
    mkdir -p /fs/ram3/nbt-web-server
    touch /fs/ram3/nbt-web-server/dropbear
    pidof dropbear > /dev/null || dropbear -p 8000 -R -E 2>> /var/log/dropbear.log
  else
    pkill -x dropbear
    rm -f /fs/ram3/nbt-web-server/dropbear
  fi
  sleep 0.5
done
