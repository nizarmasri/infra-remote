# AC library: sources and attribution

Every source below contributes data to `app/src/main/assets/irdb/ac.pack`. The app's About / Data sources screen must show each **notice** verbatim. MIT-licensed sources also require the MIT permission notice (below) to be included.

## SmartIR climate device codes

- source id: `smartir`
- homepage: https://github.com/smartHomeHub/SmartIR
- licence: MIT (class: permissive)
- code sets with content from this source: 346 (as duplicates: 375)
- **notice**: SmartIR device codes, Copyright (c) 2019 Vassilis Panos and contributors, MIT License. https://github.com/smartHomeHub/SmartIR

## SmartIR fork by litinoveweedle (extra climate codes, invalid-file list)

- source id: `smartir_lit`
- homepage: https://github.com/litinoveweedle/SmartIR
- licence: MIT (class: permissive)
- code sets with content from this source: 17 (as duplicates: 307)
- **notice**: SmartIR device codes (litinoveweedle fork), Copyright (c) 2019 Vassilis Panos and contributors, MIT License. https://github.com/litinoveweedle/SmartIR

## Flipper-IRDB air conditioner captures

- source id: `flipper_irdb`
- homepage: https://github.com/Lucaslhm/Flipper-IRDB
- licence: unclear (factual data; CC0-1.0 since 2025-08-07, commit 2319685) (class: unclear)
- code sets with content from this source: 143 (as duplicates: 175)
- **notice**: Contains air conditioner captures from Flipper-IRDB (https://github.com/Lucaslhm/Flipper-IRDB) by Lucaslhm and contributors; contributions since August 2025 are CC0-1.0.

## Own AC protocol generators (validated against captures)

- source id: `gen`
- licence: MIT (class: permissive)
- generated with: Generated with reference to IRremoteESP8266 v2.9.0 (LGPL-2.1); no code copied (tools/pipeline/ac-gen/gen_protocols.py)
- code sets with content from this source: 3 (as duplicates: 3)
- **credit** (courtesy, not legally required for generated data): Generated with reference to IRremoteESP8266 v2.9.0 (LGPL-2.1); no code copied (tools/pipeline/ac-gen/gen_protocols.py)

## IRext air conditioner binaries, decoded to state tables

- source id: `irext`
- homepage: https://github.com/irext/database
- licence: MIT (class: permissive)
- generated with: Decoded at build time by tools/pipeline/ac-gen (own Python port of the MIT IRext decoder, irext/core 471f968)
- code sets with content from this source: 362 (as duplicates: 456)
- **notice**: IR code data and decoder from IRext (https://irext.net, https://github.com/irext), MIT License, Copyright (c) 2017-2019 IRext.

## LG louvre commands (pipeline stage `augment`)

- the swing frames added to LG 28-bit code sets are written by `tools/pipeline/ac/acpipe/augment.py` in each code set's own timings
- **credit** (courtesy, not legally required for generated data): Generated with reference to IRremoteESP8266 v2.9.0 (LGPL-2.1); no code copied (tools/pipeline/ac/acpipe/augment.py)

## Licence classes

- **permissive**: explicit licence that allows bundling (MIT, CC0); show the notice.
- **unclear**: factual IR captures without an explicit grant for most files (Flipper-IRDB before 2025-08-07). Common practice in IR apps and low practical risk, but not a licence. Switch off in `tools/pipeline/ac/sources.json` (`enabled: false`) and rebuild to ship without them.
- **copyleft**: never bundled by default (a copyleft source needs `allowCopyleft: true` as well as `enabled: true`). Sources not bundled are listed in out/REPORT.md.

## MIT licence text (SmartIR, IRext)

```
Permission is hereby granted, free of charge, to any person obtaining a copy of this software
and associated documentation files (the "Software"), to deal in the Software without restriction,
including without limitation the rights to use, copy, modify, merge, publish, distribute,
sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all copies or
substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT
NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND
NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES
OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN
CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
```
