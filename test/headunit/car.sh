#!/bin/bash
# Back to a car before the update: build 150 runs in slot a, 126 is in slot b, one phone is ticked.
# car.sh bare: a car that never had the plug-in. car.sh uncoded: the same, and without REMOTE_HMI in its coding.
# car.sh uncoded hutool: and SSH on port 31 was opened with HU Tool, which needs srm.cfg for that.
. /headunit/paths.sh
rm -rf "${RT:?}" "${UPDATE:?}" "${PLUGIN:?}" "${STATE:?}" "${NATIVE:?}" /fs/ram3/nbt-cluster.log /fs/ram3/nbt-aa-state
mkdir -p "$NATIVE" "$STATE"
echo ok > "$STATE/mode"
echo 0 > "$STATE/boots"
echo "${TIMES:-3 2 4}" > "$STATE/times"
touch "$STATE/wifi"
rm -f "$INFO" /var/opt/sys/srm.cfg /var/opt/sys/libnbt_aa_guard.so
[ "$1" = uncoded ] && touch "$STATE/uncoded"
if [ "$2" = hutool ]; then
  touch "$STATE/hutool"
  mkdir -p /var/opt/sys
  echo '<SRM-config><ToolSpec><Name>/../var/opt/sys/libsrm</Name></ToolSpec></SRM-config>' > /var/opt/sys/srm.cfg
fi
[ -n "$1" ] && exit 0
mkdir -p "$RT/slot-a" "$RT/slot-b" "$RT/bt" "$RT/usb" "$PLUGIN"
for slot in a b; do
  echo old > "$RT/slot-$slot/libNbtAndroidAutoMain.so"
  echo old > "$RT/slot-$slot/boot.sh"
  touch "$RT/slot-$slot/proven"
done
echo 2026.12.24.150-31509936 > "$RT/slot-a/version"
echo 2026.12.21.126-5901f8ab > "$RT/slot-b/version"
touch "$RT/slot-a/dropbear" "$RT/bt/a1b2c3d4e5f6.on"
echo a > "$RT/slot"
printf 'running=a\nselected=a\n' > "$INFO"
echo NbtAndroidAutoUpdate > "$PLUGIN/libNbtAndroidAuto.so"
printf 'ssid BMW 12345\npassphrase abcdefgh12345678\nchannel 36\nbssid 02:00:00:00:00:01\n' > "$RT/wifi.ap"
