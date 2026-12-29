# NBT Update

[Русская версия](README.ru.md)

## FREE CarPlay and Android Auto on your BMW's original screen. No laptop. No ENET cable.

[![Release](https://img.shields.io/github/v/release/denisvmedia/android-nbt-update?label=release)](../../releases/latest)
![Price: FREE](https://img.shields.io/badge/price-FREE-brightgreen)
![Laptop: not needed](https://img.shields.io/badge/laptop-not_needed-brightgreen)
![ENET cable: not needed](https://img.shields.io/badge/ENET_cable-not_needed-brightgreen)

Your BMW has the original NBT head unit? Then the phone in your pocket can put CarPlay and Android Auto on it. No new screen,
no retrofit box, no subscription, nothing to pay.

NBT Update is an Android app that installs [NBT Android Auto](https://github.com/valinet/nbt-aacp), the free plug-in by
valinet, and keeps it up to date. The plug-in's own installer needs a computer. This app needs a phone.

**[Download the app](https://github.com/denisvmedia/android-nbt-update/releases/latest/download/nbt-update.apk)**, or
**[the experimental one](https://github.com/denisvmedia/android-nbt-update/releases/latest/download/nbt-update-experimental.apk)**
for the first install without a cable. All versions are on the [releases page](../../releases).

## Watch it work

| [![Updated by phone: a BMW F10 gets a new version](https://img.youtube.com/vi/WJe_-pqjXvY/maxresdefault.jpg)](https://www.youtube.com/watch?v=WJe_-pqjXvY) | [![Tour of the app](https://img.youtube.com/vi/2UT9Ifrfl4c/maxresdefault.jpg)](https://www.youtube.com/watch?v=2UT9Ifrfl4c) |
|---|---|
| **[I updated my BMW F10 from my phone](https://www.youtube.com/watch?v=WJe_-pqjXvY)** (2:03). A real car, no laptop, 4 minutes 7 seconds from Install to Done. | **[The full app tour](https://www.youtube.com/watch?v=2UT9Ifrfl4c)** (2:35). Everything the app can do, screen by screen. |

## Pick your way

| | Laptop | ENET cable | App |
|---|---|---|---|
| **First install from a USB stick** | no | **no** | [`nbt-update-experimental.apk`](https://github.com/denisvmedia/android-nbt-update/releases/latest/download/nbt-update-experimental.apk) |
| **Updates over the car's Wi-Fi** | no | **no**, once it is switched on | the one you installed with |
| **Install or update over the cable** | no | yes | [`nbt-update.apk`](https://github.com/denisvmedia/android-nbt-update/releases/latest/download/nbt-update.apk) |

After a USB stick install, Wi-Fi access is ready. If the plug-in is already installed, you can
[connect manually and save logs](docs/WIFI-UPDATE.md#connect-without-a-cable) without replacing your build.
With an ENET cable, the app can [set up access for you](docs/WIFI-UPDATE.md#once-with-the-cable).

**No cable, no SSH?** Take the USB stick: [here are the steps](docs/USB-STICK.md). At your own risk.

**You have an iPhone?** CarPlay is in the plug-in too. Borrow an Android phone for the installation.

![The app](docs/screens.png)

## What it does

- Shows which version runs in the car, installs another one into the free slot, restarts the head unit, and waits until
  the head unit has accepted the new version. The old version stays in the other slot.
- Finds new releases of the plug-in on GitHub, shows what is new, and downloads the one you choose. A release is also
  inside the app, so in the garage you need no internet.
- Changes a couple of plug-in settings over SSH: the audio gain (the music-stutter fix) and persistent logging.
- Saves the head unit's logs to Downloads.
- Checks step by step why wireless Android Auto does not start, and says what to do about it.
- Keeps what bug reports ask about the car, to read and copy without a connection.

It runs the installer that comes with each release, unchanged, with all its checks. The app adds the screens and picks the
right network.

## What you need

- A BMW with an original NBT head unit that the plug-in
  [works on](https://github.com/valinet/nbt-aacp#compatibility). NBT EVO is a different unit, and the app refuses to install
  on it.
- An Android 10 or newer phone with an arm64 processor.
- For wireless Android Auto and CarPlay, and for updates over Wi-Fi: a USB Wi-Fi stick that the
  [plug-in supports](https://github.com/valinet/nbt-aacp/blob/main/docs/WIRELESS.md).

For the way without a cable, add a USB stick with FAT32, up to 32 GB, that fits into the phone.

For the way with the cable, add:

- SSH open on the head unit, see the [plug-in's guide](https://github.com/valinet/nbt-aacp#install).
- An ENET cable (OBD2 to Ethernet) and a USB-C to Ethernet adapter.
- A phone that lets you set a static IP address for Ethernet. Samsung phones do. Some others do not, and then the cable
  does not work with them.

## Use

These are the steps with the cable. The ones without it are in [Installing from a USB stick](docs/USB-STICK.md) and
[Updating over Wi-Fi](docs/WIFI-UPDATE.md).

1. Install `nbt-update.apk` from the [releases page](../../releases) and open it at home once. If it offers a new version,
   download it there.
2. Plug the adapter in and set the address in Android's Ethernet settings. The app has the values to copy:

   | Field | Value |
   |---|---|
   | IP address | `169.254.250.250` |
   | Mask | `255.255.0.0` |
   | Gateway | `169.254.199.99` |
   | DNS | `1.1.1.1` |

3. In the car turn the ignition on, better with the engine running, and connect the cable. The app notices it and shows
   both versions. Up to here nothing has changed in the car.
4. Tap **Install**, then **Restart the head unit**. Leave the ignition on until the app says **Done**. The head unit
   accepts a new version after it has run for 2 minutes, otherwise it goes back to the old one.

**Without the cable next time.** While the cable is connected, tap **Switch on access over Wi-Fi**. The app makes up a
password for the head unit and remembers it. It works after the next restart and needs a Wi-Fi stick that the plug-in
supports. Turn Bluetooth off on the phone while you use it, or the car starts Android Auto and closes the way in.
See the [steps with pictures](docs/WIFI-UPDATE.md).

If something goes wrong, the plug-in can also be switched off with a USB stick, see its
[documentation](https://github.com/valinet/nbt-aacp#install). Do not run `shutdown` on the head unit over SSH: it may hang
until the battery is disconnected.

**`REMOTE_HMI` is not in your car's coding?** `nbt-update-experimental.apk` can also install into such a car, from the stick or
over SSH: [how it works](docs/USB-STICK.md#coding). At your own risk.

**Without the app.** `nbt-update-termux.zip` holds the same functions as a menu for Termux or any computer with Python:
unpack it, install `paramiko>=3.4,<4`, and run `nbt.py`. In Termux `setup.sh` does the preparation. The menu is in Russian.

## Build

```sh
./build.sh                                     # the newest release of the plug-in goes into the app
./build.sh NBT-AndroidAuto-Installer-...-python.zip   # or this one
```

It needs Docker and Python 3 and puts the APK into `dist/`. Without a key of your own the APK is signed with a debug key and
does not install over a published one.

- `app/`: the screens, in Kotlin, and `bridge.py`, which connects them to the Python part.
- `termux/`: the Python part. The app and the Termux version share it.
- `test/`: the tests, and in `test/headunit/` a container that behaves like a head unit during an update.

## Tests and releases

Every night a [workflow](.github/workflows/nightly.yml) takes the newest release of the plug-in and tests the app with it:

- The release's own installer updates the stand-in for the head unit. The tests compare every file, cut the connection in
  the middle, let the new version crash, and check that the old one still runs.
- On an emulator the app installs the build inside, finds a newer one, downloads it, and installs that too. Pictures of
  every step and every screen are in the artifact `screenshots`.
- The programs of the release still have to write the log lines that the app reads.

When the plug-in or the app has changed since the last release here and everything passes, the workflow publishes the tag and
the release together. The tag has the plug-in's version, and a number when only the app has changed:
`v2026.12.25.161-f2580048-2`. If nothing has changed, there is no new tag and no new release. If anything fails, nothing is
published, and it stays like that every night until somebody has fixed the app or the test.

A release has two apps. The stable one is `nbt-update.apk`. `nbt-update-experimental.apk` also has the experimental
features (`BuildConfig.EXPERIMENTAL`), and it installs next to the stable one.

The release needs two secrets: `KEYSTORE_BASE64`, the key as a Base64 text, and `KEYSTORE_PASSWORD`.
`certificate.sha256` is the fingerprint of the published key, and the release stops when the key is another one.

## License

[MIT](LICENSE) for the sources here. The release files contain the plug-in, which is for noncommercial use only, see
[NOTICE.md](NOTICE.md).

You use it at your own risk. This is not a BMW or Google product.
