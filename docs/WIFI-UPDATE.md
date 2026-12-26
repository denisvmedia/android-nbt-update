# Updating over the car's Wi-Fi, without a cable

You need the ENET cable once, to switch this on. After that the app reaches the head unit over the car's own Wi-Fi, and
updates, logs, and the car's data work without a cable.

![Updating over Wi-Fi](wifi-update.png)

## What you need

- The plug-in, build 150 (December 24, 2026) or newer, running in the car. Older builds cannot be reached over Wi-Fi, so
  update them by cable first.
- A USB Wi-Fi stick that the [plug-in supports](https://github.com/valinet/nbt-aacp/blob/main/docs/WIRELESS.md). This was
  tested in a car with a Mercusys MA30N. The head unit's built-in Wi-Fi was not tried.
- For the first time: an ENET cable and a USB-C to Ethernet adapter, set up as in the [README](../README.md#use).

## Once, with the cable

1. Plug the Wi-Fi stick into the car's USB port. In iDrive hold **BACK**, press **OPTION**, and tick your phone in
   **Settings → Connections → Wireless**. The app needs the car's network to have been up at least once.
2. Connect the phone with the cable and open the app. Wait until it shows the versions.
3. Scroll down to **No cable next time** and tap **Switch on access over Wi-Fi**. The app makes up a password for the head
   unit and remembers it together with the name and the password of the car's network.
4. Restart the head unit: install an update, or tap **Restart the head unit** in the same card. From now on it works
   without the cable.

## Every update after that

1. At home, open the app. If a new version is out, read what is new and download it. In the garage you need no internet.
2. In the car, turn the ignition on, better with the engine running. Leave the Wi-Fi stick in.
3. **Turn Bluetooth off on the phone**, in Android's settings and not with the quick toggle. With Bluetooth on, the car
   starts Android Auto and closes the way in.
4. Open the app and tap **Connect over Wi-Fi**. Android asks about a network called `BMW` and a few characters: allow it.
   After a start the head unit needs a minute or two until its Wi-Fi is up.
5. When the app says **Ready to update**, tap **Install**. Keep the app open and Bluetooth off.
6. Tap **Restart the head unit**. The Wi-Fi goes away and comes back, and Android may ask about the network again: allow it.
7. Leave the ignition on until the app says **Done**. The head unit accepts a new version after it has run for 2 minutes,
   otherwise it goes back to the old one.
8. Turn Bluetooth back on.

## If it does not work

- **Could not join the Wi-Fi.** Check the ignition and the stick, move closer to the car, and tap **Try again**. If you
  declined Android's question, this asks it again.
- **The head unit does not answer.** Right after a start or after Android Auto it needs a couple of minutes. If you have
  only just switched access on, restart the head unit first.
- **The connection was lost.** The car still runs the old version. Check that Bluetooth is off and tap **Try again**.
- **It never works.** Take the cable: **Use the cable** is at the bottom of the screen.

## Keep it safe

Access over Wi-Fi is root access to the head unit. The app never leaves it on the default password, and you should not
share the password it shows. To switch access off, tap the sliders icon while the app is connected.
