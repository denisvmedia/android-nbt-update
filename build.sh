#!/bin/bash
# Builds nbt-update.apk, nbt-update-experimental.apk and nbt-update-termux.zip in dist/, with a release of the plug-in inside.
#
#   ./build.sh                      the newest release on GitHub, pre-releases included
#   ./build.sh ARCHIVE              downloads/NBT-AndroidAuto-Installer-<version>-python.zip or any other
#
# Needs Docker and Python 3. In the environment:
#   KEYSTORE, KEYSTORE_PASSWORD     the key for a build that installs over the published one
#   TASKS, ABIS, RELEASES           for the tests: Gradle tasks, processor types, where to look for releases
#   OUT                             another folder instead of dist
set -euo pipefail
cd "$(dirname "$0")"
archive=${1:-$(python3 tools/release.py fetch)}

work=$(mktemp -d)
trap 'rm -rf "${work:?}"' EXIT
unzip -q "$archive" -d "$work/unpacked"
installer=$(dirname "$(find "$work/unpacked" -name nbt_aa_installer.py | head -1)")
version=$(python3 -c 'import json, sys; print(json.load(open(sys.argv[1]))["version"].partition("+")[0])' \
    "$installer/payload/manifest.json")
echo "Plug-in $version"
out=${OUT:-dist}
mkdir -p "$out"
out=$(cd "$out" && pwd)

# Termux: the menu and the installer next to each other
mkdir -p "$work/nbt-update"
cp termux/*.py termux/setup.sh LICENSE NOTICE.md "$work/nbt-update/"
cp -R "$installer" "$work/nbt-update/installer"
(cd "$work" && zip -qrX termux.zip nbt-update)
mv "$work/termux.zip" "$out/nbt-update-termux.zip"

# App: the archive goes in as it is, and with it the Python files of termux/. The project keeps only its own sources.
cp -R app "$work/app"
cp termux/*.py "$work/app/app/src/main/python/"
mkdir -p "$work/app/app/src/main/assets"
cp "$archive" "$work/app/app/src/main/assets/release.zip"
cp LICENSE NOTICE.md "$work/app/app/src/main/assets/"
secrets=()
if [ -n "${KEYSTORE:-}" ]; then
    secrets=(--secret "id=keystore,src=$KEYSTORE" --secret id=keystore_password,env=KEYSTORE_PASSWORD)
fi
docker build --platform linux/amd64 --progress plain ${secrets[@]+"${secrets[@]}"} \
    --build-arg VERSION="$version" --build-arg VERSION_CODE="$(date -u +%y%m%d%H)" \
    ${TASKS:+--build-arg TASKS="$TASKS"} ${ABIS:+--build-arg ABIS="$ABIS"} ${RELEASES:+--build-arg RELEASES="$RELEASES"} \
    --output "type=local,dest=$out" "$work/app"
ls -l "$out"
