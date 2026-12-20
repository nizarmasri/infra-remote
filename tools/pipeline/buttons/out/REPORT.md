# Button library report (buttons.pack)

Generated 2026-12-20 04:20 by `python3 -I tools/pipeline/buttons/build.py report`.

Pack: **1.00 MB** (1,049,661 bytes), sha256 `8aec4cc2c37c705c...`. SUPPORTED_PROTOCOLS.txt present: True.

## 1. Per category

| Category | Brands | Code sets | Buttons | Canonical keys | Custom keys | Raw commands | Avg keys/set |
|---|---|---|---|---|---|---|---|
| TV | 353 | 1482 | 33,263 | 31,194 | 2,069 | 1,805 | 22.4 |
| Set-top box & player | 478 | 1255 | 29,079 | 22,517 | 6,562 | 347 | 23.2 |
| Projector | 120 | 301 | 4,599 | 3,491 | 1,108 | 169 | 15.3 |
| Soundbar & audio | 277 | 897 | 19,498 | 10,203 | 9,295 | 159 | 21.7 |
| Fan | 195 | 428 | 2,179 | 1,637 | 542 | 1,237 | 5.1 |

## 2. Source contribution (code sets containing data from each source)

| Source | TV | Set-top box & player | Projector | Soundbar & audio | Fan |
|---|---|---|---|---|---|
| flipper_irdb | 30 | 13 | 18 | 49 | 19 |
| flipper_irdb_legacy | 168 | 133 | 76 | 192 | 176 |
| irdb | 226 | 629 | 72 | 523 | 2 |
| irext | 1144 | 555 | 167 | 250 | 226 |
| smartir | 22 | 1 | 2 | 21 | 12 |

Normalized records per source and category: irext tv 2101, irdb audio 994, irdb box 988, irext box 623, unknown type classified by family 539, irdb tv 405, flipper_irdb_legacy tv 382, unknown type classified by keys 332, irext audio 290, flipper_irdb_legacy audio 277, irext fan 251, irext projector 203, flipper_irdb_legacy fan 196, flipper_irdb_legacy box 196, flipper_irdb_legacy projector 107, irdb projector 99, flipper_irdb audio 53, unknown type classified by set-top box brand or model 37, flipper_irdb tv 31, smartir tv 29, smartir audio 22, flipper_irdb fan 19, flipper_irdb projector 19, unknown type classified by brand prior (box) 17, flipper_irdb box 14, smartir fan 14, unknown type classified by TV/RADIO + guide, no input (receiver) 5, irdb fan 2, smartir projector 2, smartir box 1

## 3. Key coverage

Share of code sets having every key of the group. "first" = only each brand's first code set.

| Group | TV (all / first) | Set-top box & player (all / first) | Projector (all / first) | Soundbar & audio (all / first) | Fan (all / first) |
|---|---|---|---|---|---|
| POWER | 96% / 97% | 83% / 89% | 92% / 92% | 68% / 86% | 87% / 82% |
| POWER_ON/OFF | 4% / 5% | 5% / 4% | 5% / 5% | 10% / 4% | 2% / 3% |
| VOL_UP | 95% / 97% | 53% / 66% | 69% / 80% | 68% / 86% | 0% / 0% |
| VOL_DOWN | 95% / 97% | 52% / 66% | 67% / 79% | 67% / 83% | 0% / 0% |
| MUTE | 92% / 94% | 31% / 44% | 28% / 43% | 60% / 77% | 1% / 1% |
| CH_UP/DOWN | 19% / 46% | 22% / 30% | 3% / 3% | 7% / 6% | 0% / 0% |
| D-pad (4 + OK) | 54% / 64% | 62% / 70% | 59% / 68% | 19% / 16% | 0% / 0% |
| HOME | 10% / 18% | 10% / 15% | 11% / 15% | 4% / 5% | 1% / 1% |
| BACK | 38% / 32% | 22% / 29% | 41% / 42% | 9% / 7% | 0% / 1% |
| MENU | 82% / 79% | 68% / 74% | 70% / 63% | 24% / 25% | 1% / 1% |
| EXIT | 12% / 30% | 14% / 20% | 14% / 18% | 5% / 3% | 0% / 0% |
| INFO | 12% / 29% | 31% / 40% | 6% / 7% | 8% / 6% | 0% / 0% |
| GUIDE | 6% / 15% | 14% / 19% | 1% / 1% | 3% / 1% | 0% / 0% |
| INPUT | 74% / 75% | 6% / 7% | 24% / 38% | 9% / 13% | 0% / 0% |
| HDMI 1-2 | 2% / 3% | 0% / 0% | 3% / 4% | 1% / 0% | 0% / 0% |
| digits 0-9 | 85% / 80% | 42% / 56% | 6% / 8% | 22% / 18% | 0% / 0% |
| colour keys | 5% / 13% | 8% / 11% | 0% / 1% | 1% / 0% | 0% / 0% |
| any APP_* | 4% / 8% | 1% / 2% | 1% / 2% | 0% / 0% | 0% / 0% |
| APP_NETFLIX | 4% / 8% | 1% / 1% | 1% / 2% | 0% / 0% | 0% / 0% |
| APP_YOUTUBE | 3% / 6% | 1% / 1% | 0% / 1% | 0% / 0% | 0% / 0% |
| APP_PRIME_VIDEO | 2% / 4% | 0% / 0% | 1% / 2% | 0% / 0% | 0% / 0% |
| play/pause/stop | 4% / 7% | 29% / 38% | 1% / 2% | 22% / 16% | 0% / 0% |

