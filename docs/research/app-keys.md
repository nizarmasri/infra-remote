# Streaming / app shortcut keys, discrete power and HDMI codes, per brand

Status: COMPLETE (2026-12-19). Companion machine-readable file: `docs/research/app-keys.tsv` (same rows as the summary table in section 8, plus example files/models, Harmony discrete-power counts, irdb and Roku-fold flags). Every row carries `carrier_hz` (Harmony's measured carrier where available, otherwise the protocol's nominal carrier).

## 1. Sources and method

| Source | What it is | Licence | Used as |
|---|---|---|---|
| **Logitech Harmony IR archive**, https://github.com/pickysysadmin/logitech-harmony-ir-archive (release 20261110, commit 6ccfae3) | Logitech's Harmony database dumped to JSON: 278,220 devices, 7,908 manufacturers, 13.4 M commands, each with Harmony keycode + Pronto hex, plus per-device power type (discrete/toggle) | CC0-1.0 | Independent source no. 1. I streamed the tarball, took every command whose name is an app or discrete key, decoded the Pronto into protocol + D/S/F with my own decoders (and the keycode for RC5/RC6), and counted **distinct TV models** (Harmony `deviceType` 1, plus the streaming-player types for Roku 52, Amazon 63/1, Apple 51) per code. |
| **Flipper-IRDB**, https://github.com/Lucaslhm/Flipper-IRDB (commit 677dcea) | ~9,000 community `.ir` files, mostly captured from real remotes | see repo | Independent source no. 2. Parsed every signal in `TVs/` and `Streaming_Devices/` and counted files per code. Raw signals for app keys were decoded where possible (Grundig RC5, LG Magic Remote NEC, Panasonic Kaseikyo, Hisense NEC). `_Converted_/` was excluded: its CSV part is a machine conversion of irdb, so it is not independent. |
| **probonopd/irdb**, https://github.com/probonopd/irdb (commit a3e3400) | CSV code sets (`functionname,protocol,device,subdevice,function`) | see repo | Cross-check (few app keys: Samsung SMART HUB, Panasonic NETFLIX/APPS, Sony NETFLIX), discrete power and HDMI for Samsung/LG/Sony/Panasonic/Toshiba. |
| GitHub code search for the 32-bit hex form of key codes (e.g. `0xE0E0CF30`) | Arduino sketches, Tasmota docs, LIRC files, OMOTE firmware | various | Spot confirmation only (search results were temporary and are not kept). 37 values were searched; 36 appeared somewhere (a hit shows the value exists, not what the key is called; LG/Vizio/Hisense share `0x20DF....`). Exceptions: Roku TV YouTube (`0x57E36A95`) had no hits; Samsung Hulu appeared only in FastEverLast/ESPIR-DB, which is derived from Flipper-IRDB, and Samsung Rakuten only there plus one Arduino sketch. |

**Confidence** (last column of every table):
- **high**: the same protocol + device + subdevice + function appears in two independent sources (Harmony and Flipper-IRDB, or either of them plus irdb).
- **medium**: one source, but at least 5 Harmony TV models or at least 2 Flipper files.
- **low**: a single Flipper file or fewer than 5 Harmony models.

**Notation.** All codes are given as **IRP protocol name + decimal D (device), S (subdevice), F (function)** exactly as in irdb/IrpProtocols.xml (see `protocol-reference.md` section 4). "-" in S means the protocol default (e.g. NEC1 S = 255-D). The "Flipper encoding" column gives the equivalent Flipper `.ir` fields (`protocol`, `address`, `command`, little-endian hex bytes), computed with the exact mapping in `protocol-reference.md` section 5. Remember: Flipper `RCA` fields are bit-reversed relative to IRP `RCA-38`, Flipper `RC5X` stores F-64, Flipper `Kaseikyo` packs the Panasonic D/S/F into vendor/genre/id fields.

## 2. Code families that cross brands (use these to merge keys into code sets)

The same remote platform is used by many brands, so a key found for one brand applies to every code set with the same protocol + D + S:

| Family (protocol, D, S) | Brands seen with it | App keys known |
|---|---|---|
| **Samsung** `NECx2 7,7` | Samsung TVs (all years) | Netflix 243, Prime Video 244, Samsung TV Plus 180, Smart Hub/Home 121, Disney+ 223, Hulu 187, Rakuten 188, mic/assistant 253 |
| **LG** `NEC1 4,251` (0x20DF) | LG; also **Vizio** and **Hisense (US, 2020+)**, **Sharp US (Hisense-made)** and some Haier share this address with *different* function numbers | LG: Netflix 86, Prime 92, Disney+ 49, Rakuten 73, Sling 111, Home 124; Vizio: Netflix 235, Prime 234, Vudu 236, Hulu 249, Disney+ 31, Peacock 81, Tubi 90, Max 97, Pluto 96; Hisense/Sharp-US: Netflix 76, YouTube 73, Prime 71, Vudu 72, Disney+ 206, Peacock 207, Tubi 205, Sling 69, Fandango 96 |
| **Roku TV** `NEC1 234,199` (Flipper NECext `EA C7`) | TCL, Hisense, Sharp, Philips, Insignia, Hitachi, JVC, RCA, Sanyo, Onn, Element (all "Roku TV" models) | Netflix 82, Prime 75, Vudu 8, Hulu 77, Disney+ 12, Apple TV 119, ESPN 114, YouTube 86, Sling 6 (one Flipper capture stored the repeat frame, 134 = 6+128) |
| **Roku player** `NEC1 234,194` (`EA C2`) | Roku boxes/sticks with IR remotes | Netflix 75, YouTube 66, Prime 16, Hulu 77, Max 78, Sling 39, Spotify 81, Showtime 79, Disney+ 17, Paramount+ 106, Apple TV 22; unconfirmed: Vudu 15 (Flipper) vs 112 (Harmony, folded from 240), Google Play 65 (Harmony, folded from 193) |
| **Fire TV Edition TVs** `NEC1 2,125` (`02 7D`) | Toshiba, Insignia, Element, Westinghouse, Pioneer, Amazon Omni Fire TVs, and some Bolva/Element/Seiki non-Fire TVs | Netflix 95, Prime 161 (or 94), Hulu 165, YouTube 93, Vudu 92, Alexa/mic 160. F=162 is labelled **Max** on Harmony's Fire TV Edition TVs but **Disney+** on Flipper's Fire TV Omni capture (same key position, re-branded per model/region) |
| **Vestel platform** `RC5 1` | Telefunken, Medion, JVC (EU), Hitachi (EU), Haier (EU), Toshiba (EU), Bush, EdenWood, Kendo | Netflix 39, YouTube 41 (some models 59), Prime 62, Google Play 44, Rakuten 29, Freeview 26 (Bush) |
| **Vestel/Grundig** `RC5 0` (Harmony renders it at 38 kHz, "ThuleV1") | Grundig | Netflix 46, YouTube 40, Prime 47, Disney+ 58, Spotify 59, Google Play 45, Apps 15, Home 25 |
| **Hitachi** `RC5 3` | Hitachi (EU) | Netflix 39, YouTube 41, Prime 62, Home 48 |
| **Philips** `RC6 0` | Philips (TP Vision) Android/Saphi TVs | Netflix 118, YouTube 121, Prime 186, Rakuten 34, Vudu 119, Google Play 159, Paramount+ 179, Tubi 180, Smart TV 190, Home 84 |
| **Panasonic** `Panasonic 128,9` | Panasonic Viera | Netflix 242, Apps 143, Home 149, YouTube 236, Prime 237, Rakuten 238, Freeview Play 246, My App `128,4,182` |
| **Sony** `Sony15 26` and `Sony15 196` | Sony Bravia | Netflix `26/124`, YouTube `196/71`, Google Play `196/70`, Apps `196/42` |
| **TCL Android/Google TV** `RCA-38 15` | TCL, Thomson, iFFALCON (RCA 56 kHz variant on some EU models) | Netflix 239, YouTube 226, Prime 193, Home 8, Apps 236/214 (conflicting), Assistant 92 |
| **Hisense EU/older** `NEC1 0,191` (0x00BF) | Hisense VIDAA (EU/AU), Devant | Netflix 45 or 71, YouTube 170, Prime 187 or 136, Disney+ 106, Rakuten 217, Apps 95, Home 32, Freeview 172 |

Practical rule for the data pipeline: **attach a key to a code set only when protocol, D and S all match**, and prefer `high` over `medium` over `low`. Because LG, Vizio and Hisense-US share `NEC1 4,251`, never copy a key across those three brands; key by brand as well.

## 3. Quick picks for the owner's must-have buttons (Netflix, YouTube, Prime Video)

| Brand / family | Netflix | YouTube | Prime Video | Confidence |
|---|---|---|---|---|
| Samsung (NECx2 7,7) | 243 | no IR code in any source | 244 | high / - / high |
| LG (NEC1 4,251) | 86 | no IR code in any source | 92 | high / - / high |
| Sony (Sony15) | 26/124 | 196/71 | no IR code in any source | high / medium / - |
| Vizio (NEC1 4,251) | 235 | no IR code in any source | 234 | high / - / high |
| Hisense US + Sharp US (NEC1 4,251) | 76 | 73 | 71 | high / high / high |
| Hisense EU VIDAA (NEC1 0,191) | 45 (newer) / 71 (older) | 170 | 136 / 187 | high / high / medium |
| Philips (RC6 0) | 118 | 121 | 186 | high / high / medium |
| Panasonic (Panasonic 128,9) | 242 | 236 | 237 | high / high / high |
| TCL Google TV (RCA-38 15) | 239 | 226 | 193 | high / high / low |
| Roku TV (NEC1 234,199) | 82 | 86 | 75 | high / low / high |
| Roku player (NEC1 234,194) | 75 | 66 | 16 | high / high / high |
| Fire TV Edition (NEC1 2,125) | 95 | 93 | 161 | high / medium / high |
| Vestel RC5 1 (Telefunken, Medion, JVC EU, Haier EU, Toshiba EU) | 39 | 41 | 62 | high / high / high |
| Grundig (RC5 0) | 46 | 40 | 47 | high / low / low |
| Toshiba EU (NEC1 64,190) | 42 | 134 | - | medium |
| Xiaomi Mi TV | not found as IR (Mi TV app keys are Bluetooth) | | | |

## 4. Brands with little or no IR app-key data

- **Xiaomi / Mi TV / Mi Box**: Flipper has only raw captures of basic keys (`TVs/Xiaomi/Xiaomi_TV.ir`, `Streaming_Devices/Xiaomi/Xiaomi_MiBox*.ir`: Home only, as 167-entry raw captures that were not decoded here; IrpProtocols.xml has a `Xiaomi` protocol `{36k,290,msb}...` that may be what they use). Harmony's 9 Xiaomi TVs and the Mi Box entries have no app keys. **Not found.** (Background, not verified here: Mi TV and Mi Box remotes send app keys over Bluetooth.)
- **Skyworth / Coocaa**: Harmony only, `NECx2 14,14`: Netflix 213, Google Play 194, Home 120 (5-10 models, medium). JVC LT-49HW97U in Flipper uses the same `Samsung32 0E` family (Home 120).
- **Haier**: Haier EU models are Vestel (RC5 1: Netflix 39, YouTube 41); Haier LE32N1620 uses `NEC1 4,251` with Netflix 102 (Harmony, 2 models, low). Flipper's Haier file has no app keys.
- **JVC**: EU JVC = Vestel RC5 1 (Netflix 39, YouTube 41/59) or RC5 2 (Netflix 39, YouTube 59); JVC (Hisense-made) `NEC1 64,191` Netflix 88/42, YouTube 85/160; JVC Roku TVs use the Roku TV family; JVC Fire TV uses the Fire TV family.
- **Insignia**: Fire TV Edition family (Netflix 95, Prime 161, Max 162) and Roku TV family; own `NEC1 134,5` sets have no app keys except Apps 182.
- **Streaming sticks** (Fire TV Stick, Chromecast with Google TV, Apple TV 4K, Nvidia Shield, Mi Box S): none of the sources has IR app-key codes for them. Background, not verified from a primary source here: their remotes send app buttons over Bluetooth/RF, so a phone cannot emulate them. Roku players with IR remotes and TVs with built-in platforms do respond to IR app keys (codes above).
- **Apple TV**: IR remote codes exist (`NEC1 238,135` family, Apple protocol) for menu/play only; no app keys.
- No IR codes were found for **Paramount+, Peacock, Tubi, Pluto TV, Apple TV+** outside the Vizio, Philips, Roku and Hisense entries listed.

## 5. Raw-only signals worth keeping (Samsung Smart Remote IR mode)

Newer Samsung "Smart Remote" units (BN59-01385/01391, QN-series) transmit app keys in a different multi-level pulse-distance protocol when not paired by Bluetooth: leader about 1200/1200 µs, then about 11 symbols whose gaps take 8 levels (590, 890, ..., 2690 µs, 300 µs steps), a ~87 ms gap and a short trailer. Two independent captures agree (Netflix from `Samsung_Smart_Remote.ir` and `Samsung_QN43Q60AAF.ir`; Disney+ from `Samsung_BN59-01385C.ir` and `Samsung_BN59-01391A.ir`). Harmony shows the classic `NECx2 7,7` codes (243/244/121) on the same model families (QN85A, QN95A), so **use the Samsung32 codes first** and offer these raw patterns only as a fallback. Carrier 38000 Hz, µs, mark first:

```
Netflix (Samsung_QN43Q60AAF.ir): 1196 1213 437 588 436 887 436 2387 437 587 436 1488 435 2688 436 2387 437 1488 435 586 438 1487 437 586 437 87215 373 880 375 327 377 603 376
Prime   (Samsung_Smart_Remote.ir): 1223 1187 466 558 435 888 440 2383 442 583 431 1491 434 2690 438 2386 438 1785 433 591 434 1190 431 2392 464 85385 306 950 336 367 302 677 327
TV Plus (Samsung_Smart_Remote.ir): 1223 1189 432 591 434 890 438 2385 439 584 441 1483 431 2392 433 2391 433 1790 438 1186 435 1188 433 2390 435 85118 308 947 308 396 304 675 308
Disney+ (Samsung_BN59-01391A.ir): 1280 1193 417 593 419 893 400 2450 417 592 420 1494 448 2696 418 1493 419 2693 431 896 443 595 423 592 419 87529 320 932 322 381 321 656 322
Home    (Samsung_Smart_Remote.ir): 1225 1186 435 588 437 887 441 2381 433 592 433 1490 435 2089 432 2691 437 886 442 1781 437 887 441 1782 436 86316 307 949 306 397 304 677 306
```

## 6. Known conflicts and fake discretes (already resolved in the tables)

