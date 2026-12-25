<p align="center">
  <img src="docs/screenshots/hero.png" alt="Infra: the universal remote for your phone's IR blaster" width="100%">
</p>

<h1 align="center">Infra</h1>

<p align="center">
  <b>The universal remote for Android phones with an IR blaster.</b><br>
  Pick your brand, press Power, and your phone is the remote.<br>
  No account. No ads. No internet. About 4 MB.
</p>

<p align="center">
  Android 7.0+ &nbsp;·&nbsp; Kotlin &nbsp;·&nbsp; Jetpack Compose &nbsp;·&nbsp; 100+ IR protocols &nbsp;·&nbsp; works offline
</p>

<br>

## A remote, not an app you have to manage

Most IR remote apps bury the buttons under ads, sign-ins and menus. Infra opens straight onto your remote and stays out of the way.

- **Opens on your remote.** The last remote you used is the first thing you see. Switch between saved remotes from the name at the top.
- **The keys you actually reach for.** Power, volume, channels, a proper d-pad, and one-tap app keys such as **Netflix, YouTube and Prime Video** where the TV has them.
- **Air conditioners done properly.** Set mode, temperature, fan and swing on one calm screen. Infra sends the whole state each time, like the original remote does.
- **Finding your device takes seconds.** Choose the brand, press Power, answer "did it work?". The most likely remotes are tried first.
- **Light on everything.** A single small download with the whole code library inside. Nothing is fetched, nothing is uploaded, and there is nothing to sign in to.
- **Quiet design.** Near-black or warm-white body, round tonal keys, one signal colour. Dark and light themes, large-text friendly, screen-reader labels on every key.

<br>

## TV, set-top box, soundbar, projector, fan

<p align="center">
  <img src="docs/screenshots/tv-samsung-dark.png" width="24%" alt="Samsung TV remote, dark theme">
  <img src="docs/screenshots/tv-samsung-light.png" width="24%" alt="Samsung TV remote, light theme">
  <img src="docs/screenshots/tv-more-dark.png" width="24%" alt="More keys sheet">
  <img src="docs/screenshots/remotes-dark.png" width="24%" alt="Saved remotes">
</p>

Every remote is laid out from the keys its code set really has, on the same three-column grid: power and input on top, app keys, d-pad, then volume and channel rails where your thumb rests. Everything else (number pad, inputs, picture and sound, colour keys) is one tap away under **More**.

<p align="center">
  <img src="docs/screenshots/box-roku-dark.png" width="24%" alt="Roku remote">
  <img src="docs/screenshots/projector-dark.png" width="24%" alt="Epson projector remote">
  <img src="docs/screenshots/fan-light.png" width="24%" alt="Dyson fan remote">
  <img src="docs/screenshots/settings-dark.png" width="24%" alt="Settings">
</p>

## Air conditioners

<p align="center">
  <img src="docs/screenshots/ac-dark.png" width="24%" alt="Air conditioner remote, dark theme">
  <img src="docs/screenshots/ac-light.png" width="24%" alt="Air conditioner remote, light theme">
</p>

An AC remote does not send "temperature up". It sends the complete state: mode, temperature, fan and swing together. Infra keeps that state per remote, shows it as one large readout, and only offers the combinations your unit's code set supports. Where the original remote sends the swing as a command of its own, as LG's do, so does Infra: a swing and vane-height selector, or a Swing key on the units that only toggle.

## Adding a device

<p align="center">
  <img src="docs/screenshots/add-type-light.png" width="24%" alt="Choose a device type">
  <img src="docs/screenshots/add-brand-dark.png" width="24%" alt="Choose a brand">
  <img src="docs/screenshots/add-test-dark.png" width="24%" alt="Press Power to test">
  <img src="docs/screenshots/add-confirm-dark.png" width="24%" alt="Confirm a few more keys">
</p>

1. Choose what you are adding and its brand.
2. Point the phone at the device and press **Power**.
3. If it reacted, try a couple more keys and save. If not, Infra moves to the next most likely remote for that brand.

<br>

## The code library

Bundled with the app, searchable offline:

| Device type | Brands | Remote code sets |
|---|---:|---:|
| TV | 353 | 1,482 |
| Set-top box and player | 478 | 1,255 |
| Soundbar and audio | 277 | 897 |
| Fan | 195 | 428 |
| Projector | 120 | 301 |
| Air conditioner | 394 | 871 |