## 4. App keys of the top 25 TV brands

Netflix / YouTube / Prime Video / Disney+ on each brand's **first** code set: code (F) before the round-2 app-key merge -> now (`-` = no key). Before = pack `28cc5c9d6143` (data/app_coverage_baseline.json).

| # | Brand | Netflix | YouTube | Prime Video | Disney+ |
|---|---|---|---|---|---|
| 1 | Samsung | 243 | - -> **250** | 244 | 223 |
| 2 | LG | 86 | - | 92 | 49 |
| 3 | Sony | 124 | - -> **71** | - | - |
| 4 | TCL | 239 | 226 | 193 | - |
| 5 | Hisense | 45 | 170 | 187 | 106 |
| 6 | Xiaomi | - | - | - | - |
| 7 | Panasonic | 242 | 236 | 237 | - |
| 8 | Philips | 118 | 121 | 186 | - |
| 9 | Sharp | - | - | - | - |
| 10 | Toshiba | - | - | - | - |
| 11 | Vizio | 235 | - | 234 | 31 |
| 12 | Haier | - | - | - | - |
| 13 | Skyworth | - | - | - | - |
| 14 | Grundig | 46 | 40 | 47 | 58 |
| 15 | Telefunken | 39 | 41 | 62 | - |
| 16 | Thomson | - | - | - | - |
| 17 | JVC | - | - | - | - |
| 18 | Hitachi | - | - | - | - |
| 19 | Insignia | - | - | - | - |
| 20 | Roku | 82 | 86 | 75 | 12 |
| 21 | Amazon | 95 | - | 161 | 162 |
| 22 | Element | 95 | 93 | - | - |
| 23 | Westinghouse | - | - | - | - |
| 24 | RCA | - | - | - | - |
| 25 | Onn | 82 | 86 | 75 | 12 |

Brands of the top 25 with the key, before -> now: Netflix 14 -> 14 on the first set, 17 -> 17 on any of the first three; YouTube 9 -> 11 on the first set, 10 -> 13 on any of the first three; Prime Video 12 -> 12 on the first set, 12 -> 12 on any of the first three; Disney+ 8 -> 8 on the first set, 10 -> 10 on any of the first three.

All app keys of the first three code sets:

