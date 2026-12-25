# AC intermediate state-table format (`infra.ac.table/1`)

Every AC source is parsed into this form before normalisation, cleaning, merging and packing.
Anyone can hand the pipeline more AC data by dropping files that follow this document into
`tools/pipeline/ac/extra/`; the next `python3 -I tools/pipeline/ac/build.py all` picks them up.

## Files and folders

```
tools/pipeline/ac/extra/
  <source>/                      one folder per source id (lower-case slug, e.g. "irext", "gen-daikin")
    SOURCE.json                  source metadata (licence, notice), see below. Required.
    <name>.json.gz               one state table per file, gzip-compressed JSON (preferred)
    <name>.json                  same, uncompressed (also accepted)
```

* `<name>` is free (letters, digits, `-`, `_`, `.`); it should be stable across regenerations
  (for example the remote id in the source), because it is recorded as provenance.
* A file may also contain a JSON array of tables (useful for small hand-written sets).
* Files that fail validation are skipped with the reason written to `out/REPORT.md`; they never
  break the build.
* Re-running the pipeline is idempotent: replace or delete files freely.

### `SOURCE.json`

```json
{
  "title": "IRext air conditioner binaries, decoded",
  "homepage": "https://github.com/irext/database",
  "license": "MIT",
  "licenseClass": "permissive",
  "notice": "IR code data from IRext (https://irext.net), Copyright (c) 2017-2019 IRext, MIT License.",
  "generatedWith": "",
  "evidence": "decoded",
  "quality": 70,
  "enabled": true
}
```

| field | meaning |
|---|---|
| `title`, `homepage` | for the report and attribution |
| `license` | licence of the data, e.g. `MIT`, `CC0-1.0` |
| `licenseClass` | `permissive`, `unclear` or `copyleft` (copyleft-licensed *data* is excluded from the pack unless the source entry in `sources.json` says otherwise; data merely *generated with reference to* an LGPL/GPL implementation is `permissive` + `generatedWith`) |
| `notice` | exact text the app's About screen must show (empty if none needed) |
| `generatedWith` | for generated data: the reference used, e.g. `"Generated with reference to IRremoteESP8266 v2.9.0 (LGPL-2.1)"` |
| `evidence` | default for the tables: `captured` (recorded from a real remote), `decoded` (expanded from a vendor code database such as IRext), `generated` (from a protocol model) |
| `quality` | 0-100, the source's general reliability (SmartIR = 80, Flipper captures = 50); per-table `quality` overrides it |
| `enabled` | `false` skips the whole folder |

## One state table

```json
{
  "schema": "infra.ac.table/1",
  "source": "irext",
  "sourceRef": "new_ac_10712",
  "license": "MIT",
  "manufacturer": "Hisense",
  "models": ["KFR-35GW/A8X118N", "Y-H3"],
  "kind": "table",
  "carrierHz": 38000,
  "temperatureUnit": "C",
  "minTemperature": 16,
  "maxTemperature": 30,
  "temperatureStep": 1,
  "fans": ["auto", "low", "mid", "high"],
  "swings": ["off", "on"],
  "off": "9000 4500 560 1690 560 560 ... 560 20000",
  "states": [
    {"mode": "cool", "fan": "auto", "swing": "off", "temp": 24, "frame": "9000 4500 560 1690 ..."},
    {"mode": "cool", "fan": "auto", "swing": "on",  "temp": 24, "frame": [9000, 4500, 560, 1690]},
    {"mode": "fan",  "fan": "high", "swing": "off", "temp": null, "frame": "..."},
    {"mode": "dry",  "fan": "",     "swing": "off", "temp": 24, "frame": "..."}
  ],
  "evidence": "decoded",
  "quality": 70,
  "validation": "decoded bytes match SmartIR 1680.json captures for 12 of 12 shared states",
  "notes": ""
}
```

### Fields

| field | required | meaning |
|---|---|---|
| `schema` | yes | `"infra.ac.table/1"` |
| `source` | yes | source id (same as the folder name for `extra/`) |
| `sourceRef` | yes | id of the table inside the source (file name, remote id); unique per source |
| `license` | no | defaults to `SOURCE.json` |
| `manufacturer` | yes | brand as the source names it. Several brands that sell the same remote may be given as `"Gree / Tosot / Cooper & Hunter"`. The pipeline maps names to canonical brands (`brands.json`: aliases, Chinese names, typos); unknown names become new brands with popularity 0 |
| `aliases` | no | other names of the manufacturer (e.g. the Chinese name); used when `manufacturer` is not a known brand |
| `models` | no | model / remote names this table is known to work with (indoor units, remote part numbers) |
| `kind` | no | `"table"` (default, stateful) or `"buttons"` (see below) |
| `carrierHz` | no | carrier frequency, default 38000. Accepted 30000-60000 |
| `temperatureUnit` | no | `"C"` (default) or `"F"`. Tables whose temperatures exceed 45 are treated as Fahrenheit |
| `minTemperature`, `maxTemperature`, `temperatureStep` | no | informative; the real range and step are derived from the states |
| `fans`, `swings` | no | display order of the tokens used in `states`. Default: the contract order (fans `auto, quiet, low, mid, high, turbo` or `1..9`; swings `off, on, auto, vertical, horizontal, both, top, middle, bottom`), unknown tokens appended in first-seen order |
| `off` | yes (tables) | the power-off frame |
| `on` | no | the remote's separate power-on / power-key frame, if switching on needs one (toggling power keys, SmartIR `on` commands). `AcRemote.powerCommand(on = true)` sends it, then after 500 ms the state frame; `off` should be what the power key sends to switch off |
| `states` | yes (tables) | flat list, one entry per available state (see below) |
| `evidence`, `quality` | no | override `SOURCE.json` for this table |
| `validation`, `notes` | no | free text, copied into the report |

