# Third-party notices

Infra is built on the work of the projects below. This file lists what is used and where the exact notices and licence texts live. The same credits are shown in the app under **Settings → Where the codes come from** and **Settings → Open-source licences**.

## Infrared code data

The code library packs are built by the pipelines in `tools/pipeline/` from these sources. The authoritative lists, with snapshot versions, licence classes and the exact notice text for each source, are generated with every build:

- Button remotes (TV, set-top box, audio, projector, fan): [`tools/pipeline/buttons/out/ATTRIBUTION.md`](tools/pipeline/buttons/out/ATTRIBUTION.md)
- Air conditioners: [`tools/pipeline/ac/out/ATTRIBUTION.md`](tools/pipeline/ac/out/ATTRIBUTION.md)

| Source | Licence | Notice |
|---|---|---|
| [probonopd/irdb](https://github.com/probonopd/irdb) | irdb licence (permission with conditions) | Contains/accesses irdb by Simon Peter and contributors, used under permission. For licensing details and for information on how to contribute to the database, see https://github.com/probonopd/irdb |
| [Flipper-IRDB](https://github.com/Lucaslhm/Flipper-IRDB) | CC0-1.0 for contributions since 2025-08-07; earlier files carry no explicit licence | Infrared codes from Flipper-IRDB by its contributors. |
| [IRext](https://github.com/irext) | MIT | IR code data from IRext (https://irext.net), MIT License, Copyright (c) 2017-2019 IRext. |
| [SmartIR](https://github.com/smartHomeHub/SmartIR) | MIT | Device codes from SmartIR, MIT License, Copyright (c) 2019 Vassilis Panos. |

## Protocol definitions

Infra's IR protocol definitions (`ir/src/main/kotlin/app/infra/ir/IrpDefinitions.kt`) are derived from `IrpProtocols.xml`, part of [IrpTransmogrifier](https://github.com/bengtmartensson/IrpTransmogrifier) by Bengt Mårtensson. Only that data file is used; no IrpTransmogrifier code is included. Its notice is kept in [`ir/NOTICE-IrpProtocols.txt`](ir/NOTICE-IrpProtocols.txt), and a copy of the file is in `docs/research/IrpProtocols.xml`.

## Typeface and icons

- **Host Grotesk**, Copyright 2023 The Host Grotesk Project Authors (https://github.com/Element-Type/HostGrotesk), SIL Open Font License 1.1. Licence text: [`design/fonts/OFL.txt`](design/fonts/OFL.txt).
- **Lucide icons** (https://lucide.dev), ISC License, Lucide Contributors; some icons from Feather, MIT. Infra's glyphs in `design/icons/` are drawn on the Lucide grid and several are adapted from it. Licence text: `app/src/main/res/raw/licence_lucide.txt`.

## Libraries

- **AndroidX and Jetpack Compose**, Apache License 2.0, The Android Open Source Project.
- **Kotlin and kotlinx.coroutines**, Apache License 2.0, JetBrains s.r.o. and Kotlin contributors.

Licence text: `app/src/main/res/raw/licence_apache.txt`.

## Names and trademarks

Brand, product and service names (television and appliance makers, streaming services) are the property of their owners. They appear only to identify compatible devices and keys. Infra is not affiliated with or endorsed by any of them.