- **Sony Netflix**: irdb `Sony/TV/26,-1.csv` lists `NETFLIX,Sony12,26,-1,124`; Harmony (1,359 Bravia models) and Flipper (3 files) both say **Sony15** D=26 F=124. The tables use Sony15. Sony HDMI keys exist as both Sony15 26/90-93 (newer Bravia; Harmony + Flipper) and Sony12 26/90-92 (older sets; Harmony only).
- **Samsung "Power_on" 0x02** in two Flipper files is the ordinary power toggle. The real discretes are **ON = 153 (0x99), OFF = 152 (0x98)** (Harmony 15,870 models, irdb `Samsung/Rear Projection DLP TV/7,7.csv`, and dozens of GitHub projects with `0xE0E09966` / `0xE0E019E6`).
- **Samsung Prime = 243** on 92 Harmony Q60R entries duplicates the Netflix code: a Harmony data error. Use 244.
- Discrete on/off rows whose code equals the same device's toggle, or where ON and OFF share one code (Toshiba/Changhong F=18), were dropped.
- **TCL Apps**: Flipper `TCL_UnknownModel1` "App" = RCA-38 F 236, while Harmony U55E5691FDS "YouTube" = 236 and Harmony "Apps" = 214. Treat TCL Apps as unconfirmed.
- Flipper NECext entries whose fourth byte is not the complement of the third (IRP `NEC1-f16`, e.g. FPD `40 40 / 49 00`) are **left out** of the tables because the summary schema has no E column (29 such code/key rows across all brands; they remain in Flipper-IRDB). The 3-byte onn `00 00 00` Netflix row is malformed and was skipped. Manta's `POWER_ON 00 BF / 00 FF` is a valid single-file entry.
- Harmony multi-part commands (`Pioneer 32 Bit Dual`, `Mitsubishi 16 Bit Dual`, `Metz 10 Bit Toggle`) were excluded because only their first part was decoded.
- Harmony POWER_ON/POWER_OFF rows are kept only when at least max(3, 10%) of the models carrying them have Harmony `power.type = discrete`, and only when the code is not another named key of the same family (this removed e.g. Roku player `234,194,3` = Home, and LG's 196/197 appearing on Haier/Vizio toggle-power models). The discrete-model count is shown in the tables and in `app-keys.tsv`.
- Roku (`NEC1 234,x`) codes with F >= 128 were folded to F-128: IRP `Roku` sends `F:7,0:1` in the first frame and sets that bit in repeat frames, so F >= 128 means a repeat frame was captured. Rows that exist only as folded captures are marked and rated low.
- **Sharp** uses two addresses: D=1 for the classic keys (power toggle 22, menu 32; three Flipper raw captures plus irdb) and D=17 for newer keys (Netflix 29, Apps 107, discrete power on 74 / off 75 in Harmony; Flipper `Sharp_TV2.ir` Menu also decodes as D=17).

## 7. Per-brand tables

Up to three variants per key, best evidence first. "Harmony xN models" = number of distinct Harmony device models carrying that exact code under that key name.

### Samsung

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | NECx2 | 7 | 7 | 243 | 38029 | Samsung32 `07 00 00 00` / `F3 00 00 00` | Flipper-IRDB x9 (TVs/Samsung/Samsung_BN59-01315B.ir); Harmony x3258 models (GQ65QN95A, QE55QN85A) | high |
| PRIME_VIDEO | NECx2 | 7 | 7 | 244 | 38029 | Samsung32 `07 00 00 00` / `F4 00 00 00` | Flipper-IRDB x9 (TVs/Samsung/Samsung_BN59-01315B.ir); Harmony x2675 models (GQ65QN95A, QE55QN85A) | high |
| PRIME_VIDEO | NECx2 | 7 | 7 | 243 | 38029 | Samsung32 `07 00 00 00` / `F3 00 00 00` | Harmony x92 models (GQ43Q60R, GQ43Q60RG) | medium |
| DISNEY_PLUS | NECx2 | 7 | 7 | 223 | 38000 | Samsung32 `07 00 00 00` / `DF 00 00 00` | Flipper-IRDB x1 (TVs/Samsung/Samsung_BN59-01388.ir) | low |
| HULU | NECx2 | 7 | 7 | 187 | 38000 | Samsung32 `07 00 00 00` / `BB 00 00 00` | Flipper-IRDB x1 (TVs/Samsung/Samsung_TV_Full.ir) | low |
| RAKUTEN_TV | NECx2 | 7 | 7 | 188 | 38000 | Samsung32 `07 00 00 00` / `BC 00 00 00` | Flipper-IRDB x1 (TVs/Samsung/Samsung_BN59-01358C.ir) | low |
| SAMSUNG_TV_PLUS | NECx2 | 7 | 7 | 180 | 38000 | Samsung32 `07 00 00 00` / `B4 00 00 00` | Flipper-IRDB x4 (TVs/Samsung/Samsung_BN59-01315J.ir) | medium |
| SMART_HUB | NECx2 | 7 | 7 | 121 | 38029 | Samsung32 `07 00 00 00` / `79 00 00 00` | Flipper-IRDB x9 (TVs/Samsung/Samsung.ir); Harmony x8301 models (GQ65QN95A, QE55QN85A); irdb | high |
| SMART_HUB | NECx2 | 7 | 7 | 118 | 38000 | Samsung32 `07 00 00 00` / `76 00 00 00` | Flipper-IRDB x2 (TVs/Samsung/Samsung_TV_Full.ir) | medium |
| SMART_HUB | NECx2 | 7 | 7 | 104 | 38029 | Samsung32 `07 00 00 00` / `68 00 00 00` | Harmony x7 models (UE49MU6670S, UE49MU6670SXXN) | medium |
| APPS | NECx2 | 7 | 7 | 83 | 38029 | Samsung32 `07 00 00 00` / `53 00 00 00` | Harmony x13 models (LN40C670, LN40C670M1F) | medium |
| HOME | NECx2 | 7 | 7 | 121 | 38029 | Samsung32 `07 00 00 00` / `79 00 00 00` | Flipper-IRDB x14 (TVs/Samsung/Samsung_AA59-00714A.ir); Harmony x4117 models (GQ65QN95A, QE55QN85A) | high |
| HOME | NECx2 | 67 | 83 | 54 | 38029 | raw `` / `` | Harmony x14 models (HG22NA470BF, HG26NA477PF) | medium |
| ASSISTANT | NECx2 | 7 | 7 | 253 | 38000 | Samsung32 `07 00 00 00` / `FD 00 00 00` | Flipper-IRDB x2 (TVs/Samsung/Samsung_BN59-01391A.ir) | medium |
| POWER_ON | NECx2 | 7 | 7 | 153 | 38029 | Samsung32 `07 00 00 00` / `99 00 00 00` | Harmony x15870 models (GQ65QN95A, PN43D450); irdb (Harmony discrete-power models: 13252) | high |
| POWER_OFF | NECx2 | 7 | 7 | 152 | 38029 | Samsung32 `07 00 00 00` / `98 00 00 00` | Flipper-IRDB x3 (TVs/Samsung/Samsung_AA59-00714A.ir); Harmony x15879 models (GQ65QN95A, PN43D450); irdb (Harmony discrete-power models: 13260) | high |
| HDMI_1 | NECx2 | 7 | 7 | 233 | 38029 | Samsung32 `07 00 00 00` / `E9 00 00 00` | Flipper-IRDB x1 (TVs/Samsung/Samsung_TV_Full.ir); Harmony x12406 models (GQ65QN95A, PN43D450); irdb | high |
| HDMI_1 | NECx2 | 7 | 7 | 139 | 38029 | Samsung32 `07 00 00 00` / `8B 00 00 00` | Harmony x2967 models (1701MP, 173MV) | medium |
| HDMI_2 | NECx2 | 7 | 7 | 190 | 38029 | Samsung32 `07 00 00 00` / `BE 00 00 00` | Flipper-IRDB x1 (TVs/Samsung/Samsung_TV_Full.ir); Harmony x14266 models (GQ65QN95A, PN43D450); irdb | high |
| HDMI_2 | NECx2 | 7 | 7 | 254 | 38029 | Samsung32 `07 00 00 00` / `FE 00 00 00` | Harmony x928 models (225MS, 242MP) | medium |
| HDMI_2 | NECx2 | 7 | 7 | 233 | 38029 | Samsung32 `07 00 00 00` / `E9 00 00 00` | Harmony x96 models (HL-5687, HL-S4266W) | medium |
| HDMI_3 | NECx2 | 7 | 7 | 194 | 38029 | Samsung32 `07 00 00 00` / `C2 00 00 00` | Flipper-IRDB x1 (TVs/Samsung/Samsung_TV_Full.ir); Harmony x11845 models (GQ65QN95A, QE55QN85A); irdb | high |
| HDMI_3 | NECx2 | 7 | 7 | 197 | 38029 | Samsung32 `07 00 00 00` / `C5 00 00 00` | Harmony x11 models (HL-T5087S, LE-37A559P4F) | medium |
| HDMI_4 | NECx2 | 7 | 7 | 197 | 38029 | Samsung32 `07 00 00 00` / `C5 00 00 00` | Flipper-IRDB x1 (TVs/Samsung/Samsung_TV_Full.ir); Harmony x9708 models (GQ65QN95A, QE55QN85A); irdb | high |

### LG

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | NEC1 | 4 | 251 | 86 | 38029 | NEC `04 00 00 00` / `56 00 00 00` | Flipper-IRDB x13 (TVs/LG/LG_43NANO779PA.ir); Harmony x1481 models (60SJ850T, OLED77B19LA) | high |
| NETFLIX | NEC1 | 211 | 44 | 1 | 38000 | NEC `D3 00 00 00` / `01 00 00 00` | Flipper-IRDB x1 (TVs/LG/LG_48LV340H.ir) | low |
| PRIME_VIDEO | NEC1 | 4 | 251 | 92 | 38029 | NEC `04 00 00 00` / `5C 00 00 00` | Flipper-IRDB x12 (TVs/LG/LG_43NANO779PA.ir); Harmony x1406 models (60SJ850T, OLED77B19LA) | high |
| DISNEY_PLUS | NEC1 | 4 | 251 | 49 | 38000 | NEC `04 00 00 00` / `31 00 00 00` | Flipper-IRDB x3 (TVs/LG/LG_43NANO779PA.ir) | medium |
| RAKUTEN_TV | NEC1 | 4 | 251 | 73 | 38000 | NEC `04 00 00 00` / `49 00 00 00` | Flipper-IRDB x1 (TVs/LG/LG_43NANO779PA.ir) | low |
| SLING | NEC1 | 4 | 251 | 111 | 38000 | NEC `04 00 00 00` / `6F 00 00 00` | Flipper-IRDB x1 (TVs/LG/LG_AKB76043102.ir) | low |
| LIVE_TV | NEC1 | 4 | 251 | 177 | 38029 | NEC `04 00 00 00` / `B1 00 00 00` | Harmony x1592 models (47LW579S, 105UC9T) | medium |
| LIVE_TV | NEC1 | 4 | 251 | 158 | 38029 | NEC `04 00 00 00` / `9E 00 00 00` | Harmony x21 models (32LE7500, 32LW5700) | medium |
| APPS | NEC1 | 4 | 251 | 66 | 38029 | NEC `04 00 00 00` / `42 00 00 00` | Flipper-IRDB x1 (TVs/LG/LG_32LF650V.ir); Harmony x1545 models (105UC9T, 105UC9V) | high |
| APPS | NEC1 | 4 | 251 | 69 | 38029 | NEC `04 00 00 00` / `45 00 00 00` | Harmony x14 models (42LA6200, 42LA6200-UA) | medium |
| APPS | NEC1 | 211 | 44 | 2 | 38000 | NEC `D3 00 00 00` / `02 00 00 00` | Flipper-IRDB x1 (TVs/LG/LG_48LV340H.ir) | low |
| HOME | NEC1 | 4 | 251 | 124 | 38029 | NEC `04 00 00 00` / `7C 00 00 00` | Flipper-IRDB x15 (TVs/LG/LG_24LJ4840.ir); Harmony x2838 models (32LM505BBUA, 60SJ850T) | high |
| HOME | NEC1 | 4 | 251 | 67 | 38029 | NEC `04 00 00 00` / `43 00 00 00` | Flipper-IRDB x2 (TVs/LG/LG_32LW4500.ir); Harmony x497 models (47LW579S, 50PZ250T) | high |
| POWER_ON | NEC1 | 4 | 251 | 196 | 38029 | NEC `04 00 00 00` / `C4 00 00 00` | Harmony x8249 models (32LM505BBUA, 42LN5300-UB); irdb (Harmony discrete-power models: 7307) | high |
| POWER_OFF | NEC1 | 4 | 251 | 197 | 38029 | NEC `04 00 00 00` / `C5 00 00 00` | Harmony x8249 models (32LM505BBUA, 42LN5300-UB); irdb (Harmony discrete-power models: 7307) | high |
| HDMI_1 | NEC1 | 4 | 251 | 206 | 38029 | NEC `04 00 00 00` / `CE 00 00 00` | Flipper-IRDB x1 (TVs/LG/LG_MKJ39170828_Service.ir); Harmony x6786 models (32LM505BBUA, 42LN5300-UB); irdb | high |
| HDMI_1 | NEC1 | 4 | 251 | 198 | 38029 | NEC `04 00 00 00` / `C6 00 00 00` | Harmony x128 models (22LD350-TA, 26LB75) | medium |
| HDMI_2 | NEC1 | 4 | 251 | 204 | 38029 | NEC `04 00 00 00` / `CC 00 00 00` | Flipper-IRDB x1 (TVs/LG/LG_MKJ39170828_Service.ir); Harmony x7869 models (32LM505BBUA, 42LN5300-UB); irdb | high |
| HDMI_3 | NEC1 | 4 | 251 | 233 | 38029 | NEC `04 00 00 00` / `E9 00 00 00` | Flipper-IRDB x1 (TVs/LG/LG_MKJ39170828_Service.ir); Harmony x6701 models (47LW579S, 50PZ250T); irdb | high |
| HDMI_4 | NEC1 | 4 | 251 | 218 | 38029 | NEC `04 00 00 00` / `DA 00 00 00` | Flipper-IRDB x1 (TVs/LG/LG_MKJ39170828_Service.ir); Harmony x3396 models (47LW579S, 60SJ850T); irdb | high |

### Sony

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | Sony15 | 26 | - | 124 | 39857 | SIRC15 `1A 00 00 00` / `7C 00 00 00` | Flipper-IRDB x3 (TVs/Sony/SonyTV.ir); Harmony x1359 models (FW-43XD8001, FW-43XE8001) | high |
| YOUTUBE | Sony15 | 196 | - | 71 | 39857 | SIRC15 `C4 00 00 00` / `47 00 00 00` | Harmony x349 models (K-43S30, K-50S30) | medium |
| GOOGLE_PLAY | Sony15 | 196 | - | 70 | 39857 | SIRC15 `C4 00 00 00` / `46 00 00 00` | Flipper-IRDB x2 (TVs/Sony/Sony_Bravia_KD-55XF80xx-49XF80xx-43XF80xx.ir); Harmony x777 models (FW-43XD8001, FW-43XE8001) | high |
| APPS | Sony15 | 196 | - | 42 | 39857 | SIRC15 `C4 00 00 00` / `2A 00 00 00` | Flipper-IRDB x3 (TVs/Sony/Sony_Bravia_KD-55XF80xx-49XF80xx-43XF80xx.ir); Harmony x401 models (FW-43XD8001, FW-43XE8001) | high |
| APPS | Sony15 | 26 | - | 125 | 39857 | SIRC15 `1A 00 00 00` / `7D 00 00 00` | Harmony x209 models (KD-43X7500F, KD-43X750F) | medium |
| HOME | Sony12 | 1 | - | 96 | 39857 | SIRC `01 00 00 00` / `60 00 00 00` | Flipper-IRDB x15 (TVs/Sony/SonyTV.ir); Harmony x1829 models (kdl-32bx328, FW-43XD8001) | high |
| POWER_ON | Sony12 | 1 | - | 46 | 39857 | SIRC `01 00 00 00` / `2E 00 00 00` | Flipper-IRDB x2 (TVs/Sony/Sony_Bravia_K-65XR70M2.ir); Harmony x7127 models (kdl-32bx328, 27-FQ86); irdb (Harmony discrete-power models: 5806) | high |
| POWER_OFF | Sony12 | 1 | - | 47 | 39857 | SIRC `01 00 00 00` / `2F 00 00 00` | Flipper-IRDB x3 (TVs/Sony/Sony_Bravia_K-65XR70M2.ir); Harmony x7125 models (kdl-32bx328, 27-FQ86); irdb (Harmony discrete-power models: 5804) | high |
| HDMI_1 | Sony15 | 26 | - | 90 | 39857 | SIRC15 `1A 00 00 00` / `5A 00 00 00` | Flipper-IRDB x3 (TVs/Sony/Sony_Bravia_K-65XR70M2.ir); Harmony x2195 models (kdl-32bx328, FW-43XD8001) | high |
| HDMI_1 | Sony12 | 26 | - | 90 | 39857 | SIRC `1A 00 00 00` / `5A 00 00 00` | Harmony x3717 models (27-FQ86, 32FQ86E) | medium |
| HDMI_1 | Sony12 | 1 | - | 73 | 39857 | SIRC `01 00 00 00` / `49 00 00 00` | Harmony x66 models (KDF-37H1000, KDL-26S3000) | medium |
| HDMI_2 | Sony15 | 26 | - | 91 | 39857 | SIRC15 `1A 00 00 00` / `5B 00 00 00` | Flipper-IRDB x3 (TVs/Sony/Sony_Bravia_K-65XR70M2.ir); Harmony x2198 models (kdl-32bx328, FW-43XD8001) | high |
| HDMI_2 | Sony12 | 26 | - | 91 | 39857 | SIRC `1A 00 00 00` / `5B 00 00 00` | Harmony x3712 models (27-FQ86, 32FQ86E) | medium |
| HDMI_2 | Sony15 | 151 | - | 66 | 39857 | SIRC15 `97 00 00 00` / `42 00 00 00` | Harmony x66 models (KDF-37H1000, KDL-26S3000) | medium |
| HDMI_3 | Sony15 | 26 | - | 92 | 39857 | SIRC15 `1A 00 00 00` / `5C 00 00 00` | Flipper-IRDB x3 (TVs/Sony/Sony_Bravia_K-65XR70M2.ir); Harmony x1872 models (kdl-32bx328, FW-43XD8001) | high |
| HDMI_3 | Sony12 | 26 | - | 92 | 39857 | SIRC `1A 00 00 00` / `5C 00 00 00` | Harmony x3699 models (27-FQ86, 32FQ86E) | medium |
| HDMI_3 | Sony15 | 119 | - | 101 | 39857 | SIRC15 `77 00 00 00` / `65 00 00 00` | Harmony x55 models (KDL-32XBR4, KDL-40D3000) | medium |
| HDMI_4 | Sony15 | 26 | - | 93 | 39857 | SIRC15 `1A 00 00 00` / `5D 00 00 00` | Flipper-IRDB x3 (TVs/Sony/Sony_Bravia_K-65XR70M2.ir); Harmony x1755 models (kdl-32bx328, FW-43XD8001) | high |
| HDMI_4 | Sony20 | 16 | 40 | 19 | 39857 | SIRC20 `10 05 00 00` / `13 00 00 00` | Harmony x16 models (KDL-32W5720, KDL-32W5730) | medium |

### TCL

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | RCA-38 | 15 | - | 239 | 38029 | RCA `0F 00 00 00` / `F7 00 00 00` | Flipper-IRDB x3 (TVs/TCL/TCL_43S446.ir); Harmony x176 models (32D2900, 32E4900S) | high |
| NETFLIX | NEC1 | 234 | 199 | 82 | 38029 | NECext `EA C7 00 00` / `52 AD 00 00` | Flipper-IRDB x3 (TVs/TCL/TCL_50S423.ir); Harmony x9 models (32S3700, 32S4610R) | high |
| NETFLIX | RCA | 15 | - | 239 | 56015 | raw/none `` / `` | Harmony x6 models (43EP660, 55EP660) | medium |
| YOUTUBE | RCA-38 | 15 | - | 226 | 38029 | RCA `0F 00 00 00` / `47 00 00 00` | Flipper-IRDB x3 (TVs/TCL/TCL_43S446.ir); Harmony x2 models (65C745, L50S4700FS) | high |
| YOUTUBE | NEC1 | 234 | 199 | 86 | 38000 | NECext `EA C7 00 00` / `56 A9 00 00` | Flipper-IRDB x1 (TVs/TCL/TCL_Roku_TV.ir) | low |
| PRIME_VIDEO | NEC1 | 234 | 199 | 75 | 38029 | NECext `EA C7 00 00` / `4B B4 00 00` | Flipper-IRDB x1 (TVs/TCL/TCL_Roku_TV.ir); Harmony x9 models (32S3700, 32S4610R) | high |
| PRIME_VIDEO | RCA-38 | 15 | - | 193 | 38000 | RCA `0F 00 00 00` / `83 00 00 00` | Flipper-IRDB x1 (TVs/TCL/TCL_43S446.ir) | low |
| DISNEY_PLUS | NEC1 | 234 | 199 | 12 | 38000 | NECext `EA C7 00 00` / `0C F3 00 00` | Flipper-IRDB x1 (TVs/TCL/TCL_Roku_TV.ir) | low |
| HULU | NEC1 | 234 | 199 | 77 | 38029 | NECext `EA C7 00 00` / `4D B2 00 00` | Flipper-IRDB x3 (TVs/TCL/TCL_50S423.ir); Harmony x1 models (Roku TV) | high |
| APPLE_TV | NEC1 | 234 | 199 | 119 | 38000 | NECext `EA C7 00 00` / `77 88 00 00` | Flipper-IRDB x1 (TVs/TCL/TCL_Roku_TV.ir) | low |
| VUDU | NEC1 | 234 | 199 | 8 | 38029 | NECext `EA C7 00 00` / `08 F7 00 00` | Harmony x9 models (32S3700, 32S4610R) | medium |
| SLING | NEC1 | 234 | 199 | 6 | 38000 | NECext `EA C7 00 00` / `06 F9 00 00` | Flipper-IRDB x2 (TVs/TCL/TCL_50S423.ir) | medium |
| ESPN | NEC1 | 234 | 199 | 114 | 38000 | NECext `EA C7 00 00` / `72 8D 00 00` | Flipper-IRDB x1 (TVs/TCL/TCL_Roku_TV.ir) | low |
| FREEVIEW | RCA-38 | 15 | - | 234 | 38000 | RCA `0F 00 00 00` / `57 00 00 00` | Flipper-IRDB x1 (TVs/TCL/TCL_65C635K.ir) | low |
| SMART_HUB | RCA-38 | 15 | - | 234 | 38000 | RCA `0F 00 00 00` / `57 00 00 00` | Flipper-IRDB x1 (TVs/TCL/TCL_LED49D2930.ir) | low |
| APPS | RCA-38 | 15 | - | 214 | 38029 | RCA `0F 00 00 00` / `6B 00 00 00` | Harmony x7 models (L55F3500FDS, L55P10FHD) | medium |
| APPS | RCA-38 | 15 | - | 236 | 38000 | RCA `0F 00 00 00` / `37 00 00 00` | Flipper-IRDB x1 (TVs/TCL/TCL_UnknownModel1.ir) | low |
| HOME | NEC1 | 234 | 199 | 3 | 38029 | NECext `EA C7 00 00` / `03 FC 00 00` | Flipper-IRDB x6 (TVs/TCL/TCL_32S327.ir); Harmony x9 models (32S3700, 32S4610R) | high |
| HOME | RCA-38 | 15 | - | 8 | 38029 | RCA `0F 00 00 00` / `10 00 00 00` | Flipper-IRDB x3 (TVs/TCL/TCL_43S446.ir); Harmony x7 models (50S546, 55R646) | high |
| HOME | RCA-38 | 15 | - | 238 | 38029 | RCA `0F 00 00 00` / `77 00 00 00` | Harmony x18 models (32P1S, 40ES565) | medium |
| ASSISTANT | RCA-38 | 15 | - | 92 | 38000 | RCA `0F 00 00 00` / `3A 00 00 00` | Flipper-IRDB x1 (TVs/TCL/TCL_43S446.ir) | low |
| POWER_ON | NEC1 | 234 | 199 | 22 | 38029 | NECext `EA C7 00 00` / `16 E9 00 00` | Harmony x9 models (32S3700, 32S4610R) (Harmony discrete-power models: 9) | medium |
| POWER_OFF | NEC1 | 234 | 199 | 24 | 38029 | NECext `EA C7 00 00` / `18 E7 00 00` | Harmony x9 models (32S3700, 32S4610R) (Harmony discrete-power models: 9) | medium |
| HDMI_1 | NEC1 | 234 | 199 | 33 | 38029 | NECext `EA C7 00 00` / `21 DE 00 00` | Harmony x9 models (32S3700, 32S4610R) | medium |
| HDMI_2 | NEC1 | 234 | 199 | 34 | 38029 | NECext `EA C7 00 00` / `22 DD 00 00` | Harmony x9 models (32S3700, 32S4610R) | medium |
| HDMI_3 | NEC1 | 234 | 199 | 35 | 38029 | NECext `EA C7 00 00` / `23 DC 00 00` | Harmony x9 models (32S3700, 32S4610R) | medium |

### Hisense

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | NEC1 | 4 | 251 | 76 | 38029 | NEC `04 00 00 00` / `4C 00 00 00` | Flipper-IRDB x5 (TVs/Hisense/Hisense_55K3201GUWUS.ir); Harmony x268 models (100QD7N, 100U70N) | high |
| NETFLIX | NEC1 | 0 | 191 | 71 | 38029 | NECext `00 BF 00 00` / `47 B8 00 00` | Flipper-IRDB x2 (TVs/Hisense/Hisense_65K3300UW.ir); Harmony x184 models (32A4HAU, 32K3110W) | high |
| NETFLIX | NEC1 | 0 | 191 | 45 | 38029 | NECext `00 BF 00 00` / `2D D2 00 00` | Flipper-IRDB x2 (TVs/Hisense/Hisense_32A4HAU.ir); Harmony x70 models (100L5F, 100U7KQ) | high |
| YOUTUBE | NEC1 | 0 | 191 | 170 | 38029 | NECext `00 BF 00 00` / `AA 55 00 00` | Flipper-IRDB x5 (TVs/Hisense/Hisense_32A4HAU.ir); Harmony x254 models (100L5F, 100U7KQ) | high |
| YOUTUBE | NEC1 | 4 | 251 | 73 | 38029 | NEC `04 00 00 00` / `49 00 00 00` | Flipper-IRDB x4 (TVs/Hisense/Hisense_55K3201GUWUS.ir); Harmony x248 models (100QD7N, 100U70N) | high |
| YOUTUBE | NEC1 | 4 | 251 | 184 | 38029 | NEC `04 00 00 00` / `B8 00 00 00` | Harmony x74 models (50A6100UW, 55U6) | medium |
| PRIME_VIDEO | NEC1 | 4 | 251 | 71 | 38029 | NEC `04 00 00 00` / `47 00 00 00` | Flipper-IRDB x3 (TVs/Hisense/Hisense_55K3201GUWUS.ir); Harmony x169 models (100QD7N, 100U70N) | high |
| PRIME_VIDEO | NEC1 | 0 | 191 | 136 | 38029 | NECext `00 BF 00 00` / `88 77 00 00` | Harmony x116 models (100L5F, 100U7KQ) | medium |
| PRIME_VIDEO | NEC1 | 4 | 251 | 183 | 38029 | NEC `04 00 00 00` / `B7 00 00 00` | Harmony x49 models (H43M3000, H43N5700) | medium |
| DISNEY_PLUS | NEC1 | 0 | 191 | 106 | 38000 | NECext `00 BF 00 00` / `6A 95 00 00` | Flipper-IRDB x1 (TVs/Hisense/Hisense_32A4HAU.ir) | low |
| DISNEY_PLUS | NEC1 | 4 | 251 | 206 | 38000 | NEC `04 00 00 00` / `CE 00 00 00` | Flipper-IRDB x1 (TVs/Hisense/Hisense_55U6K.ir) | low |
| HULU | NEC1 | 4 | 251 | 92 | 38000 | NEC `04 00 00 00` / `5C 00 00 00` | Flipper-IRDB x1 (TVs/Hisense/Hisense_RokuTV.ir) | low |
| PEACOCK | NEC1 | 4 | 251 | 207 | 38000 | NEC `04 00 00 00` / `CF 00 00 00` | Flipper-IRDB x1 (TVs/Hisense/Hisense_55U6K.ir) | low |
| RAKUTEN_TV | NEC1 | 0 | 191 | 217 | 38029 | NECext `00 BF 00 00` / `D9 26 00 00` | Harmony x70 models (100L5F, 100U7KQ) | medium |
| VUDU | NEC1 | 4 | 251 | 72 | 38029 | NEC `04 00 00 00` / `48 00 00 00` | Flipper-IRDB x2 (TVs/Hisense/Hisense_55K3201GUWUS.ir); Harmony x343 models (100QD7N, 100U70N) | high |
| VUDU | NEC1 | 234 | 199 | 8 | 38029 | NECext `EA C7 00 00` / `08 F7 00 00` | Harmony x7 models (40H4, 40H4C) | medium |
| SLING | NEC1 | 4 | 251 | 69 | 38029 | NEC `04 00 00 00` / `45 00 00 00` | Harmony x93 models (100QD7N, 100U70N) | medium |
| TUBI | NEC1 | 4 | 251 | 205 | 38000 | NEC `04 00 00 00` / `CD 00 00 00` | Flipper-IRDB x1 (TVs/Hisense/Hisense_55U6K.ir) | low |
| FANDANGO | NEC1 | 4 | 251 | 96 | 38029 | NEC `04 00 00 00` / `60 00 00 00` | Harmony x149 models (100QD7N, 100U70N) | medium |
| FREEVIEW | NEC1 | 0 | 191 | 172 | 38029 | NECext `00 BF 00 00` / `AC 53 00 00` | Harmony x38 models (32A4HAU, 32S4) | medium |
| LIVE_TV | NEC1 | 0 | 191 | 27 | 38029 | NECext `00 BF 00 00` / `1B E4 00 00` | Flipper-IRDB x1 (TVs/Hisense/Hisense_65K3300UW.ir); Harmony x130 models (32K3110W, 32N4) | high |
| LIVE_TV | NEC1 | 4 | 251 | 29 | 38029 | NEC `04 00 00 00` / `1D 00 00 00` | Flipper-IRDB x1 (TVs/Hisense/Hisense_55K3201GUWUS.ir); Harmony x19 models (32D77W, 42D77W) | high |
| LIVE_TV | NEC1 | 4 | 251 | 178 | 38029 | NEC `04 00 00 00` / `B2 00 00 00` | Harmony x9 models (43H7608, 50H6E) | medium |
| APPS | NEC1 | 0 | 191 | 95 | 38029 | NECext `00 BF 00 00` / `5F A0 00 00` | Flipper-IRDB x1 (TVs/Hisense/Hisense_65K3300UW.ir); Harmony x226 models (100L5F, 100U7KQ) | high |
| APPS | NEC1 | 4 | 251 | 15 | 38029 | NEC `04 00 00 00` / `0F 00 00 00` | Flipper-IRDB x2 (TVs/Hisense/Hisense_55K3201GUWUS.ir); Harmony x192 models (100QD7N, 100U70N) | high |
| HOME | NEC1 | 0 | 191 | 32 | 38029 | NECext `00 BF 00 00` / `20 DF 00 00` | Flipper-IRDB x5 (TVs/Hisense/Hisense_32A4HAU.ir); Harmony x263 models (100L5F, 100U7KQ) | high |
| HOME | NEC1 | 4 | 251 | 142 | 38029 | NEC `04 00 00 00` / `8E 00 00 00` | Flipper-IRDB x1 (TVs/Hisense/Hisense_U7G.ir); Harmony x233 models (100QD7N, 100U70N) | high |
| HOME | NEC1 | 4 | 251 | 74 | 38029 | NEC `04 00 00 00` / `4A 00 00 00` | Flipper-IRDB x2 (TVs/Hisense/Hisense_55K3201GUWUS.ir); Harmony x30 models (39H5D, 43CU6100) | high |
| ASSISTANT | NEC1 | 4 | 251 | 30 | 38029 | NEC `04 00 00 00` / `1E 00 00 00` | Flipper-IRDB x1 (TVs/Hisense/Hisense_55U6K.ir); Harmony x95 models (100QD7N, 100U70N) | high |
| POWER_ON | NEC1 | 4 | 251 | 113 | 38029 | NEC `04 00 00 00` / `71 00 00 00` | Harmony x343 models (100L5F, 100QD7N) (Harmony discrete-power models: 223) | medium |
| POWER_ON | NEC1 | 4 | 251 | 31 | 38029 | NEC `04 00 00 00` / `1F 00 00 00` | Harmony x47 models (32D77W, 32H5B) (Harmony discrete-power models: 36) | medium |
| POWER_ON | NEC1 | 234 | 199 | 22 | 38029 | NECext `EA C7 00 00` / `16 E9 00 00` | Harmony x7 models (40H4, 40H4C) (Harmony discrete-power models: 7) | medium |
| POWER_OFF | NEC1 | 4 | 251 | 114 | 38029 | NEC `04 00 00 00` / `72 00 00 00` | Harmony x343 models (100L5F, 100QD7N) (Harmony discrete-power models: 223) | medium |
| POWER_OFF | NEC1 | 234 | 199 | 24 | 38029 | NECext `EA C7 00 00` / `18 E7 00 00` | Harmony x7 models (40H4, 40H4C) (Harmony discrete-power models: 7) | medium |
| HDMI_1 | NEC1 | 4 | 251 | 124 | 38029 | NEC `04 00 00 00` / `7C 00 00 00` | Harmony x589 models (100L5F, 100QD7N) | medium |
| HDMI_1 | NEC1 | 234 | 199 | 33 | 38029 | NECext `EA C7 00 00` / `21 DE 00 00` | Harmony x7 models (40H4, 40H4C) | medium |
| HDMI_2 | NEC1 | 4 | 251 | 125 | 38029 | NEC `04 00 00 00` / `7D 00 00 00` | Harmony x589 models (100L5F, 100QD7N) | medium |
| HDMI_2 | NEC1 | 234 | 199 | 34 | 38029 | NECext `EA C7 00 00` / `22 DD 00 00` | Harmony x7 models (40H4, 40H4C) | medium |
| HDMI_3 | NEC1 | 4 | 251 | 126 | 38029 | NEC `04 00 00 00` / `7E 00 00 00` | Harmony x586 models (100L5F, 100QD7N) | medium |
| HDMI_3 | NEC1 | 234 | 199 | 35 | 38029 | NECext `EA C7 00 00` / `23 DC 00 00` | Harmony x7 models (40H4, 40H4C) | medium |
| HDMI_4 | NEC1 | 4 | 251 | 127 | 38029 | NEC `04 00 00 00` / `7F 00 00 00` | Harmony x550 models (100L5F, 100QD7N) | medium |

### Vizio

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | NEC1 | 4 | 251 | 235 | 38029 | NEC `04 00 00 00` / `EB 00 00 00` | Flipper-IRDB x7 (TVs/Vizio/Vizio_M70Q6-J03.ir); Harmony x438 models (M3D550SL, P75Q9-J01) | high |
| PRIME_VIDEO | NEC1 | 4 | 251 | 234 | 38029 | NEC `04 00 00 00` / `EA 00 00 00` | Flipper-IRDB x7 (TVs/Vizio/Vizio_M70Q6-J03.ir); Harmony x363 models (E191VA, M3D550SL) | high |
| DISNEY_PLUS | NEC1 | 4 | 251 | 31 | 38000 | NEC `04 00 00 00` / `1F 00 00 00` | Flipper-IRDB x2 (TVs/Vizio/Vizio_M70Q6-J03.ir) | medium |
| HULU | NEC1 | 4 | 251 | 249 | 38000 | NEC `04 00 00 00` / `F9 00 00 00` | Flipper-IRDB x4 (TVs/Vizio/Vizio_V405-H19.ir) | medium |
| MAX | NEC1 | 4 | 251 | 97 | 38000 | NEC `04 00 00 00` / `61 00 00 00` | Flipper-IRDB x1 (TVs/Vizio/Vizio_V405-H19.ir) | low |
| PEACOCK | NEC1 | 4 | 251 | 81 | 38000 | NEC `04 00 00 00` / `51 00 00 00` | Flipper-IRDB x2 (TVs/Vizio/Vizio_M70Q6-J03.ir) | medium |
| VUDU | NEC1 | 4 | 251 | 236 | 38029 | NEC `04 00 00 00` / `EC 00 00 00` | Flipper-IRDB x5 (TVs/Vizio/Vizio_V405-H19.ir); Harmony x417 models (M3D550SL, P75Q9-J01) | high |
| TUBI | NEC1 | 4 | 251 | 90 | 38000 | NEC `04 00 00 00` / `5A 00 00 00` | Flipper-IRDB x2 (TVs/Vizio/Vizio_M70Q6-J03.ir) | medium |
| PLUTO_TV | NEC1 | 4 | 251 | 96 | 38000 | NEC `04 00 00 00` / `60 00 00 00` | Flipper-IRDB x1 (TVs/Vizio/Vizio_V405-H19.ir) | low |
| HOME | NEC1 | 4 | 251 | 45 | 38000 | NEC `04 00 00 00` / `2D 00 00 00` | Flipper-IRDB x6 (TVs/Vizio/Vizio.ir) | medium |
| ASSISTANT | NEC1 | 4 | 251 | 64 | 38000 | NEC `04 00 00 00` / `40 00 00 00` | Flipper-IRDB x1 (TVs/Vizio/Vizio_M70Q6-J03.ir) | low |
| POWER_ON | NEC1 | 4 | 251 | 42 | 38029 | NEC `04 00 00 00` / `2A 00 00 00` | Harmony x529 models (E191VA, M3D550SL) (Harmony discrete-power models: 416) | medium |
| POWER_OFF | NEC1 | 4 | 251 | 37 | 38029 | NEC `04 00 00 00` / `25 00 00 00` | Harmony x529 models (E191VA, M3D550SL) (Harmony discrete-power models: 416) | medium |
| HDMI_1 | NEC1 | 4 | 251 | 129 | 38029 | NEC `04 00 00 00` / `81 00 00 00` | Flipper-IRDB x1 (TVs/Vizio/Vizio_V405-H19.ir); Harmony x576 models (E191VA, M3D550SL) | high |
| HDMI_2 | NEC1 | 4 | 251 | 130 | 38029 | NEC `04 00 00 00` / `82 00 00 00` | Flipper-IRDB x1 (TVs/Vizio/Vizio_V405-H19.ir); Harmony x576 models (E191VA, M3D550SL) | high |
| HDMI_2 | NEC1 | 4 | 251 | 204 | 38029 | NEC `04 00 00 00` / `CC 00 00 00` | Harmony x14 models (GLV-42, GV-24L) | medium |
| HDMI_3 | NEC1 | 4 | 251 | 131 | 38029 | NEC `04 00 00 00` / `83 00 00 00` | Flipper-IRDB x1 (TVs/Vizio/Vizio_V405-H19.ir); Harmony x499 models (M3D550SL, P75Q9-J01) | high |
| HDMI_3 | NEC1 | 4 | 251 | 233 | 38029 | NEC `04 00 00 00` / `E9 00 00 00` | Harmony x14 models (GLV-42, GV-24L) | medium |
| HDMI_4 | NEC1 | 4 | 251 | 132 | 38029 | NEC `04 00 00 00` / `84 00 00 00` | Harmony x448 models (M3D550SL, P75Q9-J01) | medium |

### Philips

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | RC6 | 0 | - | 118 | 36045 | RC6 `00 00 00 00` / `76 00 00 00` | Flipper-IRDB x5 (TVs/Philips/Philips_50PUT6103_79.ir); Harmony x1102 models (55PFL6902/F7, 28PFL4609) | high |
| NETFLIX | NEC1 | 234 | 199 | 82 | 38029 | NECext `EA C7 00 00` / `52 AD 00 00` | Flipper-IRDB x1 (TVs/Philips/Philips_40PFL6533_F7D.ir); Harmony x1 models (Roku TV) | high |
| NETFLIX | RC6 | 0 | - | 109 | 36045 | RC6 `00 00 00 00` / `6D 00 00 00` | Harmony x8 models (26PFL4907, 26PFL4907/F7) | medium |
| YOUTUBE | RC6 | 0 | - | 121 | 36045 | RC6 `00 00 00 00` / `79 00 00 00` | Flipper-IRDB x2 (TVs/Philips/Philips_5766_Series.ir); Harmony x110 models (55PFL6902/F7, 28PFL4609) | high |
| PRIME_VIDEO | NEC1 | 234 | 199 | 75 | 38029 | NECext `EA C7 00 00` / `4B B4 00 00` | Flipper-IRDB x1 (TVs/Philips/Philips_40PFL6533_F7D.ir); Harmony x1 models (Roku TV) | high |
| PRIME_VIDEO | RC6 | 0 | - | 186 | 36000 | RC6 `00 00 00 00` / `BA 00 00 00` | Flipper-IRDB x2 (TVs/Philips/Philips_TV_48OLED806.ir) | medium |
| DISNEY_PLUS | NEC1 | 234 | 199 | 12 | 38000 | NECext `EA C7 00 00` / `0C F3 00 00` | Flipper-IRDB x1 (TVs/Philips/Philips_40PFL6533_F7D.ir) | low |
| APPLE_TV | NEC1 | 234 | 199 | 119 | 38000 | NECext `EA C7 00 00` / `77 88 00 00` | Flipper-IRDB x1 (TVs/Philips/Philips_40PFL6533_F7D.ir) | low |
| PARAMOUNT_PLUS | RC6 | 0 | - | 179 | 36000 | RC6 `00 00 00 00` / `B3 00 00 00` | Flipper-IRDB x1 (TVs/Philips/Philips_5766_Series.ir) | low |
| RAKUTEN_TV | RC6 | 0 | - | 34 | 36045 | RC6 `00 00 00 00` / `22 00 00 00` | Flipper-IRDB x2 (TVs/Philips/Philips_TV_48OLED806.ir); Harmony x31 models (32PFL4258K, 32PFL4258K/12) | high |
| GOOGLE_PLAY | RC6 | 0 | - | 159 | 36045 | RC6 `00 00 00 00` / `9F 00 00 00` | Harmony x30 models (55OLED803, 55OLED803/12) | medium |
| VUDU | RC6 | 0 | - | 119 | 36045 | RC6 `00 00 00 00` / `77 00 00 00` | Harmony x145 models (55PFL6902/F7, 28PFL4609) | medium |
| VUDU | RC6 | 0 | - | 112 | 36045 | RC6 `00 00 00 00` / `70 00 00 00` | Harmony x8 models (26PFL4907, 26PFL4907/F7) | medium |
| TUBI | RC6 | 0 | - | 180 | 36000 | RC6 `00 00 00 00` / `B4 00 00 00` | Flipper-IRDB x1 (TVs/Philips/Philips_5766_Series.ir) | low |
| SMART_HUB | RC6 | 0 | - | 190 | 36000 | RC6 `00 00 00 00` / `BE 00 00 00` | Flipper-IRDB x2 (TVs/Philips/Philips_32PFL4208T.ir) | medium |
| HOME | RC6 | 0 | - | 84 | 36045 | RC6 `00 00 00 00` / `54 00 00 00` | Flipper-IRDB x8 (TVs/Philips/PhilipsTV.ir); Harmony x2588 models (55PFL6902/F7, 19PFL3507H) | high |
| HOME | RC5 | 0 | - | 82 | 36045 | RC5X `00 00 00 00` / `12 00 00 00` | Harmony x32 models (50PFL3708, 24PFL4508) | medium |
| HOME | RC6 | 0 | - | 82 | 36045 | RC6 `00 00 00 00` / `52 00 00 00` | Harmony x8 models (32PFL5708, 32PFL5708/F7) | medium |
| POWER_ON | RC5 | 0 | - | 63 | 36045 | RC5 `00 00 00 00` / `3F 00 00 00` | Harmony x1481 models (14HT3154, 14HT3154/01) (Harmony discrete-power models: 413) | medium |
| POWER_ON | RC6 | 0 | - | 1 | 36045 | RC6 `00 00 00 00` / `01 00 00 00` | Harmony x39 models (25PT7106/12R, 28PT7106/12) (Harmony discrete-power models: 39) | medium |
| POWER_ON | RC5 | 0 | - | 32 | 36045 | RC5 `00 00 00 00` / `20 00 00 00` | Harmony x29 models (14PT-1542/00, 14PT1363) (Harmony discrete-power models: 28) | medium |
| POWER_OFF | RC5 | 0 | - | 61 | 36045 | RC5 `00 00 00 00` / `3D 00 00 00` | Harmony x1483 models (14HT3154, 14HT3154/01) (Harmony discrete-power models: 415) | medium |
| POWER_OFF | RC6 | 0 | - | 61 | 36045 | RC6 `00 00 00 00` / `3D 00 00 00` | Harmony x35 models (28PT7128/12, 29PT-8641/12) (Harmony discrete-power models: 17) | medium |
| POWER_OFF | RCA-38 | 11 | - | 88 | 37010 | RCA `0D 00 00 00` / `1A 00 00 00` | Harmony x5 models (BDH5011, BDS-4221) (Harmony discrete-power models: 4) | medium |
| HDMI_1 | RC5 | 3 | - | 4 | 36045 | RC5 `03 00 00 00` / `04 00 00 00` | Harmony x1897 models (19PFL-5422D, 19PFL3205H) | medium |
| HDMI_1 | RC5 | 3 | - | 57 | 36045 | RC5 `03 00 00 00` / `39 00 00 00` | Harmony x779 models (19PFL3403D, 19PFL3403D/10) | medium |
| HDMI_1 | RC5 | 3 | - | 6 | 36045 | RC5 `03 00 00 00` / `06 00 00 00` | Harmony x142 models (43PUS6412, 43PUS6412/12) | medium |
| HDMI_2 | RC5 | 0 | - | 57 | 36045 | RC5 `00 00 00 00` / `39 00 00 00` | Harmony x1822 models (19PFL-5422D, 19PFL3205H) | medium |
| HDMI_2 | RC5 | 3 | - | 123 | 36045 | RC5X `03 00 00 00` / `3B 00 00 00` | Harmony x766 models (19PFL3403D, 19PFL3403D/10) | medium |
| HDMI_2 | RC5 | 3 | - | 4 | 36045 | RC5 `03 00 00 00` / `04 00 00 00` | Harmony x142 models (43PUS6412, 43PUS6412/12) | medium |
| HDMI_3 | RC5 | 3 | - | 56 | 36045 | RC5 `03 00 00 00` / `38 00 00 00` | Harmony x1599 models (19PFL3205H, 19PFL3205H/12) | medium |
| HDMI_3 | RC5 | 3 | - | 6 | 36045 | RC5 `03 00 00 00` / `06 00 00 00` | Harmony x608 models (19PFL3403D, 19PFL3403D/10) | medium |
| HDMI_3 | RC5 | 3 | - | 8 | 36045 | RC5 `03 00 00 00` / `08 00 00 00` | Harmony x142 models (43PUS6412, 43PUS6412/12) | medium |
| HDMI_4 | RC5 | 3 | - | 57 | 36045 | RC5 `03 00 00 00` / `39 00 00 00` | Harmony x809 models (32PFH5500, 32PFH5500/88) | medium |
| HDMI_4 | RC5 | 3 | - | 7 | 36045 | RC5 `03 00 00 00` / `07 00 00 00` | Harmony x196 models (40PFK6550, 40PFK6550/12) | medium |
| HDMI_4 | RC5 | 3 | - | 8 | 36045 | RC5 `03 00 00 00` / `08 00 00 00` | Harmony x21 models (43PUS6703, 43PUS6703/12) | medium |

### Panasonic

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | Panasonic | 128 | 9 | 242 | 36361 | Kaseikyo `89 02 20 03` / `20 03 00 00` | Flipper-IRDB x6 (TVs/Panasonic/N2QAYB001109_full.ir); Harmony x1544 models (BackTestDevice, TC L47ET5); irdb | high |
| NETFLIX | RC5 | 17 | - | 39 | 36045 | RC5 `11 00 00 00` / `27 00 00 00` | Harmony x22 models (TX-40CX400B, TX-40CX400E) | medium |
| NETFLIX | NECx2 | 62 | 62 | 213 | 38000 | Samsung32 `3E 00 00 00` / `D5 00 00 00` | Flipper-IRDB x1 (TVs/Panasonic/Panasonic_TH-43HS550K.ir) | low |
| YOUTUBE | Panasonic | 128 | 9 | 236 | 36361 | Kaseikyo `89 02 20 03` / `C0 02 00 00` | Flipper-IRDB x1 (TVs/Panasonic/Panasonic_58JX800_Series.ir); Harmony x6 models (TX-49JXW944, TX-55JZW984) | high |
| PRIME_VIDEO | Panasonic | 128 | 9 | 237 | 36361 | Kaseikyo `89 02 20 03` / `D0 02 00 00` | Flipper-IRDB x1 (TVs/Panasonic/Panasonic_58JX800_Series.ir); Harmony x6 models (TX-49JXW944, TX-55JZW984) | high |
| RAKUTEN_TV | Panasonic | 128 | 9 | 238 | 36361 | Kaseikyo `89 02 20 03` / `E0 02 00 00` | Flipper-IRDB x1 (TVs/Panasonic/Panasonic_58JX800_Series.ir); Harmony x6 models (TX-49JXW944, TX-55JZW984) | high |
| FREEVIEW | Panasonic | 128 | 9 | 246 | 37000 | Kaseikyo `89 02 20 03` / `60 03 00 00` | Flipper-IRDB x2 (TVs/Panasonic/Panasonic_58JX800_Series.ir) | medium |
| APPS | Panasonic | 128 | 9 | 143 | 36361 | Kaseikyo `89 02 20 02` / `F0 00 00 00` | Flipper-IRDB x5 (TVs/Panasonic/N2QAYB001109_full.ir); Harmony x1609 models (BackTestDevice, TC L47ET5); irdb | high |
| APPS | Panasonic | 128 | 4 | 182 | 37000 | Kaseikyo `84 02 20 02` / `60 03 00 00` | Flipper-IRDB x3 (TVs/Panasonic/Panasonic_58JX800_Series.ir) | medium |
| HOME | Panasonic | 128 | 9 | 149 | 36361 | Kaseikyo `89 02 20 02` / `50 01 00 00` | Flipper-IRDB x6 (TVs/Panasonic/N2QAYB001109_full.ir); Harmony x1522 models (BackTestDevice, TC L47ET5) | high |
| POWER_ON | Panasonic | 128 | 0 | 62 | 36361 | Kaseikyo `80 02 20 00` / `E0 03 00 00` | Harmony x6629 models (TH-P50U50A, 20SX11CE); irdb (Harmony discrete-power models: 3396) | high |
| POWER_OFF | Panasonic | 128 | 0 | 63 | 36361 | Kaseikyo `80 02 20 00` / `F0 03 00 00` | Harmony x6629 models (TH-P50U50A, 20SX11CE); irdb (Harmony discrete-power models: 3396) | high |
| HDMI_1 | Panasonic | 128 | 4 | 176 | 36361 | Kaseikyo `84 02 20 02` / `00 03 00 00` | Harmony x3904 models (TH-P50U50A, 20SX11CE) | medium |
| HDMI_2 | Panasonic | 128 | 4 | 177 | 36361 | Kaseikyo `84 02 20 02` / `10 03 00 00` | Harmony x3884 models (TH-P50U50A, 20SX11CE) | medium |
| HDMI_3 | Panasonic | 128 | 4 | 178 | 36361 | Kaseikyo `84 02 20 02` / `20 03 00 00` | Harmony x3519 models (TH-P50U50A, 20SX11CE) | medium |
| HDMI_4 | Panasonic | 128 | 4 | 179 | 36361 | Kaseikyo `84 02 20 02` / `30 03 00 00` | Harmony x1665 models (TC L47ET5, TC-32DS600C) | medium |

### Sharp

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | NEC1 | 4 | 251 | 76 | 38029 | NEC `04 00 00 00` / `4C 00 00 00` | Flipper-IRDB x1 (TVs/Sharp/Sharp_Roku_TV.ir); Harmony x89 models (43K325UW, 43K5500UW) | high |
| NETFLIX | Sharp | 17 | - | 29 | 37010 | raw/none `` / `` | Harmony x128 models (4T-C70BK2UD, LC-32LE653U) | medium |
| NETFLIX | NEC1 | 0 | 127 | 110 | 38029 | NECext `00 7F 00 00` / `6E 91 00 00` | Harmony x46 models (32BC5K, 40AJ2K) | medium |
| YOUTUBE | NEC1 | 4 | 251 | 73 | 38029 | NEC `04 00 00 00` / `49 00 00 00` | Harmony x87 models (43K325UW, 43K5500UW) | medium |
| YOUTUBE | NEC1 | 0 | 127 | 106 | 38029 | NECext `00 7F 00 00` / `6A 95 00 00` | Harmony x46 models (32BC5K, 40AJ2K) | medium |
| YOUTUBE | NEC1 | 0 | 127 | 5 | 38029 | NECext `00 7F 00 00` / `05 FA 00 00` | Harmony x6 models (LC-24CHE4000E, LC-24CHF4012) | medium |
| PRIME_VIDEO | NEC1 | 4 | 251 | 71 | 38029 | NEC `04 00 00 00` / `47 00 00 00` | Harmony x64 models (43K325UW, 55K324UWG) | medium |
| PRIME_VIDEO | NEC1 | 234 | 199 | 75 | 38029 | NECext `EA C7 00 00` / `4B B4 00 00` | Harmony x6 models (4K Roku TV, LC-43LB371C) | medium |
| HULU | NEC1 | 4 | 251 | 92 | 38000 | NEC `04 00 00 00` / `5C 00 00 00` | Flipper-IRDB x1 (TVs/Sharp/Sharp_Roku_TV.ir) | low |
| VUDU | NEC1 | 4 | 251 | 72 | 38029 | NEC `04 00 00 00` / `48 00 00 00` | Harmony x84 models (43K325UW, 43K5500UW) | medium |
| VUDU | NEC1 | 234 | 199 | 8 | 38029 | NECext `EA C7 00 00` / `08 F7 00 00` | Harmony x6 models (4K Roku TV, LC-43LB371C) | medium |
| SLING | NEC1 | 4 | 251 | 69 | 38000 | NEC `04 00 00 00` / `45 00 00 00` | Flipper-IRDB x1 (TVs/Sharp/Sharp_Roku_TV.ir) | low |
| FANDANGO | NEC1 | 4 | 251 | 96 | 38029 | NEC `04 00 00 00` / `60 00 00 00` | Harmony x21 models (43K5500UW, 50A6107UW) | medium |
| LIVE_TV | NEC1 | 4 | 251 | 178 | 38029 | NEC `04 00 00 00` / `B2 00 00 00` | Harmony x48 models (43K325UW, 55K324UWG) | medium |
| LIVE_TV | NEC1 | 4 | 251 | 29 | 38029 | NEC `04 00 00 00` / `1D 00 00 00` | Harmony x20 models (LC-40N5000U, LC-43N6100U) | medium |
| APPS | NEC1 | 4 | 251 | 15 | 38029 | NEC `04 00 00 00` / `0F 00 00 00` | Harmony x80 models (43K325UW, 43K5500UW) | medium |
| APPS | Sharp | 17 | - | 107 | 37010 | raw/none `` / `` | Harmony x52 models (LC-40LE832U, LC-42LE540U) | medium |
| HOME | NEC1 | 4 | 251 | 74 | 38029 | NEC `04 00 00 00` / `4A 00 00 00` | Harmony x73 models (43K325UW, 55K324UWG) | medium |
| HOME | Sharp | 17 | - | 187 | 37010 | raw/none `` / `` | Harmony x53 models (LC-40LE835X, LC-46LE840X) | medium |
| HOME | NEC1 | 4 | 251 | 142 | 38029 | NEC `04 00 00 00` / `8E 00 00 00` | Harmony x18 models (43K5500UW, 50A6107UW) | medium |
| POWER_ON | Sharp | 17 | - | 74 | 37010 | raw/none `` / `` | Harmony x2169 models (10A3UB, 10GM100) (Harmony discrete-power models: 394) | medium |
| POWER_ON | NEC1 | 234 | 199 | 22 | 38029 | NECext `EA C7 00 00` / `16 E9 00 00` | Harmony x6 models (4K Roku TV, LC-43LB371C) (Harmony discrete-power models: 6) | medium |
| POWER_OFF | Sharp | 17 | - | 75 | 37010 | raw/none `` / `` | Harmony x2177 models (10A3UB, 10GM100) (Harmony discrete-power models: 402) | medium |
| POWER_OFF | NEC1 | 234 | 199 | 24 | 38029 | NECext `EA C7 00 00` / `18 E7 00 00` | Harmony x6 models (4K Roku TV, LC-43LB371C) (Harmony discrete-power models: 6) | medium |
| HDMI_1 | NEC1 | 4 | 251 | 124 | 38029 | NEC `04 00 00 00` / `7C 00 00 00` | Harmony x93 models (43K325UW, 43K5500UW) | medium |
| HDMI_1 | Sharp | 17 | - | 245 | 37010 | raw/none `` / `` | Harmony x9 models (LC-32D654E, LC-32D65E) | medium |
| HDMI_1 | Sharp | 1 | - | 53 | 37010 | raw/none `` / `` | Harmony x8 models (LC-32LB261U, LC-32LB370U) | medium |
| HDMI_2 | NEC1 | 4 | 251 | 125 | 38029 | NEC `04 00 00 00` / `7D 00 00 00` | Harmony x93 models (43K325UW, 43K5500UW) | medium |
| HDMI_2 | Sharp | 17 | - | 248 | 37010 | raw/none `` / `` | Harmony x9 models (LC-32D654E, LC-32D65E) | medium |
| HDMI_2 | Sharp | 1 | - | 54 | 37010 | raw/none `` / `` | Harmony x8 models (LC-32LB261U, LC-32LB370U) | medium |
| HDMI_3 | NEC1 | 4 | 251 | 126 | 38029 | NEC `04 00 00 00` / `7E 00 00 00` | Harmony x91 models (43K325UW, 43K5500UW) | medium |
| HDMI_3 | Sharp | 17 | - | 149 | 37010 | raw/none `` / `` | Harmony x9 models (LC-32D654E, LC-32D65E) | medium |
| HDMI_3 | NEC1 | 0 | 127 | 100 | 38029 | NECext `00 7F 00 00` / `64 9B 00 00` | Harmony x7 models (32BC5K, 40BL2EA) | medium |
| HDMI_4 | NEC1 | 4 | 251 | 127 | 38029 | NEC `04 00 00 00` / `7F 00 00 00` | Harmony x63 models (43K325UW, 55K324UWG) | medium |

### Toshiba

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | NEC1 | 2 | 125 | 95 | 38029 | NECext `02 7D 00 00` / `5F A0 00 00` | Flipper-IRDB x1 (TVs/Toshiba/Toshiba_50C350LC.ir); Harmony x7 models (32LF221U19, 43LF421U19) | high |
| NETFLIX | RC5 | 1 | - | 39 | 36045 | RC5 `01 00 00 00` / `27 00 00 00` | Flipper-IRDB x1 (TVs/Toshiba/Toshiba_Ct-8563.ir); Harmony x2 models (32LA3B63DG, 65UA2063DG) | high |
| NETFLIX | NEC1 | 64 | 190 | 42 | 38029 | NECext `40 BE 00 00` / `2A D5 00 00` | Harmony x139 models (24SL415U, 24W3863DB) | medium |
| YOUTUBE | RC5 | 1 | - | 41 | 36045 | RC5 `01 00 00 00` / `29 00 00 00` | Flipper-IRDB x1 (TVs/Toshiba/Toshiba_Ct-8563.ir); Harmony x2 models (32LA3B63DG, 65UA2063DG) | high |
| YOUTUBE | NEC1 | 64 | 190 | 134 | 38029 | NECext `40 BE 00 00` / `86 79 00 00` | Harmony x36 models (24W3863DB, 32D3753db) | medium |
| PRIME_VIDEO | NEC1 | 2 | 125 | 161 | 38029 | NECext `02 7D 00 00` / `A1 5E 00 00` | Flipper-IRDB x1 (TVs/Toshiba/Toshiba_50C350LC.ir); Harmony x7 models (32LF221U19, 43LF421U19) | high |
| PRIME_VIDEO | RC5 | 1 | - | 62 | 36000 | RC5 `01 00 00 00` / `3E 00 00 00` | Flipper-IRDB x1 (TVs/Toshiba/Toshiba_Ct-8563.ir) | low |
| MAX | NEC1 | 2 | 125 | 162 | 38029 | NECext `02 7D 00 00` / `A2 5D 00 00` | Harmony x7 models (32LF221U19, 43LF421U19) | medium |
| RAKUTEN_TV | NEC1 | 64 | 191 | 206 | 38029 | NEC `40 00 00 00` / `CE 00 00 00` | Harmony x30 models (24W3863DB, 32L3733DG) | medium |
| GOOGLE_PLAY | NEC1 | 64 | 191 | 215 | 38029 | NEC `40 00 00 00` / `D7 00 00 00` | Harmony x6 models (40L4750, 55U7750A) | medium |
| GOOGLE_PLAY | RC5 | 1 | - | 44 | 36000 | RC5 `01 00 00 00` / `2C 00 00 00` | Flipper-IRDB x1 (TVs/Toshiba/Toshiba_Ct-8563.ir) | low |
| FREEVIEW | NEC1 | 64 | 190 | 135 | 38029 | NECext `40 BE 00 00` / `87 78 00 00` | Harmony x48 models (32D3753db, 32L3733DG) | medium |
| APPS | NEC1 | 64 | 190 | 41 | 38029 | NECext `40 BE 00 00` / `29 D6 00 00` | Harmony x5 models (42L6200U, 47L6200U) | medium |
| APPS | NEC1 | 2 | 125 | 162 | 38000 | NECext `02 7D 00 00` / `A2 5D 00 00` | Flipper-IRDB x1 (TVs/Toshiba/Toshiba_50C350LC.ir) | low |
| HOME | NEC1 | 64 | 190 | 52 | 38029 | NECext `40 BE 00 00` / `34 CB 00 00` | Harmony x70 models (24W3863DB, 32L3733DG) | medium |
| HOME | NEC1 | 64 | 191 | 64 | 38029 | NEC `40 00 00 00` / `40 00 00 00` | Harmony x23 models (26-HL66, 32AV300C) | medium |
| HOME | NEC1 | 2 | 125 | 159 | 38000 | NECext `02 7D 00 00` / `9F 60 00 00` | Flipper-IRDB x2 (TVs/Toshiba/Toshiba_50C350LC.ir) | medium |
| ASSISTANT | NEC1 | 2 | 125 | 160 | 38000 | NECext `02 7D 00 00` / `A0 5F 00 00` | Flipper-IRDB x1 (TVs/Toshiba/Toshiba_50C350LC.ir) | low |
| POWER_ON | NEC1 | 64 | 191 | 126 | 38029 | NEC `40 00 00 00` / `7E 00 00 00` | Harmony x2435 models (13A21, 13A21C); irdb (Harmony discrete-power models: 337) | high |
| POWER_OFF | NEC1 | 64 | 191 | 127 | 38029 | NEC `40 00 00 00` / `7F 00 00 00` | Harmony x2435 models (13A21, 13A21C); irdb (Harmony discrete-power models: 337) | high |
| HDMI_1 | NEC1 | 64 | 191 | 56 | 38029 | NEC `40 00 00 00` / `38 00 00 00` | Harmony x811 models (142X3030DG, 15V330DG) | medium |
| HDMI_1 | NEC1 | 64 | 191 | 35 | 38029 | NEC `40 00 00 00` / `23 00 00 00` | Harmony x99 models (19C100U, 19L4200U1) | medium |
| HDMI_1 | NEC1 | 64 | 191 | 34 | 38029 | NEC `40 00 00 00` / `22 00 00 00` | Harmony x31 models (19SL410U, 32L220U) | medium |
| HDMI_2 | NEC1 | 64 | 191 | 57 | 38029 | NEC `40 00 00 00` / `39 00 00 00` | Harmony x811 models (142X3030DG, 15V330DG) | medium |
| HDMI_2 | NEC1 | 64 | 191 | 36 | 38029 | NEC `40 00 00 00` / `24 00 00 00` | Harmony x99 models (19C100U, 19L4200U1) | medium |
| HDMI_2 | NEC1 | 64 | 191 | 35 | 38029 | NEC `40 00 00 00` / `23 00 00 00` | Harmony x31 models (19SL410U, 32L220U) | medium |
| HDMI_3 | NEC1 | 64 | 191 | 58 | 38029 | NEC `40 00 00 00` / `3A 00 00 00` | Harmony x753 models (142X3030DG, 15V330DG) | medium |
| HDMI_3 | NEC1 | 64 | 191 | 37 | 38029 | NEC `40 00 00 00` / `25 00 00 00` | Harmony x118 models (19C100U, 19L4200U) | medium |
| HDMI_3 | NEC1 | 64 | 191 | 36 | 38029 | NEC `40 00 00 00` / `24 00 00 00` | Harmony x29 models (32L220U, 32L220U19) | medium |
| HDMI_4 | NEC1 | 64 | 191 | 59 | 38029 | NEC `40 00 00 00` / `3B 00 00 00` | Harmony x362 models (19AV605, 19AV605PG) | medium |
| HDMI_4 | NEC1 | 64 | 191 | 57 | 38029 | NEC `40 00 00 00` / `39 00 00 00` | Harmony x83 models (19C100U, 19L4200U1) | medium |

### Skyworth

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | NECx2 | 14 | 14 | 213 | 38029 | Samsung32 `0E 00 00 00` / `D5 00 00 00` | Harmony x5 models (32E36, 40E360) | medium |
| GOOGLE_PLAY | NECx2 | 14 | 14 | 194 | 38029 | Samsung32 `0E 00 00 00` / `C2 00 00 00` | Harmony x5 models (32E36, 40E360) | medium |
| HOME | NECx2 | 14 | 14 | 120 | 38029 | Samsung32 `0E 00 00 00` / `78 00 00 00` | Harmony x10 models (32E36, 40E360) | medium |

### Haier

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | RC5 | 1 | - | 39 | 36045 | RC5 `01 00 00 00` / `27 00 00 00` | Harmony x5 models (LDF50V500S, LEH24V100D) | medium |
| YOUTUBE | RC5 | 1 | - | 41 | 36045 | RC5 `01 00 00 00` / `29 00 00 00` | Harmony x5 models (LDF50V500S, LEH24V100D) | medium |
| HOME | NEC1 | 4 | 251 | 146 | 38029 | NEC `04 00 00 00` / `92 00 00 00` | Harmony x47 models (32D2000, 32D3000) | medium |
| POWER_ON | Sony12 | 1 | - | 46 | 39857 | SIRC `01 00 00 00` / `2E 00 00 00` | Harmony x5 models (HL19D2, HL24XD2) (Harmony discrete-power models: 3) | medium |
| POWER_OFF | Sony12 | 1 | - | 47 | 39857 | SIRC `01 00 00 00` / `2F 00 00 00` | Harmony x5 models (HL19D2, HL24XD2) (Harmony discrete-power models: 3) | medium |
| HDMI_2 | NEC1 | 4 | 251 | 204 | 38029 | NEC `04 00 00 00` / `CC 00 00 00` | Harmony x23 models (15-HL25S, 20-AL25S) | medium |
| HDMI_3 | NEC1 | 4 | 251 | 233 | 38029 | NEC `04 00 00 00` / `E9 00 00 00` | Harmony x21 models (15-HL25S, 20-AL25S) | medium |

### JVC

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | RC5 | 1 | - | 39 | 36045 | RC5 `01 00 00 00` / `27 00 00 00` | Harmony x17 models (LT-32C650, LT-32C780) | medium |
| NETFLIX | RC5 | 2 | - | 39 | 36045 | RC5 `02 00 00 00` / `27 00 00 00` | Harmony x8 models (LT-32V55LFA, LT-32VF52J) | medium |
| NETFLIX | NEC1 | 64 | 191 | 88 | 38029 | NEC `40 00 00 00` / `58 00 00 00` | Harmony x7 models (LT-40N5105A, LT-40N5115A) | medium |
| YOUTUBE | RC5 | 2 | - | 59 | 36045 | RC5 `02 00 00 00` / `3B 00 00 00` | Harmony x8 models (LT-32V55LFA, LT-32VF52J) | medium |
| YOUTUBE | NEC1 | 64 | 191 | 85 | 38029 | NEC `40 00 00 00` / `55 00 00 00` | Harmony x7 models (LT-40N5105A, LT-40N5115A) | medium |
| YOUTUBE | RC5 | 1 | - | 41 | 36045 | RC5 `01 00 00 00` / `29 00 00 00` | Harmony x6 models (LT-39C740, LT-40C860) | medium |
| HOME | NECx2 | 14 | 14 | 120 | 38029 | Samsung32 `0E 00 00 00` / `78 00 00 00` | Flipper-IRDB x1 (TVs/JVC/JVC_LT-49HW97U.ir); Harmony x1 models (LT-55HW97U) | high |
| HOME | NEC1 | 64 | 191 | 218 | 38029 | NEC `40 00 00 00` / `DA 00 00 00` | Harmony x6 models (LT-55N6105A, LT-55N7105A) | medium |

### Insignia

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | NEC1 | 2 | 125 | 95 | 38029 | NECext `02 7D 00 00` / `5F A0 00 00` | Harmony x13 models (NS-24DF310CA19, NS-24DF310NA19) | medium |
| NETFLIX | NEC1 | 234 | 199 | 82 | 38029 | NECext `EA C7 00 00` / `52 AD 00 00` | Harmony x6 models (4K Roku TV, NS-32DR420CA16) | medium |
| PRIME_VIDEO | NEC1 | 2 | 125 | 161 | 38029 | NECext `02 7D 00 00` / `A1 5E 00 00` | Harmony x13 models (NS-24DF310CA19, NS-24DF310NA19) | medium |
| PRIME_VIDEO | NEC1 | 234 | 199 | 75 | 38029 | NECext `EA C7 00 00` / `4B B4 00 00` | Harmony x6 models (4K Roku TV, NS-32DR420CA16) | medium |
| MAX | NEC1 | 2 | 125 | 162 | 38029 | NECext `02 7D 00 00` / `A2 5D 00 00` | Harmony x13 models (NS-24DF310CA19, NS-24DF310NA19) | medium |
| VUDU | NEC1 | 234 | 199 | 8 | 38029 | NECext `EA C7 00 00` / `08 F7 00 00` | Harmony x6 models (4K Roku TV, NS-32DR420CA16) | medium |
| HOME | NEC1 | 134 | 5 | 185 | 38029 | NECext `86 05 00 00` / `B9 46 00 00` | Harmony x95 models (NS 39D400NA14, NS-19D220NA16) | medium |
| HOME | NEC1 | 64 | 191 | 88 | 38029 | NEC `40 00 00 00` / `58 00 00 00` | Harmony x13 models (NS-24DF310CA19, NS-24DF310NA19) | medium |
| HOME | NEC1 | 234 | 199 | 3 | 38029 | NECext `EA C7 00 00` / `03 FC 00 00` | Harmony x6 models (4K Roku TV, NS-32DR420CA16) | medium |
| POWER_ON | NEC1 | 134 | 5 | 97 | 38029 | NECext `86 05 00 00` / `61 9E 00 00` | Harmony x62 models (NS-19D220NA16, NS-19D220NA16-A) (Harmony discrete-power models: 30) | medium |
| POWER_ON | NEC1 | 64 | 191 | 126 | 38029 | NEC `40 00 00 00` / `7E 00 00 00` | Harmony x13 models (NS-24DF310CA19, NS-24DF310NA19) (Harmony discrete-power models: 13) | medium |
| POWER_ON | NEC1 | 234 | 199 | 22 | 38029 | NECext `EA C7 00 00` / `16 E9 00 00` | Harmony x6 models (4K Roku TV, NS-32DR420CA16) (Harmony discrete-power models: 6) | medium |
| POWER_OFF | NEC1 | 134 | 5 | 96 | 38029 | NECext `86 05 00 00` / `60 9F 00 00` | Harmony x62 models (NS-19D220NA16, NS-19D220NA16-A) (Harmony discrete-power models: 30) | medium |
| POWER_OFF | NEC1 | 64 | 191 | 127 | 38029 | NEC `40 00 00 00` / `7F 00 00 00` | Harmony x13 models (NS-24DF310CA19, NS-24DF310NA19) (Harmony discrete-power models: 13) | medium |
| POWER_OFF | NEC1 | 234 | 199 | 24 | 38029 | NECext `EA C7 00 00` / `18 E7 00 00` | Harmony x6 models (4K Roku TV, NS-32DR420CA16) (Harmony discrete-power models: 6) | medium |
| HDMI_1 | NEC1 | 134 | 5 | 162 | 38029 | NECext `86 05 00 00` / `A2 5D 00 00` | Harmony x68 models (NS-19D220NA16, NS-19D220NA16-A) | medium |
| HDMI_1 | NEC1 | 64 | 191 | 34 | 38029 | NEC `40 00 00 00` / `22 00 00 00` | Harmony x13 models (NS-24DF310CA19, NS-24DF310NA19) | medium |
| HDMI_1 | NEC1 | 234 | 199 | 33 | 38029 | NECext `EA C7 00 00` / `21 DE 00 00` | Harmony x6 models (4K Roku TV, NS-32DR420CA16) | medium |
| HDMI_2 | NEC1 | 134 | 5 | 163 | 38029 | NECext `86 05 00 00` / `A3 5C 00 00` | Harmony x68 models (NS-19D220NA16, NS-19D220NA16-A) | medium |
| HDMI_2 | NEC1 | 64 | 191 | 35 | 38029 | NEC `40 00 00 00` / `23 00 00 00` | Harmony x13 models (NS-24DF310CA19, NS-24DF310NA19) | medium |
| HDMI_2 | NEC1 | 234 | 199 | 34 | 38029 | NECext `EA C7 00 00` / `22 DD 00 00` | Harmony x6 models (4K Roku TV, NS-32DR420CA16) | medium |
| HDMI_3 | NEC1 | 134 | 5 | 164 | 38029 | NECext `86 05 00 00` / `A4 5B 00 00` | Harmony x67 models (NS-19D220NA16, NS-19D220NA16-A) | medium |
| HDMI_3 | NEC1 | 64 | 191 | 36 | 38029 | NEC `40 00 00 00` / `24 00 00 00` | Harmony x13 models (NS-24DF310CA19, NS-24DF310NA19) | medium |
| HDMI_3 | NEC1 | 234 | 199 | 35 | 38029 | NECext `EA C7 00 00` / `23 DC 00 00` | Harmony x6 models (4K Roku TV, NS-32DR420CA16) | medium |

### Roku

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | NEC1 | 234 | 199 | 82 | 38029 | NECext `EA C7 00 00` / `52 AD 00 00` | Flipper-IRDB x2 (Streaming_Devices/Roku/TCL_Roku_Remote.ir); Harmony x12 models (4K Roku TV, 5100) | high |
| NETFLIX | NEC1 | 234 | 194 | 75 | 38029 | NECext `EA C2 00 00` / `4B B4 00 00` | Flipper-IRDB x1 (Streaming_Devices/Roku/Roku2_channels.ir); Harmony x21 models (HD-XR, LT) | high |
| YOUTUBE | NEC1 | 234 | 194 | 66 | 38029 | NECext `EA C2 00 00` / `42 BD 00 00` | Flipper-IRDB x1 (Streaming_Devices/Roku/Roku2_channels.ir); Harmony x8 models (Roku 1, Roku 2) | high |
| PRIME_VIDEO | NEC1 | 234 | 194 | 16 | 38029 | NECext `EA C2 00 00` / `10 EF 00 00` | Flipper-IRDB x1 (Streaming_Devices/Roku/Roku2_channels.ir); Harmony x19 models (LT, Premiere+) | high |
| PRIME_VIDEO | NEC1 | 234 | 199 | 75 | 38029 | NECext `EA C7 00 00` / `4B B4 00 00` | Harmony x12 models (4K Roku TV, 5100) | medium |
| DISNEY_PLUS | NEC1 | 234 | 199 | 12 | 38000 | NECext `EA C7 00 00` / `0C F3 00 00` | Flipper-IRDB x1 (Streaming_Devices/Roku/TCL_Roku_Remote.ir) | low |
| DISNEY_PLUS | NEC1 | 234 | 194 | 17 | 38000 | NECext `EA C2 00 00` / `11 EE 00 00` | Flipper-IRDB x1 (Streaming_Devices/Roku/Roku2_channels.ir) | low |
| HULU | NEC1 | 234 | 194 | 77 | 38029 | NECext `EA C2 00 00` / `4D B2 00 00` | Flipper-IRDB x1 (Streaming_Devices/Roku/Roku2_channels.ir); Harmony x18 models (LT, Premiere+) | high |
| HULU | NEC1 | 234 | 199 | 77 | 38000 | NECext `EA C7 00 00` / `4D B2 00 00` | Flipper-IRDB x2 (Streaming_Devices/Roku/TCL_Roku_Remote.ir) | medium |
| MAX | NEC1 | 234 | 194 | 78 | 38029 | NECext `EA C2 00 00` / `4E B1 00 00` | Flipper-IRDB x1 (Streaming_Devices/Roku/Roku2_channels.ir); Harmony x17 models (LT, Premiere+) | high |
| MAX | NEC1 | 234 | 194 | 19 | 38000 | NECext `EA C2 00 00` / `13 EC 00 00` | Flipper-IRDB x1 (Streaming_Devices/Roku/Roku2_channels.ir) | low |
| APPLE_TV | NEC1 | 234 | 199 | 119 | 38000 | NECext `EA C7 00 00` / `77 88 00 00` | Flipper-IRDB x1 (Streaming_Devices/Roku/TCL_Roku_Remote.ir) | low |
| APPLE_TV | NEC1 | 234 | 194 | 22 | 38000 | NECext `EA C2 00 00` / `16 E9 00 00` | Flipper-IRDB x1 (Streaming_Devices/Roku/Roku2_channels.ir) | low |
| PARAMOUNT_PLUS | NEC1 | 234 | 194 | 106 | 38000 | NECext `EA C2 00 00` / `6A 95 00 00` | Flipper-IRDB x1 (Streaming_Devices/Roku/Roku2_channels.ir) | low |
| GOOGLE_PLAY | NEC1 | 234 | 194 | 65 | 38029 | NECext `EA C2 00 00` / `41 BE 00 00` | Harmony x9 models (Roku 1, Roku 2) (folded from repeat-frame capture) | low |
| VUDU | NEC1 | 234 | 199 | 8 | 38029 | NECext `EA C7 00 00` / `08 F7 00 00` | Harmony x12 models (4K Roku TV, 5100) | medium |
| VUDU | NEC1 | 234 | 194 | 15 | 38000 | NECext `EA C2 00 00` / `0F F0 00 00` | Flipper-IRDB x1 (Streaming_Devices/Roku/Roku2_channels.ir) | low |
| VUDU | NEC1 | 234 | 194 | 112 | 38029 | NECext `EA C2 00 00` / `70 8F 00 00` | Harmony x9 models (LT, Premiere+) (folded from repeat-frame capture) | low |
| SLING | NEC1 | 234 | 194 | 39 | 38029 | NECext `EA C2 00 00` / `27 D8 00 00` | Flipper-IRDB x1 (Streaming_Devices/Roku/Roku2_channels.ir); Harmony x17 models (LT, Premiere+) | high |
| SPOTIFY | NEC1 | 234 | 194 | 81 | 38029 | NECext `EA C2 00 00` / `51 AE 00 00` | Flipper-IRDB x1 (Streaming_Devices/Roku/Roku2_channels.ir); Harmony x8 models (Roku 1, Roku 2) | high |
| ESPN | NEC1 | 234 | 194 | 124 | 38000 | NECext `EA C2 00 00` / `7C 83 00 00` | Flipper-IRDB x1 (Streaming_Devices/Roku/Roku2_channels.ir) | low |
| ESPN | NEC1 | 234 | 199 | 114 | 38000 | NECext `EA C7 00 00` / `72 8D 00 00` | Flipper-IRDB x1 (Streaming_Devices/Roku/TCL_Roku_TV.ir) | low |
| SHOWTIME | NEC1 | 234 | 194 | 79 | 38029 | NECext `EA C2 00 00` / `4F B0 00 00` | Harmony x17 models (LT, Premiere+) | medium |
| LIVE_TV | NEC1 | 234 | 194 | 28 | 38000 | NECext `EA C2 00 00` / `1C E3 00 00` | Flipper-IRDB x1 (Streaming_Devices/Roku/Roku2_channels.ir) | low |
| HOME | NEC1 | 234 | 199 | 3 | 38029 | NECext `EA C7 00 00` / `03 FC 00 00` | Flipper-IRDB x4 (Streaming_Devices/Roku/Roku3.ir); Harmony x12 models (4K Roku TV, 5100) | high |
| HOME | NEC1 | 234 | 194 | 3 | 38029 | NECext `EA C2 00 00` / `03 FC 00 00` | Flipper-IRDB x2 (Streaming_Devices/Roku/Roku2.ir); Harmony x25 models (HD, HD-XR) | high |
| HOME | NEC1 | 190 | 239 | 0 | 37683 | NECext `BE EF 00 00` / `00 FF 00 00` | Flipper-IRDB x1 (Streaming_Devices/Roku/Roku_4k.ir); Harmony x3 models (Digital Video Player, NETFLIX) | high |
| POWER_ON | NEC1 | 234 | 199 | 22 | 38029 | NECext `EA C7 00 00` / `16 E9 00 00` | Harmony x12 models (4K Roku TV, 5100) (Harmony discrete-power models: 12) | medium |
| POWER_OFF | NEC1 | 234 | 199 | 24 | 38029 | NECext `EA C7 00 00` / `18 E7 00 00` | Harmony x12 models (4K Roku TV, 5100) (Harmony discrete-power models: 12) | medium |
| HDMI_1 | NEC1 | 234 | 199 | 33 | 38029 | NECext `EA C7 00 00` / `21 DE 00 00` | Harmony x12 models (4K Roku TV, 5100) | medium |
| HDMI_2 | NEC1 | 234 | 199 | 34 | 38029 | NECext `EA C7 00 00` / `22 DD 00 00` | Harmony x12 models (4K Roku TV, 5100) | medium |
| HDMI_3 | NEC1 | 234 | 199 | 35 | 38029 | NECext `EA C7 00 00` / `23 DC 00 00` | Harmony x12 models (4K Roku TV, 5100) | medium |

### Amazon

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | NEC1 | 2 | 125 | 95 | 38029 | NECext `02 7D 00 00` / `5F A0 00 00` | Flipper-IRDB x1 (TVs/Amazon/FireTV_Omni_Series_4K.ir); Harmony x8 models (B08P3QB66R, Element Fire TV) | high |
| PRIME_VIDEO | NEC1 | 2 | 125 | 161 | 38029 | NECext `02 7D 00 00` / `A1 5E 00 00` | Flipper-IRDB x1 (TVs/Amazon/FireTV_Omni_Series_4K.ir); Harmony x5 models (B08P3QB66R, Insignia Fire TV) | high |
| DISNEY_PLUS | NEC1 | 2 | 125 | 162 | 38000 | NECext `02 7D 00 00` / `A2 5D 00 00` | Flipper-IRDB x1 (TVs/Amazon/FireTV_Omni_Series_4K.ir) | low |
| HULU | NEC1 | 2 | 125 | 165 | 38000 | NECext `02 7D 00 00` / `A5 5A 00 00` | Flipper-IRDB x1 (TVs/Amazon/FireTV_Omni_Series_4K.ir) | low |
| MAX | NEC1 | 2 | 125 | 162 | 38029 | NECext `02 7D 00 00` / `A2 5D 00 00` | Harmony x5 models (B08P3QB66R, Insignia Fire TV) | medium |
| HOME | NEC1 | 64 | 191 | 88 | 38029 | NEC `40 00 00 00` / `58 00 00 00` | Harmony x5 models (B08P3QB66R, Insignia Fire TV) | medium |
| ASSISTANT | NEC1 | 2 | 125 | 160 | 38000 | NECext `02 7D 00 00` / `A0 5F 00 00` | Flipper-IRDB x1 (TVs/Amazon/FireTV_Omni_Series_4K.ir) | low |
| POWER_ON | NEC1 | 64 | 191 | 126 | 38029 | NEC `40 00 00 00` / `7E 00 00 00` | Harmony x5 models (B08P3QB66R, Insignia Fire TV) (Harmony discrete-power models: 5) | medium |
| POWER_OFF | NEC1 | 64 | 191 | 127 | 38029 | NEC `40 00 00 00` / `7F 00 00 00` | Harmony x5 models (B08P3QB66R, Insignia Fire TV) (Harmony discrete-power models: 5) | medium |
| HDMI_1 | NEC1 | 64 | 191 | 34 | 38029 | NEC `40 00 00 00` / `22 00 00 00` | Harmony x5 models (B08P3QB66R, Insignia Fire TV) | medium |
| HDMI_2 | NEC1 | 64 | 191 | 35 | 38029 | NEC `40 00 00 00` / `23 00 00 00` | Harmony x5 models (B08P3QB66R, Insignia Fire TV) | medium |
| HDMI_3 | NEC1 | 64 | 191 | 36 | 38029 | NEC `40 00 00 00` / `24 00 00 00` | Harmony x5 models (B08P3QB66R, Insignia Fire TV) | medium |

### Hitachi

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | NEC1 | 80 | 175 | 88 | 38029 | NEC `50 00 00 00` / `58 00 00 00` | Flipper-IRDB x1 (TVs/Hitachi/Hitachi_CLE-1031.ir); Harmony x7 models (32FHDSM6, 32HDSM8) | high |
| NETFLIX | RC5 | 3 | - | 39 | 36000 | RC5 `03 00 00 00` / `27 00 00 00` | Flipper-IRDB x3 (TVs/Hitachi/Hitachi_43140.ir) | medium |
| NETFLIX | RC5 | 1 | - | 39 | 36045 | RC5 `01 00 00 00` / `27 00 00 00` | Harmony x18 models (32HBT46U, 42HYT42U) | medium |
| YOUTUBE | NEC1 | 80 | 175 | 85 | 38029 | NEC `50 00 00 00` / `55 00 00 00` | Flipper-IRDB x1 (TVs/Hitachi/Hitachi_CLE-1031.ir); Harmony x7 models (32FHDSM6, 32HDSM8) | high |
| YOUTUBE | RC5 | 3 | - | 41 | 36000 | RC5 `03 00 00 00` / `29 00 00 00` | Flipper-IRDB x2 (TVs/Hitachi/Hitachi_43140.ir) | medium |
| YOUTUBE | RC5 | 1 | - | 41 | 36045 | RC5 `01 00 00 00` / `29 00 00 00` | Harmony x12 models (32HBT46U, 42HYT42U) | medium |
| PRIME_VIDEO | RC5 | 3 | - | 62 | 36000 | RC5 `03 00 00 00` / `3E 00 00 00` | Flipper-IRDB x2 (TVs/Hitachi/Hitachi_43140.ir) | medium |
| FREEVIEW | RC5 | 1 | - | 26 | 36045 | RC5 `01 00 00 00` / `1A 00 00 00` | Harmony x6 models (43HB6T72U, 43HK15T74U) | medium |
| SMART_HUB | NEC1 | 80 | 175 | 174 | 38029 | NEC `50 00 00 00` / `AE 00 00 00` | Harmony x9 models (UZ507000, UZ557000) | medium |
| HOME | NEC1 | 80 | 175 | 126 | 38029 | NEC `50 00 00 00` / `7E 00 00 00` | Flipper-IRDB x1 (TVs/Hitachi/Hitachi_LE46H508.ir); Harmony x34 models (40A3, 40C301) | high |
| HOME | RC5 | 3 | - | 48 | 36000 | RC5 `03 00 00 00` / `30 00 00 00` | Flipper-IRDB x3 (TVs/Hitachi/Hitachi_43140.ir) | medium |
| POWER_ON | NEC1 | 80 | 173 | 1 | 38029 | NECext `50 AD 00 00` / `01 FE 00 00` | Harmony x5 models (20CX20B501, 42HDS59) (Harmony discrete-power models: 3) | medium |
| POWER_OFF | NEC1 | 80 | 173 | 2 | 38029 | NECext `50 AD 00 00` / `02 FD 00 00` | Harmony x5 models (20CX20B501, 42HDS59) (Harmony discrete-power models: 3) | medium |
| HDMI_1 | NEC1 | 80 | 175 | 60 | 38029 | NEC `50 00 00 00` / `3C 00 00 00` | Harmony x105 models (32LD-9800TA, 32LD8800TA) | medium |
| HDMI_1 | NEC1 | 80 | 175 | 61 | 38029 | NEC `50 00 00 00` / `3D 00 00 00` | Harmony x29 models (40A3, 40C301) | medium |
| HDMI_1 | NEC1 | 80 | 175 | 118 | 38029 | NEC `50 00 00 00` / `76 00 00 00` | Harmony x6 models (49C32, 49C61) | medium |
| HDMI_2 | NEC1 | 80 | 175 | 40 | 38029 | NEC `50 00 00 00` / `28 00 00 00` | Harmony x146 models (26LD-8000TA2, 26LD-9000TA) | medium |
| HDMI_2 | NEC1 | 80 | 175 | 32 | 38029 | NEC `50 00 00 00` / `20 00 00 00` | Harmony x31 models (40A3, 40C301) | medium |
| HDMI_2 | NEC1 | 86 | 169 | 40 | 38029 | NEC `56 00 00 00` / `28 00 00 00` | Harmony x6 models (UM-A700, UT37-MX08CB) | medium |
| HDMI_3 | NEC1 | 80 | 175 | 39 | 38029 | NEC `50 00 00 00` / `27 00 00 00` | Harmony x71 models (32LD-9800TA, 32LD8800TA) | medium |
| HDMI_3 | NEC1 | 80 | 175 | 38 | 38029 | NEC `50 00 00 00` / `26 00 00 00` | Harmony x21 models (40A3, 40C301) | medium |
| HDMI_3 | NEC1 | 80 | 175 | 33 | 38029 | NEC `50 00 00 00` / `21 00 00 00` | Harmony x6 models (49C32, 49C61) | medium |

### Grundig

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | RC5 | 0 | - | 46 | 38029 | RC5 `00 00 00 00` / `2E 00 00 00` | Flipper-IRDB x2 (TVs/Grundig/Grundig_2.ir (raw, decoded)); Harmony x72 models (32 GFB 6621, 32 VLE 6522 BL) | high |
| YOUTUBE | RC5 | 0 | - | 40 | 36000 | RC5 `00 00 00 00` / `28 00 00 00` | Flipper-IRDB x1 (TVs/Grundig/Grundig_AndroidTV.ir (raw, decoded)) | low |
| PRIME_VIDEO | RC5 | 0 | - | 47 | 36000 | RC5 `00 00 00 00` / `2F 00 00 00` | Flipper-IRDB x1 (TVs/Grundig/Grundig_AndroidTV.ir (raw, decoded)) | low |
| DISNEY_PLUS | RC5 | 0 | - | 58 | 36000 | RC5 `00 00 00 00` / `3A 00 00 00` | Flipper-IRDB x1 (TVs/Grundig/Grundig_AndroidTV.ir (raw, decoded)) | low |
| GOOGLE_PLAY | RC5 | 0 | - | 45 | 36000 | RC5 `00 00 00 00` / `2D 00 00 00` | Flipper-IRDB x1 (TVs/Grundig/Grundig_AndroidTV.ir (raw, decoded)) | low |
| SPOTIFY | RC5 | 0 | - | 59 | 36000 | RC5 `00 00 00 00` / `3B 00 00 00` | Flipper-IRDB x1 (TVs/Grundig/Grundig_AndroidTV.ir (raw, decoded)) | low |
| APPS | RC5 | 0 | - | 15 | 36000 | RC5 `00 00 00 00` / `0F 00 00 00` | Flipper-IRDB x1 (TVs/Grundig/Grundig_AndroidTV.ir (raw, decoded)) | low |

### Telefunken

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | RC5 | 1 | - | 39 | 36045 | RC5 `01 00 00 00` / `27 00 00 00` | Flipper-IRDB x2 (TVs/Telefunken/Telefunken_D40F294R4CW.ir); Harmony x97 models (50WU401A, B32F545B) | high |
| YOUTUBE | RC5 | 1 | - | 41 | 36045 | RC5 `01 00 00 00` / `29 00 00 00` | Flipper-IRDB x2 (TVs/Telefunken/Telefunken_D40F294R4CW.ir); Harmony x92 models (50WF401A, 50WU401A) | high |
| YOUTUBE | RC5 | 1 | - | 59 | 36045 | RC5 `01 00 00 00` / `3B 00 00 00` | Harmony x21 models (D32H125N2, D32H125N3C) | medium |
| PRIME_VIDEO | RC5 | 1 | - | 62 | 36000 | RC5 `01 00 00 00` / `3E 00 00 00` | Flipper-IRDB x1 (TVs/Telefunken/Telefunken_d32f660x5cwi.ir) | low |
| RAKUTEN_TV | RC5 | 1 | - | 29 | 36000 | RC5 `01 00 00 00` / `1D 00 00 00` | Flipper-IRDB x1 (TVs/Telefunken/Telefunken_d32f660x5cwi.ir) | low |
| SMART_HUB | RC5 | 1 | - | 46 | 36000 | RC5 `01 00 00 00` / `2E 00 00 00` | Flipper-IRDB x1 (TVs/Telefunken/Telefunken_L65F249i3C.ir) | low |

### Medion

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | RC5 | 1 | - | 39 | 36045 | RC5 `01 00 00 00` / `27 00 00 00` | Flipper-IRDB x1 (TVs/Medion/Medion.ir); Harmony x86 models (MD 31034, MD 31109) | high |
| YOUTUBE | RC5 | 1 | - | 59 | 36045 | RC5 `01 00 00 00` / `3B 00 00 00` | Harmony x13 models (MD 21360, MD 21366) | medium |
| YOUTUBE | RC5 | 1 | - | 41 | 36000 | RC5 `01 00 00 00` / `29 00 00 00` | Flipper-IRDB x1 (TVs/Medion/Medion.ir) | low |
| PRIME_VIDEO | RC5 | 1 | - | 62 | 36045 | RC5 `01 00 00 00` / `3E 00 00 00` | Flipper-IRDB x1 (TVs/Medion/Medion.ir); Harmony x8 models (MD 31402, MD 31505) | high |
| GOOGLE_PLAY | RC5 | 1 | - | 44 | 36000 | RC5 `01 00 00 00` / `2C 00 00 00` | Flipper-IRDB x1 (TVs/Medion/Medion.ir) | low |
| ASSISTANT | RC5 | 1 | - | 61 | 36000 | RC5 `01 00 00 00` / `3D 00 00 00` | Flipper-IRDB x1 (TVs/Medion/Medion.ir) | low |

### Westinghouse

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | NEC1 | 2 | 125 | 95 | 38029 | NECext `02 7D 00 00` / `5F A0 00 00` | Harmony x31 models (WA43UFA1001, WA43UFT1001) | medium |
| NETFLIX | Sony12 | 1 | - | 49 | 39857 | SIRC `01 00 00 00` / `31 00 00 00` | Harmony x19 models (WD24HB2600, WD32FB2530) | medium |
| YOUTUBE | Sony12 | 1 | - | 48 | 39857 | SIRC `01 00 00 00` / `30 00 00 00` | Harmony x18 models (WD24HB2600, WD32FB2530) | medium |
| YOUTUBE | NEC1 | 2 | 125 | 93 | 38029 | NECext `02 7D 00 00` / `5D A2 00 00` | Harmony x12 models (WD40FBE1001, WD40FBR101) | medium |
| PRIME_VIDEO | NEC1 | 2 | 125 | 94 | 38029 | NECext `02 7D 00 00` / `5E A1 00 00` | Harmony x15 models (WA43UFA1001, WA43UFT1001) | medium |
| VUDU | Sony12 | 1 | - | 36 | 39857 | SIRC `01 00 00 00` / `24 00 00 00` | Harmony x8 models (WD24HB2600, WD50UC4300) | medium |
| VUDU | NEC1 | 2 | 125 | 92 | 38029 | NECext `02 7D 00 00` / `5C A3 00 00` | Harmony x7 models (WD40FT2108, WD50FBE1001) | medium |
| HOME | NEC1 | 2 | 125 | 82 | 38029 | NECext `02 7D 00 00` / `52 AD 00 00` | Harmony x15 models (WA43UFA1001, WA43UFT1001) | medium |
| POWER_ON | NEC1 | 2 | 125 | 151 | 38029 | NECext `02 7D 00 00` / `97 68 00 00` | Harmony x15 models (WA43UFA1001, WA43UFT1001) (Harmony discrete-power models: 12) | medium |
| POWER_OFF | NEC1 | 2 | 125 | 17 | 38029 | NECext `02 7D 00 00` / `11 EE 00 00` | Harmony x15 models (WA43UFA1001, WA43UFT1001) (Harmony discrete-power models: 12) | medium |
| HDMI_1 | Sony12 | 1 | - | 66 | 39857 | SIRC `01 00 00 00` / `42 00 00 00` | Harmony x42 models (DW46F1Y1, EW32S5UW) | medium |
| HDMI_1 | NEC1 | 2 | 125 | 152 | 38029 | NECext `02 7D 00 00` / `98 67 00 00` | Harmony x15 models (WA43UFA1001, WA43UFT1001) | medium |
| HDMI_1 | Sony12 | 26 | - | 90 | 39857 | SIRC `1A 00 00 00` / `5A 00 00 00` | Harmony x8 models (LCD-W4207, LTV-27W6HD) | medium |
| HDMI_2 | Sony12 | 1 | - | 68 | 39857 | SIRC `01 00 00 00` / `44 00 00 00` | Harmony x42 models (DW46F1Y1, EW32S5UW) | medium |
| HDMI_2 | NEC1 | 2 | 125 | 153 | 38029 | NECext `02 7D 00 00` / `99 66 00 00` | Harmony x15 models (WA43UFA1001, WA43UFT1001) | medium |
| HDMI_2 | Sony12 | 26 | - | 91 | 39857 | SIRC `1A 00 00 00` / `5B 00 00 00` | Harmony x8 models (LCD-W4207, LTV-27W6HD) | medium |
| HDMI_3 | NEC1 | 2 | 125 | 154 | 38029 | NECext `02 7D 00 00` / `9A 65 00 00` | Harmony x15 models (WA43UFA1001, WA43UFT1001) | medium |
| HDMI_3 | Sony12 | 26 | - | 92 | 39857 | SIRC `1A 00 00 00` / `5C 00 00 00` | Harmony x8 models (LCD-W4207, LTV-27W6HD) | medium |
| HDMI_4 | NEC1 | 2 | 125 | 155 | 38029 | NECext `02 7D 00 00` / `9B 64 00 00` | Harmony x15 models (WA43UFA1001, WA43UFT1001) | medium |

### Element

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | NEC1 | 2 | 125 | 95 | 38029 | NECext `02 7D 00 00` / `5F A0 00 00` | Flipper-IRDB x1 (TVs/Element/Element_FullRemote.ir); Harmony x35 models (E1AA32N, E2SW3918) | high |
| YOUTUBE | NEC1 | 2 | 125 | 93 | 38029 | NECext `02 7D 00 00` / `5D A2 00 00` | Flipper-IRDB x1 (TVs/Element/Element_FullRemote.ir); Harmony x25 models (E1AA32N, E2SW3918) | high |
| PRIME_VIDEO | NEC1 | 2 | 125 | 94 | 38029 | NECext `02 7D 00 00` / `5E A1 00 00` | Harmony x9 models (E4STA5017, EL4KAMZ4317) | medium |
| VUDU | NEC1 | 2 | 125 | 92 | 38029 | NECext `02 7D 00 00` / `5C A3 00 00` | Harmony x25 models (E1AA32N, E2SW3918) | medium |
| HOME | NEC1 | 2 | 125 | 82 | 38029 | NECext `02 7D 00 00` / `52 AD 00 00` | Harmony x9 models (E4STA5017, EL4KAMZ4317) | medium |
| POWER_ON | NEC1 | 2 | 125 | 151 | 38029 | NECext `02 7D 00 00` / `97 68 00 00` | Harmony x9 models (E4STA5017, EL4KAMZ4317) (Harmony discrete-power models: 9) | medium |
| POWER_OFF | NEC1 | 2 | 125 | 17 | 38029 | NECext `02 7D 00 00` / `11 EE 00 00` | Harmony x9 models (E4STA5017, EL4KAMZ4317) (Harmony discrete-power models: 9) | medium |
| HDMI_1 | NEC1 | 2 | 125 | 152 | 38029 | NECext `02 7D 00 00` / `98 67 00 00` | Harmony x9 models (E4STA5017, EL4KAMZ4317) | medium |
| HDMI_2 | NEC1 | 2 | 125 | 153 | 38029 | NECext `02 7D 00 00` / `99 66 00 00` | Harmony x9 models (E4STA5017, EL4KAMZ4317) | medium |
| HDMI_3 | NEC1 | 2 | 125 | 154 | 38029 | NECext `02 7D 00 00` / `9A 65 00 00` | Harmony x9 models (E4STA5017, EL4KAMZ4317) | medium |
| HDMI_4 | NEC1 | 2 | 125 | 155 | 38029 | NECext `02 7D 00 00` / `9B 64 00 00` | Harmony x9 models (E4STA5017, EL4KAMZ4317) | medium |

### Onn

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | NEC1 | 234 | 199 | 82 | 38029 | NECext `EA C7 00 00` / `52 AD 00 00` | Flipper-IRDB x1 (TVs/Onn/Onn_Roku_TV.ir); Harmony x2 models (4K Roku TV, Roku TV) | high |
| YOUTUBE | NEC1 | 234 | 199 | 86 | 38000 | NECext `EA C7 00 00` / `56 A9 00 00` | Flipper-IRDB x1 (TVs/Onn/Onn_Roku_TV.ir) | low |
| YOUTUBE | NEC1 | 136 | 119 | 100 | 38000 | NEC `88 00 00 00` / `64 00 00 00` | Flipper-IRDB x1 (Streaming_Devices/onn/onn_4K_Pro.ir) | low |
| PRIME_VIDEO | NEC1 | 234 | 199 | 75 | 38029 | NECext `EA C7 00 00` / `4B B4 00 00` | Flipper-IRDB x1 (TVs/Onn/Onn_Roku_TV.ir); Harmony x2 models (4K Roku TV, Roku TV) | high |
| DISNEY_PLUS | NEC1 | 136 | 119 | 103 | 38000 | NEC `88 00 00 00` / `67 00 00 00` | Flipper-IRDB x1 (Streaming_Devices/onn/onn_4K_Pro.ir) | low |
| DISNEY_PLUS | NEC1 | 234 | 199 | 12 | 38000 | NECext `EA C7 00 00` / `0C F3 00 00` | Flipper-IRDB x1 (TVs/Onn/Onn_Roku_TV.ir) | low |
| HULU | NEC1 | 234 | 199 | 77 | 38000 | NECext `EA C7 00 00` / `4D B2 00 00` | Flipper-IRDB x1 (TVs/Onn/Onn_Roku_TV.ir) | low |
| APPLE_TV | NEC1 | 234 | 199 | 119 | 38000 | NECext `EA C7 00 00` / `77 88 00 00` | Flipper-IRDB x1 (TVs/Onn/Onn_Roku_TV.ir) | low |
| PARAMOUNT_PLUS | NEC1 | 136 | 119 | 104 | 38000 | NEC `88 00 00 00` / `68 00 00 00` | Flipper-IRDB x1 (Streaming_Devices/onn/onn_4K_Pro.ir) | low |
| VUDU | NEC1 | 234 | 199 | 8 | 38029 | NECext `EA C7 00 00` / `08 F7 00 00` | Flipper-IRDB x1 (TVs/Onn/Onn_Roku_TV.ir); Harmony x2 models (4K Roku TV, Roku TV) | high |
| SLING | NEC1 | 234 | 199 | 6 | 38000 | NECext `EA C7 00 00` / `06 F9 00 00` | Flipper-IRDB x1 (TVs/Onn/Onn_Roku_TV.ir) | low |
| ESPN | NEC1 | 234 | 199 | 114 | 38000 | NECext `EA C7 00 00` / `72 8D 00 00` | Flipper-IRDB x1 (TVs/Onn/Onn_Roku_TV.ir) | low |
| ASSISTANT | NEC1 | 136 | 119 | 70 | 38000 | NEC `88 00 00 00` / `46 00 00 00` | Flipper-IRDB x1 (Streaming_Devices/onn/onn_4K_Pro.ir) | low |

### RCA

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | NEC1 | 234 | 199 | 82 | 38029 | NECext `EA C7 00 00` / `52 AD 00 00` | Flipper-IRDB x2 (TVs/RCA/RCA_24_Roku.ir); Harmony x2 models (4K Roku TV, Roku TV) | high |
| NETFLIX | NEC1 | 32 | 223 | 213 | 38029 | NEC `20 00 00 00` / `D5 00 00 00` | Harmony x12 models (RHOS651SM, RNSMU4336) | medium |
| NETFLIX | NEC1 | 4 | 251 | 76 | 38029 | NEC `04 00 00 00` / `4C 00 00 00` | Harmony x7 models (RLDED3279A-SM, RLDED4079A-SM) | medium |
| DISNEY_PLUS | NEC1 | 234 | 199 | 12 | 38000 | NECext `EA C7 00 00` / `0C F3 00 00` | Flipper-IRDB x1 (TVs/RCA/RCA_24_Roku.ir) | low |
| APPLE_TV | NEC1 | 234 | 199 | 119 | 38000 | NECext `EA C7 00 00` / `77 88 00 00` | Flipper-IRDB x1 (TVs/RCA/RCA_24_Roku.ir) | low |
| GOOGLE_PLAY | NEC1 | 234 | 199 | 84 | 38000 | NECext `EA C7 00 00` / `54 AB 00 00` | Flipper-IRDB x1 (TVs/RCA/RCA_RokuTV_RTR4061-B-CA.ir) | low |
| HOME | NEC1 | 234 | 199 | 3 | 38029 | NECext `EA C7 00 00` / `03 FC 00 00` | Flipper-IRDB x2 (TVs/RCA/RCA_24_Roku.ir); Harmony x2 models (4K Roku TV, Roku TV) | high |
| HOME | NEC1 | 32 | 223 | 208 | 38029 | NEC `20 00 00 00` / `D0 00 00 00` | Harmony x12 models (RHOS651SM, RNSMU4336) | medium |
| POWER_ON | RCA | 15 | - | 58 | 56015 | raw/none `` / `` | Harmony x1292 models (13GP211A, 13GP711) (Harmony discrete-power models: 316) | medium |
| POWER_OFF | RCA | 15 | - | 59 | 56015 | raw/none `` / `` | Harmony x1292 models (13GP211A, 13GP711) (Harmony discrete-power models: 316) | medium |
| HDMI_1 | NEC1 | 160 | 95 | 82 | 38029 | NEC `A0 00 00 00` / `52 00 00 00` | Harmony x13 models (RLDED4016A-H, RLED6090) | medium |
| HDMI_2 | NEC1 | 160 | 95 | 87 | 38029 | NEC `A0 00 00 00` / `57 00 00 00` | Harmony x13 models (RLDED4016A-H, RLED6090) | medium |
| HDMI_3 | NEC1 | 160 | 95 | 4 | 38029 | NEC `A0 00 00 00` / `04 00 00 00` | Harmony x13 models (RLDED4016A-H, RLED6090) | medium |
| HDMI_4 | NEC1 | 160 | 95 | 88 | 38029 | NEC `A0 00 00 00` / `58 00 00 00` | Harmony x10 models (RLDED4016A-H, RT4038) | medium |

### Sanyo

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | NEC1 | 234 | 199 | 82 | 38029 | NECext `EA C7 00 00` / `52 AD 00 00` | Flipper-IRDB x1 (TVs/Sanyo/Sanyo_FW40R49FC.ir); Harmony x2 models (4K Roku TV, Roku TV) | high |
| NETFLIX | NEC1 | 56 | 199 | 97 | 38029 | NEC `38 00 00 00` / `61 00 00 00` | Harmony x9 models (FW43C46F, FW50C36F) | medium |
| YOUTUBE | NEC1 | 56 | 199 | 99 | 38029 | NEC `38 00 00 00` / `63 00 00 00` | Harmony x9 models (FW43C46F, FW50C36F) | medium |
| DISNEY_PLUS | NEC1 | 234 | 199 | 12 | 38000 | NECext `EA C7 00 00` / `0C F3 00 00` | Flipper-IRDB x1 (TVs/Sanyo/Sanyo_FW40R49FC.ir) | low |
| HOME | NEC1 | 234 | 199 | 3 | 38029 | NECext `EA C7 00 00` / `03 FC 00 00` | Flipper-IRDB x1 (TVs/Sanyo/Sanyo_FW40R49FC.ir); Harmony x2 models (4K Roku TV, Roku TV) | high |

### Magnavox

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | RC5 | 0 | - | 123 | 36045 | RC5X `00 00 00 00` / `3B 00 00 00` | Harmony x38 models (22MV402X, 22MV402X/F7) | medium |
| YOUTUBE | RC5 | 0 | - | 124 | 36045 | RC5X `00 00 00 00` / `3C 00 00 00` | Harmony x24 models (32MV304X, 32MV304X/F7) | medium |
| VUDU | RC5 | 0 | - | 118 | 36045 | RC5X `00 00 00 00` / `36 00 00 00` | Harmony x38 models (22MV402X, 22MV402X/F7) | medium |
| HOME | RC5 | 0 | - | 82 | 36045 | RC5X `00 00 00 00` / `12 00 00 00` | Harmony x38 models (22MV402X, 22MV402X/F7) | medium |

### Loewe

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| HOME | RC5 | 0 | - | 49 | 36045 | RC5 `00 00 00 00` / `31 00 00 00` | Harmony x15 models (Art 50, Art 60) | medium |
| POWER_ON | RC5 | 0 | - | 22 | 36045 | RC5 `00 00 00 00` / `16 00 00 00` | Harmony x12 models (ART 40 UHD, ART 42 SL Full HD+ 100 DR+) (Harmony discrete-power models: 11) | medium |
| POWER_OFF | RC5 | 0 | - | 25 | 36045 | RC5 `00 00 00 00` / `19 00 00 00` | Harmony x12 models (ART 40 UHD, ART 42 SL Full HD+ 100 DR+) (Harmony discrete-power models: 11) | medium |
| HDMI_1 | RC5 | 0 | - | 119 | 36045 | RC5X `00 00 00 00` / `37 00 00 00` | Harmony x29 models (ART 47 SL, Art 40 3D) | medium |
| HDMI_2 | RC5 | 0 | - | 121 | 36045 | RC5X `00 00 00 00` / `39 00 00 00` | Harmony x29 models (ART 47 SL, Art 40 3D) | medium |
| HDMI_3 | RC5 | 0 | - | 122 | 36045 | RC5X `00 00 00 00` / `3A 00 00 00` | Harmony x29 models (ART 47 SL, Art 40 3D) | medium |
| HDMI_4 | RC5 | 0 | - | 123 | 36045 | RC5X `00 00 00 00` / `3B 00 00 00` | Harmony x13 models (ART 40 UHD, ART 55 UHD) | medium |

### Changhong

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | NEC1 | 64 | 191 | 88 | 38029 | NEC `40 00 00 00` / `58 00 00 00` | Harmony x5 models (LED39D2200, LED49D2200) | medium |
| YOUTUBE | NEC1 | 64 | 191 | 85 | 38029 | NEC `40 00 00 00` / `55 00 00 00` | Harmony x5 models (LED39D2200, LED49D2200) | medium |
| HOME | NEC1 | 64 | 191 | 95 | 38029 | NEC `40 00 00 00` / `5F 00 00 00` | Harmony x5 models (LED32YC1600UA, LED40YC1700UA) | medium |

### Kogan

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | NEC1 | 64 | 191 | 88 | 38029 | NEC `40 00 00 00` / `58 00 00 00` | Flipper-IRDB x1 (TVs/Kogan/Kogan_KALED50XU9210STB.ir); Harmony x27 models (KALED32AH7100STA, KALED32RH9210STA) | high |
| NETFLIX | NEC1 | 64 | 191 | 42 | 38029 | NEC `40 00 00 00` / `2A 00 00 00` | Harmony x10 models (KALED32AH7000SZA, KALED40AF7010SZA) | medium |
| YOUTUBE | NEC1 | 64 | 191 | 85 | 38029 | NEC `40 00 00 00` / `55 00 00 00` | Flipper-IRDB x1 (TVs/Kogan/Kogan_KALED50XU9210STB.ir); Harmony x27 models (KALED32AH7100STA, KALED32RH9210STA) | high |
| YOUTUBE | NEC1 | 64 | 191 | 160 | 38029 | NEC `40 00 00 00` / `A0 00 00 00` | Harmony x10 models (KALED32AH7000SZA, KALED40AF7010SZA) | medium |
| GOOGLE_PLAY | NECx2 | 14 | 14 | 194 | 38029 | Samsung32 `0E 00 00 00` / `C2 00 00 00` | Harmony x9 models (KALED40QF7000SKA, KALED40QF9000SKA) | medium |
| HOME | NEC1 | 64 | 191 | 218 | 38029 | NEC `40 00 00 00` / `DA 00 00 00` | Harmony x10 models (KALED32AH7000SZA, KALED40AF7010SZA) | medium |
| HOME | NECx2 | 14 | 14 | 120 | 38029 | Samsung32 `0E 00 00 00` / `78 00 00 00` | Harmony x9 models (KALED40QF7000SKA, KALED40QF9000SKA) | medium |
| HOME | NEC1 | 64 | 191 | 20 | 38029 | NEC `40 00 00 00` / `14 00 00 00` | Harmony x9 models (KALED43LU8010STA, KALED43LU8010STB) | medium |

### Seiki

| key | IRP protocol | D | S | F | carrier Hz | Flipper encoding | evidence | confidence |
|---|---|---|---|---|---|---|---|---|
| NETFLIX | NEC1 | 2 | 125 | 95 | 38029 | NECext `02 7D 00 00` / `5F A0 00 00` | Flipper-IRDB x1 (TVs/Seiki/Seiki_SE40FYP1T_TV.ir); Harmony x11 models (SE32FXC4TA, SE32HXC1TCA) | high |
| NETFLIX | NEC1 | 64 | 191 | 42 | 38029 | NEC `40 00 00 00` / `2A 00 00 00` | Harmony x8 models (SC-32HK700N, SC-49UK700N) | medium |
| YOUTUBE | NEC1 | 2 | 125 | 89 | 38029 | NECext `02 7D 00 00` / `59 A6 00 00` | Flipper-IRDB x1 (TVs/Seiki/Seiki_SE40FYP1T_TV.ir); Harmony x5 models (SE32HXC1TCA, SE32HY19T) | high |
| YOUTUBE | NEC1 | 64 | 191 | 160 | 38029 | NEC `40 00 00 00` / `A0 00 00 00` | Harmony x8 models (SC-32HK700N, SC-49UK700N) | medium |
| VUDU | NEC1 | 2 | 125 | 92 | 38029 | NECext `02 7D 00 00` / `5C A3 00 00` | Harmony x5 models (SE32HXC1TCA, SE40FYP1TA) | medium |
| HOME | NEC1 | 64 | 191 | 95 | 38029 | NEC `40 00 00 00` / `5F 00 00 00` | Harmony x8 models (SC-32HK700N, SC-49UK700N) | medium |

## 8. Machine-friendly summary table

One row per brand + key + code (682 rows; the same data is in `app-keys.tsv`, tab-separated). Columns: `protocol` is the IRP/irdb name; `device`, `subdevice`, `function` are decimal IRP parameters; `carrier_hz` as above; `flipper_*` are the equivalent Flipper-IRDB fields (`raw/none` where Flipper has no parsed protocol, e.g. Sharp); `sources` counts Flipper files / Harmony models / irdb presence.

| brand | key | protocol | device | subdevice | function | carrier_hz | flipper_protocol | flipper_address | flipper_command | notation | sources | confidence |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Akai | HDMI_1 | NECx2 | 7 | 7 | 139 | 38029 | Samsung32 | 07 00 00 00 | 8B 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:48 | medium |
| Akai | HDMI_2 | NECx2 | 7 | 7 | 190 | 38029 | Samsung32 | 07 00 00 00 | BE 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:42 | medium |
| Akai | HDMI_2 | NECx2 | 7 | 7 | 254 | 38029 | Samsung32 | 07 00 00 00 | FE 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:6 | medium |
| Akai | HDMI_3 | NECx2 | 7 | 7 | 194 | 38029 | Samsung32 | 07 00 00 00 | C2 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:6 | medium |
| Akai | HDMI_4 | NECx2 | 7 | 7 | 197 | 38029 | Samsung32 | 07 00 00 00 | C5 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:48 | medium |
| Amazon | NETFLIX | NEC1 | 2 | 125 | 95 | 38029 | NECext | 02 7D 00 00 | 5F A0 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:8 | high |
| Amazon | PRIME_VIDEO | NEC1 | 2 | 125 | 161 | 38029 | NECext | 02 7D 00 00 | A1 5E 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:5 | high |
| Amazon | DISNEY_PLUS | NEC1 | 2 | 125 | 162 | 38000 | NECext | 02 7D 00 00 | A2 5D 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Amazon | HULU | NEC1 | 2 | 125 | 165 | 38000 | NECext | 02 7D 00 00 | A5 5A 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Amazon | MAX | NEC1 | 2 | 125 | 162 | 38029 | NECext | 02 7D 00 00 | A2 5D 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| Amazon | HOME | NEC1 | 64 | 191 | 88 | 38029 | NEC | 40 00 00 00 | 58 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| Amazon | ASSISTANT | NEC1 | 2 | 125 | 160 | 38000 | NECext | 02 7D 00 00 | A0 5F 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Amazon | POWER_ON | NEC1 | 64 | 191 | 126 | 38029 | NEC | 40 00 00 00 | 7E 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 5 | harmony:5 | medium |
| Amazon | POWER_OFF | NEC1 | 64 | 191 | 127 | 38029 | NEC | 40 00 00 00 | 7F 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 5 | harmony:5 | medium |
| Amazon | HDMI_1 | NEC1 | 64 | 191 | 34 | 38029 | NEC | 40 00 00 00 | 22 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| Amazon | HDMI_2 | NEC1 | 64 | 191 | 35 | 38029 | NEC | 40 00 00 00 | 23 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| Amazon | HDMI_3 | NEC1 | 64 | 191 | 36 | 38029 | NEC | 40 00 00 00 | 24 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| Android | APPS | NEC1 | 1 | 254 | 15 | 38000 | NEC | 01 00 00 00 | 0F 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| ATYME | HDMI_1 | NEC1 | 160 | 95 | 65 | 38029 | NEC | A0 00 00 00 | 41 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:7 | medium |
| ATYME | HDMI_2 | NEC1 | 160 | 95 | 70 | 38029 | NEC | A0 00 00 00 | 46 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:7 | medium |
| ATYME | HDMI_3 | NEC1 | 160 | 95 | 69 | 38029 | NEC | A0 00 00 00 | 45 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:7 | medium |
| Bauhn | NETFLIX | NEC1 | 64 | 191 | 88 | 38029 | NEC | 40 00 00 00 | 58 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:6 | medium |
| Bauhn | YOUTUBE | NEC1 | 64 | 191 | 85 | 38029 | NEC | 40 00 00 00 | 55 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:6 | medium |
| Bauhn | SMART_HUB | NEC1 | 1 | 114 | 82 | 38029 | NECext | 01 72 00 00 | 52 AD 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:10 | medium |
| Blaupunkt | NETFLIX | NEC1 | 2 | 125 | 95 | 38029 | NECext | 02 7D 00 00 | 5F A0 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| Blaupunkt | NETFLIX | NEC1 | 160 | 95 | 102 | 38029 | NEC | A0 00 00 00 | 66 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| Blaupunkt | YOUTUBE | NEC1 | 160 | 95 | 101 | 38029 | NEC | A0 00 00 00 | 65 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| Blaupunkt | YOUTUBE | NEC1 | 2 | 125 | 93 | 38029 | NECext | 02 7D 00 00 | 5D A2 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| Blaupunkt | HOME | NEC1 | 160 | 95 | 19 | 38029 | NEC | A0 00 00 00 | 13 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| Bolva | NETFLIX | NEC1 | 2 | 125 | 95 | 38000 | NECext | 02 7D 00 00 | 5F A0 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Bolva | YOUTUBE | NEC1 | 2 | 125 | 93 | 38000 | NECext | 02 7D 00 00 | 5D A2 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Bolva | VUDU | NEC1 | 2 | 125 | 92 | 38000 | NECext | 02 7D 00 00 | 5C A3 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Bqeel | APPS | NEC1 | 1 | 254 | 15 | 38000 | NEC | 01 00 00 00 | 0F 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Bush | NETFLIX | RC5 | 1 | - | 39 | 36000 | RC5 | 01 00 00 00 | 27 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Bush | YOUTUBE | RC5 | 1 | - | 59 | 36000 | RC5 | 01 00 00 00 | 3B 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Bush | FREEVIEW | RC5 | 1 | - | 26 | 36000 | RC5 | 01 00 00 00 | 1A 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Changhong | NETFLIX | NEC1 | 64 | 191 | 88 | 38029 | NEC | 40 00 00 00 | 58 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| Changhong | YOUTUBE | NEC1 | 64 | 191 | 85 | 38029 | NEC | 40 00 00 00 | 55 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| Changhong | HOME | NEC1 | 64 | 191 | 95 | 38029 | NEC | 40 00 00 00 | 5F 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| CHiQ | NETFLIX | NEC1 | 64 | 191 | 88 | 38029 | NEC | 40 00 00 00 | 58 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:14 | medium |
| CHiQ | YOUTUBE | NEC1 | 64 | 191 | 85 | 38029 | NEC | 40 00 00 00 | 55 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:14 | medium |
| ContinentalEdison | NETFLIX | NEC1 | 0 | 127 | 80 | 38000 | NECext | 00 7F 00 00 | 50 AF 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| ContinentalEdison | YOUTUBE | NEC1 | 0 | 127 | 79 | 38000 | NECext | 00 7F 00 00 | 4F B0 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| ContinentalEdison | PRIME_VIDEO | NEC1 | 0 | 127 | 28 | 38000 | NECext | 00 7F 00 00 | 1C E3 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| ContinentalEdison | DISNEY_PLUS | NEC1 | 0 | 127 | 30 | 38000 | NECext | 00 7F 00 00 | 1E E1 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Curtis Mathes | HDMI_1 | NECx2 | 7 | 7 | 139 | 38029 | Samsung32 | 07 00 00 00 | 8B 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:16 | medium |
| Curtis Mathes | HDMI_2 | NECx2 | 7 | 7 | 190 | 38029 | Samsung32 | 07 00 00 00 | BE 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:15 | medium |
| Curtis Mathes | HDMI_4 | NECx2 | 7 | 7 | 197 | 38029 | Samsung32 | 07 00 00 00 | C5 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:16 | medium |
| Devant | NETFLIX | NEC1 | 0 | 191 | 45 | 38000 | NECext | 00 BF 00 00 | 2D D2 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Devant | YOUTUBE | NEC1 | 0 | 191 | 170 | 38000 | NECext | 00 BF 00 00 | AA 55 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Digihome | NETFLIX | RC5 | 1 | - | 39 | 36045 | RC5 | 01 00 00 00 | 27 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| Dish Network | POWER_ON | RCA | 15 | - | 58 | 56015 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 3 | harmony:7 | medium |
| Dish Network | POWER_OFF | RCA | 15 | - | 59 | 56015 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 3 | harmony:7 | medium |
| Dynex | HOME | NEC1 | 134 | 5 | 185 | 38029 | NECext | 86 05 00 00 | B9 46 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:7 | medium |
| EdenWood | NETFLIX | RC5 | 1 | - | 39 | 36000 | RC5 | 01 00 00 00 | 27 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Electrohome | HOME | Sharp | 7 | - | 234 | 31886 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default | harmony:29 | medium |
| Electrohome | POWER_ON | Sharp | 7 | - | 18 | 31886 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 3 | harmony:29 | medium |
| Electrohome | POWER_OFF | Sharp | 7 | - | 82 | 31886 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 3 | harmony:29 | medium |
| Element | NETFLIX | NEC1 | 2 | 125 | 95 | 38029 | NECext | 02 7D 00 00 | 5F A0 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:35 | high |
| Element | YOUTUBE | NEC1 | 2 | 125 | 93 | 38029 | NECext | 02 7D 00 00 | 5D A2 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:25 | high |
| Element | PRIME_VIDEO | NEC1 | 2 | 125 | 94 | 38029 | NECext | 02 7D 00 00 | 5E A1 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:9 | medium |
| Element | VUDU | NEC1 | 2 | 125 | 92 | 38029 | NECext | 02 7D 00 00 | 5C A3 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:25 | medium |
| Element | HOME | NEC1 | 2 | 125 | 82 | 38029 | NECext | 02 7D 00 00 | 52 AD 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:9 | medium |
| Element | POWER_ON | NEC1 | 2 | 125 | 151 | 38029 | NECext | 02 7D 00 00 | 97 68 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 9 | harmony:9 | medium |
| Element | POWER_OFF | NEC1 | 2 | 125 | 17 | 38029 | NECext | 02 7D 00 00 | 11 EE 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 9 | harmony:9 | medium |
| Element | HDMI_1 | NEC1 | 2 | 125 | 152 | 38029 | NECext | 02 7D 00 00 | 98 67 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:9 | medium |
| Element | HDMI_2 | NEC1 | 2 | 125 | 153 | 38029 | NECext | 02 7D 00 00 | 99 66 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:9 | medium |
| Element | HDMI_3 | NEC1 | 2 | 125 | 154 | 38029 | NECext | 02 7D 00 00 | 9A 65 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:9 | medium |
| Element | HDMI_4 | NEC1 | 2 | 125 | 155 | 38029 | NECext | 02 7D 00 00 | 9B 64 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:9 | medium |
| Elite | POWER_ON | Pioneer | 170 | 85 | 26 | 39857 | Pioneer | AA 00 00 00 | 1A 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 3 | harmony:7 | medium |
| Elite | POWER_OFF | Pioneer | 170 | 85 | 27 | 39857 | Pioneer | AA 00 00 00 | 1B 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 3 | harmony:7 | medium |
| Elitelux | NETFLIX | NEC1 | 0 | 127 | 79 | 38000 | NECext | 00 7F 00 00 | 4F B0 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Elitelux | YOUTUBE | NEC1 | 0 | 127 | 78 | 38000 | NECext | 00 7F 00 00 | 4E B1 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Enseo | NETFLIX | NEC1 | 110 | 145 | 42 | 38000 | NEC | 6E 00 00 00 | 2A 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Epson | HDMI_2 | NEC1 | 131 | 85 | 119 | 38029 | NECext | 83 55 00 00 | 77 88 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:11 | medium |
| Fetch | NETFLIX | NEC1 | 100 | 70 | 160 | 38000 | NECext | 64 46 00 00 | A0 5F 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Fetch | APPS | NEC1 | 100 | 70 | 51 | 38000 | NECext | 64 46 00 00 | 33 CC 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Ffalcon | NETFLIX | RCA-38 | 15 | - | 239 | 38029 | RCA | 0F 00 00 00 | F7 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RCA fields are bit-reversed | flipper:1 harmony:7 | high |
| Finlux | NETFLIX | RC5 | 1 | - | 39 | 36045 | RC5 | 01 00 00 00 | 27 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:17 | medium |
| Finlux | YOUTUBE | RC5 | 1 | - | 41 | 36045 | RC5 | 01 00 00 00 | 29 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:16 | medium |
| Gateway | POWER_ON | RCA-38 | 11 | - | 120 | 37010 | RCA | 0D 00 00 00 | 1E 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RCA fields are bit-reversed; Harmony discrete-power models 23 | harmony:38 | medium |
| Gateway | POWER_OFF | RCA-38 | 11 | - | 88 | 37010 | RCA | 0D 00 00 00 | 1A 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RCA fields are bit-reversed; Harmony discrete-power models 23 | harmony:38 | medium |
| General Electric | POWER_ON | RCA | 15 | - | 58 | 56015 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 112 | harmony:205 | medium |
| General Electric | POWER_OFF | RCA | 15 | - | 59 | 56015 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 112 | harmony:205 | medium |
| GoldStar | POWER_ON | NEC1 | 4 | 251 | 196 | 38029 | NEC | 04 00 00 00 | C4 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 4 | harmony:35 | medium |
| GoldStar | POWER_OFF | NEC1 | 4 | 251 | 197 | 38029 | NEC | 04 00 00 00 | C5 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 4 | harmony:35 | medium |
| GoldStar | HDMI_2 | NEC1 | 4 | 251 | 204 | 38029 | NEC | 04 00 00 00 | CC 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:35 | medium |
| GoldStar | HDMI_3 | NEC1 | 4 | 251 | 233 | 38029 | NEC | 04 00 00 00 | E9 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:35 | medium |
| Grundig | NETFLIX | RC5 | 0 | - | 46 | 38029 | RC5 | 00 00 00 00 | 2E 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:2 harmony:72 | high |
| Grundig | YOUTUBE | RC5 | 0 | - | 40 | 36000 | RC5 | 00 00 00 00 | 28 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Grundig | PRIME_VIDEO | RC5 | 0 | - | 47 | 36000 | RC5 | 00 00 00 00 | 2F 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Grundig | DISNEY_PLUS | RC5 | 0 | - | 58 | 36000 | RC5 | 00 00 00 00 | 3A 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Grundig | GOOGLE_PLAY | RC5 | 0 | - | 45 | 36000 | RC5 | 00 00 00 00 | 2D 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Grundig | SPOTIFY | RC5 | 0 | - | 59 | 36000 | RC5 | 00 00 00 00 | 3B 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Grundig | APPS | RC5 | 0 | - | 15 | 36000 | RC5 | 00 00 00 00 | 0F 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| GuestTek | NETFLIX | NEC1 | 6 | 249 | 201 | 38000 | NEC | 06 00 00 00 | C9 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| GuestTek | APPS | NEC1 | 6 | 249 | 159 | 38000 | NEC | 06 00 00 00 | 9F 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Haier | NETFLIX | RC5 | 1 | - | 39 | 36045 | RC5 | 01 00 00 00 | 27 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| Haier | YOUTUBE | RC5 | 1 | - | 41 | 36045 | RC5 | 01 00 00 00 | 29 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| Haier | HOME | NEC1 | 4 | 251 | 146 | 38029 | NEC | 04 00 00 00 | 92 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:47 | medium |
| Haier | POWER_ON | Sony12 | 1 | - | 46 | 39857 | SIRC | 01 00 00 00 | 2E 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 3 | harmony:5 | medium |
| Haier | POWER_OFF | Sony12 | 1 | - | 47 | 39857 | SIRC | 01 00 00 00 | 2F 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 3 | harmony:5 | medium |
| Haier | HDMI_2 | NEC1 | 4 | 251 | 204 | 38029 | NEC | 04 00 00 00 | CC 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:23 | medium |
| Haier | HDMI_3 | NEC1 | 4 | 251 | 233 | 38029 | NEC | 04 00 00 00 | E9 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:21 | medium |
| Harman Kardon | POWER_ON | NEC1 | 132 | 116 | 0 | 38029 | NECext | 84 74 00 00 | 00 FF 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 7 | harmony:7 | medium |
| Harman Kardon | POWER_OFF | NEC1 | 132 | 116 | 1 | 38029 | NECext | 84 74 00 00 | 01 FE 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 7 | harmony:7 | medium |
| Hisense | NETFLIX | NEC1 | 4 | 251 | 76 | 38029 | NEC | 04 00 00 00 | 4C 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:5 harmony:268 | high |
| Hisense | NETFLIX | NEC1 | 0 | 191 | 71 | 38029 | NECext | 00 BF 00 00 | 47 B8 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:2 harmony:184 | high |
| Hisense | NETFLIX | NEC1 | 0 | 191 | 45 | 38029 | NECext | 00 BF 00 00 | 2D D2 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:2 harmony:70 | high |
| Hisense | NETFLIX | NEC1 | 4 | 251 | 182 | 38029 | NEC | 04 00 00 00 | B6 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:68 | medium |
| Hisense | NETFLIX | NEC1 | 234 | 199 | 82 | 38029 | NECext | EA C7 00 00 | 52 AD 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:7 | medium |
| Hisense | YOUTUBE | NEC1 | 0 | 191 | 170 | 38029 | NECext | 00 BF 00 00 | AA 55 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:5 harmony:254 | high |
| Hisense | YOUTUBE | NEC1 | 4 | 251 | 73 | 38029 | NEC | 04 00 00 00 | 49 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:4 harmony:248 | high |
| Hisense | YOUTUBE | NEC1 | 4 | 251 | 184 | 38029 | NEC | 04 00 00 00 | B8 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:74 | medium |
| Hisense | YOUTUBE | NEC1 | 0 | 191 | 90 | 38000 | NECext | 00 BF 00 00 | 5A A5 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Hisense | PRIME_VIDEO | NEC1 | 4 | 251 | 71 | 38029 | NEC | 04 00 00 00 | 47 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:3 harmony:169 | high |
| Hisense | PRIME_VIDEO | NEC1 | 0 | 191 | 136 | 38029 | NECext | 00 BF 00 00 | 88 77 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:116 | medium |
| Hisense | PRIME_VIDEO | NEC1 | 4 | 251 | 183 | 38029 | NEC | 04 00 00 00 | B7 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:49 | medium |
| Hisense | PRIME_VIDEO | NEC1 | 234 | 199 | 75 | 38029 | NECext | EA C7 00 00 | 4B B4 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:7 | medium |
| Hisense | PRIME_VIDEO | NEC1 | 0 | 191 | 187 | 38000 | NECext | 00 BF 00 00 | BB 44 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Hisense | DISNEY_PLUS | NEC1 | 0 | 191 | 106 | 38000 | NECext | 00 BF 00 00 | 6A 95 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Hisense | DISNEY_PLUS | NEC1 | 4 | 251 | 206 | 38000 | NEC | 04 00 00 00 | CE 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Hisense | HULU | NEC1 | 4 | 251 | 92 | 38000 | NEC | 04 00 00 00 | 5C 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Hisense | PEACOCK | NEC1 | 4 | 251 | 207 | 38000 | NEC | 04 00 00 00 | CF 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Hisense | RAKUTEN_TV | NEC1 | 0 | 191 | 217 | 38029 | NECext | 00 BF 00 00 | D9 26 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:70 | medium |
| Hisense | VUDU | NEC1 | 4 | 251 | 72 | 38029 | NEC | 04 00 00 00 | 48 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:2 harmony:343 | high |
| Hisense | VUDU | NEC1 | 234 | 199 | 8 | 38029 | NECext | EA C7 00 00 | 08 F7 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:7 | medium |
| Hisense | SLING | NEC1 | 4 | 251 | 69 | 38029 | NEC | 04 00 00 00 | 45 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:93 | medium |
| Hisense | TUBI | NEC1 | 4 | 251 | 205 | 38000 | NEC | 04 00 00 00 | CD 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Hisense | FANDANGO | NEC1 | 4 | 251 | 96 | 38029 | NEC | 04 00 00 00 | 60 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:149 | medium |
| Hisense | FREEVIEW | NEC1 | 0 | 191 | 172 | 38029 | NECext | 00 BF 00 00 | AC 53 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:38 | medium |
| Hisense | LIVE_TV | NEC1 | 0 | 191 | 27 | 38029 | NECext | 00 BF 00 00 | 1B E4 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:130 | high |
| Hisense | LIVE_TV | NEC1 | 4 | 251 | 29 | 38029 | NEC | 04 00 00 00 | 1D 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:19 | high |
| Hisense | LIVE_TV | NEC1 | 4 | 251 | 178 | 38029 | NEC | 04 00 00 00 | B2 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:9 | medium |
| Hisense | LIVE_TV | NEC1 | 4 | 251 | 64 | 38000 | NEC | 04 00 00 00 | 40 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Hisense | APPS | NEC1 | 0 | 191 | 95 | 38029 | NECext | 00 BF 00 00 | 5F A0 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:226 | high |
| Hisense | APPS | NEC1 | 4 | 251 | 15 | 38029 | NEC | 04 00 00 00 | 0F 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:2 harmony:192 | high |
| Hisense | HOME | NEC1 | 0 | 191 | 32 | 38029 | NECext | 00 BF 00 00 | 20 DF 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:5 harmony:263 | high |
| Hisense | HOME | NEC1 | 4 | 251 | 142 | 38029 | NEC | 04 00 00 00 | 8E 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:233 | high |
| Hisense | HOME | NEC1 | 4 | 251 | 74 | 38029 | NEC | 04 00 00 00 | 4A 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:2 harmony:30 | high |
| Hisense | HOME | NEC1 | 234 | 199 | 3 | 38029 | NECext | EA C7 00 00 | 03 FC 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:7 | medium |
| Hisense | ASSISTANT | NEC1 | 4 | 251 | 30 | 38029 | NEC | 04 00 00 00 | 1E 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:95 | high |
| Hisense | POWER_ON | NEC1 | 4 | 251 | 113 | 38029 | NEC | 04 00 00 00 | 71 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 223 | harmony:343 | medium |
| Hisense | POWER_ON | NEC1 | 4 | 251 | 31 | 38029 | NEC | 04 00 00 00 | 1F 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 36 | harmony:47 | medium |
| Hisense | POWER_ON | NEC1 | 234 | 199 | 22 | 38029 | NECext | EA C7 00 00 | 16 E9 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku); Harmony discrete-power models 7 | harmony:7 | medium |
| Hisense | POWER_OFF | NEC1 | 4 | 251 | 114 | 38029 | NEC | 04 00 00 00 | 72 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 223 | harmony:343 | medium |
| Hisense | POWER_OFF | NEC1 | 234 | 199 | 24 | 38029 | NECext | EA C7 00 00 | 18 E7 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku); Harmony discrete-power models 7 | harmony:7 | medium |
| Hisense | HDMI_1 | NEC1 | 4 | 251 | 124 | 38029 | NEC | 04 00 00 00 | 7C 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:589 | medium |
| Hisense | HDMI_1 | NEC1 | 234 | 199 | 33 | 38029 | NECext | EA C7 00 00 | 21 DE 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:7 | medium |
| Hisense | HDMI_2 | NEC1 | 4 | 251 | 125 | 38029 | NEC | 04 00 00 00 | 7D 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:589 | medium |
| Hisense | HDMI_2 | NEC1 | 234 | 199 | 34 | 38029 | NECext | EA C7 00 00 | 22 DD 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:7 | medium |
| Hisense | HDMI_3 | NEC1 | 4 | 251 | 126 | 38029 | NEC | 04 00 00 00 | 7E 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:586 | medium |
| Hisense | HDMI_3 | NEC1 | 234 | 199 | 35 | 38029 | NECext | EA C7 00 00 | 23 DC 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:7 | medium |
| Hisense | HDMI_4 | NEC1 | 4 | 251 | 127 | 38029 | NEC | 04 00 00 00 | 7F 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:550 | medium |
| Hitachi | NETFLIX | NEC1 | 80 | 175 | 88 | 38029 | NEC | 50 00 00 00 | 58 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:7 | high |
| Hitachi | NETFLIX | RC5 | 3 | - | 39 | 36000 | RC5 | 03 00 00 00 | 27 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:3 | medium |
| Hitachi | NETFLIX | RC5 | 1 | - | 39 | 36045 | RC5 | 01 00 00 00 | 27 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:18 | medium |
| Hitachi | YOUTUBE | NEC1 | 80 | 175 | 85 | 38029 | NEC | 50 00 00 00 | 55 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:7 | high |
| Hitachi | YOUTUBE | RC5 | 3 | - | 41 | 36000 | RC5 | 03 00 00 00 | 29 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:2 | medium |
| Hitachi | YOUTUBE | RC5 | 1 | - | 41 | 36045 | RC5 | 01 00 00 00 | 29 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:12 | medium |
| Hitachi | PRIME_VIDEO | RC5 | 3 | - | 62 | 36000 | RC5 | 03 00 00 00 | 3E 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:2 | medium |
| Hitachi | FREEVIEW | RC5 | 1 | - | 26 | 36045 | RC5 | 01 00 00 00 | 1A 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:6 | medium |
| Hitachi | SMART_HUB | NEC1 | 80 | 175 | 174 | 38029 | NEC | 50 00 00 00 | AE 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:9 | medium |
| Hitachi | HOME | NEC1 | 80 | 175 | 126 | 38029 | NEC | 50 00 00 00 | 7E 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:34 | high |
| Hitachi | HOME | RC5 | 3 | - | 48 | 36000 | RC5 | 03 00 00 00 | 30 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:3 | medium |
| Hitachi | POWER_ON | NEC1 | 80 | 173 | 1 | 38029 | NECext | 50 AD 00 00 | 01 FE 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 3 | harmony:5 | medium |
| Hitachi | POWER_OFF | NEC1 | 80 | 173 | 2 | 38029 | NECext | 50 AD 00 00 | 02 FD 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 3 | harmony:5 | medium |
| Hitachi | HDMI_1 | NEC1 | 80 | 175 | 60 | 38029 | NEC | 50 00 00 00 | 3C 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:105 | medium |
| Hitachi | HDMI_1 | NEC1 | 80 | 175 | 61 | 38029 | NEC | 50 00 00 00 | 3D 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:29 | medium |
| Hitachi | HDMI_1 | NEC1 | 80 | 175 | 118 | 38029 | NEC | 50 00 00 00 | 76 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:6 | medium |
| Hitachi | HDMI_2 | NEC1 | 80 | 175 | 40 | 38029 | NEC | 50 00 00 00 | 28 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:146 | medium |
| Hitachi | HDMI_2 | NEC1 | 80 | 175 | 32 | 38029 | NEC | 50 00 00 00 | 20 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:31 | medium |
| Hitachi | HDMI_2 | NEC1 | 86 | 169 | 40 | 38029 | NEC | 56 00 00 00 | 28 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:6 | medium |
| Hitachi | HDMI_2 | NEC1 | 80 | 175 | 61 | 38029 | NEC | 50 00 00 00 | 3D 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:6 | medium |
| Hitachi | HDMI_3 | NEC1 | 80 | 175 | 39 | 38029 | NEC | 50 00 00 00 | 27 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:71 | medium |
| Hitachi | HDMI_3 | NEC1 | 80 | 175 | 38 | 38029 | NEC | 50 00 00 00 | 26 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:21 | medium |
| Hitachi | HDMI_3 | NEC1 | 80 | 175 | 33 | 38029 | NEC | 50 00 00 00 | 21 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:6 | medium |
| Hotels | NETFLIX | NEC1 | 105 | 105 | 161 | 38000 | NECext | 69 69 00 00 | A1 5E 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Hotels | NETFLIX | NEC1 | 3 | 252 | 99 | 38000 | NEC | 03 00 00 00 | 63 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Insignia | NETFLIX | NEC1 | 2 | 125 | 95 | 38029 | NECext | 02 7D 00 00 | 5F A0 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:13 | medium |
| Insignia | NETFLIX | NEC1 | 234 | 199 | 82 | 38029 | NECext | EA C7 00 00 | 52 AD 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:6 | medium |
| Insignia | PRIME_VIDEO | NEC1 | 2 | 125 | 161 | 38029 | NECext | 02 7D 00 00 | A1 5E 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:13 | medium |
| Insignia | PRIME_VIDEO | NEC1 | 234 | 199 | 75 | 38029 | NECext | EA C7 00 00 | 4B B4 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:6 | medium |
| Insignia | MAX | NEC1 | 2 | 125 | 162 | 38029 | NECext | 02 7D 00 00 | A2 5D 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:13 | medium |
| Insignia | VUDU | NEC1 | 234 | 199 | 8 | 38029 | NECext | EA C7 00 00 | 08 F7 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:6 | medium |
| Insignia | HOME | NEC1 | 134 | 5 | 185 | 38029 | NECext | 86 05 00 00 | B9 46 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:95 | medium |
| Insignia | HOME | NEC1 | 64 | 191 | 88 | 38029 | NEC | 40 00 00 00 | 58 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:13 | medium |
| Insignia | HOME | NEC1 | 234 | 199 | 3 | 38029 | NECext | EA C7 00 00 | 03 FC 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:6 | medium |
| Insignia | POWER_ON | NEC1 | 134 | 5 | 97 | 38029 | NECext | 86 05 00 00 | 61 9E 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 30 | harmony:62 | medium |
| Insignia | POWER_ON | NEC1 | 64 | 191 | 126 | 38029 | NEC | 40 00 00 00 | 7E 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 13 | harmony:13 | medium |
| Insignia | POWER_ON | NEC1 | 234 | 199 | 22 | 38029 | NECext | EA C7 00 00 | 16 E9 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku); Harmony discrete-power models 6 | harmony:6 | medium |
| Insignia | POWER_OFF | NEC1 | 134 | 5 | 96 | 38029 | NECext | 86 05 00 00 | 60 9F 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 30 | harmony:62 | medium |
| Insignia | POWER_OFF | NEC1 | 64 | 191 | 127 | 38029 | NEC | 40 00 00 00 | 7F 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 13 | harmony:13 | medium |
| Insignia | POWER_OFF | NEC1 | 234 | 199 | 24 | 38029 | NECext | EA C7 00 00 | 18 E7 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku); Harmony discrete-power models 6 | harmony:6 | medium |
| Insignia | HDMI_1 | NEC1 | 134 | 5 | 162 | 38029 | NECext | 86 05 00 00 | A2 5D 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:68 | medium |
| Insignia | HDMI_1 | NEC1 | 64 | 191 | 34 | 38029 | NEC | 40 00 00 00 | 22 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:13 | medium |
| Insignia | HDMI_1 | NEC1 | 234 | 199 | 33 | 38029 | NECext | EA C7 00 00 | 21 DE 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:6 | medium |
| Insignia | HDMI_2 | NEC1 | 134 | 5 | 163 | 38029 | NECext | 86 05 00 00 | A3 5C 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:68 | medium |
| Insignia | HDMI_2 | NEC1 | 64 | 191 | 35 | 38029 | NEC | 40 00 00 00 | 23 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:13 | medium |
| Insignia | HDMI_2 | NEC1 | 234 | 199 | 34 | 38029 | NECext | EA C7 00 00 | 22 DD 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:6 | medium |
| Insignia | HDMI_3 | NEC1 | 134 | 5 | 164 | 38029 | NECext | 86 05 00 00 | A4 5B 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:67 | medium |
| Insignia | HDMI_3 | NEC1 | 64 | 191 | 36 | 38029 | NEC | 40 00 00 00 | 24 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:13 | medium |
| Insignia | HDMI_3 | NEC1 | 234 | 199 | 35 | 38029 | NECext | EA C7 00 00 | 23 DC 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:6 | medium |
| JCPenney | HDMI_2 | NEC1 | 4 | 251 | 204 | 38029 | NEC | 04 00 00 00 | CC 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| JCPenney | HDMI_3 | NEC1 | 4 | 251 | 233 | 38029 | NEC | 04 00 00 00 | E9 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| JVC | NETFLIX | RC5 | 1 | - | 39 | 36045 | RC5 | 01 00 00 00 | 27 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:17 | medium |
| JVC | NETFLIX | RC5 | 2 | - | 39 | 36045 | RC5 | 02 00 00 00 | 27 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:8 | medium |
| JVC | NETFLIX | NEC1 | 64 | 191 | 88 | 38029 | NEC | 40 00 00 00 | 58 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:7 | medium |
| JVC | NETFLIX | NEC1 | 64 | 191 | 42 | 38029 | NEC | 40 00 00 00 | 2A 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:6 | medium |
| JVC | YOUTUBE | RC5 | 2 | - | 59 | 36045 | RC5 | 02 00 00 00 | 3B 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:8 | medium |
| JVC | YOUTUBE | NEC1 | 64 | 191 | 85 | 38029 | NEC | 40 00 00 00 | 55 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:7 | medium |
| JVC | YOUTUBE | RC5 | 1 | - | 41 | 36045 | RC5 | 01 00 00 00 | 29 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:6 | medium |
| JVC | YOUTUBE | NEC1 | 64 | 191 | 160 | 38029 | NEC | 40 00 00 00 | A0 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:6 | medium |
| JVC | HOME | NECx2 | 14 | 14 | 120 | 38029 | Samsung32 | 0E 00 00 00 | 78 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:1 | high |
| JVC | HOME | NEC1 | 64 | 191 | 218 | 38029 | NEC | 40 00 00 00 | DA 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:6 | medium |
| Kogan | NETFLIX | NEC1 | 64 | 191 | 88 | 38029 | NEC | 40 00 00 00 | 58 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:27 | high |
| Kogan | NETFLIX | NEC1 | 64 | 191 | 42 | 38029 | NEC | 40 00 00 00 | 2A 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:10 | medium |
| Kogan | YOUTUBE | NEC1 | 64 | 191 | 85 | 38029 | NEC | 40 00 00 00 | 55 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:27 | high |
| Kogan | YOUTUBE | NEC1 | 64 | 191 | 160 | 38029 | NEC | 40 00 00 00 | A0 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:10 | medium |
| Kogan | GOOGLE_PLAY | NECx2 | 14 | 14 | 194 | 38029 | Samsung32 | 0E 00 00 00 | C2 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:9 | medium |
| Kogan | HOME | NEC1 | 64 | 191 | 218 | 38029 | NEC | 40 00 00 00 | DA 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:10 | medium |
| Kogan | HOME | NECx2 | 14 | 14 | 120 | 38029 | Samsung32 | 0E 00 00 00 | 78 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:9 | medium |
| Kogan | HOME | NEC1 | 64 | 191 | 20 | 38029 | NEC | 40 00 00 00 | 14 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:9 | medium |
| LeEco | NETFLIX | NEC1 | 76 | 101 | 101 | 38029 | NECext | 4C 65 00 00 | 65 9A 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:6 | medium |
| LeEco | HOME | NEC1 | 76 | 101 | 22 | 38029 | NECext | 4C 65 00 00 | 16 E9 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:11 | medium |
| LG | NETFLIX | NEC1 | 4 | 251 | 86 | 38029 | NEC | 04 00 00 00 | 56 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:13 harmony:1481 | high |
| LG | NETFLIX | NEC1 | 211 | 44 | 1 | 38000 | NEC | D3 00 00 00 | 01 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| LG | PRIME_VIDEO | NEC1 | 4 | 251 | 92 | 38029 | NEC | 04 00 00 00 | 5C 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:12 harmony:1406 | high |
| LG | DISNEY_PLUS | NEC1 | 4 | 251 | 49 | 38000 | NEC | 04 00 00 00 | 31 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:3 | medium |
| LG | RAKUTEN_TV | NEC1 | 4 | 251 | 73 | 38000 | NEC | 04 00 00 00 | 49 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| LG | SLING | NEC1 | 4 | 251 | 111 | 38000 | NEC | 04 00 00 00 | 6F 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| LG | LIVE_TV | NEC1 | 4 | 251 | 177 | 38029 | NEC | 04 00 00 00 | B1 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:1592 | medium |
| LG | LIVE_TV | NEC1 | 4 | 251 | 158 | 38029 | NEC | 04 00 00 00 | 9E 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:21 | medium |
| LG | APPS | NEC1 | 4 | 251 | 66 | 38029 | NEC | 04 00 00 00 | 42 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:1545 | high |
| LG | APPS | NEC1 | 4 | 251 | 69 | 38029 | NEC | 04 00 00 00 | 45 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:14 | medium |
| LG | APPS | NEC1 | 211 | 44 | 2 | 38000 | NEC | D3 00 00 00 | 02 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| LG | APPS | NEC1 | 4 | 251 | 124 | 38000 | NEC | 04 00 00 00 | 7C 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| LG | HOME | NEC1 | 4 | 251 | 124 | 38029 | NEC | 04 00 00 00 | 7C 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:15 harmony:2838 | high |
| LG | HOME | NEC1 | 4 | 251 | 67 | 38029 | NEC | 04 00 00 00 | 43 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:2 harmony:497 | high |
| LG | POWER_ON | NEC1 | 4 | 251 | 196 | 38029 | NEC | 04 00 00 00 | C4 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 7307 | harmony:8249 irdb | high |
| LG | POWER_OFF | NEC1 | 4 | 251 | 197 | 38029 | NEC | 04 00 00 00 | C5 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 7307 | harmony:8249 irdb | high |
| LG | HDMI_1 | NEC1 | 4 | 251 | 206 | 38029 | NEC | 04 00 00 00 | CE 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:6786 irdb | high |
| LG | HDMI_1 | NEC1 | 4 | 251 | 198 | 38029 | NEC | 04 00 00 00 | C6 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:128 | medium |
| LG | HDMI_2 | NEC1 | 4 | 251 | 204 | 38029 | NEC | 04 00 00 00 | CC 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:7869 irdb | high |
| LG | HDMI_3 | NEC1 | 4 | 251 | 233 | 38029 | NEC | 04 00 00 00 | E9 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:6701 irdb | high |
| LG | HDMI_4 | NEC1 | 4 | 251 | 218 | 38029 | NEC | 04 00 00 00 | DA 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:3396 irdb | high |
| Loewe | HOME | RC5 | 0 | - | 49 | 36045 | RC5 | 00 00 00 00 | 31 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:15 | medium |
| Loewe | POWER_ON | RC5 | 0 | - | 22 | 36045 | RC5 | 00 00 00 00 | 16 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 11 | harmony:12 | medium |
| Loewe | POWER_OFF | RC5 | 0 | - | 25 | 36045 | RC5 | 00 00 00 00 | 19 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 11 | harmony:12 | medium |
| Loewe | HDMI_1 | RC5 | 0 | - | 119 | 36045 | RC5X | 00 00 00 00 | 37 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RC5X stores F-64 | harmony:29 | medium |
| Loewe | HDMI_2 | RC5 | 0 | - | 121 | 36045 | RC5X | 00 00 00 00 | 39 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RC5X stores F-64 | harmony:29 | medium |
| Loewe | HDMI_3 | RC5 | 0 | - | 122 | 36045 | RC5X | 00 00 00 00 | 3A 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RC5X stores F-64 | harmony:29 | medium |
| Loewe | HDMI_4 | RC5 | 0 | - | 123 | 36045 | RC5X | 00 00 00 00 | 3B 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RC5X stores F-64 | harmony:13 | medium |
| Luxor | NETFLIX | RC5 | 1 | - | 39 | 36045 | RC5 | 01 00 00 00 | 27 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| Luxor | YOUTUBE | RC5 | 1 | - | 41 | 36045 | RC5 | 01 00 00 00 | 29 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| LXI | POWER_ON | RCA | 15 | - | 58 | 56015 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 6 | harmony:7 | medium |
| LXI | POWER_OFF | RCA | 15 | - | 59 | 56015 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 6 | harmony:7 | medium |
| MAG | NETFLIX | RC5 | 14 | - | 56 | 36000 | RC5 | 0E 00 00 00 | 38 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Magnavox | NETFLIX | RC5 | 0 | - | 123 | 36045 | RC5X | 00 00 00 00 | 3B 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RC5X stores F-64 | harmony:38 | medium |
| Magnavox | YOUTUBE | RC5 | 0 | - | 124 | 36045 | RC5X | 00 00 00 00 | 3C 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RC5X stores F-64 | harmony:24 | medium |
| Magnavox | VUDU | RC5 | 0 | - | 118 | 36045 | RC5X | 00 00 00 00 | 36 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RC5X stores F-64 | harmony:38 | medium |
| Magnavox | HOME | RC5 | 0 | - | 82 | 36045 | RC5X | 00 00 00 00 | 12 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RC5X stores F-64 | harmony:38 | medium |
| Marantz | POWER_ON | NEC1 | 24 | 231 | 8 | 38029 | NEC | 18 00 00 00 | 08 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 4 | harmony:5 | medium |
| Marantz | POWER_OFF | NEC1 | 24 | 24 | 192 | 38029 | NECext | 18 18 00 00 | C0 3F 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 4 | harmony:5 | medium |
| Medion | NETFLIX | RC5 | 1 | - | 39 | 36045 | RC5 | 01 00 00 00 | 27 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:86 | high |
| Medion | YOUTUBE | RC5 | 1 | - | 59 | 36045 | RC5 | 01 00 00 00 | 3B 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:13 | medium |
| Medion | YOUTUBE | RC5 | 1 | - | 41 | 36000 | RC5 | 01 00 00 00 | 29 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Medion | PRIME_VIDEO | RC5 | 1 | - | 62 | 36045 | RC5 | 01 00 00 00 | 3E 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:8 | high |
| Medion | GOOGLE_PLAY | RC5 | 1 | - | 44 | 36000 | RC5 | 01 00 00 00 | 2C 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Medion | ASSISTANT | RC5 | 1 | - | 61 | 36000 | RC5 | 01 00 00 00 | 3D 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| MGA | HOME | Sharp | 7 | - | 234 | 31886 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default | harmony:7 | medium |
| Mirai | HDMI_1 | Sony12 | 26 | - | 90 | 39857 | SIRC | 1A 00 00 00 | 5A 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:6 | medium |
| Mirai | HDMI_2 | Sony12 | 26 | - | 91 | 39857 | SIRC | 1A 00 00 00 | 5B 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:6 | medium |
| Mirai | HDMI_3 | Sony12 | 26 | - | 92 | 39857 | SIRC | 1A 00 00 00 | 5C 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:6 | medium |
| Mitsubishi | HOME | Sharp | 7 | - | 234 | 31886 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default | harmony:1176 | medium |
| Mitsubishi | POWER_ON | Sharp | 7 | - | 18 | 31886 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 208 | harmony:1164 | medium |
| Mitsubishi | POWER_OFF | Sharp | 7 | - | 82 | 31886 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 208 | harmony:1164 | medium |
| Mitsubishi | HDMI_1 | Sharp | 7 | - | 202 | 31886 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default | harmony:39 | medium |
| Mitsubishi | HDMI_2 | Sharp | 7 | - | 138 | 31886 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default | harmony:20 | medium |
| Mitsubishi | HDMI_2 | NEC1 | 4 | 251 | 204 | 38029 | NEC | 04 00 00 00 | CC 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:15 | medium |
| Mitsubishi | HDMI_2 | Sharp | 7 | - | 210 | 31886 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| Mitsubishi | HDMI_3 | Sharp | 7 | - | 202 | 31886 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default | harmony:20 | medium |
| Mitsubishi | HDMI_3 | NEC1 | 4 | 251 | 233 | 38029 | NEC | 04 00 00 00 | E9 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:15 | medium |
| Mitsubishi | HDMI_4 | Sharp | 7 | - | 138 | 32898 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default | harmony:15 | medium |
| NEC | POWER_ON | NEC1 | 24 | 231 | 8 | 38029 | NEC | 18 00 00 00 | 08 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 34 | harmony:99 | medium |
| NEC | POWER_OFF | NEC1 | 24 | 24 | 192 | 38029 | NECext | 18 18 00 00 | C0 3F 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 34 | harmony:99 | medium |
| Nubert | POWER_ON | NEC1 | 4 | 251 | 196 | 38029 | NEC | 04 00 00 00 | C4 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 8 | harmony:8 | medium |
| Nubert | POWER_OFF | NEC1 | 4 | 251 | 197 | 38029 | NEC | 04 00 00 00 | C5 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 8 | harmony:8 | medium |
| Nubert | HDMI_1 | NEC1 | 4 | 251 | 206 | 38029 | NEC | 04 00 00 00 | CE 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| Onn | NETFLIX | NEC1 | 234 | 199 | 82 | 38029 | NECext | EA C7 00 00 | 52 AD 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 harmony:2 | high |
| Onn | YOUTUBE | NEC1 | 234 | 199 | 86 | 38000 | NECext | EA C7 00 00 | 56 A9 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 | low |
| Onn | YOUTUBE | NEC1 | 136 | 119 | 100 | 38000 | NEC | 88 00 00 00 | 64 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Onn | PRIME_VIDEO | NEC1 | 234 | 199 | 75 | 38029 | NECext | EA C7 00 00 | 4B B4 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 harmony:2 | high |
| Onn | DISNEY_PLUS | NEC1 | 136 | 119 | 103 | 38000 | NEC | 88 00 00 00 | 67 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Onn | DISNEY_PLUS | NEC1 | 234 | 199 | 12 | 38000 | NECext | EA C7 00 00 | 0C F3 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 | low |
| Onn | HULU | NEC1 | 234 | 199 | 77 | 38000 | NECext | EA C7 00 00 | 4D B2 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 | low |
| Onn | APPLE_TV | NEC1 | 234 | 199 | 119 | 38000 | NECext | EA C7 00 00 | 77 88 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 | low |
| Onn | PARAMOUNT_PLUS | NEC1 | 136 | 119 | 104 | 38000 | NEC | 88 00 00 00 | 68 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Onn | VUDU | NEC1 | 234 | 199 | 8 | 38029 | NECext | EA C7 00 00 | 08 F7 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 harmony:2 | high |
| Onn | SLING | NEC1 | 234 | 199 | 6 | 38000 | NECext | EA C7 00 00 | 06 F9 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 | low |
| Onn | ESPN | NEC1 | 234 | 199 | 114 | 38000 | NECext | EA C7 00 00 | 72 8D 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 | low |
| Onn | ASSISTANT | NEC1 | 136 | 119 | 70 | 38000 | NEC | 88 00 00 00 | 46 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Optoma | POWER_ON | NEC1 | 2 | 245 | 154 | 38029 | NECext | 02 F5 00 00 | 9A 65 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 11 | harmony:11 | medium |
| Optoma | POWER_OFF | NEC1 | 2 | 245 | 156 | 38029 | NECext | 02 F5 00 00 | 9C 63 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 11 | harmony:11 | medium |
| Panasonic | NETFLIX | Panasonic | 128 | 9 | 242 | 36361 | Kaseikyo | 89 02 20 03 | 20 03 00 00 | IRP decimal D,S,F; S "-" = protocol default; Kaseikyo vendor 0x2002 | flipper:6 harmony:1544 irdb | high |
| Panasonic | NETFLIX | RC5 | 17 | - | 39 | 36045 | RC5 | 11 00 00 00 | 27 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:22 | medium |
| Panasonic | NETFLIX | NECx2 | 62 | 62 | 213 | 38000 | Samsung32 | 3E 00 00 00 | D5 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Panasonic | YOUTUBE | Panasonic | 128 | 9 | 236 | 36361 | Kaseikyo | 89 02 20 03 | C0 02 00 00 | IRP decimal D,S,F; S "-" = protocol default; Kaseikyo vendor 0x2002 | flipper:1 harmony:6 | high |
| Panasonic | PRIME_VIDEO | Panasonic | 128 | 9 | 237 | 36361 | Kaseikyo | 89 02 20 03 | D0 02 00 00 | IRP decimal D,S,F; S "-" = protocol default; Kaseikyo vendor 0x2002 | flipper:1 harmony:6 | high |
| Panasonic | RAKUTEN_TV | Panasonic | 128 | 9 | 238 | 36361 | Kaseikyo | 89 02 20 03 | E0 02 00 00 | IRP decimal D,S,F; S "-" = protocol default; Kaseikyo vendor 0x2002 | flipper:1 harmony:6 | high |
| Panasonic | FREEVIEW | Panasonic | 128 | 9 | 246 | 37000 | Kaseikyo | 89 02 20 03 | 60 03 00 00 | IRP decimal D,S,F; S "-" = protocol default; Kaseikyo vendor 0x2002 | flipper:2 | medium |
| Panasonic | APPS | Panasonic | 128 | 9 | 143 | 36361 | Kaseikyo | 89 02 20 02 | F0 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Kaseikyo vendor 0x2002 | flipper:5 harmony:1609 irdb | high |
| Panasonic | APPS | Panasonic | 128 | 4 | 182 | 37000 | Kaseikyo | 84 02 20 02 | 60 03 00 00 | IRP decimal D,S,F; S "-" = protocol default; Kaseikyo vendor 0x2002 | flipper:3 | medium |
| Panasonic | HOME | Panasonic | 128 | 9 | 149 | 36361 | Kaseikyo | 89 02 20 02 | 50 01 00 00 | IRP decimal D,S,F; S "-" = protocol default; Kaseikyo vendor 0x2002 | flipper:6 harmony:1522 | high |
| Panasonic | POWER_ON | Panasonic | 128 | 0 | 62 | 36361 | Kaseikyo | 80 02 20 00 | E0 03 00 00 | IRP decimal D,S,F; S "-" = protocol default; Kaseikyo vendor 0x2002; Harmony discrete-power models 3396 | harmony:6629 irdb | high |
| Panasonic | POWER_OFF | Panasonic | 128 | 0 | 63 | 36361 | Kaseikyo | 80 02 20 00 | F0 03 00 00 | IRP decimal D,S,F; S "-" = protocol default; Kaseikyo vendor 0x2002; Harmony discrete-power models 3396 | harmony:6629 irdb | high |
| Panasonic | HDMI_1 | Panasonic | 128 | 4 | 176 | 36361 | Kaseikyo | 84 02 20 02 | 00 03 00 00 | IRP decimal D,S,F; S "-" = protocol default; Kaseikyo vendor 0x2002 | harmony:3904 | medium |
| Panasonic | HDMI_2 | Panasonic | 128 | 4 | 177 | 36361 | Kaseikyo | 84 02 20 02 | 10 03 00 00 | IRP decimal D,S,F; S "-" = protocol default; Kaseikyo vendor 0x2002 | harmony:3884 | medium |
| Panasonic | HDMI_3 | Panasonic | 128 | 4 | 178 | 36361 | Kaseikyo | 84 02 20 02 | 20 03 00 00 | IRP decimal D,S,F; S "-" = protocol default; Kaseikyo vendor 0x2002 | harmony:3519 | medium |
| Panasonic | HDMI_4 | Panasonic | 128 | 4 | 179 | 36361 | Kaseikyo | 84 02 20 02 | 30 03 00 00 | IRP decimal D,S,F; S "-" = protocol default; Kaseikyo vendor 0x2002 | harmony:1665 | medium |
| Philips | NETFLIX | RC6 | 0 | - | 118 | 36045 | RC6 | 00 00 00 00 | 76 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:5 harmony:1102 | high |
| Philips | NETFLIX | NEC1 | 234 | 199 | 82 | 38029 | NECext | EA C7 00 00 | 52 AD 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 harmony:1 | high |
| Philips | NETFLIX | RC6 | 0 | - | 109 | 36045 | RC6 | 00 00 00 00 | 6D 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:8 | medium |
| Philips | YOUTUBE | RC6 | 0 | - | 121 | 36045 | RC6 | 00 00 00 00 | 79 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:2 harmony:110 | high |
| Philips | PRIME_VIDEO | NEC1 | 234 | 199 | 75 | 38029 | NECext | EA C7 00 00 | 4B B4 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 harmony:1 | high |
| Philips | PRIME_VIDEO | RC6 | 0 | - | 186 | 36000 | RC6 | 00 00 00 00 | BA 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:2 | medium |
| Philips | DISNEY_PLUS | NEC1 | 234 | 199 | 12 | 38000 | NECext | EA C7 00 00 | 0C F3 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 | low |
| Philips | APPLE_TV | NEC1 | 234 | 199 | 119 | 38000 | NECext | EA C7 00 00 | 77 88 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 | low |
| Philips | PARAMOUNT_PLUS | RC6 | 0 | - | 179 | 36000 | RC6 | 00 00 00 00 | B3 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Philips | RAKUTEN_TV | RC6 | 0 | - | 34 | 36045 | RC6 | 00 00 00 00 | 22 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:2 harmony:31 | high |
| Philips | GOOGLE_PLAY | RC6 | 0 | - | 159 | 36045 | RC6 | 00 00 00 00 | 9F 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:30 | medium |
| Philips | VUDU | RC6 | 0 | - | 119 | 36045 | RC6 | 00 00 00 00 | 77 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:145 | medium |
| Philips | VUDU | RC6 | 0 | - | 112 | 36045 | RC6 | 00 00 00 00 | 70 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:8 | medium |
| Philips | TUBI | RC6 | 0 | - | 180 | 36000 | RC6 | 00 00 00 00 | B4 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Philips | SMART_HUB | RC6 | 0 | - | 190 | 36000 | RC6 | 00 00 00 00 | BE 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:2 | medium |
| Philips | HOME | RC6 | 0 | - | 84 | 36045 | RC6 | 00 00 00 00 | 54 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:8 harmony:2588 | high |
| Philips | HOME | RC5 | 0 | - | 82 | 36045 | RC5X | 00 00 00 00 | 12 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RC5X stores F-64 | harmony:32 | medium |
| Philips | HOME | RC6 | 0 | - | 82 | 36045 | RC6 | 00 00 00 00 | 52 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:8 | medium |
| Philips | HOME | RC6 | 70 | - | 146 | 36045 | RC6 | 46 00 00 00 | 92 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:7 | medium |
| Philips | POWER_ON | RC5 | 0 | - | 63 | 36045 | RC5 | 00 00 00 00 | 3F 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 413 | harmony:1481 | medium |
| Philips | POWER_ON | RC6 | 0 | - | 1 | 36045 | RC6 | 00 00 00 00 | 01 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 39 | harmony:39 | medium |
| Philips | POWER_ON | RC5 | 0 | - | 32 | 36045 | RC5 | 00 00 00 00 | 20 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 28 | harmony:29 | medium |
| Philips | POWER_ON | RCA-38 | 11 | - | 120 | 37010 | RCA | 0D 00 00 00 | 1E 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RCA fields are bit-reversed; Harmony discrete-power models 4 | harmony:5 | medium |
| Philips | POWER_OFF | RC5 | 0 | - | 61 | 36045 | RC5 | 00 00 00 00 | 3D 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 415 | harmony:1483 | medium |
| Philips | POWER_OFF | RC6 | 0 | - | 61 | 36045 | RC6 | 00 00 00 00 | 3D 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 17 | harmony:35 | medium |
| Philips | POWER_OFF | RCA-38 | 11 | - | 88 | 37010 | RCA | 0D 00 00 00 | 1A 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RCA fields are bit-reversed; Harmony discrete-power models 4 | harmony:5 | medium |
| Philips | HDMI_1 | RC5 | 3 | - | 4 | 36045 | RC5 | 03 00 00 00 | 04 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:1897 | medium |
| Philips | HDMI_1 | RC5 | 3 | - | 57 | 36045 | RC5 | 03 00 00 00 | 39 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:779 | medium |
| Philips | HDMI_1 | RC5 | 3 | - | 6 | 36045 | RC5 | 03 00 00 00 | 06 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:142 | medium |
| Philips | HDMI_1 | RC5 | 3 | - | 56 | 36045 | RC5 | 03 00 00 00 | 38 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:9 | medium |
| Philips | HDMI_2 | RC5 | 0 | - | 57 | 36045 | RC5 | 00 00 00 00 | 39 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:1822 | medium |
| Philips | HDMI_2 | RC5 | 3 | - | 123 | 36045 | RC5X | 03 00 00 00 | 3B 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RC5X stores F-64 | harmony:766 | medium |
| Philips | HDMI_2 | RC5 | 3 | - | 4 | 36045 | RC5 | 03 00 00 00 | 04 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:142 | medium |
| Philips | HDMI_2 | RC5 | 3 | - | 6 | 36045 | RC5 | 03 00 00 00 | 06 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:22 | medium |
| Philips | HDMI_2 | RC5 | 3 | - | 57 | 36045 | RC5 | 03 00 00 00 | 39 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:9 | medium |
| Philips | HDMI_3 | RC5 | 3 | - | 56 | 36045 | RC5 | 03 00 00 00 | 38 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:1599 | medium |
| Philips | HDMI_3 | RC5 | 3 | - | 6 | 36045 | RC5 | 03 00 00 00 | 06 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:608 | medium |
| Philips | HDMI_3 | RC5 | 3 | - | 8 | 36045 | RC5 | 03 00 00 00 | 08 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:142 | medium |
| Philips | HDMI_3 | RC5 | 3 | - | 4 | 36045 | RC5 | 03 00 00 00 | 04 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:21 | medium |
| Philips | HDMI_3 | RC5 | 3 | - | 123 | 36045 | RC5X | 03 00 00 00 | 3B 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RC5X stores F-64 | harmony:9 | medium |
| Philips | HDMI_4 | RC5 | 3 | - | 57 | 36045 | RC5 | 03 00 00 00 | 39 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:809 | medium |
| Philips | HDMI_4 | RC5 | 3 | - | 7 | 36045 | RC5 | 03 00 00 00 | 07 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:196 | medium |
| Philips | HDMI_4 | RC5 | 3 | - | 8 | 36045 | RC5 | 03 00 00 00 | 08 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:21 | medium |
| Philips | HDMI_4 | RC5 | 3 | - | 6 | 36045 | RC5 | 03 00 00 00 | 06 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:6 | medium |
| Pioneer | POWER_ON | Pioneer | 170 | 85 | 26 | 39857 | Pioneer | AA 00 00 00 | 1A 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 266 | harmony:692 | medium |
| Pioneer | POWER_ON | NEC1 | 24 | 231 | 8 | 38029 | NEC | 18 00 00 00 | 08 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 5 | harmony:6 | medium |
| Pioneer | POWER_OFF | Pioneer | 170 | 85 | 27 | 39857 | Pioneer | AA 00 00 00 | 1B 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 266 | harmony:692 | medium |
| Pioneer | POWER_OFF | NEC1 | 24 | 24 | 192 | 38029 | NECext | 18 18 00 00 | C0 3F 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 5 | harmony:6 | medium |
| Polaroid | NETFLIX | RC5 | 1 | - | 39 | 36045 | RC5 | 01 00 00 00 | 27 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:7 | medium |
| Polaroid | YOUTUBE | RC5 | 1 | - | 59 | 36045 | RC5 | 01 00 00 00 | 3B 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:6 | medium |
| ProScan | HOME | NECx2 | 7 | 7 | 1 | 38029 | Samsung32 | 07 00 00 00 | 01 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:9 | medium |
| ProScan | POWER_ON | RCA | 15 | - | 58 | 56015 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 88 | harmony:143 | medium |
| ProScan | POWER_OFF | RCA | 15 | - | 59 | 56015 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 88 | harmony:143 | medium |
| RCA | NETFLIX | NEC1 | 234 | 199 | 82 | 38029 | NECext | EA C7 00 00 | 52 AD 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:2 harmony:2 | high |
| RCA | NETFLIX | NEC1 | 32 | 223 | 213 | 38029 | NEC | 20 00 00 00 | D5 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:12 | medium |
| RCA | NETFLIX | NEC1 | 4 | 251 | 76 | 38029 | NEC | 04 00 00 00 | 4C 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:7 | medium |
| RCA | NETFLIX | NEC1 | 227 | 28 | 66 | 38029 | NEC | E3 00 00 00 | 42 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:6 | medium |
| RCA | DISNEY_PLUS | NEC1 | 234 | 199 | 12 | 38000 | NECext | EA C7 00 00 | 0C F3 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 | low |
| RCA | APPLE_TV | NEC1 | 234 | 199 | 119 | 38000 | NECext | EA C7 00 00 | 77 88 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 | low |
| RCA | GOOGLE_PLAY | NEC1 | 234 | 199 | 84 | 38000 | NECext | EA C7 00 00 | 54 AB 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 | low |
| RCA | HOME | NEC1 | 234 | 199 | 3 | 38029 | NECext | EA C7 00 00 | 03 FC 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:2 harmony:2 | high |
| RCA | HOME | NEC1 | 32 | 223 | 208 | 38029 | NEC | 20 00 00 00 | D0 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:12 | medium |
| RCA | POWER_ON | RCA | 15 | - | 58 | 56015 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 316 | harmony:1292 | medium |
| RCA | POWER_OFF | RCA | 15 | - | 59 | 56015 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 316 | harmony:1292 | medium |
| RCA | HDMI_1 | NEC1 | 160 | 95 | 82 | 38029 | NEC | A0 00 00 00 | 52 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:13 | medium |
| RCA | HDMI_2 | NEC1 | 160 | 95 | 87 | 38029 | NEC | A0 00 00 00 | 57 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:13 | medium |
| RCA | HDMI_3 | NEC1 | 160 | 95 | 4 | 38029 | NEC | A0 00 00 00 | 04 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:13 | medium |
| RCA | HDMI_4 | NEC1 | 160 | 95 | 88 | 38029 | NEC | A0 00 00 00 | 58 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:10 | medium |
| Roku | NETFLIX | NEC1 | 234 | 199 | 82 | 38029 | NECext | EA C7 00 00 | 52 AD 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:2 harmony:12 | high |
| Roku | NETFLIX | NEC1 | 234 | 194 | 75 | 38029 | NECext | EA C2 00 00 | 4B B4 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 harmony:21 | high |
| Roku | YOUTUBE | NEC1 | 234 | 194 | 66 | 38029 | NECext | EA C2 00 00 | 42 BD 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 harmony:8 | high |
| Roku | PRIME_VIDEO | NEC1 | 234 | 194 | 16 | 38029 | NECext | EA C2 00 00 | 10 EF 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 harmony:19 | high |
| Roku | PRIME_VIDEO | NEC1 | 234 | 199 | 75 | 38029 | NECext | EA C7 00 00 | 4B B4 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:12 | medium |
| Roku | DISNEY_PLUS | NEC1 | 234 | 199 | 12 | 38000 | NECext | EA C7 00 00 | 0C F3 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 | low |
| Roku | DISNEY_PLUS | NEC1 | 234 | 194 | 17 | 38000 | NECext | EA C2 00 00 | 11 EE 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 | low |
| Roku | HULU | NEC1 | 234 | 194 | 77 | 38029 | NECext | EA C2 00 00 | 4D B2 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 harmony:18 | high |
| Roku | HULU | NEC1 | 234 | 199 | 77 | 38000 | NECext | EA C7 00 00 | 4D B2 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:2 | medium |
| Roku | MAX | NEC1 | 234 | 194 | 78 | 38029 | NECext | EA C2 00 00 | 4E B1 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 harmony:17 | high |
| Roku | MAX | NEC1 | 234 | 194 | 19 | 38000 | NECext | EA C2 00 00 | 13 EC 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 | low |
| Roku | APPLE_TV | NEC1 | 234 | 199 | 119 | 38000 | NECext | EA C7 00 00 | 77 88 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 | low |
| Roku | APPLE_TV | NEC1 | 234 | 194 | 22 | 38000 | NECext | EA C2 00 00 | 16 E9 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 | low |
| Roku | PARAMOUNT_PLUS | NEC1 | 234 | 194 | 106 | 38000 | NECext | EA C2 00 00 | 6A 95 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 | low |
| Roku | GOOGLE_PLAY | NEC1 | 234 | 194 | 65 | 38029 | NECext | EA C2 00 00 | 41 BE 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku); folded from a repeat-frame capture (F-128) | harmony:9 | low |
| Roku | VUDU | NEC1 | 234 | 199 | 8 | 38029 | NECext | EA C7 00 00 | 08 F7 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:12 | medium |
| Roku | VUDU | NEC1 | 234 | 194 | 15 | 38000 | NECext | EA C2 00 00 | 0F F0 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 | low |
| Roku | VUDU | NEC1 | 234 | 194 | 112 | 38029 | NECext | EA C2 00 00 | 70 8F 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku); folded from a repeat-frame capture (F-128) | harmony:9 | low |
| Roku | SLING | NEC1 | 234 | 194 | 39 | 38029 | NECext | EA C2 00 00 | 27 D8 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 harmony:17 | high |
| Roku | SPOTIFY | NEC1 | 234 | 194 | 81 | 38029 | NECext | EA C2 00 00 | 51 AE 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 harmony:8 | high |
| Roku | ESPN | NEC1 | 234 | 194 | 124 | 38000 | NECext | EA C2 00 00 | 7C 83 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 | low |
| Roku | ESPN | NEC1 | 234 | 199 | 114 | 38000 | NECext | EA C7 00 00 | 72 8D 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 | low |
| Roku | SHOWTIME | NEC1 | 234 | 194 | 79 | 38029 | NECext | EA C2 00 00 | 4F B0 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:17 | medium |
| Roku | LIVE_TV | NEC1 | 234 | 194 | 28 | 38000 | NECext | EA C2 00 00 | 1C E3 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 | low |
| Roku | HOME | NEC1 | 234 | 199 | 3 | 38029 | NECext | EA C7 00 00 | 03 FC 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:4 harmony:12 | high |
| Roku | HOME | NEC1 | 234 | 194 | 3 | 38029 | NECext | EA C2 00 00 | 03 FC 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:2 harmony:25 | high |
| Roku | HOME | NEC1 | 190 | 239 | 0 | 37683 | NECext | BE EF 00 00 | 00 FF 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:3 | high |
| Roku | POWER_ON | NEC1 | 234 | 199 | 22 | 38029 | NECext | EA C7 00 00 | 16 E9 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku); Harmony discrete-power models 12 | harmony:12 | medium |
| Roku | POWER_OFF | NEC1 | 234 | 199 | 24 | 38029 | NECext | EA C7 00 00 | 18 E7 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku); Harmony discrete-power models 12 | harmony:12 | medium |
| Roku | HDMI_1 | NEC1 | 234 | 199 | 33 | 38029 | NECext | EA C7 00 00 | 21 DE 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:12 | medium |
| Roku | HDMI_2 | NEC1 | 234 | 199 | 34 | 38029 | NECext | EA C7 00 00 | 22 DD 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:12 | medium |
| Roku | HDMI_3 | NEC1 | 234 | 199 | 35 | 38029 | NECext | EA C7 00 00 | 23 DC 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:12 | medium |
| Runco | POWER_ON | NECx2 | 7 | 7 | 15 | 38029 | Samsung32 | 07 00 00 00 | 0F 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 7 | harmony:7 | medium |
| Runco | POWER_OFF | NECx2 | 7 | 7 | 2 | 38029 | Samsung32 | 07 00 00 00 | 02 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 7 | harmony:7 | medium |
| Samsung | NETFLIX | NECx2 | 7 | 7 | 243 | 38029 | Samsung32 | 07 00 00 00 | F3 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:9 harmony:3258 | high |
| Samsung | PRIME_VIDEO | NECx2 | 7 | 7 | 244 | 38029 | Samsung32 | 07 00 00 00 | F4 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:9 harmony:2675 | high |
| Samsung | PRIME_VIDEO | NECx2 | 7 | 7 | 243 | 38029 | Samsung32 | 07 00 00 00 | F3 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:92 | medium |
| Samsung | DISNEY_PLUS | NECx2 | 7 | 7 | 223 | 38000 | Samsung32 | 07 00 00 00 | DF 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Samsung | HULU | NECx2 | 7 | 7 | 187 | 38000 | Samsung32 | 07 00 00 00 | BB 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Samsung | RAKUTEN_TV | NECx2 | 7 | 7 | 188 | 38000 | Samsung32 | 07 00 00 00 | BC 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Samsung | SAMSUNG_TV_PLUS | NECx2 | 7 | 7 | 180 | 38000 | Samsung32 | 07 00 00 00 | B4 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:4 | medium |
| Samsung | SMART_HUB | NECx2 | 7 | 7 | 121 | 38029 | Samsung32 | 07 00 00 00 | 79 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:9 harmony:8301 irdb | high |
| Samsung | SMART_HUB | NECx2 | 7 | 7 | 118 | 38000 | Samsung32 | 07 00 00 00 | 76 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:2 | medium |
| Samsung | SMART_HUB | NECx2 | 7 | 7 | 104 | 38029 | Samsung32 | 07 00 00 00 | 68 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:7 | medium |
| Samsung | SMART_HUB | NECx2 | 7 | 7 | 70 | 38000 | Samsung32 | 07 00 00 00 | 46 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Samsung | SMART_HUB | NECx2 | 7 | 7 | 1 | 38000 | Samsung32 | 07 00 00 00 | 01 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Samsung | APPS | NECx2 | 7 | 7 | 83 | 38029 | Samsung32 | 07 00 00 00 | 53 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:13 | medium |
| Samsung | HOME | NECx2 | 7 | 7 | 121 | 38029 | Samsung32 | 07 00 00 00 | 79 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:14 harmony:4117 | high |
| Samsung | HOME | NECx2 | 67 | 83 | 54 | 38029 | raw |  |  | IRP decimal D,S,F; S "-" = protocol default | harmony:14 | medium |
| Samsung | ASSISTANT | NECx2 | 7 | 7 | 253 | 38000 | Samsung32 | 07 00 00 00 | FD 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:2 | medium |
| Samsung | POWER_ON | NECx2 | 7 | 7 | 153 | 38029 | Samsung32 | 07 00 00 00 | 99 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 13252 | harmony:15870 irdb | high |
| Samsung | POWER_OFF | NECx2 | 7 | 7 | 152 | 38029 | Samsung32 | 07 00 00 00 | 98 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 13260 | flipper:3 harmony:15879 irdb | high |
| Samsung | HDMI_1 | NECx2 | 7 | 7 | 233 | 38029 | Samsung32 | 07 00 00 00 | E9 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:12406 irdb | high |
| Samsung | HDMI_1 | NECx2 | 7 | 7 | 139 | 38029 | Samsung32 | 07 00 00 00 | 8B 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:2967 | medium |
| Samsung | HDMI_2 | NECx2 | 7 | 7 | 190 | 38029 | Samsung32 | 07 00 00 00 | BE 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:14266 irdb | high |
| Samsung | HDMI_2 | NECx2 | 7 | 7 | 254 | 38029 | Samsung32 | 07 00 00 00 | FE 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:928 | medium |
| Samsung | HDMI_2 | NECx2 | 7 | 7 | 233 | 38029 | Samsung32 | 07 00 00 00 | E9 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:96 | medium |
| Samsung | HDMI_3 | NECx2 | 7 | 7 | 194 | 38029 | Samsung32 | 07 00 00 00 | C2 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:11845 irdb | high |
| Samsung | HDMI_3 | NECx2 | 7 | 7 | 197 | 38029 | Samsung32 | 07 00 00 00 | C5 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:11 | medium |
| Samsung | HDMI_4 | NECx2 | 7 | 7 | 197 | 38029 | Samsung32 | 07 00 00 00 | C5 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:9708 irdb | high |
| Sankey | NETFLIX | NEC1 | 32 | 223 | 5 | 38000 | NEC | 20 00 00 00 | 05 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Sankey | YOUTUBE | NEC1 | 32 | 223 | 88 | 38000 | NEC | 20 00 00 00 | 58 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Sanyo | NETFLIX | NEC1 | 234 | 199 | 82 | 38029 | NECext | EA C7 00 00 | 52 AD 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 harmony:2 | high |
| Sanyo | NETFLIX | NEC1 | 56 | 199 | 97 | 38029 | NEC | 38 00 00 00 | 61 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:9 | medium |
| Sanyo | YOUTUBE | NEC1 | 56 | 199 | 99 | 38029 | NEC | 38 00 00 00 | 63 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:9 | medium |
| Sanyo | DISNEY_PLUS | NEC1 | 234 | 199 | 12 | 38000 | NECext | EA C7 00 00 | 0C F3 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 | low |
| Sanyo | HOME | NEC1 | 234 | 199 | 3 | 38029 | NECext | EA C7 00 00 | 03 FC 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 harmony:2 | high |
| Sceptre | HOME | Sony12 | 1 | - | 74 | 39857 | SIRC | 01 00 00 00 | 4A 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:28 | medium |
| Schaub Lorenz | HDMI_1 | NECx2 | 7 | 7 | 139 | 38029 | Samsung32 | 07 00 00 00 | 8B 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:11 | medium |
| Schaub Lorenz | HDMI_2 | NECx2 | 7 | 7 | 190 | 38029 | Samsung32 | 07 00 00 00 | BE 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:11 | medium |
| Schaub Lorenz | HDMI_4 | NECx2 | 7 | 7 | 197 | 38029 | Samsung32 | 07 00 00 00 | C5 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:11 | medium |
| Sears | HDMI_2 | NEC1 | 4 | 251 | 204 | 38029 | NEC | 04 00 00 00 | CC 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| Sears | HDMI_3 | NEC1 | 4 | 251 | 233 | 38029 | NEC | 04 00 00 00 | E9 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| Seiki | NETFLIX | NEC1 | 2 | 125 | 95 | 38029 | NECext | 02 7D 00 00 | 5F A0 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:11 | high |
| Seiki | NETFLIX | NEC1 | 64 | 191 | 42 | 38029 | NEC | 40 00 00 00 | 2A 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:8 | medium |
| Seiki | YOUTUBE | NEC1 | 2 | 125 | 89 | 38029 | NECext | 02 7D 00 00 | 59 A6 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:5 | high |
| Seiki | YOUTUBE | NEC1 | 64 | 191 | 160 | 38029 | NEC | 40 00 00 00 | A0 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:8 | medium |
| Seiki | VUDU | NEC1 | 2 | 125 | 92 | 38029 | NECext | 02 7D 00 00 | 5C A3 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| Seiki | HOME | NEC1 | 64 | 191 | 95 | 38029 | NEC | 40 00 00 00 | 5F 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:8 | medium |
| Seura | POWER_ON | Sharp | 17 | - | 74 | 37010 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 8 | harmony:8 | medium |
| Seura | POWER_OFF | Sharp | 17 | - | 75 | 37010 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 8 | harmony:8 | medium |
| Seura | HDMI_1 | Sharp | 1 | - | 211 | 37010 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default | harmony:8 | medium |
| Seura | HDMI_2 | Sharp | 1 | - | 205 | 37010 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default | harmony:8 | medium |
| Seura | HDMI_3 | Sharp | 17 | - | 149 | 37010 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default | harmony:8 | medium |
| Sharp | NETFLIX | NEC1 | 4 | 251 | 76 | 38029 | NEC | 04 00 00 00 | 4C 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:89 | high |
| Sharp | NETFLIX | Sharp | 17 | - | 29 | 37010 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default | harmony:128 | medium |
| Sharp | NETFLIX | NEC1 | 0 | 127 | 110 | 38029 | NECext | 00 7F 00 00 | 6E 91 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:46 | medium |
| Sharp | NETFLIX | NEC1 | 234 | 199 | 82 | 38029 | NECext | EA C7 00 00 | 52 AD 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:6 | medium |
| Sharp | YOUTUBE | NEC1 | 4 | 251 | 73 | 38029 | NEC | 04 00 00 00 | 49 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:87 | medium |
| Sharp | YOUTUBE | NEC1 | 0 | 127 | 106 | 38029 | NECext | 00 7F 00 00 | 6A 95 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:46 | medium |
| Sharp | YOUTUBE | NEC1 | 0 | 127 | 5 | 38029 | NECext | 00 7F 00 00 | 05 FA 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:6 | medium |
| Sharp | PRIME_VIDEO | NEC1 | 4 | 251 | 71 | 38029 | NEC | 04 00 00 00 | 47 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:64 | medium |
| Sharp | PRIME_VIDEO | NEC1 | 234 | 199 | 75 | 38029 | NECext | EA C7 00 00 | 4B B4 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:6 | medium |
| Sharp | HULU | NEC1 | 4 | 251 | 92 | 38000 | NEC | 04 00 00 00 | 5C 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Sharp | VUDU | NEC1 | 4 | 251 | 72 | 38029 | NEC | 04 00 00 00 | 48 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:84 | medium |
| Sharp | VUDU | NEC1 | 234 | 199 | 8 | 38029 | NECext | EA C7 00 00 | 08 F7 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:6 | medium |
| Sharp | SLING | NEC1 | 4 | 251 | 69 | 38000 | NEC | 04 00 00 00 | 45 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Sharp | FANDANGO | NEC1 | 4 | 251 | 96 | 38029 | NEC | 04 00 00 00 | 60 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:21 | medium |
| Sharp | LIVE_TV | NEC1 | 4 | 251 | 178 | 38029 | NEC | 04 00 00 00 | B2 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:48 | medium |
| Sharp | LIVE_TV | NEC1 | 4 | 251 | 29 | 38029 | NEC | 04 00 00 00 | 1D 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:20 | medium |
| Sharp | APPS | NEC1 | 4 | 251 | 15 | 38029 | NEC | 04 00 00 00 | 0F 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:80 | medium |
| Sharp | APPS | Sharp | 17 | - | 107 | 37010 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default | harmony:52 | medium |
| Sharp | HOME | NEC1 | 4 | 251 | 74 | 38029 | NEC | 04 00 00 00 | 4A 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:73 | medium |
| Sharp | HOME | Sharp | 17 | - | 187 | 37010 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default | harmony:53 | medium |
| Sharp | HOME | NEC1 | 4 | 251 | 142 | 38029 | NEC | 04 00 00 00 | 8E 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:18 | medium |
| Sharp | HOME | Sharp | 17 | - | 107 | 37010 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default | harmony:8 | medium |
| Sharp | HOME | Sharp | 17 | - | 39 | 37010 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default | harmony:6 | medium |
| Sharp | HOME | NEC1 | 234 | 199 | 3 | 38029 | NECext | EA C7 00 00 | 03 FC 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:6 | medium |
| Sharp | POWER_ON | Sharp | 17 | - | 74 | 37010 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 394 | harmony:2169 | medium |
| Sharp | POWER_ON | NEC1 | 234 | 199 | 22 | 38029 | NECext | EA C7 00 00 | 16 E9 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku); Harmony discrete-power models 6 | harmony:6 | medium |
| Sharp | POWER_OFF | Sharp | 17 | - | 75 | 37010 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 402 | harmony:2177 | medium |
| Sharp | POWER_OFF | NEC1 | 234 | 199 | 24 | 38029 | NECext | EA C7 00 00 | 18 E7 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku); Harmony discrete-power models 6 | harmony:6 | medium |
| Sharp | HDMI_1 | NEC1 | 4 | 251 | 124 | 38029 | NEC | 04 00 00 00 | 7C 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:93 | medium |
| Sharp | HDMI_1 | Sharp | 17 | - | 245 | 37010 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default | harmony:9 | medium |
| Sharp | HDMI_1 | Sharp | 1 | - | 53 | 37010 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default | harmony:8 | medium |
| Sharp | HDMI_1 | NEC1 | 0 | 127 | 98 | 38029 | NECext | 00 7F 00 00 | 62 9D 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:7 | medium |
| Sharp | HDMI_1 | NEC1 | 234 | 199 | 33 | 38029 | NECext | EA C7 00 00 | 21 DE 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:6 | medium |
| Sharp | HDMI_2 | NEC1 | 4 | 251 | 125 | 38029 | NEC | 04 00 00 00 | 7D 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:93 | medium |
| Sharp | HDMI_2 | Sharp | 17 | - | 248 | 37010 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default | harmony:9 | medium |
| Sharp | HDMI_2 | Sharp | 1 | - | 54 | 37010 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default | harmony:8 | medium |
| Sharp | HDMI_2 | NEC1 | 0 | 127 | 99 | 38029 | NECext | 00 7F 00 00 | 63 9C 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:7 | medium |
| Sharp | HDMI_2 | NEC1 | 234 | 199 | 34 | 38029 | NECext | EA C7 00 00 | 22 DD 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:6 | medium |
| Sharp | HDMI_3 | NEC1 | 4 | 251 | 126 | 38029 | NEC | 04 00 00 00 | 7E 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:91 | medium |
| Sharp | HDMI_3 | Sharp | 17 | - | 149 | 37010 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default | harmony:9 | medium |
| Sharp | HDMI_3 | NEC1 | 0 | 127 | 100 | 38029 | NECext | 00 7F 00 00 | 64 9B 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:7 | medium |
| Sharp | HDMI_3 | NEC1 | 234 | 199 | 35 | 38029 | NECext | EA C7 00 00 | 23 DC 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:6 | medium |
| Sharp | HDMI_4 | NEC1 | 4 | 251 | 127 | 38029 | NEC | 04 00 00 00 | 7F 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:63 | medium |
| Skyworth | NETFLIX | NECx2 | 14 | 14 | 213 | 38029 | Samsung32 | 0E 00 00 00 | D5 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| Skyworth | GOOGLE_PLAY | NECx2 | 14 | 14 | 194 | 38029 | Samsung32 | 0E 00 00 00 | C2 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| Skyworth | HOME | NECx2 | 14 | 14 | 120 | 38029 | Samsung32 | 0E 00 00 00 | 78 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:10 | medium |
| Soniq | YOUTUBE | NEC1 | 114 | 221 | 98 | 38029 | NECext | 72 DD 00 00 | 62 9D 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:9 | medium |
| Soniq | APPS | NEC1 | 114 | 221 | 204 | 38029 | NECext | 72 DD 00 00 | CC 33 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:8 | medium |
| Soniq | HOME | NEC1 | 114 | 221 | 22 | 38029 | NECext | 72 DD 00 00 | 16 E9 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:43 | medium |
| Sony | NETFLIX | Sony15 | 26 | - | 124 | 39857 | SIRC15 | 1A 00 00 00 | 7C 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:3 harmony:1359 | high |
| Sony | YOUTUBE | Sony15 | 196 | - | 71 | 39857 | SIRC15 | C4 00 00 00 | 47 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:349 | medium |
| Sony | GOOGLE_PLAY | Sony15 | 196 | - | 70 | 39857 | SIRC15 | C4 00 00 00 | 46 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:2 harmony:777 | high |
| Sony | APPS | Sony15 | 196 | - | 42 | 39857 | SIRC15 | C4 00 00 00 | 2A 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:3 harmony:401 | high |
| Sony | APPS | Sony15 | 26 | - | 125 | 39857 | SIRC15 | 1A 00 00 00 | 7D 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:209 | medium |
| Sony | HOME | Sony12 | 1 | - | 96 | 39857 | SIRC | 01 00 00 00 | 60 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:15 harmony:1829 | high |
| Sony | POWER_ON | Sony12 | 1 | - | 46 | 39857 | SIRC | 01 00 00 00 | 2E 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 5806 | flipper:2 harmony:7127 irdb | high |
| Sony | POWER_OFF | Sony12 | 1 | - | 47 | 39857 | SIRC | 01 00 00 00 | 2F 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 5804 | flipper:3 harmony:7125 irdb | high |
| Sony | HDMI_1 | Sony15 | 26 | - | 90 | 39857 | SIRC15 | 1A 00 00 00 | 5A 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:3 harmony:2195 | high |
| Sony | HDMI_1 | Sony12 | 26 | - | 90 | 39857 | SIRC | 1A 00 00 00 | 5A 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:3717 | medium |
| Sony | HDMI_1 | Sony12 | 1 | - | 73 | 39857 | SIRC | 01 00 00 00 | 49 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:66 | medium |
| Sony | HDMI_1 | Sony12 | 1 | - | 71 | 39857 | SIRC | 01 00 00 00 | 47 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:19 | medium |
| Sony | HDMI_2 | Sony15 | 26 | - | 91 | 39857 | SIRC15 | 1A 00 00 00 | 5B 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:3 harmony:2198 | high |
| Sony | HDMI_2 | Sony12 | 26 | - | 91 | 39857 | SIRC | 1A 00 00 00 | 5B 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:3712 | medium |
| Sony | HDMI_2 | Sony15 | 151 | - | 66 | 39857 | SIRC15 | 97 00 00 00 | 42 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:66 | medium |
| Sony | HDMI_2 | Sony12 | 1 | - | 72 | 39857 | SIRC | 01 00 00 00 | 48 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:19 | medium |
| Sony | HDMI_3 | Sony15 | 26 | - | 92 | 39857 | SIRC15 | 1A 00 00 00 | 5C 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:3 harmony:1872 | high |
| Sony | HDMI_3 | Sony12 | 26 | - | 92 | 39857 | SIRC | 1A 00 00 00 | 5C 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:3699 | medium |
| Sony | HDMI_3 | Sony15 | 119 | - | 101 | 39857 | SIRC15 | 77 00 00 00 | 65 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:55 | medium |
| Sony | HDMI_3 | Sony12 | 1 | - | 73 | 39857 | SIRC | 01 00 00 00 | 49 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:7 | medium |
| Sony | HDMI_4 | Sony15 | 26 | - | 93 | 39857 | SIRC15 | 1A 00 00 00 | 5D 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:3 harmony:1755 | high |
| Sony | HDMI_4 | Sony20 | 16 | 40 | 19 | 39857 | SIRC20 | 10 05 00 00 | 13 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:16 | medium |
| Starwind | ASSISTANT | NEC1 | 0 | 127 | 146 | 38000 | NECext | 00 7F 00 00 | 92 6D 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Strong | NETFLIX | NEC1 | 64 | 191 | 88 | 38000 | NEC | 40 00 00 00 | 58 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Strong | YOUTUBE | NEC1 | 64 | 191 | 85 | 38000 | NEC | 40 00 00 00 | 55 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Strong | PRIME_VIDEO | NEC1 | 64 | 191 | 80 | 38000 | NEC | 40 00 00 00 | 50 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Strong | GOOGLE_PLAY | NEC1 | 64 | 191 | 130 | 38000 | NEC | 40 00 00 00 | 82 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Strong | HOME | NECx2 | 14 | 14 | 120 | 38029 | Samsung32 | 0E 00 00 00 | 78 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:3 | high |
| Strong | ASSISTANT | NEC1 | 64 | 191 | 97 | 38000 | NEC | 40 00 00 00 | 61 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Sunbrite | POWER_ON | Sony12 | 1 | - | 46 | 39857 | SIRC | 01 00 00 00 | 2E 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 40 | harmony:40 | medium |
| Sunbrite | POWER_OFF | Sony12 | 1 | - | 47 | 39857 | SIRC | 01 00 00 00 | 2F 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 40 | harmony:40 | medium |
| Sunbrite | HDMI_1 | Sony12 | 1 | - | 72 | 39857 | SIRC | 01 00 00 00 | 48 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:28 | medium |
| Sunbrite | HDMI_2 | Sony12 | 1 | - | 73 | 39857 | SIRC | 01 00 00 00 | 49 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:28 | medium |
| Sunbrite | HDMI_3 | Sony12 | 1 | - | 67 | 39857 | SIRC | 01 00 00 00 | 43 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:7 | medium |
| Syntax-Brillian | HDMI_1 | NEC1 | 4 | 185 | 75 | 38029 | NECext | 04 B9 00 00 | 4B B4 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:59 | medium |
| Syntax-Brillian | HDMI_1 | NEC1 | 4 | 185 | 77 | 38029 | NECext | 04 B9 00 00 | 4D B2 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:19 | medium |
| Syntax-Brillian | HDMI_2 | NEC1 | 4 | 185 | 76 | 38029 | NECext | 04 B9 00 00 | 4C B3 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:78 | medium |
| TCL | NETFLIX | RCA-38 | 15 | - | 239 | 38029 | RCA | 0F 00 00 00 | F7 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RCA fields are bit-reversed | flipper:3 harmony:176 | high |
| TCL | NETFLIX | NEC1 | 234 | 199 | 82 | 38029 | NECext | EA C7 00 00 | 52 AD 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:3 harmony:9 | high |
| TCL | NETFLIX | RCA | 15 | - | 239 | 56015 | raw/none |  |  | IRP decimal D,S,F; S "-" = protocol default | harmony:6 | medium |
| TCL | YOUTUBE | RCA-38 | 15 | - | 226 | 38029 | RCA | 0F 00 00 00 | 47 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RCA fields are bit-reversed | flipper:3 harmony:2 | high |
| TCL | YOUTUBE | NEC1 | 234 | 199 | 86 | 38000 | NECext | EA C7 00 00 | 56 A9 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 | low |
| TCL | PRIME_VIDEO | NEC1 | 234 | 199 | 75 | 38029 | NECext | EA C7 00 00 | 4B B4 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 harmony:9 | high |
| TCL | PRIME_VIDEO | RCA-38 | 15 | - | 193 | 38000 | RCA | 0F 00 00 00 | 83 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RCA fields are bit-reversed | flipper:1 | low |
| TCL | DISNEY_PLUS | NEC1 | 234 | 199 | 12 | 38000 | NECext | EA C7 00 00 | 0C F3 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 | low |
| TCL | HULU | NEC1 | 234 | 199 | 77 | 38029 | NECext | EA C7 00 00 | 4D B2 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:3 harmony:1 | high |
| TCL | APPLE_TV | NEC1 | 234 | 199 | 119 | 38000 | NECext | EA C7 00 00 | 77 88 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 | low |
| TCL | VUDU | NEC1 | 234 | 199 | 8 | 38029 | NECext | EA C7 00 00 | 08 F7 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:9 | medium |
| TCL | SLING | NEC1 | 234 | 199 | 6 | 38000 | NECext | EA C7 00 00 | 06 F9 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:2 | medium |
| TCL | ESPN | NEC1 | 234 | 199 | 114 | 38000 | NECext | EA C7 00 00 | 72 8D 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:1 | low |
| TCL | FREEVIEW | RCA-38 | 15 | - | 234 | 38000 | RCA | 0F 00 00 00 | 57 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RCA fields are bit-reversed | flipper:1 | low |
| TCL | SMART_HUB | RCA-38 | 15 | - | 234 | 38000 | RCA | 0F 00 00 00 | 57 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RCA fields are bit-reversed | flipper:1 | low |
| TCL | APPS | RCA-38 | 15 | - | 214 | 38029 | RCA | 0F 00 00 00 | 6B 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RCA fields are bit-reversed | harmony:7 | medium |
| TCL | APPS | RCA-38 | 15 | - | 236 | 38000 | RCA | 0F 00 00 00 | 37 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RCA fields are bit-reversed | flipper:1 | low |
| TCL | HOME | NEC1 | 234 | 199 | 3 | 38029 | NECext | EA C7 00 00 | 03 FC 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | flipper:6 harmony:9 | high |
| TCL | HOME | RCA-38 | 15 | - | 8 | 38029 | RCA | 0F 00 00 00 | 10 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RCA fields are bit-reversed | flipper:3 harmony:7 | high |
| TCL | HOME | RCA-38 | 15 | - | 238 | 38029 | RCA | 0F 00 00 00 | 77 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RCA fields are bit-reversed | harmony:18 | medium |
| TCL | ASSISTANT | RCA-38 | 15 | - | 92 | 38000 | RCA | 0F 00 00 00 | 3A 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RCA fields are bit-reversed | flipper:1 | low |
| TCL | POWER_ON | NEC1 | 234 | 199 | 22 | 38029 | NECext | EA C7 00 00 | 16 E9 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku); Harmony discrete-power models 9 | harmony:9 | medium |
| TCL | POWER_OFF | NEC1 | 234 | 199 | 24 | 38029 | NECext | EA C7 00 00 | 18 E7 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku); Harmony discrete-power models 9 | harmony:9 | medium |
| TCL | HDMI_1 | NEC1 | 234 | 199 | 33 | 38029 | NECext | EA C7 00 00 | 21 DE 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:9 | medium |
| TCL | HDMI_2 | NEC1 | 234 | 199 | 34 | 38029 | NECext | EA C7 00 00 | 22 DD 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:9 | medium |
| TCL | HDMI_3 | NEC1 | 234 | 199 | 35 | 38029 | NECext | EA C7 00 00 | 23 DC 00 00 | IRP decimal D,S,F; S "-" = protocol default; Roku: repeat frames set bit7 of byte3 (IRP Roku) | harmony:9 | medium |
| Techwood | NETFLIX | RC5 | 1 | - | 39 | 36045 | RC5 | 01 00 00 00 | 27 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:6 | medium |
| Techwood | YOUTUBE | RC5 | 1 | - | 59 | 36045 | RC5 | 01 00 00 00 | 3B 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| Techwood | FREEVIEW | RC5 | 1 | - | 26 | 36045 | RC5 | 01 00 00 00 | 1A 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| Telefunken | NETFLIX | RC5 | 1 | - | 39 | 36045 | RC5 | 01 00 00 00 | 27 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:2 harmony:97 | high |
| Telefunken | YOUTUBE | RC5 | 1 | - | 41 | 36045 | RC5 | 01 00 00 00 | 29 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:2 harmony:92 | high |
| Telefunken | YOUTUBE | RC5 | 1 | - | 59 | 36045 | RC5 | 01 00 00 00 | 3B 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:21 | medium |
| Telefunken | PRIME_VIDEO | RC5 | 1 | - | 62 | 36000 | RC5 | 01 00 00 00 | 3E 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Telefunken | RAKUTEN_TV | RC5 | 1 | - | 29 | 36000 | RC5 | 01 00 00 00 | 1D 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Telefunken | SMART_HUB | RC5 | 1 | - | 46 | 36000 | RC5 | 01 00 00 00 | 2E 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Thomson | NETFLIX | RCA-38 | 15 | - | 239 | 38029 | RCA | 0F 00 00 00 | F7 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RCA fields are bit-reversed | harmony:24 | medium |
| Thomson | HOME | RCA-38 | 15 | - | 238 | 38029 | RCA | 0F 00 00 00 | 77 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RCA fields are bit-reversed | harmony:23 | medium |
| Toshiba | NETFLIX | NEC1 | 2 | 125 | 95 | 38029 | NECext | 02 7D 00 00 | 5F A0 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:7 | high |
| Toshiba | NETFLIX | RC5 | 1 | - | 39 | 36045 | RC5 | 01 00 00 00 | 27 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:2 | high |
| Toshiba | NETFLIX | NEC1 | 64 | 190 | 42 | 38029 | NECext | 40 BE 00 00 | 2A D5 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:139 | medium |
| Toshiba | YOUTUBE | RC5 | 1 | - | 41 | 36045 | RC5 | 01 00 00 00 | 29 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:2 | high |
| Toshiba | YOUTUBE | NEC1 | 64 | 190 | 134 | 38029 | NECext | 40 BE 00 00 | 86 79 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:36 | medium |
| Toshiba | PRIME_VIDEO | NEC1 | 2 | 125 | 161 | 38029 | NECext | 02 7D 00 00 | A1 5E 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:7 | high |
| Toshiba | PRIME_VIDEO | RC5 | 1 | - | 62 | 36000 | RC5 | 01 00 00 00 | 3E 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Toshiba | MAX | NEC1 | 2 | 125 | 162 | 38029 | NECext | 02 7D 00 00 | A2 5D 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:7 | medium |
| Toshiba | RAKUTEN_TV | NEC1 | 64 | 191 | 206 | 38029 | NEC | 40 00 00 00 | CE 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:30 | medium |
| Toshiba | GOOGLE_PLAY | NEC1 | 64 | 191 | 215 | 38029 | NEC | 40 00 00 00 | D7 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:6 | medium |
| Toshiba | GOOGLE_PLAY | RC5 | 1 | - | 44 | 36000 | RC5 | 01 00 00 00 | 2C 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Toshiba | FREEVIEW | NEC1 | 64 | 190 | 135 | 38029 | NECext | 40 BE 00 00 | 87 78 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:48 | medium |
| Toshiba | APPS | NEC1 | 64 | 190 | 41 | 38029 | NECext | 40 BE 00 00 | 29 D6 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| Toshiba | APPS | NEC1 | 2 | 125 | 162 | 38000 | NECext | 02 7D 00 00 | A2 5D 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Toshiba | HOME | NEC1 | 64 | 190 | 52 | 38029 | NECext | 40 BE 00 00 | 34 CB 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:70 | medium |
| Toshiba | HOME | NEC1 | 64 | 191 | 64 | 38029 | NEC | 40 00 00 00 | 40 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:23 | medium |
| Toshiba | HOME | NEC1 | 2 | 125 | 159 | 38000 | NECext | 02 7D 00 00 | 9F 60 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:2 | medium |
| Toshiba | HOME | NEC1 | 64 | 191 | 118 | 38029 | NEC | 40 00 00 00 | 76 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:18 | medium |
| Toshiba | HOME | NEC1 | 64 | 191 | 88 | 38029 | NEC | 40 00 00 00 | 58 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:7 | medium |
| Toshiba | HOME | NEC1 | 64 | 191 | 208 | 38029 | NEC | 40 00 00 00 | D0 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:6 | medium |
| Toshiba | ASSISTANT | NEC1 | 2 | 125 | 160 | 38000 | NECext | 02 7D 00 00 | A0 5F 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Toshiba | POWER_ON | NEC1 | 64 | 191 | 126 | 38029 | NEC | 40 00 00 00 | 7E 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 337 | harmony:2435 irdb | high |
| Toshiba | POWER_OFF | NEC1 | 64 | 191 | 127 | 38029 | NEC | 40 00 00 00 | 7F 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 337 | harmony:2435 irdb | high |
| Toshiba | HDMI_1 | NEC1 | 64 | 191 | 56 | 38029 | NEC | 40 00 00 00 | 38 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:811 | medium |
| Toshiba | HDMI_1 | NEC1 | 64 | 191 | 35 | 38029 | NEC | 40 00 00 00 | 23 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:99 | medium |
| Toshiba | HDMI_1 | NEC1 | 64 | 191 | 34 | 38029 | NEC | 40 00 00 00 | 22 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:31 | medium |
| Toshiba | HDMI_1 | NEC1 | 64 | 191 | 33 | 38029 | NEC | 40 00 00 00 | 21 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:20 | medium |
| Toshiba | HDMI_2 | NEC1 | 64 | 191 | 57 | 38029 | NEC | 40 00 00 00 | 39 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:811 | medium |
| Toshiba | HDMI_2 | NEC1 | 64 | 191 | 36 | 38029 | NEC | 40 00 00 00 | 24 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:99 | medium |
| Toshiba | HDMI_2 | NEC1 | 64 | 191 | 35 | 38029 | NEC | 40 00 00 00 | 23 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:31 | medium |
| Toshiba | HDMI_2 | NEC1 | 64 | 191 | 34 | 38029 | NEC | 40 00 00 00 | 22 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:20 | medium |
| Toshiba | HDMI_3 | NEC1 | 64 | 191 | 58 | 38029 | NEC | 40 00 00 00 | 3A 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:753 | medium |
| Toshiba | HDMI_3 | NEC1 | 64 | 191 | 37 | 38029 | NEC | 40 00 00 00 | 25 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:118 | medium |
| Toshiba | HDMI_3 | NEC1 | 64 | 191 | 36 | 38029 | NEC | 40 00 00 00 | 24 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:29 | medium |
| Toshiba | HDMI_4 | NEC1 | 64 | 191 | 59 | 38029 | NEC | 40 00 00 00 | 3B 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:362 | medium |
| Toshiba | HDMI_4 | NEC1 | 64 | 191 | 57 | 38029 | NEC | 40 00 00 00 | 39 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:83 | medium |
| TV89 | APPS | NEC1 | 1 | 254 | 15 | 38000 | NEC | 01 00 00 00 | 0F 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| ViewSonic | POWER_ON | RCA-38 | 11 | - | 120 | 37010 | RCA | 0D 00 00 00 | 1E 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RCA fields are bit-reversed; Harmony discrete-power models 5 | harmony:7 | medium |
| ViewSonic | POWER_OFF | RCA-38 | 11 | - | 88 | 37010 | RCA | 0D 00 00 00 | 1A 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Flipper RCA fields are bit-reversed; Harmony discrete-power models 5 | harmony:7 | medium |
| Vizio | NETFLIX | NEC1 | 4 | 251 | 235 | 38029 | NEC | 04 00 00 00 | EB 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:7 harmony:438 | high |
| Vizio | PRIME_VIDEO | NEC1 | 4 | 251 | 234 | 38029 | NEC | 04 00 00 00 | EA 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:7 harmony:363 | high |
| Vizio | DISNEY_PLUS | NEC1 | 4 | 251 | 31 | 38000 | NEC | 04 00 00 00 | 1F 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:2 | medium |
| Vizio | HULU | NEC1 | 4 | 251 | 249 | 38000 | NEC | 04 00 00 00 | F9 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:4 | medium |
| Vizio | MAX | NEC1 | 4 | 251 | 97 | 38000 | NEC | 04 00 00 00 | 61 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Vizio | PEACOCK | NEC1 | 4 | 251 | 81 | 38000 | NEC | 04 00 00 00 | 51 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:2 | medium |
| Vizio | VUDU | NEC1 | 4 | 251 | 236 | 38029 | NEC | 04 00 00 00 | EC 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:5 harmony:417 | high |
| Vizio | TUBI | NEC1 | 4 | 251 | 90 | 38000 | NEC | 04 00 00 00 | 5A 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:2 | medium |
| Vizio | PLUTO_TV | NEC1 | 4 | 251 | 96 | 38000 | NEC | 04 00 00 00 | 60 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Vizio | HOME | NEC1 | 4 | 251 | 45 | 38000 | NEC | 04 00 00 00 | 2D 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:6 | medium |
| Vizio | ASSISTANT | NEC1 | 4 | 251 | 64 | 38000 | NEC | 04 00 00 00 | 40 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 | low |
| Vizio | POWER_ON | NEC1 | 4 | 251 | 42 | 38029 | NEC | 04 00 00 00 | 2A 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 416 | harmony:529 | medium |
| Vizio | POWER_OFF | NEC1 | 4 | 251 | 37 | 38029 | NEC | 04 00 00 00 | 25 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 416 | harmony:529 | medium |
| Vizio | HDMI_1 | NEC1 | 4 | 251 | 129 | 38029 | NEC | 04 00 00 00 | 81 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:576 | high |
| Vizio | HDMI_2 | NEC1 | 4 | 251 | 130 | 38029 | NEC | 04 00 00 00 | 82 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:576 | high |
| Vizio | HDMI_2 | NEC1 | 4 | 251 | 204 | 38029 | NEC | 04 00 00 00 | CC 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:14 | medium |
| Vizio | HDMI_3 | NEC1 | 4 | 251 | 131 | 38029 | NEC | 04 00 00 00 | 83 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | flipper:1 harmony:499 | high |
| Vizio | HDMI_3 | NEC1 | 4 | 251 | 233 | 38029 | NEC | 04 00 00 00 | E9 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:14 | medium |
| Vizio | HDMI_4 | NEC1 | 4 | 251 | 132 | 38029 | NEC | 04 00 00 00 | 84 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:448 | medium |
| Vu | NETFLIX | NEC1 | 0 | 191 | 71 | 38029 | NECext | 00 BF 00 00 | 47 B8 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| Vu | YOUTUBE | NEC1 | 0 | 191 | 170 | 38029 | NECext | 00 BF 00 00 | AA 55 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:5 | medium |
| Vu | LIVE_TV | NEC1 | 0 | 191 | 27 | 38029 | NECext | 00 BF 00 00 | 1B E4 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:6 | medium |
| Vu | HOME | NEC1 | 0 | 191 | 32 | 38029 | NECext | 00 BF 00 00 | 20 DF 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:6 | medium |
| Westinghouse | NETFLIX | NEC1 | 2 | 125 | 95 | 38029 | NECext | 02 7D 00 00 | 5F A0 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:31 | medium |
| Westinghouse | NETFLIX | Sony12 | 1 | - | 49 | 39857 | SIRC | 01 00 00 00 | 31 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:19 | medium |
| Westinghouse | YOUTUBE | Sony12 | 1 | - | 48 | 39857 | SIRC | 01 00 00 00 | 30 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:18 | medium |
| Westinghouse | YOUTUBE | NEC1 | 2 | 125 | 93 | 38029 | NECext | 02 7D 00 00 | 5D A2 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:12 | medium |
| Westinghouse | PRIME_VIDEO | NEC1 | 2 | 125 | 94 | 38029 | NECext | 02 7D 00 00 | 5E A1 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:15 | medium |
| Westinghouse | VUDU | Sony12 | 1 | - | 36 | 39857 | SIRC | 01 00 00 00 | 24 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:8 | medium |
| Westinghouse | VUDU | NEC1 | 2 | 125 | 92 | 38029 | NECext | 02 7D 00 00 | 5C A3 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:7 | medium |
| Westinghouse | HOME | NEC1 | 2 | 125 | 82 | 38029 | NECext | 02 7D 00 00 | 52 AD 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:15 | medium |
| Westinghouse | POWER_ON | NEC1 | 2 | 125 | 151 | 38029 | NECext | 02 7D 00 00 | 97 68 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 12 | harmony:15 | medium |
| Westinghouse | POWER_OFF | NEC1 | 2 | 125 | 17 | 38029 | NECext | 02 7D 00 00 | 11 EE 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 12 | harmony:15 | medium |
| Westinghouse | HDMI_1 | Sony12 | 1 | - | 66 | 39857 | SIRC | 01 00 00 00 | 42 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:42 | medium |
| Westinghouse | HDMI_1 | NEC1 | 2 | 125 | 152 | 38029 | NECext | 02 7D 00 00 | 98 67 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:15 | medium |
| Westinghouse | HDMI_1 | Sony12 | 26 | - | 90 | 39857 | SIRC | 1A 00 00 00 | 5A 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:8 | medium |
| Westinghouse | HDMI_2 | Sony12 | 1 | - | 68 | 39857 | SIRC | 01 00 00 00 | 44 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:42 | medium |
| Westinghouse | HDMI_2 | NEC1 | 2 | 125 | 153 | 38029 | NECext | 02 7D 00 00 | 99 66 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:15 | medium |
| Westinghouse | HDMI_2 | Sony12 | 26 | - | 91 | 39857 | SIRC | 1A 00 00 00 | 5B 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:8 | medium |
| Westinghouse | HDMI_3 | NEC1 | 2 | 125 | 154 | 38029 | NECext | 02 7D 00 00 | 9A 65 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:15 | medium |
| Westinghouse | HDMI_3 | Sony12 | 26 | - | 92 | 39857 | SIRC | 1A 00 00 00 | 5C 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:8 | medium |
| Westinghouse | HDMI_4 | NEC1 | 2 | 125 | 155 | 38029 | NECext | 02 7D 00 00 | 9B 64 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:15 | medium |
| Zenith | POWER_ON | NEC1 | 4 | 251 | 196 | 38029 | NEC | 04 00 00 00 | C4 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 43 | harmony:117 | medium |
| Zenith | POWER_OFF | NEC1 | 4 | 251 | 197 | 38029 | NEC | 04 00 00 00 | C5 00 00 00 | IRP decimal D,S,F; S "-" = protocol default; Harmony discrete-power models 43 | harmony:117 | medium |
| Zenith | HDMI_1 | NEC1 | 4 | 251 | 206 | 38029 | NEC | 04 00 00 00 | CE 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:7 | medium |
| Zenith | HDMI_1 | NEC1 | 4 | 251 | 198 | 38029 | NEC | 04 00 00 00 | C6 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:7 | medium |
| Zenith | HDMI_2 | NEC1 | 4 | 251 | 204 | 38029 | NEC | 04 00 00 00 | CC 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:106 | medium |
| Zenith | HDMI_3 | NEC1 | 4 | 251 | 233 | 38029 | NEC | 04 00 00 00 | E9 00 00 00 | IRP decimal D,S,F; S "-" = protocol default | harmony:97 | medium |