### States

* `mode`: an `AcMode` id: `cool`, `heat`, `dry`, `fan`, `auto`. (Source vocabularies such as
  `fan_only` or `heat_cool` are mapped too, but please emit the ids.)
* `fan`: a contract token: `auto`, `quiet`, `low`, `mid`, `high`, `turbo`, or `1`..`9` for numbered
  speeds; or `""` when the mode has no fan choice. Any other token must be reviewed into
  `tokens.json` (`map` or `allowed`): the normalize stage fails on unknown fan/swing tokens.
* `swing`: `off`, `on`, `auto`, `vertical`, `horizontal`, `both`, `top`, `middle`, `bottom`, or a
  position digit; `""` when there is no swing choice.
* `temp`: number in the table's unit (multiples of 0.5), or `null` when the mode has no
  temperature choice (typically fan mode).
* Within one mode an axis is either always chosen or always `""`/`null` ("don't care"): if a mode
  mixes both, the don't-care states are dropped.
* Each `(mode, fan, swing, temp)` combination appears at most once; the first one wins.
* Missing combinations are allowed: irregular tables (a mode with fewer fans, a narrower
  temperature range, no swing in dry mode) are expressed simply by listing what exists. The app
  snaps to the nearest existing state.
* Do not list `power` in states: the off frame covers power off; every state is "power on".
* Size: up to ~1,000 states per table is fine; identical frames are stored once.

### Frames

* Microseconds, alternating mark (IR on) / space (IR off), starting with a mark. Either an array of
  positive integers or a string of integers separated by spaces or commas. Signs are ignored.
* The final space may be omitted (odd length); the pipeline appends / normalises the trailing gap
  to 40 ms. Internal gaps (between the sections of a multi-part frame) are kept, capped at 100 ms.
* If the protocol sends the frame (or several sections) more than once by design, include every
  copy in the one frame, in order, with the real gaps.
* Limits: total duration under 1.9 s (Android rejects patterns over 2 s), at most 1,600 entries,
  no pulse shorter than 170 µs (merged with its neighbours as a capture glitch), no mark longer than 20 ms.
* Generated frames should use the protocol's nominal timings. Captured frames may be noisy: the
  pipeline clusters each table's durations into a small alphabet and verifies that the bit content
  is unchanged.

## Simple ("buttons") ACs

For sources that only hold a few fixed captures per device:

```json
{
  "schema": "infra.ac.table/1", "source": "flipper_irdb", "sourceRef": "ACs/Daikin/Daikin_ARC433.ir",
  "manufacturer": "Daikin", "models": ["ARC433"], "kind": "buttons", "carrierHz": 38000,
  "buttons": [
    {"key": "POWER_OFF", "label": "Off", "frame": "..."},
    {"key": "", "label": "Cool 24°", "frame": "..."}
  ]
}
```

`key` is a canonical `Keys` id (`POWER`, `POWER_ON`, `POWER_OFF`, `AC_COOL`, `AC_HEAT`, `AC_DRY`,
`AC_FAN`, `AC_AUTO`, `TEMP_UP`, `TEMP_DOWN`, `SWING`, `FAN_SPEED`, `TIMER`, ...) or `""` with a
label.

## What the pipeline does with a table

1. normalise: brand, mode/fan/swing tokens, temperatures, frame validation and repair;
2. clean: per table, cluster mark and space durations into a small alphabet (verified by an
   independent bit decoder);
3. merge: tables with the same bit content (or one contained in another) become one code set
   listed under every brand that names it, with the union of model names;
4. order each brand's code sets most likely first: evidence (`captured` > `decoded` > `generated`
   unless the latter is clearly richer), model names behind it, completeness, quality;
5. augment: add the frames a protocol sends outside its state frame. LG's 28-bit protocol keeps the
   louvre out of the state word, so tables of that family (recognised from their own frames, whatever
   the brand) get a separate swing or a swing key, written in the table's own timings
   (`acpipe/augment.py`; nothing to put in a hand-off table for it: list no swing for such a remote);
6. pack into `app/src/main/assets/irdb/ac.pack`.

Check a hand-off without building the pack: `python3 -I tools/pipeline/ac/build.py check-extra`.
