#!/bin/bash
# One start of the head unit, as the plug-in's loader (aa_loader.c, aa_service.h) does it: a waiting package goes into
# the free slot, the selected slot starts, and a version that lasts is marked as proven. $STATE/mode: ok, or crash for a
# new version that does not last. $STATE/times: seconds down, until the loader is through, until the version is proven.
. /headunit/paths.sh
read -r down boot prove < "$STATE/times"

valid() { [ -e "$RT/slot-$1/libNbtAndroidAutoMain.so" ] && [ ! -e "$RT/slot-$1/unproven" ]; }
other() { [ "$1" = a ] && echo b || echo a; }
choose() {
  selected=$(cat "$RT/slot")
  if valid "$selected"; then running=$selected
  elif valid "$(other "$selected")"; then running=$(other "$selected")
  else running=none; fi
}
announce() {
  choose
  printf 'running=%s\nselected=%s\n' "$running" "$selected" > "$INFO.new"
  mv "$INFO.new" "$INFO"
}

sleep 1
touch "$STATE/down"
rm -f "$INFO" "$STATE/wifi"
pkill -x dropbear
pkill -x sshd
pkill -x sshd-session
sleep "$down"
rm -f "$STATE/down"
sleep "$boot"

if grep -q NbtAndroidAutoUpdate "$PLUGIN/libNbtAndroidAuto.so" && grep -q '^install auto' "$UPDATE/request" 2>/dev/null; then
  version=$(cat "$UPDATE/slot/version")
  selected=$(cat "$RT/slot")
  skip=
  # Failed here before, or there already
  for slot in a b; do
    [ -e "$RT/slot-$slot/unproven" ] && [ "$(cat "$RT/slot-$slot/version")" = "$version" ] && skip=1
  done
  valid "$selected" && [ "$(cat "$RT/slot-$selected/version")" = "$version" ] && skip=1
  if [ -z "$skip" ]; then
    choose
    target=$(other "$running")
    rm -rf "${RT:?}/slot-${target:?}" "${PLUGIN:?}"
    mv "$UPDATE/slot" "$RT/slot-$target"
    mv "$UPDATE/plugin" "$PLUGIN"
    cp -R "$UPDATE/rt/." "$RT/"
    echo "$target" > "$RT/slot"
    echo "the package went into slot $target"
  else
    echo "the package was thrown away"
  fi
  rm -rf "${UPDATE:?}"
fi

(sleep "$prove"; touch "$STATE/wifi") &
announce
echo "runs $running, selected $selected"
if [ ! -e "$RT/slot-$running/proven" ]; then
  touch "$RT/slot-$running/unproven"
  sleep "$prove"
  if [ "$(cat "$STATE/mode")" = crash ]; then
    echo "it crashed"
    rm -f "$INFO"
    sleep 1
    announce
  else
    rm -f "$RT/slot-$running/unproven"
    touch "$RT/slot-$running/proven"
  fi
fi
