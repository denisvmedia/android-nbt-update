# Reading the car's coding, and why the app does not write it (yet)

The plug-in only loads when `REMOTE_HMI` is active in the head unit's coding. The experimental app can **read** the coding
over the ENET cable and tell you whether this car could be coded from a phone at all. It does **not** write coding. This page
says why, and what would be needed to add it.

## What the read does

Over the cable the app talks UDS to the car's gateway (HSFZ on port 6801, found with the 6811 broadcast), the same way the
plug-in's `scripts/nbt_read_coding.py` does and the same thing E-Sys and BimmerCode talk. It reads, in the default session:

- `22 F1 01` the head unit's identification;
- `22 3000`..`22 300F` the coding blocks, where `REMOTE_HMI`, `TERMINAL_UI` and the plug-in's own bits live;
- `22 3010` the signature block.

It then opens a coding session and asks for a security seed (`10 03`, `10 41`, `27 01`) only to learn whether a write would
need a key. **No key is ever sent, nothing is written, and the head unit forgets the session by itself.**

From that it judges: `feasible` (no signature, no key needed), `signed` or `locked` (needs BMW's data, an app cannot),
or `unknown`. It also saves a short report, so the exact byte of `REMOTE_HMI` can be found.

## What we found about coding the original NBT

Two separate research passes (summarized here; the full findings are in the pull request that added this page):

- The original **HU_NBT** uses classic **unsigned FDL coding**. BMW's own ECU description for the NBT (the EDIABAS SGBD)
  has **no security-access or seed-key job for coding**, and its coding writes are plain `2E` with no signature. So a write
  needs no BMW secret.
- **BimmerCode** codes `REMOTE_HMI` / `TERMINAL_UI` on the original NBT from a phone that ships no BMW data and holds no
  per-car keys. A tool with no secrets cannot make a signature, which confirms the FDL path is unsigned.
- The signature machinery the NBT does have is for **FSC** (feature codes: maps, apps), a different system. The newer
  **NBT EVO** and the **G series** added signed "secure coding"; the original NBT this app targets did not.

So switching one coding bit from the phone is feasible in principle: `10 03`, then `2E <block> <bytes>`, then a reset.

## Why the app still does not write it

- **The exact place of the bit is not public.** `REMOTE_HMI` sits in block `0x3000`, but its byte and mask depend on the
  car's coding definition (CAFD), and BimmerCode carries its own per-CAFD maps. Writing the wrong byte can leave iDrive with
  a blank screen. Finding the right byte needs either BMW's licensed coding data or a before/after read on a real car.
- **It cannot be tested without a car**, and a bad coding write is exactly the kind of thing that bricks the screen.
- **The need is already met without coding.** The `REMOTE_HMI is not coded` switch on the USB-stick screen installs the
  plug-in through the authors' SRM path, which makes a non-coded head unit load the plug-in with no coding change at all.

Writing coding is tracked as an issue. The read here is the first step: on a real car it says whether coding is possible and
captures the block so the bit can be located, with no risk.