| # | Brand | Set 1 | Set 2 | Set 3 |
|---|---|---|---|---|
| 1 | Samsung | netflix, youtube, prime_video, disney, hulu, rakuten, samsung_tv_plus | netflix, youtube, prime_video, disney, hulu, rakuten, samsung_tv_plus | - |
| 2 | LG | netflix, prime_video, disney, rakuten, sling, ivi, kinopoisk, okko, lg_channels, apps | netflix, prime_video, disney, sling, kinopoisk, okko, lg_channels, apps | - |
| 3 | Sony | netflix, youtube, google_play, apps | - | - |
| 4 | TCL | netflix, youtube, prime_video, tcl_channel, freeview | netflix, youtube, prime_video, disney, hulu, apple_tv, sling, roku_channel, espn | - |
| 5 | Hisense | netflix, youtube, prime_video, disney, abc_iview, binge, deezer, kayo, stan, vidaa, apps | netflix, youtube, prime_video, disney, vudu, peacock, tubi, apps | - |
| 6 | Xiaomi | - |  |  |
| 7 | Panasonic | netflix, youtube, prime_video, rakuten, freeview, apps | - | netflix |
| 8 | Philips | netflix, youtube, prime_video, rakuten | - | - |
| 9 | Sharp | - | - | netflix, hulu, sling |
| 10 | Toshiba | - | - | - |
| 11 | Vizio | netflix, prime_video, disney, hulu, max, vudu, pluto, crackle, iheartradio, redbox, watchfree, xumo | - | netflix, prime_video, disney, vudu, iheartradio, redbox, xumo |
| 12 | Haier | - | - | - |
| 13 | Skyworth | - | - | - |
| 14 | Grundig | netflix, youtube, prime_video, disney, spotify, google_play, apps | - | - |
| 15 | Telefunken | netflix, youtube, prime_video, rakuten, twitch | - | - |
| 16 | Thomson | - | - | - |
| 17 | JVC | - | - | - |
| 18 | Hitachi | - | netflix, youtube | - |
| 19 | Insignia | - |  |  |
| 20 | Roku | netflix, youtube, prime_video, disney, hulu, apple_tv, vudu, sling, google_play, roku_channel, espn |  |  |
| 21 | Amazon | netflix, prime_video, disney, hulu |  |  |
| 22 | Element | netflix, youtube | - |  |
| 23 | Westinghouse | - | - | - |
| 24 | RCA | - | netflix, youtube, disney, apple_tv, google_play | - |
| 25 | Onn | netflix, youtube, prime_video, disney, hulu, apple_tv, vudu, sling, roku_channel, espn |  |  |

## 5. Protocols

| Protocol | Commands | Share |
|---|---|---|
| NEC1 | 43,860 | 49% |
| RC5 | 6,421 | 7% |
| Proton | 3,763 | 4% |
| (raw) | 3,717 | 4% |
| NEC2 | 3,618 | 4% |
| NECx1 | 2,984 | 3% |
| NECx2 | 2,883 | 3% |
| Aiwa | 2,709 | 3% |
| Panasonic | 1,332 | 2% |
| JVC | 1,313 | 1% |
| Sony12 | 1,300 | 1% |
| RECS80 | 1,251 | 1% |
| Sony20 | 992 | 1% |
| RC6 | 959 | 1% |
| Sony15 | 886 | 1% |
| Pioneer | 856 | 1% |
| MCE | 788 | 1% |
| Emerson | 723 | 1% |
| Denon | 672 | 1% |
| Mitsubishi | 669 | 1% |
| Dish_Network | 606 | 1% |
| RCA-38 | 565 | 1% |
| Denon-K | 550 | 1% |
| Sharp | 477 | 1% |
| G.I.Cable | 373 | 0% |
| RCA | 366 | 0% |
| NEC1-f16 | 366 | 0% |
| DirecTV_P3 | 316 | 0% |
| Pioneer-2Part | 218 | 0% |
| Fujitsu | 216 | 0% |
| Panasonic_Old | 213 | 0% |
| XMP-1 | 197 | 0% |
| Tivo | 184 | 0% |
| Zenith | 155 | 0% |
| SharpDVD | 148 | 0% |
| Akai | 148 | 0% |
| XMP-2 | 140 | 0% |
| Velleman | 122 | 0% |
| Samsung36 | 118 | 0% |
| RC5x | 104 | 0% |
| RCA(Old) | 84 | 0% |
| Konka | 83 | 0% |
| Replay | 75 | 0% |
| NEC1-Yamaha | 73 | 0% |
| Nokia | 71 | 0% |
| 48-NEC2 | 70 | 0% |
| Blaupunkt | 69 | 0% |
| RC5-7F | 69 | 0% |
| Bose | 58 | 0% |
| 48-NEC1 | 57 | 0% |
| JVC-48 | 56 | 0% |
| Teac-K | 48 | 0% |
| ScAtl-6 | 42 | 0% |
| Panasonic2 | 42 | 0% |
| Nokia32 | 41 | 0% |
| Zaptor-36 | 41 | 0% |
| RCA-38(Old) | 38 | 0% |
| RC6-6-20 | 38 | 0% |
| CanalSat | 38 | 0% |
| Xiaomi | 37 | 0% |
| Sejin-1-56 | 33 | 0% |
| Thomson | 31 | 0% |
| Apple | 30 | 0% |
| PaceMSS | 29 | 0% |
| Kathrein | 26 | 0% |
| Grundig16-30 | 23 | 0% |
| Nokia12 | 18 | 0% |
| F12 | 7 | 0% |
| NEC2-f16 | 5 | 0% |
| RC6-M-32 | 2 | 0% |
| NEC1-rnc | 2 | 0% |
| XMP | 2 | 0% |
| Kaseikyo | 1 | 0% |
| Sejin-1-38 | 1 | 0% |

