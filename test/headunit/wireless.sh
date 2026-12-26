#!/bin/bash
# wireless.sh unticked|waiting|running: how far wireless Android Auto got, in the plug-in's own log lines.
. /headunit/paths.sh
rm -rf "${NATIVE:?}" "${RT:?}/bt" "${RT:?}/usb"
mkdir -p "$NATIVE" "$RT/bt" "$RT/usb"
version=$(cat "$RT/slot-$(sed -n 's/^running=//p' "$INFO")/version")
touch "$NATIVE/nbt_btlink" "$NATIVE/nbt_wifi"
echo state=running > /fs/ram3/nbt-aa-state
printf '[cluster] detected 6WA (FktIDs=1)\n[cluster] its function list ends in C00-C07: the colour HUD layout\n' > /fs/ram3/nbt-cluster.log
echo '[native] local wireless mode: while a phone is ticked for wireless, a USB Wi-Fi stick starts nbt_wifi' > "$NATIVE/native.log"
[ "$1" = unticked ] && exit 0
touch "$RT/bt/a1b2c3d4e5f6.on"
echo abcdefgh12345678 > "$RT/wifi.psk"
echo '[native] local wireless: with the USB Wi-Fi stick' >> "$NATIVE/native.log"
cat > "$NATIVE/wifi.log" <<'X'
  100.001 wifi: "BMW 12345", channel 36, country DE (/var/opt/hmi/data/rw/NbtAndroidAutoRT/wifi.conf)
  101.000 wifi: RTL8812BU found, started in 0 s (after BMW's media launcher has reset it)
  107.000 wifi: access point "BMW 12345" up on channel 36, BSSID 02:00:00:00:00:01, WPA2-PSK (CCMP)
X
printf "AA_BT_REGISTERED service=AAW: yes; the iPhone's iAP: ours\nBTLINK_ACCESS_POINT up\n" > "$NATIVE/btlink.log"
[ "$1" = waiting ] && exit 0
cat >> "$NATIVE/btlink.log" <<'X'
AA_BT_SERVICE_REQUEST service=AAW
AA_BT_CONNECTED handle=1 dev=/dev/AA1
AA_BT_START_REQUEST_SENT ip=192.168.105.1 port=5277
AA_BT_WIFI_INFO_SENT len=60
AA_BT_CONNECT_STATUS status=0
X
cat > "$NATIVE/capture-1.log" <<X
=== capture-1.log 2026-12-25 10:00:00 UTC, version $version (slot-a): ./oneplus_native --wireless-local
AA_WIFI_LISTENING port=5277 (also probing leased phone:5277 for Head Unit Server)
AA_WIFI_PHONE_LEASE ip=192.168.105.10
AA_WIFI_CONNECTED mode=incoming peer=192.168.105.10:4242
X
