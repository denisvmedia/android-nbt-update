#!/bin/bash
# update.sh < UPD12345.BIN: what iDrive's Settings > Software update does with it. The archive starts with a link into /var,
# and everything after it goes through that link.
. /headunit/paths.sh
top=SWIP_000014AF_002_255_077.xml/423/114
cat > /tmp/update.tar
tar tvf /tmp/update.tar 2>/dev/null | head -1 | grep -q "$top -> /var$" || { echo "no update for this unit"; exit 1; }
tar xf /tmp/update.tar -C /var --strip-components=3 --no-same-owner --wildcards "$top/*"