Dropped while packing (protocol not supported / parameters invalid):


Dropped while normalizing:

- command, irext same-name duplicate: 2433
- command, duplicate key: 1813
- command, service/junk key: 599
- command, irdb protocol Nokia32: 224
- command, irdb protocol Barco: 98
- command, irdb protocol 48-NEC1: 54
- command, source erratum applied: 44
- command, irdb protocol Zaptor-56: 40
- command, brand name stripped from key name: 29
- command, too short: 23
- command, too long: 3
- command, broken: 2
- file, irdb: unknown type, ambiguous: 371
- file, irdb: category other: 194
- file, flipper_irdb_legacy: category ACs: 151
- file, flipper_irdb_legacy: category LED_Lighting: 130
- file, flipper_irdb_legacy: category Miscellaneous: 116
- file, irdb: junk brand: 106
- file, flipper_irdb_legacy: junk brand: 73
- file, irext: junk brand: 46
- file, flipper_irdb_legacy: category Cameras: 34
- file, flipper_irdb_legacy: category Toys: 28
- file, flipper_irdb_legacy: category Car_Multimedia: 19
- file, flipper_irdb: category ACs: 18
- file, flipper_irdb_legacy: category Vacuum_Cleaners: 18
- file, flipper_irdb_legacy: category Touchscreen_Displays: 17
- file, flipper_irdb_legacy: category Fireplaces: 15
- file, flipper_irdb: category LED_Lighting: 15
- file, flipper_irdb_legacy: category Humidifiers: 12
- file, flipper_irdb_legacy: category Converters: 11
- file, flipper_irdb: category Miscellaneous: 8
- file, flipper_irdb_legacy: category Multimedia: 8
- file, flipper_irdb: category Toys: 8
- file, flipper_irdb: junk brand: 6
- file, flipper_irdb_legacy: category Digital_Signs: 6
- file, flipper_irdb_legacy: category Videoconferencing: 6
- file, flipper_irdb_legacy: category Picture_Frames: 5
- file, flipper_irdb_legacy: category Whiteboards: 5
- file, flipper_irdb_legacy: category Bidet: 4
- file, flipper_irdb_legacy: category CCTV: 4
- file, flipper_irdb_legacy: category Head_Units: 4
- file, flipper_irdb_legacy: category Universal_TV_Remotes: 4
- file, flipper_irdb: category Fireplaces: 3
- file, flipper_irdb: category Touchscreen_Displays: 3
- file, flipper_irdb: category Vacuum_Cleaners: 3
- file, flipper_irdb: category Cameras: 2
- file, flipper_irdb: category Car_Multimedia: 2
- file, flipper_irdb: category Clocks: 2
- file, flipper_irdb: category Computers: 2
- file, flipper_irdb: category Converters: 2
- file, flipper_irdb: category Multimedia: 2
- file, flipper_irdb_legacy: category Window_cleaners: 2
- file, flipper_irdb_legacy: category Clocks: 1
- file, flipper_irdb_legacy: category Computers: 1
- file, flipper_irdb: category Digital_Signs: 1
- file, flipper_irdb_legacy: category Dust_Collectors: 1
- file, flipper_irdb: category Handicap_Ceiling_Lifts: 1
- file, flipper_irdb: category Head_Units: 1
- file, flipper_irdb: category Humidifiers: 1
- file, flipper_irdb_legacy: category KVM: 1
- file, flipper_irdb: category Picture_Frames: 1
- file, flipper_irdb: category SuperSonic: 1
- file, flipper_irdb: category Videoconferencing: 1
- file, flipper_irdb: category Whiteboards: 1
- file, source erratum: record dropped: 1

