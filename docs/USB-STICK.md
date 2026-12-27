# Installing from a USB stick (experimental)

**Nobody has tried this app's stick in a car yet.** It works on our stand-in for the head unit, and the file is the one that the
plug-in's own installer makes, with four settings added. That installer's stick has
[worked in a car](https://github.com/valinet/nbt-aacp/discussions/303), but it is new too. If you try ours, please
[tell us how it went](https://github.com/denisvmedia/android-nbt-update/issues), also when everything worked.

It is for a car that does not have the plug-in yet. You need no laptop, no ENET cable, and you do not have to unlock SSH. All
of it is in `nbt-update-experimental.apk`, an app of its own that installs next to the normal one.

## What you need

- An original NBT that the plug-in [works on](https://github.com/valinet/nbt-aacp#compatibility). You do not have to code
  anything, see [below](#coding).
- An Android phone and a USB stick that fits into it, with FAT32 and up to 32 GB. Android can format a stick in its storage
  settings, but not every phone picks FAT32. If iDrive does not see the file, format the stick on a computer.
- A USB Wi-Fi stick that the [plug-in supports](https://github.com/valinet/nbt-aacp/blob/main/docs/WIRELESS.md). Without it
  the app cannot get into the head unit later.

## Steps

1. Open the app and tap **Install from a USB stick**. Plug the stick into the phone and tap **Write to the stick**. Android
   asks where to save: stay on the stick itself, not in a folder, and keep the name `UPD12345.BIN`.
2. Wait until the app says **Written and checked**. Eject the stick in Android's notification.
3. In the car, turn the ignition on, plug the stick in, and open **MENU → Settings → Software update**. iDrive reports an
   error. That is expected, the files are on the head unit by then.
4. Take the stick out and restart the head unit: hold the volume knob for 30 to 60 seconds. Leave the ignition on for 2
   minutes, until the box at the bottom of the screen turns green.
5. Plug the Wi-Fi stick in and pair the phone with the car over Bluetooth. Hold **BACK**, press **OPTION**, and tick the
   phone in **Settings → Connections → Wireless**.
6. Turn Bluetooth off on the phone and tap **Connect over Wi-Fi** in the app. Android asks about a network called `BMW` and a
   few characters: choose it. The app shows the version that runs, and from here on it
   [updates over Wi-Fi](WIFI-UPDATE.md).

## Coding

iDrive only loads the plug-in when `REMOTE_HMI` is active in the head unit's coding. Many cars have that from the factory.
`TERMINAL_UI`, which the plug-in's guide also asks for, was not active in several cars where the plug-in works, and coding it
from a phone [left the screen blank](https://github.com/valinet/nbt-aacp/discussions/70) in some, so the app does not try.

You do not know what your car has? Install without changing anything. If holding **BACK** opens nothing two minutes after the
restart, switch on **REMOTE_HMI is not coded** in the app, write the stick again, and repeat the steps. The plug-in then comes
in through [SRM](https://github.com/valinet/nbt-aacp/blob/main/docs/SRM.md), its authors' way around the coding. They have
tested that in an emulator. We know of no car without the coding where it has worked, so yours may be the first. If SSH was
opened with HU Tool, SRM closes it, because both need the same file.

### The same over SSH

If SSH is open but the car is not coded, you do not need the stick. Connect over the cable, switch on **REMOTE_HMI is not
coded** on the page with the versions, and tap **Install**. If you have installed the normal way and the plug-in did not start,
the app says so after a few minutes and offers the same switch.

SRM takes over `/var/opt/sys/srm.cfg`. HU Tool opens SSH on port 31 with that same file, so **port 31 is closed after the
restart**. The app prepares for that before it installs anything:

- It switches on the plug-in's own SSH on port 8000, with a random password that it remembers. After the restart it uses that,
  over the cable or over Wi-Fi.
- It keeps a copy of the old file on the head unit, `/var/opt/hmi/data/rw/NbtAndroidAutoRT/srm.cfg.before`. To get port 31
  back, remove the plug-in's file and put the copy in its place. The copy is deleted when you remove the plug-in.

Do not restart the head unit when the transfer breaks off, tap **Try again** first. If port 8000 does not come up after the
restart and port 31 is gone, the USB stick is the way back in: it needs no SSH.

## What is different from the plug-in's own USB update

The installer of the release builds the file, unchanged. The app adds four settings to it, so that the phone can get in
without a cable: the plug-in's web page and its SSH on port 8000 are switched on, with a random password instead of
`admin`, and the car's Wi-Fi gets a random password that the app knows. Both passwords are on the stick in plain text, so
delete the file when you are done.

If the car has the plug-in already, the stick updates it into the free slot, and these four settings replace yours.

## If something goes wrong

- **iDrive does not find an update.** The file has to be on the stick itself and be called `UPD12345.BIN`, and the stick
  has to be FAT32.
- **No box at the bottom of the screen.** Lock the car, keep the key away from it, and wait 10 minutes: only then is the head
  unit really off. Turn the ignition on, wait 3 minutes, and hold **BACK**.
- **Still nothing.** Most likely `REMOTE_HMI` is not active, see [Coding](#coding). The files on the
  head unit do nothing then.
- **iDrive does not start properly.** Put an empty file `disable_aacp.txt` on a FAT32 stick, plug it into the car, and restart
  the head unit: nothing of the plug-in is loaded while the stick is in. The
  [plug-in's documentation](https://github.com/valinet/nbt-aacp/blob/main/installer/README.md#slots-and-the-usb-stick) has
  more on this.
- **The app does not find the car's Wi-Fi.** The head unit only starts it once a phone is ticked under Wireless. After that
  it needs a minute or two.