The library is built from open community databases (see [Credits](#credits-and-data-sources)) by the pipelines in [`tools/pipeline`](tools/pipeline). They merge duplicate remotes, map thousands of inconsistent key names onto one vocabulary, cross-check codes between sources and rank each brand's most likely remote first.

Infra speaks **over 100 infrared protocols** (NEC, Samsung, Sony SIRC, RC5, RC6, Panasonic/Kaseikyo, JVC, Sharp, Denon and many more) through a small interpreter for the [IRP notation](http://www.hifi-remote.com/wiki/index.php/IRP_Notation), plus raw timings for everything else.

<br>

## Status

Infra is **pre-release**.

- Built and tested on Android emulators, with more than 350 automated tests covering the protocol encoders, the send engine, the library readers, the pairing flow and layout of every bundled remote.
- Verified on a POCO X8 Pro Max down to the IR driver: one transmission per key press, hold-to-repeat on the protocol's own 108 ms rhythm, correct carrier, and a cold start of about 0.14 s ([measurements](docs/research/poco-x8-pro-max-ir-measurements.md)).
- Codes come from community databases. They are cross-checked between sources, but they have not been tried against every appliance. If a remote does not work for your device, the pairing step lets you try the next one.
- Signed APKs are attached to the [releases](https://github.com/nizarmasri/infra-remote/releases).

**Requirements:** an Android 7.0+ phone with a built-in infrared emitter (common on Xiaomi, Redmi and POCO phones, and some Huawei, Honor, OnePlus, Vivo and older Samsung and LG models). On a phone without one, the app opens and can be browsed, but cannot send anything.

<br>

## Building

Requirements: JDK 17 or newer and the Android SDK with platform 37.

```sh
git clone https://github.com/nizarmasri/infra-remote.git
cd infra-remote

# 1. Build the code library (see below), then:
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew :ir:test :lib-buttons:test :lib-ac:test :app:testDebugUnitTest
```

Release builds are signed only when a `keystore.properties` file is present at the project root (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`).

### Building the code library

The two binary library packs (`app/src/main/assets/irdb/buttons.pack` and `ac.pack`) are build products and are not stored in the repository. The pipelines download the source databases and build them. They need Python 3 (standard library only), `curl`, and the [GitHub CLI](https://cli.github.com) signed in, which is used to fetch the source repositories:

```sh
python3 -I tools/pipeline/buttons/build.py all    # TVs, boxes, audio, projectors, fans
python3 -I tools/pipeline/ac/build.py all         # air conditioners
```

Each pipeline writes a `REPORT.md` (coverage, corrections applied) and an `ATTRIBUTION.md` (sources and licences) under its `out/` folder.

### Project layout

| Path | What it is |
|---|---|
| `app/` | The Android app: Compose UI, pairing flow, AC state model, send controller |
| `core/` | Shared contracts: IR commands, the key vocabulary, library interfaces |
| `ir/` | IRP interpreter, 100+ protocol definitions, the IR send engine |
| `lib-buttons/`, `lib-ac/` | Memory-mapped readers for the two library packs |
| `tools/pipeline/` | The data pipelines that build the packs from the source databases |
| `design/` | Design system, mockups, icon set and launcher icon sources |
| `docs/research/` | Protocol reference, test vectors, platform and device notes |

### How it is built

Kotlin and Jetpack Compose (foundation only, no Material components), a single activity, no dependency-injection, navigation or database libraries, and the platform `ConsumerIrManager` for transmission. The library packs are read in place through memory mapping, so opening the app does not parse or copy the database.

<br>

## Credits and data sources

Infra's code library is derived from the work of these projects and their contributors:

- [probonopd/irdb](https://github.com/probonopd/irdb) by Simon Peter and contributors
- [Flipper-IRDB](https://github.com/Lucaslhm/Flipper-IRDB) by its contributors
- [IRext](https://github.com/irext) (MIT)
- [SmartIR](https://github.com/smartHomeHub/SmartIR) by Vassilis Panos (MIT)
- Protocol definitions adapted from `IrpProtocols.xml` in [IrpTransmogrifier](https://github.com/bengtmartensson/IrpTransmogrifier) by Bengt Mårtensson
- Typeface: [Host Grotesk](https://github.com/Element-Type/HostGrotesk) (SIL Open Font License); icons based on [Lucide](https://lucide.dev) (ISC)

Exact notices, licences and snapshot versions are in [NOTICE.md](NOTICE.md) and in the pipelines' `ATTRIBUTION.md` files. The same credits are shown inside the app under Settings.

Infra is an independent project. It is not affiliated with or endorsed by any device maker or streaming service; brand and service names are used only to identify compatible devices and keys.