Merge: IRext RC5 remotes bit-order corrected 55, IRext back dropped 75, IRext back renamed CH_PREV 64, IRext back renamed EXIT 74, IRext placeholder commands dropped 10122, IRext remotes F bit-order corrected (other protocols) 5, Roku TV remotes copied to tv/roku 17, Roku player remote moved to box 1, Roku repeat-frame codes folded 11, app key added (ABC_IVIEW) 3, app key added (APPS) 3, app key added (ASSISTANT) 5, app key added (DEEZER) 3, app key added (DISNEY_PLUS) 12, app key added (FREEVIEW) 1, app key added (GOOGLE_PLAY) 1, app key added (HDMI_1) 13, app key added (HDMI_2) 13, app key added (HDMI_3) 13, app key added (HDMI_4) 13, app key added (HDMI_5) 2, app key added (HOME) 18, app key added (HULU) 6, app key added (IHEARTRADIO) 1, app key added (IVI) 1, app key added (KAYO) 3, app key added (KINOPOISK) 4, app key added (LG_CHANNELS) 3, app key added (LIVE_TV) 4, app key added (MOVIES) 3, app key added (NETFLIX) 8, app key added (OKKO) 4, app key added (POWER_OFF) 29, app key added (POWER_ON) 30, app key added (PRIME_VIDEO) 12, app key added (RAKUTEN_TV) 3, app key added (REDBOX) 1, app key added (SAMSUNG_TV_PLUS) 5, app key added (SETTINGS) 1, app key added (SLING) 4, app key added (SMART_HUB) 1, app key added (STAN) 3, app key added (TCL_CHANNEL) 1, app key added (VUDU) 1, app key added (XUMO) 1, app key added (YOUTUBE) 16, app key not added (TV input / discrete power on a box; no carrier) 5, app key not added (code already used in the set) 27, app key not added (different core layout) 156, app key not added (no record of the brand carries it) 1, app key not added (no record of the brand carries it; no table-confirmed app key beside it) 37, app key not added (older remotes use the code for another key; no native table-confirmed app key beside it) 11, app keys added (grade A) 95, app keys added (grade B) 13, app keys added (grade round-1 high) 125, app keys added (grade round-1 low) 7, app keys added (grade round-1 medium) 5, app keys added beside a table-confirmed app key 53, app-key entries cancelled (equal ratings disagree) 2, app-key family eligible (not dominant; two native table codes) 7, app-key rows corrected (round 1: APPS -> dropped) 1, app-key rows corrected (round 1: ASSISTANT -> dropped) 1, app-key rows corrected (round 1: HOME -> SETTINGS) 1, app-key rows corrected (round 1: HULU -> dropped) 1, app-key rows corrected (round 1: LIVE_TV -> dropped) 1, app-key rows corrected (round 1: TUBI -> dropped) 1, app-key rows corrected (round 1: YOUTUBE -> dropped) 2, app-key rows corrected (round 2: APPS -> dropped) 1, app-key rows corrected (round 2: LIVE_TV -> dropped) 1, app-key rows held (round 1: single source) 429, app-key rows held (round 2: single source) 54, app-key rows skipped (round 2: grade C) 6, app-key rows skipped (round 2: key name unknown) 3, audio: sets demoted (POWER is another key of the brand's layout) 1, audio: tier A sets 745, audio: tier B sets 109, audio: tier C sets 43, audio: tier-C sets pruned (copy of the owner brand's set) 6, box record with the brand's TV layout moved to tv 3, box: sets demoted (POWER is another key of the brand's layout) 10, box: tier A sets 926, box: tier B sets 155, box: tier C sets 174, box: tier-C sets pruned (copy of the owner brand's set) 7, codesets dropped (too small) 140, core key on another address dropped 21, discrete power on the toggle code renamed POWER 59, fan: tier A sets 112, fan: tier B sets 256, fan: tier C sets 60, projector: sets demoted (POWER is another key of the brand's layout) 1, projector: tier A sets 163, projector: tier B sets 89, projector: tier C sets 49, projector: tier-C sets pruned (copy of the owner brand's set) 19, recognized raw commands 65856, tv: sets demoted (IRext RC5 fits no reading) 6, tv: sets demoted (POWER is another key of the brand's layout) 16, tv: tier A sets 710, tv: tier B sets 585, tv: tier C sets 187, tv: tier-C sets pruned (copy of the owner brand's set) 329

## 6. Top unmapped function names (kept as custom keys)

| Name (normalised) | Category | Files |
|---|---|---|
| `clear` | box | 250 |
| `angle` | box | 241 |
| `cd` | audio | 236 |
| `zoom` | box | 210 |
| `tuner` | audio | 183 |
| `title` | box | 178 |
| `display` | audio | 172 |
| `again` | box | 161 |
| `slow` | box | 148 |
| `clear` | audio | 132 |
| `program` | box | 128 |
| `a-b` | box | 117 |
| `tape` | audio | 109 |
| `phono` | audio | 109 |
| `time` | audio | 93 |
| `program` | audio | 88 |
| `cancel` | box | 88 |
| `fm` | audio | 87 |
| `mode` | audio | 82 |
| `again` | audio | 82 |
| `top menu` | box | 80 |
| `am` | audio | 75 |
| `page +` | box | 74 |
| `dvd` | audio | 74 |
| `goto` | box | 69 |
| `tv` | box | 66 |
| `+10` | audio | 66 |
| `page -` | box | 64 |
| `mode` | box | 62 |
| `vcr` | audio | 59 |
| `list` | box | 58 |
| `video` | tv | 57 |
| `prog` | box | 56 |
| `timer` | box | 55 |
| `step` | box | 54 |
| `preset +` | audio | 53 |
| `tape 1` | audio | 53 |
| `memory` | audio | 53 |
| `video 1` | audio | 52 |
| `video 2` | audio | 51 |
| `music` | audio | 51 |
| `band` | audio | 51 |
| `dimmer` | audio | 49 |
| `10channelsup` | box | 49 |
| `c` | box | 48 |
| `tv/vcr` | box | 48 |
| `time` | box | 48 |
| `preset -` | audio | 47 |
| `b` | box | 47 |
| `pbc` | box | 46 |
| `a` | box | 46 |
| `video` | projector | 45 |
| `rev` | box | 45 |
| `10` | audio | 44 |
| `video` | box | 44 |
| `replay` | box | 43 |
| `stereo` | audio | 43 |
| `eq` | audio | 43 |
| `+10` | box | 41 |
| `tape 2` | audio | 40 |
| `timer` | tv | 40 |
| `10channelsup` | audio | 40 |
| `timer` | audio | 39 |
| `vcr 1` | audio | 39 |
| `page up` | box | 39 |
| `continue` | audio | 39 |
| `index` | box | 39 |
| `memory` | box | 39 |
| `page down` | box | 38 |
| `cbl/sat` | audio | 38 |
| `video` | audio | 37 |
| `resume` | box | 37 |
| `check` | audio | 37 |
| `slow motion -` | box | 36 |
| `playlist` | audio | 36 |
| `reset` | tv | 36 |
| `movie` | audio | 35 |
| `cd/dvd` | audio | 35 |
| `disc` | audio | 33 |
| `video 3` | audio | 33 |

## 7. Corrections applied to source data

- Raw captures identified by `:ir:recognize` (verified by re-encoding): 65,856 commands.
- IRext placeholder codes removed (F=255, address-0/F=0 outside the remote's family, shared unrecognised codes, OK duplicating MENU): 10,122; same-name duplicates: 2,433.
- IRext RC5 remotes generated with each field LSB-first, corrected (D 5 bits, F 6 bits reversed): 55. Evidence: all nine IRext Philips TV remotes read volume up = 2 instead of 16; reversed digits occur in no other source.
- Source errata (lib/normalize.py ERRATA, each verified against independent records): 44 button names; brand names stripped from key names ("Power seiki"): 29.
- Data audit (docs/review/tv-data-audit.md) repairs, as rules:
  - Roku repeat-frame codes folded: 11
  - IRext remotes F bit-order corrected (other protocols): 5
  - IRext back renamed CH_PREV: 64
  - IRext back renamed EXIT: 74
  - IRext back dropped: 75
  - discrete power on the toggle code renamed POWER: 59
  - core key on another address dropped: 21
  - Roku player remote moved to box: 1
  - Roku TV remotes copied to tv/roku: 17
  - box record with the brand's TV layout moved to tv: 3
  - app key not added (different core layout): 156
  - app key not added (no record of the brand carries it): 1
- App-key tables (docs/research/app-keys.tsv, round 1; app-keys-round2.tsv, round 2, grades A/B; grade C never ships). Round-1 rows contradicted by round 2 (app-keys-round2.md section 9) are dropped or re-filed in lib/merge.py TABLE_FIXES. A top-confidence key that no bundled record carries is added only beside another table-confirmed app key of the brand in that family (Samsung YouTube 250 beside Netflix 243 / Prime 244); a code the brand used for another key on older remotes (ERA_SCOPED: LG region keys, Vizio re-used codes) only where the code set's own records carry such a key:
  - app key not added (TV input / discrete power on a box; no carrier): 5
  - app key not added (code already used in the set): 27
  - app key not added (different core layout): 156
  - app key not added (no record of the brand carries it): 1
  - app key not added (no record of the brand carries it; no table-confirmed app key beside it): 37
  - app key not added (older remotes use the code for another key; no native table-confirmed app key beside it): 11
  - app keys added (grade A): 95
  - app keys added (grade B): 13
  - app keys added (grade round-1 high): 125
  - app keys added (grade round-1 low): 7
  - app keys added (grade round-1 medium): 5
  - app keys added beside a table-confirmed app key: 53
  - app-key entries cancelled (equal ratings disagree): 2
  - app-key family eligible (not dominant; two native table codes): 7
  - app-key rows corrected (round 1: APPS -> dropped): 1
  - app-key rows corrected (round 1: ASSISTANT -> dropped): 1
  - app-key rows corrected (round 1: HOME -> SETTINGS): 1
  - app-key rows corrected (round 1: HULU -> dropped): 1
  - app-key rows corrected (round 1: LIVE_TV -> dropped): 1
  - app-key rows corrected (round 1: TUBI -> dropped): 1
  - app-key rows corrected (round 1: YOUTUBE -> dropped): 2
  - app-key rows corrected (round 2: APPS -> dropped): 1
  - app-key rows corrected (round 2: LIVE_TV -> dropped): 1
  - app-key rows held (round 1: single source): 429
  - app-key rows held (round 2: single source): 54
  - app-key rows skipped (round 2: grade C): 6
  - app-key rows skipped (round 2: key name unknown): 3
- Candidate order (tiers A/B/C, demotions, pruned copies of another brand's set):
  - audio: sets demoted (POWER is another key of the brand's layout): 1
  - audio: tier A sets: 745
  - audio: tier B sets: 109
  - audio: tier C sets: 43
  - audio: tier-C sets pruned (copy of the owner brand's set): 6
  - box: sets demoted (POWER is another key of the brand's layout): 10
  - box: tier A sets: 926
  - box: tier B sets: 155
  - box: tier C sets: 174
  - box: tier-C sets pruned (copy of the owner brand's set): 7
  - fan: tier A sets: 112
  - fan: tier B sets: 256
  - fan: tier C sets: 60
  - projector: sets demoted (POWER is another key of the brand's layout): 1
  - projector: tier A sets: 163
  - projector: tier B sets: 89
  - projector: tier C sets: 49
  - projector: tier-C sets pruned (copy of the owner brand's set): 19
  - tv: sets demoted (IRext RC5 fits no reading): 6
  - tv: sets demoted (POWER is another key of the brand's layout): 16
  - tv: tier A sets: 710
  - tv: tier B sets: 585
  - tv: tier C sets: 187
  - tv: tier-C sets pruned (copy of the owner brand's set): 329

## 8. Pack size breakdown

| Section | Bytes |
|---|---|
| STRS | 263,924 |
| KEYS | 604 |
| PROT | 296 |
| PNAM | 60 |
| CATS | 144 |
| BRND | 28,460 |
| CSET | 139,616 |
| REFS | 52,356 |
| MODL | 8,791 |
| BODY | 555,265 |

