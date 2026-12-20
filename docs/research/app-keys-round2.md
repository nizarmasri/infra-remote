# App shortcut keys, round 2: YouTube first

Status: COMPLETE (2026-12-20). This is a targeted second pass after `app-keys.md` (round 1). Machine-readable rows:
`docs/research/app-keys-round2.tsv`, in round 1's exact column layout (200 rows: new codes, plus round-1 codes
upgraded by a new independent source). The grade is the `confidence` column (A = `high`, B = `medium`, C = `low`) and
the first words of `harmony_example_models` ("grade A; ..."). Two rows are deliberately written one step lower than
their grade; see section 10. NEC1 subdevices are written out (e.g. 251), as in round 1.

## 0. The YouTube answer for Samsung, LG and Vizio

**Samsung: YouTube = `NECx2 7,7, F=250` (Flipper `Samsung32 07 00 00 00 / FA 00 00 00`, 32-bit hex `0xE0E05FA0`).
Grade A.**
- Sources that agree: the Global Caché IR database (`APP YOUTUBE`, copied into the JP1 device upgrade "Samsung Frame
  TVs"), the JP1 upgrade "Samsung QN75Q70" (2020), a Flipper-IRDB user-created universal Samsung file (2023), and the
  JP1 S90D (2024) and master files. The S90D file was apparently tried on a US S90D.
- Round 1 found no code because its sources stop around 2021 (Harmony) or were not mined (JP1 files, Flipper's
  `Universal_TV_Remotes/`).
- Samsung printed a YouTube key only on its **2025** remotes: BN59-01483C (EU, with numeric keypad), BN59-01480K (AU,
  sold for 2023 to 2025 sets) and BN59-01480U / BN59-01484A (US). None of the 2024-or-earlier remotes checked has one.
- No capture of that printed key is published yet. Every source says the TV opens YouTube on 250, and the code has
  existed since at least the 2019 sets. A capture of BN59-01483C would close the last gap.
- On pre-2012 Samsung sets, 250 is "InputS-Video2". Show the key only on code sets that also carry Netflix 243 /
  Prime 244.
- Same pass, Samsung:
  - Upgraded to A: Disney+ 223, Samsung TV Plus 180, Rakuten TV 188, Hulu 187.
  - New regional keys (B): Globoplay 191, Zee5 177, Shahid 205, Megogo 220.

**LG: no IR YouTube code exists for any LG TV up to the 2025 models (webOS 25). Grade B negative.**
- LG's own firmware IR receive table is published as ledoge's gist "All LG TV IR codes (as of webOS 25)": 166
  codes, all `NEC1 4,251`, 127 of them cross-checked against Flipper/Harmony. It lists 32 streaming-app keys (Netflix 86,
  Prime 92, Disney+ 49, LG Channels 72, Rakuten 73, Hulu 55, Sling 111, Globoplay 74, Stan 109 ...) and **no YouTube**.
  Harmony (865 LG command names), Flipper-IRDB (38 LG files) and irdb agree.
- The first LG remotes with a YouTube key are the **2026** Magic Remotes MR26GA (US, LG's product page) and MR26GC
  (AU). On the TV that key arrives over Bluetooth as KEY_YOUTUBE. The 2026 key table has no IR entry for it, and no
  capture of an unpaired MR26 exists. Do not guess a code.

**Vizio: no Vizio remote has a YouTube key, and no IR code exists in any source. Grade B negative.**
- Checked: Vizio's remote pages (XRT140, XRT140C, XRT260), XRT136 / XRT270 / XRT112-era listings, all 227 Harmony
  Vizio TV command names, 14 Flipper Vizio files plus open PR #1188, and the LIRC XRT500 file.
- Vizio's app keys are Netflix, Prime Video, Vudu, Disney+, Peacock, Tubi, Hulu, iHeartRadio, Crackle, Xumo,
  WatchFree, Redbox and M-GO (codes in section 6).

## 1. YouTube for every other brand

| Brand / family | YouTube code | Grade | Change vs round 1 |
|---|---|---|---|
| Sony | `Sony15 196, F=71` | A | was medium. Now backed by Bravia's own IRCC key table and two JP1 files (one for the RMF-TX520U remote). Also new: **Prime Video `Sony20 31/64 F=4`** and **Disney+ `Sony20 31/64 F=5`**, both A |
| Hisense EU/AU VIDAA | `NEC1 0,191, F=170` | A | + a Tasmota capture. **Drop round-1 `0,191 F=90`: it is Stop** |
| Hisense US / Sharp US (Hisense-made) | `NEC1 4,251, F=73` (184 on some models) | A / B | unchanged. A JP1 Hisense/Sharp Roku-style file has 82 on an old remote (variant) |
| Toshiba EU (Vestel) / UK | `RC5 1, F=41` / `NEC1 64,190, F=134` | A / B | Toshiba VIDAA (2022+): no IR data anywhere |
| TCL Android/Google TV | `RCA-38 15, F=226` | A | + a new remote capture + TCL's firmware key table |
| Roku TV (TCL, Hisense, Sharp, Philips, Insignia, RCA, Sanyo, Onn, Roku) | `NEC1 234,199, F=86` | A | was low. JP1 Roku TV master file ("Key Test" menu) + JP1 TCL learned file + Flipper TCL/Onn captures. Rows now exist for every Roku TV brand. Six of them (Hisense, Insignia, Philips, RCA, Sanyo, Sharp) have no capture of their own: they are attached because Roku TV is one vendor's OS and Roku-specified remote across licensees (round-1 section 2). That differs from the Skyworth case, where ODM brands ship different remotes, so Skyworth-brand rows stayed C |
| Roku players | `NEC1 234,194, F=66` | A | unchanged |
| Fire TV Edition TVs | `NEC1 2,125, F=93` | B | unchanged (no second source) |
| Philips | `RC6 0, F=121` | A | unchanged |
| Panasonic | `Panasonic 128,9, F=236` | A | unchanged |
| Sharp classic (Sharp protocol, D=17) | none | B negative | Harmony 2,000+ models and 10 Flipper files have Netflix 29 / Apps 107 but no YouTube |
| Sharp EU (UMC-made) | `NEC1 0,127, F=106` | B | round-1 F=5 only for the 2014-15 CHE/CFF models (5 = Subtitle on newer remotes) |
| Vestel `RC5 1` (Telefunken, Finlux, Hitachi EU, JVC EU, Haier EU, Medion, Digihome, Techwood, Polaroid, Bush) | `RC5 1, F=41` | A | 59 is "My Button 1": YouTube by default, but user-reprogrammable. Use 41 |
| Hitachi `RC5 3` | `RC5 3, F=41` | A | was medium |
| Grundig `RC5 0` | `RC5 0, F=40` | low (one real-remote capture) | unchanged. It qualifies as A under the capture rule, but there is no new evidence, so no row |
| Skyworth platform `NECx2 14,14` (Metz, Kogan, RCA Android, Veon) | `NECx2 14,14, F=224` | **A, new** | Metz 40MTB7000 capture with the key printed + Harmony. Also **Prime Video 214** (A, new) |
| Haier Google TV and Haier-made Kogan (`NEC1 4,251`, Haier numbering) | `NEC1 4,251, F=149` | **A, new** | Flipper PR #1191 (adb-verified sweep) + Harmony Kogan. Never send it to LG/Vizio/Hisense |
| Onn 4K / Android TV operator boxes | `NEC1 136,119, F=100` | A | was low |
| Changhong / Kogan / JVC-AU `NEC1 64,191` | 85 (160 on some) | B / A family | unchanged |
| Thomson | Vestel-made: `RC5 1, F=41` (B); TCL-made: TCL family 226 (no Thomson capture) | B / C | new |
| Xiaomi Mi TV / Mi Box | none known | B negative | all Xiaomi-protocol captures and databases hold basic keys only |
| Sansui | not found | none | |
| Fire TV Stick/Cube, Chromecast with Google TV, Google TV Streamer, Shield, Mi Box S | none (app keys are Bluetooth; IR only drives TV power/volume/input) | B negative | |
| Apple TV | none | A negative | |

## 2. What this changes in the shipped pack (dry run)

I ran the round-2 rows through the pipeline's own filters (`brands.canonical`, `signals.from_irdb`, `TSV_KEYS`) and
emulated `merge.load_app_keys()` on round 1 alone and on round 1 + round 2:
- The selection grows from 235 to 317 brand/family/key entries. No entry is lost, and no new equal-confidence
  cancellations appear.
- One entry changes value: Amazon Fire TV Edition HULU 165 -> 163 (section 8; checked in Harmony and in both JP1 files).
- TCL APPS stays at round 1's 236, which is really Menu. Drop it by hand (section 9). The new candidate 127 is held,
  because Flipper labels that code "Tv services".
- Newly shipped YouTube keys: Samsung 250; Sony 196/71; Haier and Kogan 149; Metz, Kogan, RCA and Veon 224; the
  Vestel `RC5 1` brands 41; Roku TV 86 for Hisense, Insignia, Philips, RCA, Roku, Sanyo and Sharp.
- **Rows whose key name is not in merge.py's `TSV_KEYS` are silently dropped** until the key ids are added:
  - Vizio: IHEARTRADIO, CRACKLE, XUMO, WATCHFREE, REDBOX, M_GO, HAYSTACK, HDMI_5.
  - LG: LG_CHANNELS, MOVIES, IVI, KINOPOISK, OKKO, SHAHID, HOTSTAR, STAN, SONYLIV, LG_SHOP, VK_VIDEO, PREMIER,
    WINK, START, COUPANG_PLAY, WAVVE, WATCHA, TVER, UNEXT, NHK_PLUS, TOD, FPT_PLAY, TV360, VTVGO.
  - Samsung, LG and TCL: GLOBOPLAY. Samsung: ZEE5, MEGOGO.
  - Hisense: STAN, KAYO, ABC_IVIEW, DEEZER, BINGE, VIDAA, NBA, KIDS.
  - TCL: TCL_CHANNEL, IQIYI, WETV.
  - Roku, Fire TV and others: AMAZON_MUSIC, PANDORA, STARZ, ROKU_CHANNEL, DISCOVERY_PLUS.
- Of the 200 rows: 56 use such new key names; 116 pass merge.py's corroboration rule; 28 grade-B/C rows with
  `flipper_files = 0` and `irdb = False` are held back by the existing rule, because `app_keys_single_source` is off.
  The held rows are: Hisense EU power 208/209, LG Hulu 55, Freeview 102 and LIVE_TV 15, TCL Apps 127, Sharp Google Play 111, Thomson
  Netflix/YouTube, the Skyworth family inferences, the Haier sweep-only codes, and several Roku TV app keys.

## 3. Sources and method

New primary sources (round 1 used Harmony, Flipper-IRDB device folders and irdb):

| Source | What it gave |
|---|---|
| **JP1 device upgrades**, GitHub mirror of the hifi-remote.com file section: https://github.com/hifiremote/deviceupgrades (commit 674dca7; "Added all device upgrades from the file section of the forum", 2025-03) | RemoteMaster `.rmdu` files with per-function hex for Samsung (QN75Q70, Frame TVs with "codes from Global Cache", S90D 2024, master file), Sony (KD-xxX85J for RMF-TX520U, A80J), Roku TV and Roku players, Fire TV Edition (learned Pioneer CP-RC1NA-22), Vestel, Xiaomi and Hisense/Sharp. Hex-to-OBC rules were calibrated on known keys in each file (NEC: OBC = bit-reverse(hex XOR 0xFF); Roku Official: OBC = bit-reverse(hex); RC5: (hex XOR 0xFF) >> 2; Sony Combo: bit-reverse(byte 1) = 15-bit flag in bit 7 + F in bits 0-6, bit-reverse(byte 2) = device). The forum itself blocks this machine (HTTP 403), so the mirror was the only way in. |
| **Global Caché IR database** (via the JP1 "Samsung Frame TVs" upgrade and a Home Assistant forum post quoting `sendir` strings for Sony) | Samsung app keys, Sony Prime Video |
| **LG webOS firmware IR table**, https://gist.github.com/ledoge/ab78723efdaa00e6815e30d1792790fd (rev. 2026-02-11, "All LG TV IR codes (as of webOS 25)") | every IR code an LG TV accepts, with LG's key names |
| **Sony Bravia IRCC tables** (`getRemoteControllerInfo` dumps on GitHub) | Sony key names -> SIRC codes, including the PartnerApp slots |
| **TCL open-source Realtek kernel** (`TCLOpenSource/rt2851a`, `ir_table_tv030.c`, `ir_table_tv015.c`) | TCL and TP Vision firmware key tables |
| **Hisense USA "Discrete IR Commands" PDF** (web.archive.org copy) | Hisense US discrete power/HDMI |
| Real-remote captures outside Flipper-IRDB | Metz 40MTB7000 (Skyworth), LG AKB76037608 (Russia), TCL Android TV remote (gist), Hisense AU (Tasmota blog), Philips 65OLED803 (HA forum; database-derived, not counted) |
| Flipper-IRDB `Universal_TV_Remotes/` and open PRs #1188 (Vizio E320VL) and #1191 (Haier H55S80FUX, adb-verified sweep) | not mined in round 1 |
| LIRC Vizio M65-C1/XRT500 (`tomasz-wiszkowski/lirc-codes`) | Vizio corroboration |
| Retailer and manufacturer product pages | which remotes carry which app keys (samsung.com/br, lg.com/us, vizio.com, JB Hi-Fi, alle-fernbedienungen.de) |

Not usable:
- hifi-remote.com downloads and some threads (IP firewall, 403).
- C4 Forums and B&H (403).
- grep.app (bot wall).
- PR #1135 (an AI-generated raw conversion of IRext).
- Several 2025-26 GitHub repos with AI-generated code tables (e.g. `swairshah/flipper-tools` lists wrong Samsung
  primary codes).

GitHub code search is limited to 10 queries a minute, so searches were paced. Harmony was re-queried from a fresh
streamed extract (54,610 code sets, 278,220 devices) with broader name matching than round 1. That surfaced
`SmartTv`, `MyButton1`, `Internet`, `Youtube` on `LG 32 Bit` keycodes, and the Kogan/RCA/Veon rows below round 1's
5-model threshold.

Conversions: all codes are IRP name + decimal D,S,F as in round 1. NEC-family 32-bit words (Harmony, Tasmota, old
Arduino IRremote, LG gist) are the four on-air bytes written MSB-first: reverse the bits of each byte. For example
`0x20DF8C73` -> 04 FB 31 CE -> `NEC1 4,251,49`, and `0xE0E05FA0` -> 07 07 FA 05 -> `NECx2 7,7,250`. Sony words are
the 12/15/20-bit frame MSB-first-in-time (command 7 bits LSB-first, then device, then extension). Every row's Flipper
encoding was re-derived by script from the IRP parameters, using the same mapping as round 1. The script also
reproduces all 682 round-1 encodings.

Grades: **A** = two independent sources agree, or a capture from a real remote with the key printed on it that fits
the protocol family. **B** = one credible source. **C** = plausible but unverified (single forum claim, or inferred).
Where two sources come from the same database (e.g. a JP1 master file that aggregates other JP1 files), they count as
one.

## 4. Samsung (NECx2 7,7; Flipper `Samsung32 07`)

### YouTube = NECx2 7,7, F = 250 (grade A)

Conversion: OBC/function 250 = 0xFA. Flipper `Samsung32` address `07 00 00 00`, command `FA 00 00 00`
-> IRP `NECx2 {D:7, S:7, F:250}` (IMPORT_MAPPING section 2). On air (LSB first): 07 07 FA 05. As the usual MSB-first
32-bit hex (each byte bit-reversed): **0xE0E05FA0**. JP1 "hex" (complement of the bit-reversed byte): **A0**.
Arduino-IRremote 3.x raw word (LSB first): 0x05FA0707.

| # | Source | Line | Independent? |
|---|---|---|---|
| 1 | **Global Caché IR database**, as copied into the JP1 device upgrade [`TV/Samsung Frame TVs.rmdu`](https://github.com/hifiremote/deviceupgrades/blob/main/TV/Samsung%20Frame%20TVs.rmdu) (notes: "Samsung Frame TVs codes from Global Cache"; NECx2 7 7) | `APP YOUTUBE hex=A0` (= OBC 250), next to `APP NETFLIX 30` (243), `APP AMAZON PRIME D0` (244), `APP RAKUTEN TV C2` (188), `APP TV PLUS D2` (180), `APP ZEE5 72` (177), `APP SHAHID TT 4C` (205), `APP MEGOGO TB C4` (220), `ART MODE ON E6`/`OFF 66` (152/153) | yes: Global Caché's own commercial database |
| 2 | JP1 device upgrade [`TV/Samsung QN75Q70.rmdu`](https://github.com/hifiremote/deviceupgrades/blob/main/TV/Samsung%20QN75Q70.rmdu) (TV/0060 for a 2019 QN75Q70, URC-8910). It is the file a JP1 member described in June 2020 as "The TV/QN75Q70 has IR codes for Hulu, Amazon, Youtube, but not Netflix" (hifi-remote.com t=102484) | `YouTube hex=A0`, `Hulu 22` (187), `Amazon D0` (244), `Bixby FA` (160), `Ambient mode 90` (246), `Bluetooth scan 74` (209) | likely but unproven: the file names no author or code origin; it was already on the forum in June 2020, three years before source 3 |
| 3 | Flipper-IRDB [`Universal_TV_Remotes/User_Created/UniversalSamsungFF.ir`](https://github.com/Lucaslhm/Flipper-IRDB/blob/677dcea/Universal_TV_Remotes/User_Created/UniversalSamsungFF.ir) ("Universal Samsung by Hakai", 2023-10) | `name: Youtube / protocol: Samsung32 / address: 07 00 00 00 / command: FA 00 00 00` | probably: its labels follow a different naming (ColorPad, TVGuideShort, RemoteAccess) |
| 4 | JP1 upgrade `TV/Samsung S90D Series OLED 4K UHD Smart TV (2024).rmdu` and `TV/Samsung TV Master File.rmdu` | `APP: YouTube hex=A0`. The S90D file marks untested apps with "??" and leaves YouTube unmarked, so it was apparently tried on a US S90D. | partly: the S90D file says some entries are "from master", and the master file aggregates JP1 upgrades |

Caveats:
- No one has published a capture of the **printed YouTube key** of a 2025 remote (BN59-01483C with numeric keypad,
  BN59-01480K, BN59-01480U, BN59-01484A). Sources 1 to 4 say the TV opens YouTube on 250, and the TV-side code has
  existed since at least the 2019 sets. That a 2025 remote sends 250 is the obvious reading, but it is not proven. A
  capture of BN59-01483C would settle it.
- Round 1's "no IR code in any source" came from Harmony (its Samsung data stops around 2021; it still calls 223
  "Standard"), Flipper-IRDB's device folders and irdb. Round 1 did not mine the JP1 files or Flipper's
  `Universal_TV_Remotes/`.
- Old sets: on pre-2012 Samsung TVs, 250 is InputS-Video2 (Harmony, 13 models). It is harmless but switches the input.
  Show the key only on code sets that also have Netflix 243 / Prime 244.
- The 2025 Flipper app `swairshah/flipper-tools/samsung-frame-remote` lists 0xFA as an "alternative YouTube code", but
  its primary codes are wrong (Netflix 0x49, which is Record). It is ignored.
- Against (explained): `TVs/Samsung/Samsung_TV_Full.ir` (OUTsane, 2022, a partial code exploration) has no 250. J.P.
  Samson's 2023 sweep on a QN90B tested only codes the JP1 master file left unassigned, and 250 is assigned
  there (as YouTube), so it was not swept.

Merge note: `flipper_files = 0` because round 1 counted only files in `TVs/` and `Streaming_Devices/`. The row is
`high` (grade A), so merge.py's "two independent sources" rule ships it.

### Which Samsung remotes have a YouTube key
| Period | Key on the remote | Evidence |
|---|---|---|
| up to 2024 | **no**. Netflix + Prime Video plus regional keys: Disney+, Hulu, Rakuten TV, Samsung TV Plus, Globoplay (Brazil) | samsung.com/br pages for BN59-01363D (2021), BN59-01385E (2022, "Bluetooth: Sim, IR: Sim") and BN59-01432B (2023): "Netflix, Globoplay, Samsung TV Plus e Prime Video". Round-1 captures: BN59-01315x, 01358C, 01388, 01391A. |
| 2025 | **yes** | BN59-01483C (EU, numeric keypad, sold for 2025 GQ/GU/QE/TQ ...F sets): "Netflix, Prime Video, YouTube, Samsung TV Plus" ([alle-fernbedienungen.de](https://alle-fernbedienungen.de/en/97593-original-BN59-01483C-remote-control.html)). BN59-01480K (AU voice remote, listed for 2025, 2024 and 2023 sets): "Netflix, Samsung TV Plus, Prime Video and YouTube one-touch buttons" ([JB Hi-Fi](https://www.jbhifi.com.au/products/samsung-bn59-01480k-voice-smart-tv-remote)). BN59-01480U (US SolarCell) and BN59-01484A (US 17-key) carry the same keys per Amazon/Newegg/eBay listings (not checked on samsung.com). |

Smart Remotes (BN59-0138x/0139x/01432/01480 SolarCell) send app keys over Bluetooth once paired. Unpaired, they use
the raw multi-level IR format of round-1 section 5. J.P. Samson (t=103335) found that once paired, the QN90B remote
emits IR only for power and pairing. A phone that sends 250 does not depend on any of this: the TV accepts it.

### Other Samsung codes (all NECx2 7,7)
| key | F | grade | evidence |
|---|---|---|---|
| DISNEY_PLUS | 223 | **A** (was low) | Flipper `Samsung_BN59-01388.ir` (round 1) + JP1 t=103335: jetstar52, "IR Scope reads the Disney+ command as Protocol NECx, Device 7.7, OBC 223, Hex 04", from a real QN90B Smart Remote. J.P. Samson confirmed it opens Disney+ and "was previously assigned the function Standard Picture Mode". JP1 S90D upgrade: `APP: Disney 04`. |
| SAMSUNG_TV_PLUS | 180 | **A** (was medium) | Flipper x4 + Global Caché `APP TV PLUS D2` + JP1 on-TV test "Samsung TV+ 180" (p=144433, 55TU8300) |
| RAKUTEN_TV | 188 | **A** (was low) | Flipper `Samsung_BN59-01358C.ir` + Global Caché `APP RAKUTEN TV C2` |
| HULU | 187 | **A** (was low) | Flipper `Samsung_TV_Full.ir` + JP1 QN75Q70 `Hulu 22` + JP1 S90D `APP: Hulu` (US set). Global Caché lists 187 as an unnamed "APP 1". |
| GLOBOPLAY (new name) | 191 | B | JP1 on-TV test "Globoplay 191" (p=144433). The master file repeats it; Global Caché "APP 2" is unnamed. The Brazilian remotes above have the key. |
| ZEE5 (new name) | 177 | B | Global Caché `APP ZEE5 72`. A US 55TU8300 showed "App not available in your country" for 177 (p=144435), which fits an India-only app. |
| SHAHID (new name) | 205 | B | Global Caché `APP SHAHID TT 4C` |
| MEGOGO (new name) | 220 | B | Global Caché `APP MEGOGO TB C4` |

Not proposed:
- Global Caché "APP 3" 192 and "APP 4" 193 (unnamed).
- JP1 "Application - Unknown" 60, 64, 81, 218, 219 (they launched apps "unavailable in Canada" on a QN90B).
- 221 ("App not available in U.S.", S90D file).
- Bixby 160 vs round-1 ASSISTANT 253 (JP1 QN75Q70 and S90D files, and the Hakai file, put Bixby/voice search on 160;
  round 1's 253 comes from smart-remote mic-key captures). Both may be right, for different keys. I did not add a
  row, because an equal-confidence row with a different F would cancel round 1's in merge.py.

Discrete power/HDMI: nothing new. The JP1 S90D upgrade says DiscreteOff 152 "doesn't work" on its S90D, while a JP1
member (3FG, thread t=103736, 2025) says it works on his S90D and suspected outdated firmware on the other set. Round 1's 152/153 stand.

## 5. Skyworth platform, NECx2 14,14 (Metz, Kogan, RCA Android TVs, Veon, Skyworth, Strong, JVC LT-xxHW97U)

New capture, independent of round 1: [`JonnyBanana/Bananas_Flipper` `infrared/Tv/METZ/METZ_40MTB7000/METZ_40MTB7000.ir`](https://github.com/JonnyBanana/Bananas_Flipper/blob/main/infrared/Tv/METZ/METZ_40MTB7000/METZ_40MTB7000.ir)
(2023-07, "Capture of remote control FOR METZ_40MTB7000"). The README photo shows the remote with printed NETFLIX,
prime video, YouTube and Google Play keys. Metz has been owned by Skyworth since 2015. It is a mix of parsed and raw signals. I decoded the raw ones
with my own NEC-style decoder: leader about 4.6/4.4 ms, which is NECx; the 4 bytes are given LSB first:

| key | Flipper line | bytes | IRP |
|---|---|---|---|
| NETFLIX | raw, lead 4643/4379 | 0E 0E D5 2A | NECx2 14,14,213 |
| PRIME_VIDEO | parsed `Samsung32 0E / D6` | 0E 0E D6 29 | NECx2 14,14,214 |
| YOUTUBE | raw, lead 4591/4427 | 0E 0E E0 1F | NECx2 14,14,224 |
| GOOGLE_PLAY | raw, lead 4593/4426 | 0E 0E C2 3D | NECx2 14,14,194 |
| HOME | raw, lead 4613/4375 | 0E 0E 78 87 | NECx2 14,14,120 |

Harmony (round-1 source, re-queried: keycodes are MSB-first bytes; reverse each byte):

| Harmony command | keycode | -> bytes | models |
|---|---|---|---|
| Youtube | `LG 32 Bit (0x707007F8)` | 0E 0E E0 1F -> F 224 | Kogan KALED40QF7000SKA, KALED40QF9000SKA, KALED43XU9010SKA, KALED50XU9010SKA; RCA x2; Veon x1 |
| PrimeVideo | `(0x70706B94)` | 0E 0E D6 29 -> F 214 | RCA RNSMU6540, RQSM5520; Veon VN32E202019 |
| Netflix | `(0x7070AB54)` | 0E 0E D5 2A -> F 213 | Skyworth x5, RCA x2, Kogan x2, Veon x1 |
| GooglePlay | `(0x707043BC)` | 0E 0E C2 3D -> F 194 | Kogan x9, Skyworth x5, RCA x2, Veon x1 |
| Home | `(0x70701EE1)` | 0E 0E 78 87 -> F 120 | Skyworth x10, Kogan x9, ... |

Every Harmony value matches the Metz capture, so YouTube 224 and Prime Video 214 are new grade-A codes for this
family. Round 1 had only Netflix, Google Play and Home here, and it left out the Kogan/RCA/Veon rows because each had
fewer than 5 Harmony models. Skyworth-branded sets carry no YouTube/Prime command in any source. The Skyworth rows for
those two keys are therefore family inferences (grade C, not shipped by default). Skyworth's existing Netflix, Google
Play and Home rows are upgraded to A.

## 6. LG and Vizio (NEC1 D=4 S=251, the 0x20DF.... family)

Conversion used throughout: a 32-bit word such as `0x20DF8C73` is the four on-air bytes written MSB-first; reverse the bits of each byte to get `04 FB 31 CE`, so D=4, S=251, F=0x31=49 (check: 0x8C ^ 0x73 = 0xFF); Flipper `NEC 04 00 00 00 / 31 00 00 00`. LG and Vizio share this address with different function numbers; several Vizio app codes are LG factory/service codes (6.7), so every row is keyed by brand.

### 6.1 New primary source for LG: the webOS firmware IR table

- **Source:** https://gist.github.com/ledoge/ab78723efdaa00e6815e30d1792790fd (revision 5d403cb, 2026-02-11), titled "All LG TV IR codes (as of webOS 25)".
  - Each line is `20DFxxxx: IR_KEY_<name> -> Qt::Key_webOS_<name>`, the TV's IR code -> LG key -> Qt key mapping.
  - The author, `ledoge`, writes display/IR tools; one of them is `zipir_convert`, the UEI ZipIR converter that LG Magic Remotes use for universal control.
  - The gist itself warns: "Some codes (possibly limited to ones with 'Factory' in the Qt name) can mess up your TV ... IR_KEY_IN_STOP, IR_KEY_POWERONLY, DSC_IR_KEY_SUBSTRATE".
- **Validation (script run for this report):**
  - All 166 rows decode to NEC1 4,251 with a valid complement byte.
  - 127 of the 166 have a named counterpart in Flipper-IRDB LG files or Harmony LG TV codesets (Harmony counted only at 5 or more models).
  - Checked by hand, about **107 agree in meaning**. Examples: Netflix 86, Amazon 92, Disney+ 49, LG Channels 72, Rakuten 73, Sling 111, USP=Movies 129, Apps 66 (Harmony "MyApps" x1543), Home 124, Search 120, Live Zoom 175, discrete power 196/197, discrete HDMI 206/204/233/218, the colour, number, transport and factory keys.
  - About **20 differ.** In each case an older pre-webOS model used the code for something else, such as a PIP window, an input or teletext. Examples: INPUT_HUB 62 = Keylock, COUPANGPLAY 106 = WinPosition, TVER 107 = TwinPicture, QR_CHECK 209 = InputAv3, PATTERN_CHECK 210 = InputVideo4, SENIORTV_HELP 42 = Reveal, TV360 85 = Freeze, 3DIGIT_INPUT 35 = Record. Section 5 covers this reuse.
  - None of the differences contradicts a key captured from a modern remote.
  - Sanity row: `20DF8C73 -> F=49 = IR_KEY_DISNEYPLUS`, the same as Flipper "Disney+" `31`.
- **How much it can prove:** it is the TV's **receive** table. A code in it is accepted by LG TVs whether or not a given remote sends it by IR, though the key only does something in regions where LG maps the app.
  - A code that is absent is strong evidence of no IR code, at least up to webOS 25 (2025 TVs, internal webOS 10.x).
  - `IR_KEY_*` names that appear only in the X11 key table (`/usr/share/X11/xkb/keycodes/lg`, e.g. IR_KEY_ALEXA 1094, IR_KEY_GOOGLEVOICE 1125, IR_KEY_IPLAYER 1138) are internal numbers, not on-air codes. I inferred no IR code from them.

### 6.2 LG findings (TSV rows)

#### Grade A: firmware table plus an independent real-remote capture
| key | F | gist line | capture evidence |
|---|---|---|---|
| DISNEY_PLUS (upgrade medium->high) | 49 | `20DF8C73: IR_KEY_DISNEYPLUS` | Flipper x3: `LG_AKB76043102.ir` (header "LG MR23GA AKB76043102"), `LG_MR21GC_Magic_Remote.ir`, `LG_43NANO779PA.ir`, all `NEC 04 / 31` |
| RAKUTEN_TV (upgrade low->high) | 73 | `20DF926D: IR_KEY_RAKUTENTV` | Flipper `LG_43NANO779PA.ir` "Rakuten_tv" `49` |
| SLING (upgrade low->high) | 111 | `20DFF609: IR_KEY_SLINGTV` | Flipper `LG_AKB76043102.ir` (MR23GA, US) "Sling" `6F` |
| LG_CHANNELS (new) | 72 | `20DF12ED: IR_KEY_LGCHANNELS` | Flipper `LG_MR21GC_Magic_Remote.ir` "Lg_channels" and `LG_AKB76043102.ir` "LG_Channels", both `48` |
| MOVIES (new) | 129 | `20DF817E: IR_KEY_USP` | Harmony "Movie" 0x20DF817E on 359 LG models (32LF580B, 32LM570BPUA); Flipper x4 "Movies" (`LG_C9_magic_remote.ir`, AKB75855501, AKB75675311, OLED65C8PUA); IvanGlinkin capture "White 4 Movies 20DF817E" |
| IVI (new) | 93 | `20DFBA45: IR_KEY_IVI` | IvanGlinkin capture "White 1 ivi ... 20DFBA45" |
| KINOPOISK (new) | 50 | `20DF4CB3: IR_KEY_KINOPOISK` | IvanGlinkin "White 2 KinoPoisk ... 20DF4CB3" |
| OKKO (new) | 95 | `20DFFA05: IR_KEY_OKKO` | IvanGlinkin "White 3 okko ... 20DFFA05" |
| LIVE_TV (correction; key name is my relabel) | 15 | `20DFF00F: IR_KEY_TV -> Qt::Key_webOS_InputTV` | Flipper x6 "TV"/"Tv" `0F` (24LJ4840, AKB74915305, AKB75375604, ...); Harmony 0x20DFF00F as InputTv x1004, TV x81, but TvVideo x1155 on older sets where it toggled TV/video; glasshouse maps its "livetv" key to IR_KEY_TV. No source calls F=15 "Live TV": the code is grade A as **the TV key**, and treating it as LIVE_TV is my interpretation |

- **IvanGlinkin capture:** https://github.com/IvanGlinkin/Default-IR-vendors-samples/blob/fa28203be2a7f78f4f26cdab84730df0fd4f8768/LG/TV/README.md (2024).
  - It includes Saleae `.sal` logic-analyser samples for every button and a photo of the remote.
  - The photo shows **LG AKB76037608** printed on the remote, with keys ivi, КиноПоиск, okko and MOVIES. The pictures folder is named "PBAFA1120C_AKB73715603", but the printed label is what counts.
  - Decoding `0x20DFBA45`: 0xBA bit-reversed = 0x5D = 93, check 0xBA^0x45=0xFF. `0x20DF4CB3`: 0x4C -> 0x32 = 50. `0x20DFFA05`: 0xFA -> 0x5F = 95.
- **Remote model ids:** the Flipper file `LG_AKB76043102.ir` is the **MR23GA** Magic Remote (from its header). That makes it a capture of a US Magic Remote's IR output. That it was unpaired is my inference (a Flipper can only record IR), not something the file states.

#### Grade B: firmware table only (region-gated app keys, medium)
All are NEC1 4,251. The 32-bit word is taken verbatim from the gist, followed by F.

- HULU `20DFEC13` -> 55
- FREEVIEW (Freeview Play, UK) `20DF6699` -> 102
- GLOBOPLAY (Brazil) `20DF52AD` -> 74
- SHAHID (MENA) `20DF2ED1` -> 116
- HOTSTAR (India) `20DFEF10` -> 247
- STAN (Australia) `20DFB649` -> 109
- SONYLIV (India) `20DF758A` -> 174
- LG_SHOP `20DF7689` -> 110
- VK_VIDEO `20DF5CA3` -> 58
- PREMIER `20DF629D` -> 70
- WINK `20DF3CC3` -> 60
- START (START.ru) `20DFBC43` -> 61
- COUPANG_PLAY `20DF56A9` -> 106
- WAVVE `20DF16E9` -> 104
- WATCHA (IR_KEY_WATCHAPLAY) `20DF936C` -> 201
- TVER `20DFD629` -> 107
- UNEXT `20DF6F90` -> 246
- NHK_PLUS `20DF36C9` -> 108
- TOD `20DFB34C` -> 205
- FPT_PLAY `20DFCE31` -> 115
- TV360 `20DFAA55` -> 85
- VTVGO `20DFC53A` -> 163

Corroboration that the keys exist on real remotes. These are Bluetooth press logs, not IR captures:
- glasshouse `server/lib/remotes.json` (https://github.com/rorygallagher2024/glasshouse/blob/1bb6487dff7343099fb646ab6e69e47f0e8f89dd/server/lib/remotes.json):
  - "MR26GA (AKB30086810), OLED55C6RLA (Russia) ... ivi (KEY_IVI), Okko (KEY_OKKO), Shop (KEY_SHOP), LG Channels (KEY_LGCHANNELS), Премьеры (KEY_PREMIER) and Видео (KEY_VKVIDEO)".
  - "MR26GC (MODEL: LGMR1), OLED48C6PSA (Australia) ... Netflix, Prime Video, Disney+, Stan (KEY_STAN), LG Channels and YouTube (KEY_YOUTUBE)".
- KaBuM retail listing of **AKB76040304** (Brazil, 2022): "teclas de atalho Netflix, Prime vídeo, Disney + e Globoplay".

Left out of the TSV: non-app keys in the gist. Examples: IR_KEY_INPUT_HUB 62 (the house-in-circle key on MR25/MR26; legacy conflict, see section 5), IR_KEY_SEARCH 120, IR_KEY_RECENT 181, IR_KEY_SCREEN_REMOTE 150, IR_KEY_STB_POWER 63, IR_KEY_BENDABLE 87, IR_KEY_MOODMAKER/LIGHTING/SHADE, and all factory and DSC volume codes.

#### LG negatives (no IR code exists in any source)
- **ASSISTANT (Alexa, Google Assistant, mic/AI key): no IR code, grade B.**
  - The firmware IR table has none of IR_KEY_ALEXA, IR_KEY_GOOGLEVOICE or RF_KEY_VOICE. Harmony LG TVs have no assistant command. Flipper has none.
  - glasshouse reads these keys only as Bluetooth presses (MR22N "Google Assistant (KEY_GOOGLEVOICE) and Alexa (KEY_ALEXAVOICE)").
  - Its TV-RESEARCH notes: codes "above the remote's own input devices' range (Alexa 1086, the ? button 1124, 123 994) reached nothing" when sent over the network.
- **APPLE_TV: no key in the firmware table, the xkb table, Harmony or Flipper.**
- **BBC iPlayer:** IR_KEY_IPLAYER exists only as an xkb name (1138), not in the IR table. No IR code.
- **The ? / heart (multikey) and AI buttons on MR25/MR26:** Bluetooth only (not in the IR table).

### 6.3 LG YouTube: the full answer

- **Up to 2025 models (webOS 25 / internal 10.x): no IR YouTube code.** Grade B negative.
  - LG's firmware IR receive table lists 32 streaming-app keys, including Netflix, Prime Video, Disney+, Hulu, Rakuten, Sling, Stan, VK Video and Premier. It has **no YouTube entry**.
  - Harmony (865 LG TV command names), Flipper-IRDB (38 LG files) and irdb have no YouTube command for LG.
  - No LG IR or Magic Remote before 2026 carries a YouTube key in any source I found:
    - The glasshouse catalogue records MR18, MR20, MR22N, MR23 and MR25GA. The Flipper captures cover the MR19/C9, MR21GC and MR23GA Magic Remotes and many AKB remotes.
    - Retail and LG pages list Netflix/Prime/Disney+/LG Channels/Rakuten/Sling/Alexa/Globoplay/ivi/okko keys.
  - glasshouse's key-table fixture is a hand-picked subset, so its lack of YouTube proves nothing. The stronger statement is the one below about the full key table on a 2026 C6.
- **2026 Magic Remotes do have a YouTube key:**
  - **MR26GA (US):** LG's product page image alt text says "streaming service shortcuts including Netflix, Disney Plus, Prime Video, and YouTube" (https://www.lg.com/us/tv-home-theater-accessories/lg-mr26ga-magic-remote). B&H's listing says the same per search snippets; the page itself returned 403.
  - **MR26GC (Australia):** glasshouse measured the button as `KEY_YOUTUBE` in lginput2's log on an OLED48C6PSA, webOS 11.2.0, firmware 43.21.68.
  - Note that the Russian MR26GA variant (AKB30086810) has no YouTube key.
- **But no IR code is known for the 2026 key:**
  - glasshouse states: "Stan is IR_KEY_STAN (1119) in /usr/share/X11/xkb/keycodes/lg; the key table there has no YouTube key, though the button logs KEY_YOUTUBE".
  - On the same TVs YouTube is launched through `other.mapping_info` ("37 entries, Netflix to YouTube") over the Bluetooth path.
  - The firmware IR table already holds the other keys new on 2026 remotes (Stan, VK Video, Premier, Shop), but not YouTube.
  - Nobody has published a capture of an **unpaired** MR26's IR output.
  - So the 2026 YouTube key is probably Bluetooth-only, or uses a code added after webOS 25. Open question: capture an unpaired MR26GA/MR26GC with an IR receiver, or extract the webOS 11 (2026) IR table the same way the gist was made.
  - **Do not guess a code.**

### 6.4 Contradictions with round 1 (LG)

- **LIVE_TV 177 (round 1, medium, Harmony "LiveTv" x1592 models) is the same code as Stop.**
  - Firmware: `20DF8D72: IR_KEY_STOP -> Qt::Key_MediaStop`. Flipper has F=177 as "Stop" in 11 LG files.
  - In Harmony, the same codesets carry both "Stop" (6587 models) and "LiveTv" (1591 models) on 0x20DF8D72.
  - On those remotes the Stop key probably doubled as "return to live TV" from time-shift, so the label is not necessarily a Harmony error. But on webOS the code is Stop, not a Live TV key.
- **LIVE_TV 158 (round 1, medium) is `IR_KEY_LIVETV -> Qt::Key_webOS_LiveTVMenu`.** That is the "LIVE MENU" key (Flipper "Live Menu"/"Live_menu" x2; Harmony LiveMenu x102, Live x50, LiveTv x21).
  - The key that switches to the TV input is **F=15** (`IR_KEY_TV -> Key_webOS_InputTV`), added as a high row. No source labels F=15 "Live TV"; that mapping is my interpretation, and Harmony calls it "TvVideo" on about 1155 older models.
  - Suggest: LIVE_TV = 15 on webOS-era sets, keep 158 only as a "Live Menu" extra, and treat 177 as Stop.
- **HOME 67 (round 1, high, Harmony "Home" x497 on 2011 sets) is `IR_KEY_MENU -> Qt::Key_webOS_Settings` on webOS.** It is right for 2011-2013 NetCast remotes, where the Home key sent 0x43, but on webOS it opens Settings. Prefer 124 for webOS models.
- Round-1 APPS 66, HOME 124, Netflix 86, Prime 92, POWER_ON 196 / OFF 197 and HDMI 206/204/233/218 are all confirmed by the firmware table (`IR_KEY_APPS`, `IR_KEY_HOME`, `DSC_IR_KEY_PWRON/PWROFF`, `DSC_IR_KEY_HDMI1-4`). No new rows are needed for those.

### 6.5 LG code reuse: same F, different function on older TVs

Several new webOS app keys reuse F values that meant something else on pre-webOS (2010-2013) LG sets. Harmony names on those codes:
- 62 (Home Hub, IR_KEY_INPUT_HUB) = "Keylock" x865
- 106 Coupang Play = "WinPosition" x867
- 107 TVer = "TwinPicture" x864
- 108 NHK+ = "SoundSelect" x871
- 110 Shop = "PSM" x11 (and Flipper AKB33871403 "Psm")
- 85 TV360 = "Freeze" x19
- 74 Globoplay = "Auto" x19
- 93 ivi = "ZoomOut" x16

These are harmless in the target regions, but on an old LG they trigger the legacy function. Showing region-gated keys only for webOS-era LG code sets avoids this.

### 6.6 Vizio findings (TSV rows)

| key | F | evidence | grade |
|---|---|---|---|
| IHEARTRADIO (new) | 238 | Harmony "iHeartRadio" `0x20DF7788` on 326 Vizio models (P75Q9-J01, D24-D1); Flipper x4 (XRT136 "Heart_radio", XRT122, XRT150, V405-H19); LIRC Vizio M65-C1/XRT500 `INPUT_IHEARTRADIO 0x20DF7788`. 0x77 -> 0xEE = 238 | A |
| CRACKLE (new) | 248 | Harmony "Crackle" `0x20DF1FE0` on 166 models; Flipper x3 (M70Q6-J03 captured by emptythevoid, XRT136, V405-H19). 0x1F -> 0xF8 | A |
| XUMO (new) | 111 | Harmony "Xumo" `0x20DFF609` on 166 models; Flipper x5 (XRT136, XRT140R, XRT150, V705-G1, V405-H19 "Xumo Play"). 0xF6 -> 0x6F | A |
| WATCHFREE (new) | 247 | Harmony "WatchFree" `0x20DFEF10` on 68 models; Flipper x5 (M70Q6-J03, V705-G1, XRT140R, XRT150, V405-H19 "Watch Free+"). 0xEF -> 0xF7 | A |
| REDBOX (new) | 66 | Flipper x3 "Redbox" `42` (V705-G1 capture by emptythevoid, XRT140R, V405-H19); no Harmony | B (rule below) |
| M_GO (new) | 237 | Harmony "M-GO"/"M-Go"/"Mgo" `0x20DFB748` on 121 models (D24-D1, D32-D1). Conflicts: 4 Harmony models call 237 "iHeartRadio"; the LIRC XRT500 file calls it MENU_EXIT. M-GO is defunct | B |
| HAYSTACK (new) | 30 | only Flipper `Vizio_V405-H19.ir` "Haystack" `1E` | C |
| HOME (upgrade medium->high) | 45 | Flipper x9 (Home / V_button / Smartcast_home / "Vizio"); Harmony `0x20DFB44B` as VButton/VIA/SmartCastTV/InputCast on 500 models; LIRC `INPUT_MEDIA_SELECT 0x20DFB44B` | A |
| POWER_ON (upgrade) | 42 | Harmony PowerOn `0x20DF54AB` 529 models (416 discrete); LIRC `POWER_ON 0x20DF54AB` | A* |
| POWER_OFF (upgrade) | 37 | Harmony PowerOff `0x20DFA45B` 529 models; LIRC `POWER_OFF 0x20DFA45B`; Flipper V405-H19 labels 0x25 "Restart" (found by probing) | A* |
| HDMI_4 (upgrade) | 132 | Harmony `0x20DF21DE` 448 models; LIRC `INPUT_HDMI4 0x20DF21DE` | A* |
| HDMI_5 (new key name) | 133 | Harmony InputHdmi5 `0x20DFA15E` 328 models; LIRC `INPUT_HDMI5 0x20DFA15E` | A* |

- **LIRC file:** https://github.com/tomasz-wiszkowski/lirc-codes/blob/924996bf23a7783d976793bc8d62b45e69557846/codes/Vizio.lircd.conf. Header: "Device model M65-C1, Remote model XRT500, Source of codes multiple".
  - **A\***: "multiple" means independence from Harmony is likely but unproven.
  - In favour of independence: the file has notes from testing a real TV ("INPUT_COMPONENT_UNK ... Selects component but function unknown") and the XRT500 QWERTY codes, which Harmony lacks.
- **`Vizio_V405-H19.ir` is not a clean remote capture.** It has 56 signals, including "Onscreen Console", "Status", "Restart" and discrete HDMI 1-3, which look like codes found by probing the TV.
  - So rows that exist only there stay B/C: Haystack 30 (C). "Cast" 28 is not proposed.

#### Status of the round-1 Vizio keys named in the task (no change)
**Rule used:**
- A Vizio app key backed only by Flipper-IRDB stays **B**, because no primary page confirms the printed key: Vizio's own remote pages do not list the buttons.
- It stays **C** if its only file is V405-H19.

The same rule puts REDBOX at B.

| key | F | evidence (all Flipper-IRDB) | status |
|---|---|---|---|
| DISNEY_PLUS | 31 | M70Q6-J03 (emptythevoid capture) + V405-H19 | unchanged, medium (B) |
| PEACOCK | 81 | M70Q6-J03 + V405-H19 | unchanged, medium (B); = AV input on old sets |
| TUBI | 90 | M70Q6-J03 + V405-H19 | unchanged, medium (B); = Component input on old sets |
| HULU | 249 | V405-H19, V705-G1, XRT140R, + 1 more | unchanged, medium (B) |
| PLUTO_TV | 96 | V405-H19 only | unchanged, low (C) |
| MAX | 97 | V405-H19 only ("HBO Max") | unchanged, low (C) |

What I searched for a second independent source, without success:
- Harmony has no command with these names on any Vizio device.
- The LIRC XRT500 file predates these apps.
- GitHub code search for the 32-bit words found only copies converted from Flipper-IRDB: `20DFF807` (Disney+) none, `20DF8A75`+peacock only olkham/irblaster-data, `20DF5AA5`+tubi none, `20DF06F9`+pluto none, `20DF8679`+max none, `20DF9F60` only the LIRC keyboard "8".
- PR #1188 has no app keys.
- **PR #1188 (Vizio E320VL, open):** a 2010-era remote with 44 keys and no app keys (HDMI cycle `C6`, AV `51`, TV `D6`). It adds no app codes. It does confirm that F=81 (Peacock on 2021+ remotes) was **AV input** on old sets.

#### Vizio code reuse (important for the app)
Vizio reassigned old function codes to app keys as inputs disappeared:
- Peacock 81 = Input AV: Harmony "InputAv" `0x20DF8A75` on 588 models; LIRC INPUT_AV; Flipper E190VA and E320VL "Av" `51`.
- Tubi 90 = Input Component: Harmony "InputComponent" `0x20DF5AA5` on 569 models; LIRC INPUT_COMPONENT; Flipper E190VA "Comp" `5A`.
- Pluto 96 = PIP toggle (`0x20DF06F9`), and Max 97 = PIP move/size (`0x20DF8679`).
- WatchFree 247, Crackle 248 and Hulu 249 = XRT500 keyboard "6", "7" and "8" (`0x20DFEF10/1FE0/9F60`).
- M-GO 237 = XRT500 MENU_EXIT.

Suggest: show these Vizio app keys only for SmartCast-era (2016+) Vizio code sets.

#### Vizio negatives and open items
- **YOUTUBE: no Vizio remote with a YouTube key, and no IR code. Grade B negative.** Checked:
  - Vizio's own pages: XRT140 (WatchFree+, Peacock/Netflix/Prime per search snippets), XRT140C ("app partner buttons are subject to change"), and XRT260 (voice remote, no named app keys; YouTube by voice).
  - XRT136 manual/listings: Vudu, Netflix, Prime Video, Xumo, Hulu/Crackle, iHeartRadio.
  - XRT270 retail listings (Target/Newegg): Sling, Netflix, Prime Video, Redbox, iHeartRadio, Crackle, WatchFree; one Newegg listing adds Disney+ and XUMO Play.
  - The XRT112 era: Amazon, Netflix, M-GO.
  - Harmony: all 227 Vizio TV command names, none YouTube. Flipper: 14 Vizio files plus PR #1188, none. LIRC XRT500 file: none. GitHub code search: nothing.
- **SLING (XRT270 key): no code found.** amity's XRT270R notes (https://github.com/retsyx/amity/blob/1ea4cce0d285f8b231aad5115a859ed942dfb96d/doc/vizio-xrt270.md) say "The remote always signals volume controls with infrared (IR) as well as over BLE". That suggests the streaming keys go over BLE when paired; unpaired behaviour is unknown.
- **Paramount+, Apple TV, Disney+ on XRT270:** no code found in any source.

### 6.7 Cross-brand hazard: LG factory/service codes on NEC1 4,251

The firmware table marks these LG F values as factory or service codes. The gist warns that some "can mess up your TV".
- 250 IN_STOP, 251 IN_START, 252 P_CHECK, 253 S_CHECK, 254 POWERONLY, 255 EZ_ADJUST (service menu)
- 136 SUBSTRATE, 166 HDMI_CHECK, 168 USB2_CHECK, 238 USB_CHECK, 249 TILT, 209 QR_CHECK, 210 PATTERN_CHECK, 223 3DPATTERN
- 132/133/134/135 discrete volume 80/30/50/100
- 78/79 hotel mode

**Vizio iHeartRadio 238 = LG USB_CHECK, Vizio Hulu 249 = LG TILT, Vizio HDMI_4 132 / HDMI_5 133 = LG DSC volume 80 / 30.** If the app ever "tries the 0x20DF family" across LG/Vizio/Hisense-US, it must not send a Vizio-only code to an LG TV. Keep a per-brand allow-list, as section 2 of `app-keys.md` already advises.

### 6.8 Priority 4 notes
- No new LG discrete or HDMI codes were needed: round-1 196/197 and 206/204/233/218 are re-confirmed by the firmware table (DSC_IR_KEY_PWRON/PWROFF/HDMI1-4).
  - It also lists DSC_IR_KEY_TV 214, VIDEO1 90, VIDEO2 208, COMP1 191, COMP2 212 and RGBPC 213. These are not proposed: they are "Factory" Qt names and not on the key list.
  - uc3-airmouse `config/ir/lg-power-on.json` cites an LG owner's manual (https://gscs-b2c.lge.com/downloadFile?fileId=KROWM000426287.pdf, "C4 POWER ON, discrete IR code"), which gives a third source for 196. Not fetched.
- The LG RS-232C "mc" key-code check was not done: manualslib, manuals.plus and B&H returned 403. It is unverified, but it is not needed, because the firmware table is a stronger source.

### 6.9 Sources used (all fetched 2026-12-20)
- ledoge, "All LG TV IR codes (as of webOS 25)": https://gist.github.com/ledoge/ab78723efdaa00e6815e30d1792790fd/5d403cb0998da94258d0686f50fa672515f89de9
- glasshouse (rooted-webOS project; press logs, key tables): https://github.com/rorygallagher2024/glasshouse/tree/1bb6487dff7343099fb646ab6e69e47f0e8f89dd (`docs/development/remote-keys.md`, `server/lib/remotes.json`, `docs/development/TV-RESEARCH.md`, `test/fixtures/lg-keytable-oled48c56lb-webos10.txt`)
- uc3-airmouse (points to the gist; `MICOM_REMOTE_SINGLE_KEY: input keycode:0x83` = the NEC F byte): https://github.com/Haplois/uc3-airmouse/blob/dbb9f735bc316572b044c284d6090b33eb03de64/config/ir/lg-mr23-pairing.json
- IvanGlinkin LG AKB76037608 capture: https://github.com/IvanGlinkin/Default-IR-vendors-samples/tree/fa28203be2a7f78f4f26cdab84730df0fd4f8768/LG/TV
- Flipper-IRDB at 677dcea (LG and Vizio TVs) and PR #1188: https://github.com/Lucaslhm/Flipper-IRDB/pull/1188
- LIRC Vizio M65-C1/XRT500: https://github.com/tomasz-wiszkowski/lirc-codes/blob/924996bf23a7783d976793bc8d62b45e69557846/codes/Vizio.lircd.conf
- Harmony local extract (counts above)
- LG MR26GA product page: https://www.lg.com/us/tv-home-theater-accessories/lg-mr26ga-magic-remote
- Vizio remote pages: https://www.vizio.com/en/accessories/remotes/XRT260, https://vizio.com/en/accessories/remotes/XRT140, https://vizio.com/en/accessories/remotes/XRT140C
- amity XRT270 notes: https://github.com/retsyx/amity/blob/1ea4cce0d285f8b231aad5115a859ed942dfb96d/doc/vizio-xrt270.md
- KaBuM AKB76040304: https://www.kabum.com.br/produto/630163/controle-remoto-lg-akb76040304-teclas-netflix-prime-video-disney-e-globoplay
- Not independent, so ignored: olkham/irblaster-data (its records carry `"source":"flipper","source_name":"Flipper-IRDB"`), flipperdevices/IRDB (a copy of Flipper-IRDB plus converted "kk/xm" sets with no app keys), SmartIR media_player (LG: Netflix/Prime only; no Vizio).

### 6.10 TSV conventions and new key names
- **Subdevice:** written out as 251 in `app-keys-round2.tsv`, as in round 1.
- **Carrier:** 38029 Hz (Harmony's measured value) where Harmony carries the code, otherwise the nominal 38000 Hz.
- **Counts (LG and Vizio rows):** 43 rows.
  - Grade A (high): 18, of which 11 are new and 7 are upgrades.
  - Grade B (medium): 24, of which 22 are LG firmware-table-only keys, plus REDBOX and M_GO.
  - Grade C (low): 1 (HAYSTACK).
- **New key names (33):**
  - LG: LG_CHANNELS, MOVIES, IVI, KINOPOISK, OKKO, GLOBOPLAY, SHAHID, HOTSTAR, STAN, SONYLIV, LG_SHOP, VK_VIDEO, PREMIER, WINK, START, COUPANG_PLAY, WAVVE, WATCHA, TVER, UNEXT, NHK_PLUS, TOD, FPT_PLAY, TV360, VTVGO.
  - Vizio: IHEARTRADIO, CRACKLE, XUMO, WATCHFREE, REDBOX, M_GO, HAYSTACK, HDMI_5.
  - Existing names reused: FREEVIEW (for Freeview Play), HULU, LIVE_TV.
- **The 22 LG firmware-table-only keys are region-gated.** Show them only for webOS-era LG code sets, ideally filtered by the user's region, not on every LG set.

## 7. Sony, Hisense, Toshiba, TCL, Philips, Panasonic, Sharp

Notation as in `docs/research/app-keys.md`: IRP name + decimal D,S,F. "Harmony word" = keycode MSB-first-in-time.
Sony words: command 7 bits LSB-first, then device (5 or 8 bits) LSB-first, then (20-bit only) extended 8 bits LSB-first.

### Sony

#### Method: Bravia IRCC codes are SIRC frames (layout verified)
`getRemoteControllerInfo` returns 13-byte base64 values: `[kind:4][device word:4][command:4][0x03]`, big-endian.
- kind 1 -> Sony12 D=device, F=command; kind 2 -> Sony15 D=device, F=command; kind 3 -> Sony20 with device word = S<<5 | D.
- Checked against keys round 1 already rates high (KD-65X8500F probe, https://github.com/aronnaxlin/TVRemoteKit/blob/d9e8816512c07c4a08323afe617f8ddc4a6ba7cb/probes/sony/KD-65X8500F/remote.json, model from `system.json` "modelName": "KD-65X8500F"):
  `WakeUp AAAAAQAAAAEAAAAuAw==` -> 01|01|2E -> Sony12 1/46 (= round-1 POWER_ON); `PowerOff AAAAAQAAAAEAAAAvAw==` -> Sony12 1/47 (= POWER_OFF);
  `Hdmi1 AAAAAgAAABoAAABaAw==` -> Sony15 26/90 (= HDMI_1, likewise Hdmi2-4 = 91-93); `Home AAAAAQAAAAEAAABgAw==` -> Sony12 1/96; `Netflix AAAAAgAAABoAAAB8Aw==` -> Sony15 26/124.
- 20-bit layout checked on a Sony Blu-ray list (https://github.com/kevinclark/sony-bdp-ip, `sony_bdp_ip/client.py` line 72): `"Netflix": "AAAAAwAAHFoAAABLAw=="` -> device word 0x1C5A -> D = 0x1C5A & 0x1F = 26, S = 0x1C5A >> 5 = 226, F = 0x4B = 75; Harmony's BDP-S590 etc. Netflix word 0xD2B47 decodes to the same Sony20 26/226/75 (60 models).
- The same list (identical names/values) is in the pybravia debug log in https://github.com/home-assistant/core/issues/95766 and in https://github.com/seydx/homebridge-bravia-tvos/issues/163 (XBR-65X850D). Counted as ONE source (TV firmware key table), not several.

#### YouTube: Sony15 196/71, upgraded to high (grade A)
- IRCC: `{"name": "YouTube", "code": "AAAAAgAAAMQAAABHAw=="}` -> bytes 00000002 000000C4 00000047 03 -> Sony15 D=0xC4=196, F=0x47=71.
- Harmony: "YouTube" Sony 15 Bit word 0x7123 on 349 Sony TV models (K-43S30, K-50S30, K-55S30, K-55XR70) -> F=71, D=196. Same code.
- Flipper encoding SIRC15 `C4 00 00 00` / `47 00 00 00`.
- The IRCC list also confirms round-1 rows GOOGLE_PLAY 196/70 (`GooglePlay AAAAAgAAAMQAAABGAw==`) and APPS 196/42 (`ApplicationLauncher AAAAAgAAAMQAAAAqAw==`), already high.

#### Prime Video: Sony20 D=31 S=64 F=4 (new, grade A)
- Harmony: Sony KD-55X7400X codeset `codesets/5a/5aab9d1c066de609.json` has `PrimeVideo` = Sony 20 Bit `0x21F02` (same codeset carries Netflix 0x1F58, GooglePlay 0x3123, Apps 0x2A23, i.e. a real Android-TV Bravia remote). 0x21F02 = 0010000 11111 00000010 -> F bits 0,0,1,0,0,0,0 = 4; D bits 1,1,1,1,1 = 31; S bits 0,0,0,0,0,0,1,0 = 64. Only 1 model (plus a "Harmony Beta" test copy).
- Global Caché IR database, quoted in https://community.home-assistant.io/t/confusion-around-sony-infrared-codes-sirc/699878 (post 20, BrunoMJoga, 2025-07-25; the thread says these came from the Global Caché IR database): "Function: APP PRIME VIDEO" `sendir,1:1,1,40000,1,1,96,24,24,24,24,24,48,24,24,24,24,24,24,24,24,24,48,24,48,24,48,24,48,24,48,24,24,24,24,24,24,24,24,24,24,24,24,24,48,24,24,576`.
  After the 96,24 header there are 20 mark/space pairs; marks of 24 = 0, 48 = 1: 0010000 11111 00000010 -> Sony20 31/64/4. The same post's "APP GOOGLE PLAY" (`...96,23,23,23,48,23,48,23,23,23,23,23,23,23,48,23,23,23,23,23,48,23,23,23,23,23,23,23,48,23,48,840`) decodes to 15 bits 0110001 00100011 -> Sony15 196/70 = the known Google Play code, which shows the database and my decoding agree.
- Decodes re-run by script (marks of 24/23 = 0, 48 = 1, starting after the 96 header mark and its space): Prime 20 marks `00100001111100000010` -> 31/64/4; Google Play 15 marks `011000100100011` -> 196/70. Caveats: the forum blocks direct download, so the numbers were read through a page-summarising fetch; the thread reports no on-TV test of either code.
- Structure: the Bravia IRCC table lists `PartnerApp1`..`PartnerApp20` = `AAAAAgAACB8AAAAAAw==`..`AAAAAgAACB8AAAATAw==`: device word 0x081F = (64<<5)|31, F = 0..19. Prime Video = PartnerApp5 (F=4). (Oddity: these entries carry kind 2, not 3, but the device word only fits the 20-bit layout, and two independent IR sources match it.)
- Flipper: SIRC20 address = D | S<<5 = 0x081F -> `1F 08 00 00`, command `04 00 00 00`.
- Harmony word list for the 20 partner slots, for future searches: F0 0x01F02, F1 0x81F02, F2 0x41F02, F3 0xC1F02, F4 0x21F02, F5 0xA1F02, F6 0x61F02, F7 0xE1F02, ...

#### Disney+: Sony20 D=31 S=64 F=5 (new, grade A)
- JP1 device upgrades (GitHub mirror of the JP1 forum file section, https://github.com/hifiremote/deviceupgrades):
  - `TV/Sony KD-xxX85J.rmdu`: "Notes=Upgrade for Sony KD-xxX85J television sets (2021 models) using RMF-TX520U remotes." Its functions are `YouTube E3 23`, `Netflix 3F 58`, `Disney+ A0 F9`, `Prime Video 20 F9`, i.e. the four app keys printed on that remote. Protocol "Sony Combo (12/15/20)", `ProtocolParms=64 0 0 0`.
  - `TV/Device - SONY A80J.rmdu` (built for a different remote, Nevo C3, setup code 2003, different layout, so probably a different author): `Netflix App 3F 58`, `YouTube App E3 23`, `Amazon Prime App 20 F9`, `Disney App A0 F9`, `ProtocolParms=64`.
- Hex rule, calibrated on keys already rated high in the same files (re-checked independently): bit-reverse(byte 1) = flag in bit 7 (1 = 15-bit) followed by F in bits 0-6; bit-reverse(byte 2) = the device byte. For 20-bit codes the flag is 0, bit-reverse(byte 2) = 0b100xxxxx with D in the low 5 bits, and S comes from ProtocolParms (64).
  Checks: `06 80` -> Sony12 1/96 (Home); `74 80`/`F4 80` -> Sony12 1/46, 1/47 (Power On/Off); `3F 58` -> Sony15 26/124 (Netflix); `E3 23` -> Sony15 196/71 (YouTube); `63 23` -> 196/70 (Google Play); `5B 58`..`BB 58` -> 26/90..93 (HDMI 1-4).
  Then `20 F9` -> F = rev(0x20) = 4, rev(0xF9) = 0x9F -> D = 0x1F = 31 (20-bit flag), S = 64 -> **Prime Video 31/64/4** (third and fourth source for the row above), and `A0 F9` -> F = rev(0xA0) = 5 -> **Disney+ 31/64/5**.
- This also confirms the PartnerApp reading: Disney+ = PartnerApp6, as the Android scan-code order from https://github.com/simbasjungles/free-my-tv/pull/127 suggested ("Disney+ 196 491, Prime Video 196 490").
- Flipper: SIRC20 `1F 08 00 00` / `05 00 00 00`.
- The same JP1 files also have `Apps 5F 58` = Sony15 26/122 on A80J and X950H (Harmony "InternetApps" 0x2F58 on 11 KDL-EX640-era models). That is a third Sony Apps code next to round-1 196/42 (high) and 26/125 (medium). Not emitted; noted for the pipeline.

#### Other Sony notes
- `FeaturedApp` 196/68 and `FeaturedAppVOD` 196/69 exist in the IRCC table, but no source ties them to a printed button. Not proposed.
- No new discrete power or HDMI codes: the IRCC table re-confirms round-1 POWER_ON 1/46, POWER_OFF 1/47, HDMI 26/90-93.
- Searched with nothing found: Sony pro-bravia IRCC-IP code page (https://pro-bravia.sony.net/remote-display-control/ircc-ip/), which lists 50 basic keys and no app keys; GitHub issues/code for `PartnerApp`, `0x21F02 SONY`, `0xA1F02 SONY`.

### Hisense

Notation: NEC1 D,S,F. "Word" = 32-bit value MSB-first-in-time (Harmony/Tasmota/IRremote style): reverse the bits of each byte to get D, S, F, ~F. Example: 0x00FD55AA -> 00 FD 55 AA -> 00 BF AA 55 -> NEC1 0,191 F=170.

#### YouTube (no change to round-1 grades)
- EU/AU VIDAA `NEC1 0,191` F=170: already high. Third source: Tasmota capture in https://hawkins.id.au/posts/discrete_ir_for_hisense_tv/ ("YouTube | 0xFD55AA", i.e. 0x00FD55AA -> 00 BF AA 55 -> F=170). Netflix there is "0xFDE21D" -> F=71, which matches round 1 too.
- US `NEC1 4,251` F=73: already high.
- US `NEC1 4,251` F=184 (Harmony word 0x20DF1DE2, "YouTube"/"Youtube" on 50A6100UW, 55U6, 65U6H, H40M3300 ... 74 models): no second source found. GitHub code search for `20DF1DE2` returns only Harmony archive files. Stays medium.
- **Contradiction with round 1:** the low row `YOUTUBE NEC1 0,191 F=90` (Flipper `Hisense_TV_ZDB2190126.ir`, `Youtube` = NECext `00 BF / 5A A5`) is almost certainly a mislabelled capture. F=90 is **Stop** on the same address in three other places: Harmony "Stop" word 0x00FD5AA5 on 339 Hisense models (100L5F, 100U7KQ, 32A4G, 32A4HAU); the hawkins capture ("stop | 0xFD5AA5"); and Flipper `Hisense_EN3Y39H.ir` ("Add_stop" = `5A A5`). ZDB2190126 is a 16-key file whose only app key is this one. Recommend dropping that row.

#### Discrete power and HDMI, US `NEC1 4,251`: upgraded to high (grade A)
- Source: Hisense USA, "Hisense Discrete IR Commands - for copy & paste", archived 2021-04-11: https://web.archive.org/web/20210411155155/https://www.hisense-usa.com/assets/ProductDownloads/17/c995389f20/Hisense-Discrete-IR-Commands-for-copy-paste_1.pdf (the live URL now 404s). Columns: LOW CUSTOM, HIGH CUSTOM, DATA CODE, DATA CODE COMPLEMENT, COMPLETE HEX CODE, PRONTO.
- Quoted rows: "POWER (toggle) 04 FB 70 8F", "POWER ON 04 FB 71 8E", "POWER OFF 04 FB 72 8D", "HDMI.1 04 FB 7C 83", "HDMI.2 04 FB 7D 82", "HDMI.3 04 FB 7E 81", "HDMI.4 04 FB 7F 80", "HDMI.5 04 FB 80 7F", "HOME 04 FB 8E 71".
- The byte columns are already NEC1 values: D=0x04, S=0xFB=251, F=0x71=113 etc. Checked by decoding the PDF's own Pronto: POWER ON `0000 006C 0022 0002 015B 00AD ...` -> bytes LSB-first 4, 251, 113, 142 (F check passes); POWER OFF -> 4, 251, 114, 141. (The HDMI.1 Pronto as extracted from the PDF text fails the F check in the last byte; its hex columns agree with Harmony, so I relied on those.)
- These match round 1's Harmony-only rows: POWER_ON 113, POWER_OFF 114 (343 models, 223 discrete-power models), HDMI_1..4 124..127 (589/589/586/550 models). PDF + Harmony = grade A. HOME 142 was already high. HDMI.5 = F 128 exists but has no key name in our list.
- The PDF has no app keys.

#### Discrete power, EU/AU VIDAA `NEC1 0,191` (new, grade B)
- Source: https://hawkins.id.au/posts/discrete_ir_for_hisense_tv/. Tasmota IRrecv captures from "a Hisense TV"; the author is in Australia, and the remote is presumably EN2D27 (they link a retailer page with that slug). Quoted: "power off | 0xFD8B74", "power on | 0xFD0BF4", "power toggle | 0xFDB04F". The post says the power-off code works as a discrete command, not a toggle.
- Conversion: 0x00FD0BF4 -> 00 FD 0B F4 -> 00 BF D0 2F -> NEC1 0,191 F=208 (POWER_ON). 0x00FD8B74 -> 00 BF D1 2E -> F=209 (POWER_OFF). Toggle 0x00FDB04F -> F=13.
- Not in Harmony (no Hisense command with words 0x00FD0BF4/0x00FD8B74) and not in Flipper. GitHub hit `amolood/Universal-Remote docs/ir_protocols_research.md` is an AI-generated summary that cites this same blog, so it is not independent. Single source, so medium.
- Same capture, weak support for round-1 PRIME_VIDEO 0,191 F=136 (medium): "spinning blue circle then nothing | 0xFD11EE" (= F=136) is a real button on that remote that seems to launch an app. It is not labelled, so no grade change.

#### Regional app keys on the AU VIDAA remote (new key names; Flipper `Hisense_32A4HAU.ir`, by sealldeveloper)
- https://github.com/Lucaslhm/Flipper-IRDB/blob/677dcea/TVs/Hisense/Hisense_32A4HAU.ir. Round 1 used this file for Netflix 45, YouTube 170, Disney+ 106, Prime 187, Home 32, but did not report these keys:

| key (new name) | Flipper NECext address / command | NEC1 | grade |
|---|---|---|---|
| STAN ("Stan") | `00 BF` / `B0 4F` | 0,191 F=176 | B |
| KAYO ("Kayo") | `00 BF` / `B8 47` | 0,191 F=184 | B |
| ABC_IVIEW ("Abc_iview") | `00 BF` / `B1 4E` | 0,191 F=177 | B |
| DEEZER ("Deezer") | `00 BF` / `66 99` | 0,191 F=102 | B |
| BINGE ("Binge") | `00 BA` / `31 CE` | 0,186 F=49 | B |
| VIDAA ("Vidaa_tv") | `00 BA` / `23 DC` | 0,186 F=35 | B |
| NBA ("Nba") | `00 BA` / `01 FE` | 0,186 F=1 | C (unclear label) |
| KIDS ("Kid") | `00 BA` / `25 DA` | 0,186 F=37 | C (unclear label) |

- Flipper NECext `00 BA` means D=0x00, S=0xBA=186: a second address on the same remote, so code sets keyed on `NEC1 0,191` will not match these rows. Harmony has no Hisense command on the 0,186 address (word prefix 0x005D), and none of these words (e.g. 0x00FD0DF2 Stan, 0x00FD1DE2 Kayo).
- Single capture each. Graded B (not A) because the capture's provenance is unverified, though the same file reproduces three Harmony-high codes. Under round-2 rules, round-1's low rows from this file (Disney+ 106, Prime 187) would also be B. Not re-emitted, since there is no new evidence.
- Conflict kept from round 1: Prime Video on 0,191 is 187 in this AU file but 136 in Harmony (Harmony lists 32A4HAU itself under "Amazon" 0x00FD11EE = 136). Both may be valid on different remote revisions.

#### Other checks
- `Hisense_EN_33926A.ir` raw signals decode cleanly (`Vudu` raw -> 4,251,72, `Power` raw -> 4,251,8): Vudu 72 is already high, nothing new. `Hisense_ER22601A.ir` raw signals are not NEC.
- Disney+ (0,191 F=106; 4,251 F=206), Peacock 207, Tubi 205: no second source. Hex search is useless on 4,251, because LG uses the same words (0x20DF738C = LG HDMI1 on 6,864 Harmony models). Still low.
- Searched with nothing found: Scribd "Hisense RS-232 and IR Protocol" (Prosumer models; text truncated before the tables); remotecentral (no Hisense hex codes); SmartIR media_player (no Hisense file); GitHub issues; Flipper-IRDB PRs (only #89 ZDB2190126, already merged); flipperdevices/IRDB `Hisense_75_xm_*`/`kk_*` files (machine conversions with wrong brands, e.g. Samsung32 0E codes under Hisense; unusable).
- No Hotstar/Zee5/Paramount+/Hulu-on-VIDAA IR codes were found anywhere.

### Toshiba

#### YouTube
- `RC5 1` F=41 (Vestel-made EU Android sets): high, unchanged.
- `NEC1 64,190` F=134 (Harmony word 0x027D619E "Youtube": 24W3863DB, 32D3753db, 32L3753DB, 32W3753DB; 36 models): still medium. The same word appears as **"MyButton1"** on 53 other Toshiba UK models (24W1443DG, 32D3453DB, 32D3454DB, 32L3433DG), and 0x027DE11E (F=135) is "FreeviewPlay" on some models and "MyButton2" on others. So F=134/135 are the two programmable/app keys of that Toshiba UK remote family. This supports the code's existence but is the same database, so the grade does not change. GitHub code search for `027D619E` finds only Harmony archive files.
- Fire TV family `NEC1 2,125` F=93: not re-checked (Fire TV family, outside scope).
- **Toshiba VIDAA (2022+ EU/AU, Hisense-made):** no IR data in any source searched. Harmony has no VIDAA-era Toshiba models (checked UV/QV/UL/UA-series codesets; the only hits were Vestel `RC5 1` (UA2063/LA3B63) and `NEC1 64,190` (UL2A63, UL2063) sets). Flipper-IRDB's 12 Toshiba files have no VIDAA remote. Retailer listings name the remotes CT-95068 and CT-95079 (the latter with Disney+, YouTube, Prime Video, Netflix, VIDAA TV, Apple TV+, Tubi, Pluto TV, Plex, Crackle, Kid keys); GitHub code search for both model names finds no captures. Open question: these may well use Hisense's `NEC1 0,191` / `0,186` codes, but that is unverified, and I did not attach any Hisense row to Toshiba.

#### Other app keys, power, HDMI
- No new codes. Toshiba Prime/Disney+/Rakuten beyond round 1: nothing found. Rakuten 64,191 F=206 (Harmony 30) and Freeview 64,190 F=135 (Harmony 48) stay medium.
- Fire TV family label conflict (note only, no row): `NEC1 2,125` F=163 is "Amazon_music" in Flipper `Toshiba_50C350LC.ir` (`02 7D / A3 5C`), "PlaystationVue" on 27 Harmony Fire TV Edition models (Insignia, JVC, Toshiba Fire TV), and "Hulu" on 2 Amazon models. It is a re-branded key position, like F=162 (Max/Disney+).
- flipperdevices/IRDB `Toshiba_64_*` files are machine conversions with wrong brands (Kaseikyo Panasonic codes, Samsung32 07 codes under Toshiba): unusable.
- Discretes: round-1 POWER_ON 64,191 F=126 / POWER_OFF 64,191 F=127 are already high. No new discrete or HDMI source found.

### TCL

#### Decoding notes
- Flipper `RCA` command bytes are the IRP F bit-reversed (round-1 rule), e.g. Netflix F=239=0xEF <-> Flipper `F7`.
- Harmony `RCAV1 LF 24 Bit` words are `~D ~F D F` (MSB first), so the low 12 bits are D (4) and F (8): Netflix `0x010FEF` -> D=0xF, F=0xEF=239.
- IRremoteESP8266 `Nikai` (24 bit, 4000/4000 header, 500 µs marks, 1000/2000 µs spaces) is the same RCA-38 frame; its 24-bit value has the same layout as Harmony's, e.g. `power = 0xD5F2A` -> F=0x2A=42 (= Flipper TCL_43S446 Power `54` reversed).
- SmartIR Broadlink base64 decoded with my own decoder (Broadlink tick = 269/8192 ms); checked on SmartIR 1181 `sources/NETFLIX` -> RCA-38 D=15 F=239 with valid complements (= round-1 high Netflix).

#### New independent capture: TCL Android TV remote (gist, 2025-09-03)
https://gist.github.com/tardhiansyah/c90091519bb3c2d2e922ef3f3f0c6b49 "IR Remote Code TCL Android TV ... Decoded using IRremoteESP8266", sent with `irsend.sendNikai(...)`. Every key that is also in Flipper `TCL_43S446.ir` agrees with it (netflix `0x10FEF`=239, youtube `0x1DFE2`=226, home `0xF7F08`=8, setting `0x30FCF`=207 = Flipper Settings `F3`, keyboard `0x32FCD`=205 = Flipper `B3`, task_switcher `0x83F7C`=124 = Flipper Recents `3E`, bookmark `0x9EF61`=97 = Flipper `86`), so it is a real, correctly decoded remote and independent of Flipper and Harmony.

| key | gist line | F | result |
|---|---|---|---|
| PRIME_VIDEO | `prime_video = 0x3EFC1` | 0xC1 = 193 | = Flipper TCL_43S446 "Prime Video" (`83`). **Upgrade low -> high (A).** |
| ASSISTANT | `google_assistant = 0xA3F5C` | 0x5C = 92 | = Flipper TCL_43S446 "Assistant" (`3A`). Two captures agree on the code, but see the caveat below on what it does: **no round-2 row** (section 9). |
| APPS | `apps = 0x80F7F` | 0x7F = 127 | Harmony has the same code as "TCLHome" (6 models: 50S546, 55R646, 65R646, 65S546) and Flipper TCL_43S446 calls it "Tv services" (`FE`). Only the gist calls it Apps: **B, medium.** |
| (menu) | `menu = 0x13FEC` | 0xEC = 236 | see the Apps conflict below |
| TCL_CHANNEL (new name) | `tcl_channel = 0x1CFE3` | 0xE3 = 227 | = Flipper "TCL Channel" (`C7`) and Harmony "T-Launcher" (51 models: 85P745, 32S5400AF, 32S615). A. |
| IQIYI (new name) | `iqiyi = 0x14FEB` | 0xEB = 235 | single source, B |
| WETV (new name) | `wetv = 0x7AF85` | 0x85 = 133 | single source, B |

**Caveat on ASSISTANT 92:** TCL's own Realtek table (below) names F=92 `KEY_RC_RF_UNCONNECT` (`tcl_jp_tv_keys` 0xa3, `tcl_tv_keys` 0xc5), next to `KEY_RF_LINK_S` 95, `KEY_RF_LINK_F` 85 and `KEY_RF_LINK_STOP` 84. The voice remote is RF/Bluetooth for the mic. When unpaired, it sends 92 over IR, which is what the two IR captures recorded. Sending 92 from a phone will most likely bring up the remote-pairing prompt, not Google Assistant. Label it accordingly, or don't offer it as an Assistant key.

#### Round-1 "TCL Apps" conflict resolved: F=236 is Menu/Options, not Apps
- Harmony: RCA-38 15/236 (`0x013FEC`) is "Option" on 459 models (TCL 247, Thomson 181, ITT, Ikea) and "Options" on 93 more, "PictureMode" on 35. The only "YouTube" labels for 236 are 2 Harmony models (U55E5691FDS, U65E5691FDS): a mislabel against 226 (Flipper x3 + gist + Harmony 65C745/L50S4700FS).
- The gist calls 236 `menu`; Flipper TCL_43S446 has it as "Mystery" (`37`). Only Flipper `TCL_UnknownModel1.ir` calls it "Apps".
- So: **drop round-1 `APPS RCA-38 15 236` (low)**. Keep `APPS 214` (Harmony "App" on L55F3500FDS, L55P10FHD, L55P1US, JVC LT-55HW77U, "Apps" on U50E5800FS: older 2016-17 TCL remotes, medium). Add `APPS 127` (Android TV remotes, medium).

#### Discrete power and HDMI for the RCA-38 15 family (round 1 had none)
- Harmony TCL L55C1UDS (codeset `codesets/21/211320af44f5aa11.json`, power type "discrete"): PowerOn `0x046FB9` (F=185), PowerOff `0x047FB8` (184), InputHdmi1-4 `0x048FB7`/`0x049FB6`/`0x04AFB5`/`0x04BFB4` (183/182/181/180), InputTv `0x0C5F3A` (58).
- SmartIR (https://github.com/smartHomeHub/SmartIR, `codes/media_player/1180.json` TCL 55EP640 and `1181.json` TCL 43S6500FS/32A325, Broadlink): `off` -> RCA-38 15/184, `sources/HDMI1..4` -> 183/182/181/180 (1181 has HDMI1-2 only), `sources/TV` -> 58. Their `on` is F=49, which Harmony shows is the digit "1" on 842 models: not a power-on code.
- Result: POWER_OFF 184 and HDMI_1-4 183-180 are A (high). POWER_ON 185 is also A, because TCL's firmware key table below has `KEY_TV_ON` = 185.

#### Roku TV family (NEC1 234,199) on TCL
- Gist "TCL TV IR Codes" (https://gist.github.com/DDRBoxman/c68b68e41a47338496ba8cbd1bb5d20e, 2019) lists `18E7 power off`, `16E9 power on`, `21DE hdmi1`, `22DD hdmi 2`, `23DC hdmi 3` and the MSB-first words `0x57E3847b`, `0x57E344bb`, `0x57E3c43b`. These equal Harmony's Roku TV POWER_ON 22, POWER_OFF 24 and HDMI 33/34/35. **Not used as an upgrade:** a Roku TV remote has no discrete power or HDMI keys, so these lines cannot be captures. They switch notation exactly there and mirror database word pairs, so they are treated as database-derived (same rule the Philips section applies). Round-1 rows stay medium.
- YouTube F=86: Harmony's whole `0x57E3` family (59 models) has no YouTube command, and GitHub/web search for `57E36A95` / `EAC756A9` found nothing. **Superseded:** the JP1 "Roku TV Master File (complete)" (Partner16 (YouTube) hex 6A = 86, found through Roku's Key Test menu) and the JP1 learned file of a TCL 43S423 Roku TV remote (YouTube 6A) make 86 grade A (section 8). The same master file lists PowerOn 22, PowerOff 24 and HDMI 1-4 = 33-36 from the TV itself, which is the independent second source that the gist below lacks.
- Also seen, not proposed (not app keys or single file): Flipper `TCL_Roku_TV.ir` "Roku_channel" NEC1 234,199 F=110; `TCL_Roku_TV_55S405.ir` "Direct_TV" `EC 13` (F=236, a repeat frame of F=108 by the Roku fold rule).

#### Negatives
- No TCL Google TV Disney+ code in Harmony (no TCL "Disney" command), Flipper or the gist. No Prime/Disney+ for TCL's older NEC/Thomson/Toshiba-32-bit sets in Harmony.

#### TCL first-party firmware key table
TCL's open-source Realtek TV kernel, https://github.com/TCLOpenSource/rt2851a, file `drivers/rtk_kdriver/ir/ir_table/ir_table_tv030.c`, has three TCL key tables. Their index byte is a transform of the RCA-38 F, which I pinned with known keys before using it:
- `tcl_jp_tv_keys` and `tcl_nec_tv_keys`: index = ~F. Checks: `{0x10, KEY_NETFLIX}` -> F=0xEF=239; `{0x1d, KEY_YOUTUBE}` -> 226; `{0xd5, KEY_POWER}` -> 42 (= Flipper/gist power); `{0xf7, KEY_HOME}` -> 8; `{0xd0, KEY_VOLUMEUP}` -> 47; `{0x13, KEY_MENU}` -> 236; `{0x30, KEY_SETTING}` -> 207; `{0xc5, KEY_TV}` -> 58.
- `tcl_tv_keys`: index = bit-reverse(~F). Checks: `{0x08, KEY_NETFLIX}` -> 239; `{0xb8, KEY_YOUTUBE}` -> 226; `{0xab, KEY_POWER}` -> 42; `{0xef, KEY_HOME}` -> 8.

Keys this adds or confirms (F values after conversion):
- `KEY_TV_ON` 0x46 / 0x62 -> **185**, `KEY_TV_OFF` 0x47 / 0xe2 -> **184**, `KEY_HDMI_1..4` 0x48-0x4b / 0x12,0x92,0x52,0xd2 -> **183, 182, 181, 180**. These match Harmony L55C1UDS and SmartIR exactly, so POWER_ON 185 is now A as well.
- `KEY_FREEVIEW_PLAY` 0xa8 (tcl_tv_keys) -> **234** = Flipper TCL_65C635K "Freeview" -> FREEVIEW 234 upgraded to high. The same code is "SmartTv" on 360 Harmony models (TCL 281, Thomson 73, JVC 4), which round 1's name filter missed: SMART_HUB 234 upgraded to high too. One code, region-specific label.
- `KEY_T_LAUNCH` / `KEY_QUICK_MENU` 0x1c -> 227 (= TCL_CHANNEL / T-Launcher above).
- `KEY_GLOBO_PLAY` 0x12 / 0x48 -> **237** (Globoplay, Brazil): new key GLOBOPLAY, grade B (firmware only).
- `KEY_ALL_APP` 0x06 (tcl_tv_keys; commented out in tcl_nec_tv_keys) -> **159**: grade C APPS candidate; no remote capture. TCL therefore has three "Apps" codes by remote generation: 214 (Harmony, 2016-17 Smart TVs, medium), 127 (Android TV remote gist, medium), 159 (firmware only, low). None is A.
- `KEY_GLOBAL_PLAY` 0x19 / 0x98 -> 230: meaning unclear, not proposed.
- This kernel table has no entry for Prime Video (193); it is a reference build without the Android-TV app keys, so that is not counter-evidence.

### Philips

#### Decoding check (Harmony "Philips Hurd 16 Bit LongToggle" = RC6 mode 0)
Harmony stores the RC6-0 address+command as the inverted 16-bit word: keycode `0x7_1x0_2xFF89` -> ~0xFF89 & 0xFFFF = 0x0076 -> RC6 D=0 F=118 = round-1 Netflix (high). `0xFF86` -> 0x0079 = 121 = round-1 YouTube (high). The same rule is used below.

#### YouTube
Already high in round 1 (RC6 0/121). Nothing new.

#### Google Play: RC6 0/159 (stays medium, no TSV row)
- Harmony: "GooglePlay" `0x7_1x0_2xFF60` -> ~0xFF60 = 0x009F -> RC6 0/159, 30 models (55OLED803, 55OLED803/12, 55OLED804, 55OLED804/12).
- Capture: https://community.home-assistant.io/t/philips-tv-ir-remote-include-code-list-for-tasmota-esphome/571012 (2023; TV "Philips 65OLED803/12, year 2020"; the author says the codes are from "all my Philips TV Remote Buttons", decoded with Tasmota and converted to ESPHome). The table there gives `GooglePlay` RC6 address 0x00 command 0x9F, Netflix 0x76, Home 0x54, PowerToggle 0x0C, Source 0x38, which reproduce round-1 high codes, so this capture uses the same notation.
- Caveat: the same post also labels Exit as 0x9F. Its button names are Harmony's own command names (`InputHdmi1`..`4`, `PowerOn`, `PowerOff`, `GooglePlay`), and it lists discrete RC5 power/HDMI codes that a 65OLED803 remote does not have. No reply reports testing. So this list is most likely database-derived, not an independent capture, and Google Play stays at **medium** (Harmony only).
- Flipper: RC6 `00 00 00 00` / `9F 00 00 00`.

#### Smart TV / Philips TV Collection key: RC6 0/190, upgraded to high (grade A)
- Round 1 had Flipper only (32PFL4208T "Smarttv", 50PUT6103 "Smart_TV"). Round 1's name filter missed Harmony "SmartTv" `0x7_1x0_2xFF41` -> ~0xFF41 = 0x00BE = 190 on 1059 Philips TV models (22PFL4208H, 22PFL4208K ...). Also 12 models as "SmartTV".
- Flipper 48OLED806 has the same code labelled `Philips_collection` (the 2020+ remotes print "Philips TV Collection" on that key). Keyed as SMART_HUB, as in round 1.

#### Prime Video RC6 0/186 (stays medium)
- Still only the two Flipper files (48OLED806 "Prime_video", TV_7956_Series "Prime_video"). Harmony has no Philips "Prime"/"Amazon" command on RC6. https://github.com/alex-strangelove/arduino-ir-remote-philips `include/key_codes.h` (50PFT4309/12) has 0xBA, but only as `BTN_CMD_UNKNOWN_19`, so it does not count as a label.

#### Disney+ (RC6): not found, graded negative (grade B: three sources searched)
- No Disney+ command for Philips in Harmony, none in the 20 Flipper-IRDB Philips TV files, and none in the HA/Tasmota capture. Not in TP Vision's Realtek kernel table either (below). Only Philips **Roku TV** has Disney+ (NEC1 234,199 F=12, round 1). Open question: whether 2022+ TP Vision remotes with a Disney+ key send it as IR.

#### Conflict: RC6 0/180 = Search on EU TP Vision sets vs Tubi on the US 5766
- TP Vision's own IR table in a Realtek TV kernel (https://github.com/TCLOpenSource/rt2851a/blob/HEAD/drivers/rtk_kdriver/ir/ir_table/ir_table_tv015.c, `tv015_ir_rc6_tv_keys`; tv015 = TPV, its factory table uses `KEY_TPVFAC_*` names) maps `{0xB4, KEY_SEARCH}`, and the 65OLED803 capture labels 0xB4 "Search". Round-1 TUBI RC6 0/180 rests on one Flipper file (Philips_5766_Series, US). Both can be true (US remote prints Tubi on the code EU remotes use for Search). Keep TUBI low and US-only. The same TPV table confirms `{0x54, KEY_HOME}`, `{0x0C, KEY_POWER}`, `{0x38, KEY_SOURCE}` and `{0xBF, KEY_SETUP}`. It has no app keys.

#### Other Philips notes
- Harmony "GoogleCast" `0xFF85` -> RC6 0/122 on 6 US models (49PFL6921, 55PFL6921, Funai-made Android TVs). Not proposed: no key name fits and there is only one source.
- Discrete power/HDMI: the HA post lists PowerOn RC5 0/0x3F, PowerOff RC5 0/0x3D, HDMI1-4 RC5 3/6, 3/4, 3/8, 3/9. A 65OLED803 remote has no such keys, so these came from a database, not a capture. Not counted as independent. They match round-1 POWER_ON RC5 0/63, POWER_OFF RC5 0/61, HDMI_1 3/6, HDMI_2 3/4, HDMI_3 3/8 (142-model set). HDMI_4 3/9 is new but unverified, so no row.
- Philips Roku TV / Funai: no new evidence.
- Searched with nothing found: GitHub issues (`philips rc6 netflix`, `philips tv rc6 disney`, ...), Flipper-IRDB open PRs (none for Philips TVs), remotecentral Philips library (only a 2007 RC5/RC6 sheet), Philips hospitality/MediaSuite docs (no code tables).

### Panasonic

#### Decoding check (Harmony PanasonicV2 48 Bit)
The word is the 6 on-air bytes MSB-first; reverse the bits of each byte: `0x400401904FDE` -> 02 20 80 09 F2 7B -> D=128 S=9 F=242, X = 128^9^242 = 0x7B. That is Netflix 128,9,242 (round-1 high). `...F160` -> F=143 (Apps, high), `...B726` -> 237 (Prime), `...37A6` -> 236 (YouTube), `...77E6` -> 238 (Rakuten). All match round 1.

#### YouTube
Already high (Panasonic 128,9,236). Nothing new.

#### My App: Panasonic 128,4,182, upgraded to high (grade A) (round-1 key name APPS)
- Harmony "MyApp" `0x400401206D4C` -> 02 20 80 04 B6 32 -> D=128 S=4 F=182 (X = 128^4^182 = 0x32 ok). 287 models (TC-40GX700C, TC-43EX600C, TC-49EX600C, TC-50GX700C; also in the TX-55MZ800E codeset). Round 1's name filter missed it.
- Tasmota docs (https://tasmota.github.io/docs/Codes-for-IR-Remotes/, section "Panasonic TX65FXW784 TV", PANASONIC 48-bit): `My App 0x400401206D4C`. The same section's `Netflix 0x400401904FDE` and `Apps 0x40040190F160` reproduce the known high codes.
- Flipper x3 (58JX800 `Myapp`, N2QAYA_152 `Myapp`, TX-40HX800B `My_app`): Kaseikyo `84 02 20 02` / `60 03 00 00`.
- The printed key is "MY APP" (a user-assignable app shortcut). It is a different key from "APPS" 128,9,143. If the pipeline wants them separate, use a new name MY_APP. I kept APPS to match the round-1 row.

#### Freeview Play 128,9,246 (stays medium)
Still only two Flipper files (58JX800 `Freeviewplay`, TX-40HX800B `Freeview`). Harmony has no Panasonic Freeview command (the TX-55MZ800E codeset, 2023 EU, has Netflix/Prime/YouTube/Rakuten/MyApp but no Freeview). The Tasmota docs don't list it either.

#### Disney+: not found for EU/US Panasonic (graded negative, grade B)
- Not in Harmony (no Panasonic "Disney" command on any TV codeset, including the 2023 TX-55MZ800E), not in the 21 Flipper Panasonic TV files, and not in the Tasmota docs.
- Japanese Panasonic manuals (e.g. https://av.jpn.support.panasonic.com/support/tv/em/th_50_43mx900_jp_em_s_files/part381.htm) describe a Disney+ direct key on JP models. No code was found for them, and JP sets may use another subdevice. Open question.
- Panasonic Fire TV models (2024+): none in Harmony, no captures found.

#### Other Panasonic notes
- NECx2 62,62 Netflix 213 (TH-43HS550K): no second source (Harmony has no `0x7C7C...` codes for Panasonic).
- RC5 17 (Vestel-made TX-40CX400 etc.): Harmony has only Netflix 0x1467 (= RC5 17/39, round 1), "Internet" 0x146E (17/46) and "MediaPlayer" 0x1479 (17/57). Neither of the last two is an app key, so no rows.
- Discrete power/HDMI: round 1 already has POWER_ON 128,0,62 / POWER_OFF 128,0,63 / HDMI 128,4,176-179. The TX-55MZ800E Harmony codeset carries the same values. Nothing new.
- Searched with nothing found: GitHub issues (`panasonic netflix kaseikyo`, `panasonic tv freeview play IR code`), Japanese AEHA-format pages (no app-key codes), Flipper-IRDB open PRs (none for Panasonic).
- The TCL open-source Realtek kernel found here (`ir_table_tv030.c`) was mined for TCL; see the TCL section.

### Sharp

#### YouTube, per Sharp platform
- **Sharp US, Hisense-made (NEC1 4,251)**: F=73 stays medium. Harmony "YouTube" `0x20DF926D` on 74 + 13 Sharp models (43K5500UW, 50A6107UW, LC-65N7004U). It is the same code as Hisense US YouTube (high), and these Sharp sets use Hisense's remote and code set (Netflix 76, Vudu 72, Amazon 71, Apps 15, "HiSmart" 74). But I found no Sharp-branded capture, so by the key-by-brand rule it stays at one source. Flipper `Sharp_Roku_TV.ir` is also a 4,251 remote (Netflix `4C`, Hulu `5C`, Sling `45`), but it has no YouTube key.
- **Sharp EU, UMC-made (NEC1 0,127)**: F=106 (Harmony "Youtube" `0x00FE56A9`, 46 models: 32BC5K, 40AJ2K, 40BL2EA, 40BL5EA) stays medium. **Caveat on round-1 row YouTube F=5** (`0x00FEA05F`, 6 models LC-24CHE4000E, LC-24CHF4012, LC-43CFF6002E, LC-48CFF6002E): Harmony has the same code as "Subtitle" on 32 newer Sharp models (32BC5K ...) and as "InputDvd" on LC-32CHE4042E, and Flipper `Blaupunkt.ir` (also UMC, same 00 7F basic codes) names it "Dvd". It is a key position whose label changes by model. Keep it low/medium only for the CHE/CFF 2014-15 models.
  Searching the whole Flipper-IRDB tree for `NECext 00 7F` app keys found other OEMs reusing the address with different app codes (Elitelux Netflix `4F`/YouTube `4E`; ContinentalEdison Netflix `50`, YouTube `4F`, Prime `1C`, Disney+ `1E`). These are not Sharp codes and must not be merged into a Sharp 0,127 code set.
- **Classic Sharp protocol (D=17; Aquos LE/UE/UQ 2010-2019)**: no IR YouTube code in any source (grade B negative). Harmony has 2,000+ Sharp-protocol TV models with Netflix 29 and Apps 107 ("SmartCentral"/"Apps"/"Application"/"Dock"/"AquosNet+" `0x475A_0x44A5`), but no YouTube. None of the 10 Flipper Sharp files have one either (the Aquos JP file is raw and has no app keys). Japanese/Asian Android Aquos remotes (4T-C/2T-C) are not in Harmony with app keys; a Japanese web search found no AEHA code tables.
- **Sharp Roku TV (NEC1 234,199)**: Roku TV family; YouTube 86 is grade A (section 8).

#### Other findings
- New GOOGLE_PLAY NEC1 4,251 F=111 (Harmony "GooglePlay" `0x20DFF609`, Sharp LC-50Q7030U/LC-50Q7180U/LC-75Q7570U; bytes 20 DF F6 09 -> bit-reversed 04 FB 6F 90 -> F=0x6F, check 0x6F^0x90=0xFF): B, medium.
- New SMART_HUB NEC1 0,127 F=107 (Harmony "Net+" `0x00FED629`, same 46 UMC models as Netflix 110): B, medium.
- Sharp-protocol portal keys seen in Harmony, not proposed: "AquosNet" `0x4726` -> D=17 F=147 (52 models), "Net" `0x455A` -> D=17 F=106 (56 models). (15-bit Sharp word decoded LSB-first: 5 address bits, 8 command bits.)
- SmartIR's only Sharp TV file (`codes/media_player/1620.json`, LC-xxLE700E) has no app keys.
- Round-1 Sharp HDMI_1/HDMI_2 NEC1 0,127 98/99 are already in app-keys.tsv; nothing to add.

## 8. Xiaomi, Vestel-made brands, Grundig, Haier, Thomson, Sansui, Changhong, Kogan, set-top boxes

Skyworth/Coocaa and the Kogan `NECx2 14,14` family are in section 5.

### Sources used in this round (new compared with round 1)

| Source | What it is | Independence |
|---|---|---|
| **JP1 device upgrades on GitHub**, https://github.com/hifiremote/deviceupgrades (mirror of the hifi-remote.com file section, commit "Added all device upgrades from the file section of the forum", 2025-03-12) | `.rmdu` files. Each one gives a protocol, fixed device bytes and per-function hex. | Independent of Harmony and Flipper. Two files (Nvidia Shield) say they were "learned from Harmony", so they are not counted. |
| **Flipper-IRDB PR #1191** (Haier H55S80FUX, open, 2026-12-16) | An NEC address-4 sweep on a real TV, with each code confirmed through `adb getevent` and the system log | One source. It is a sweep, not a capture of a remote. Its codes match independent Harmony data (Home 146, Netflix 102, Back 71, colour keys), so it is credible. |
| Harmony, re-mined | Device types beyond 1/52/63/51 (onn, Android boxes, Fire TV sticks, Shield, Chromecast). Command names round 1's regex missed (`Internet`, `SmartTv`, `MyButton1`). The `ThuleV1` protocol (Grundig). | Same source as round 1, new rows. |
| Vestel network-remote keymaps: https://github.com/hyttysmyrkky/node-red-contrib-vestel-tv/blob/master/nodes/keymap.js and https://github.com/gokutou/vestel-smartcenter-remote-ios/blob/main/VestelRemote-project-notes.md | HTTP "virtual remote" key codes | Not IR codes for app keys (see Vestel) |
| Manuals (manualsonline Sharp C40LE362EN, a Vestel-made Sharp) | Key descriptions | Explains what the keys mean |

#### How JP1 hex was converted (each rule checked against known codes before use)
- **RC-5 executor (00 E8)**: OBC = (~hex & 0xFF) >> 2. Check: `0=FC`, `1=F8`, `Power=CC` -> 12, `Mute=C8` -> 13.
- **NEC1/NEC2 (00 5A) and "NEC 4DEV Combo" (01 1A)**: OBC = bitreverse(~hex). Check on Roku Ultra (234,194): `Netflix=2D` -> ~ = D2 -> reversed 4B = 75; `YouTube=BD` -> 42 = 66; `Home=3F` -> 3. These match round 1. Fire TV Edition `PowerOn=81` (device slot 60 = 64,191) -> 126 and `HDMI1=BB` -> 34, also matching round 1.
- **"Roku Official" (02 1A)**: OBC = bitreverse(hex). Check: `Netflix=D2` -> 75, `YouTube=42` -> 66, `Prime Video=08` -> 16, `Home=C0` -> 3, `Hulu=B2` -> 77.
- **Xiaomi (02 3B)**: hex is `D F` directly. `Power=3C CC` gives D=60 F=204, `Home=86 08` gives D=134 F=8. Both match Harmony and Flipper.

### YouTube per brand

| Brand / family | YouTube IR code | Grade |
|---|---|---|
| Xiaomi Mi TV / Mi Box / Xiaomi TV Box | **None known.** No capture or database has one; only basic keys use the Xiaomi protocol (D=134). The receiver keymap is larger than any remote's (see Xiaomi), so a sweep could still find one. | negative, B |
| Vestel `RC5 1` (Telefunken, Finlux, Hitachi EU, JVC EU, Haier EU, Medion, Toshiba EU, Digihome, Techwood, Polaroid, Bush) | **41** is the dedicated YouTube key. **59** is "My Button 1"; its default function is YouTube, and the user can reprogram it. | 41: A (Harmony + Flipper + JP1). 59: A that the key exists; its meaning depends on the model. |
| Vestel `RC5 2` (JVC LT-32V55LFA family) | 59 (round 1, unchanged) | B |
| Hitachi `RC5 3` | 41 | A (upgraded) |
| Grundig `RC5 0` (Arcelik) | 40 | A only under the real-remote-capture rule; no second source exists |
| Haier (Google TV and older Haier, `NEC1 4,251` Haier numbering) | **149** (new) | A |
| Kogan (Haier-made RF9000/RU9210, `NEC1 4,251`) | **149** (new) | A |
| Kogan / Changhong / JVC-AU `NEC1 64,191` | 85 or 160 (round 1) | no new evidence |
| Thomson, TCL-made | RCA-38 15 / 226, by TCL family only. No Thomson capture. | C by family |
| Thomson, Vestel-made (TVLED40FHD) | RC5 1 / 41 | B |
| Sansui | not found | none |
| Changhong | 85 (`NEC1 64,191`, Harmony x5). Same family code as Kogan's Flipper capture. | B (A at family level) |
| Roku players `234,194` | 66 (round 1 high) | A |
| Roku TV `234,199` (TCL/Onn/Hisense/... Roku TVs) | **86**, upgraded from low | A |
| Fire TV Edition `2,125` | 93 (round 1). No new source. | unchanged |
| onn 4K / 4K Pro and Android TV operator boxes `NEC1 136,119` | **100**, upgraded | A |
| Fire TV Stick/Cube, Chromecast with Google TV, Google TV Streamer, Shield, Mi Box S, Apple TV | **No IR app keys known.** App buttons go over Bluetooth/RF; IR is only for TV power, volume and input. | B (Apple TV: A) |

---

### Xiaomi (Mi TV, Mi Box, Xiaomi TV Box)

**Result: no IR app key is known in any source (grade B). HOME is now high.**

Caveat: the JP1 MDZ-16-AB file lists receiver codes that no stock remote sends (digits, Settings, Mute, Power Off). So the box's IR keymap is larger than any capture. The Haier sweep showed that a TV with a Bluetooth-only remote can still accept IR app codes. A similar sweep of Xiaomi D=134 could therefore turn one up; none is documented.

- **Decoded the Flipper raw captures** with my own decoder. The IRP is `Xiaomi {36k,290,msb}<2,-2|2,-3|2,-4|2,-5>(1000u,-2,D:8,F:8,C:4,2,^30m)`. Each gap level is a quaternary digit, and the checksum is `C = D:4:4 ^ D:4 ^ F:4:4 ^ F:4`. **All 32 signals in the three files decode with a valid checksum**:
  - `TVs/Xiaomi/Xiaomi_TV.ir`: Open (power) 60/204, Home **134/13 (mislabelled: identical to its Ok)**, More 134/4, Ok 134/13, Up 5, Down 6, Left 11, Right 12, back 7, Vol+ 14, Vol- 15.
  - `Streaming_Devices/Xiaomi/Xiaomi_MiBox1.ir` and `MiBox2.ir`: Power 60/204, **Home 134/8**, menu (Hamberg/Op) 134/4, plus the same arrows, OK, back and volume.
  - Example conversion: MiBox1 Home raw `1069 517 | 643 1124 | 646 517 | 645 807 | 646 1124 | 646 517 | 645 517 | 645 1124 | 673 489 | 674 779 | 674 1096`. Gaps / 290 µs - 2 give the digits `2 0 1 2 0 0 2 0 1 2`. In bits that is `10 00 01 10 | 00 00 10 00 | 01 10`, so D=0x86=134, F=0x08, C=6, and 8^6^0^8 = 6.
- **Harmony**: 8 code sets on 27 Xiaomi-protocol devices: Mi TV 2 40"/49", L43M5-AI (Mi TV 4A), Mi Box/Mi Box 3/Pro/Mini, MDZ-05/06/09/16/19. The complete command lists are Power, Home, Menu, OK/Select, arrows, Return, Vol+/-, PageUp/Down, +/- and `Unknown1/2/3` (F=3, 17, 54). **There are no app keys.** Harmony keycode `0x2012002012` is the same quaternary string as the capture above.
- **JP1 `Media Players/Xiaomi MDZ-16-AB.rmdu`** (34 functions): Home `86 08`, Menu 134/4, Settings 134/164, Mute 134/161, Input 134/1, digits 134/193-202, FFwd 167, Rewind 168, F10/F11/F12 = 134/3, 17, 54 (Harmony's Unknown1-3), and **Power Off 134/234** (discrete, added as a medium row). There are no app keys.
- **Mi Box S** (MDZ-22-AB): Harmony uses a placeholder code set (`Saitek 11 Bit 0x000`, a single burst). Fire TV, Shield and Chromecast with Google TV get the same placeholder. *My inference, supported for Shield by NVIDIA's FAQ, is that Harmony uses this placeholder for devices its Hub drives over Bluetooth.*
- **Carrier**: IrpProtocols says 36 kHz. Harmony's Pronto (`0000 006D` = 38.0 kHz) and the Flipper captures are 38 kHz. The rows use 38029.
- Not verified from a primary page: whether the Bluetooth remotes of the international Mi TV 4/5/P1/A2 (XMRM-00A/010/19) send IR for app keys before pairing. mi.com and ghacks returned 403. No capture anywhere contains a Xiaomi app key.

### Vestel platform (Telefunken, JVC EU, Hitachi EU, Finlux, Bush, Medion, Toshiba EU, Digihome, Techwood, Polaroid, Haier EU, Panasonic A300)

**YouTube 41 vs 59: both are real keys, but they are different keys.**

Harmony `Philips RC5 13 Bit Toggle` keycodes use 13 bits laid out as `S2 T A4..A0 C5..C0`. For example `0x1069` = 1 0 00001 101001 = RC5 1/41, and `0x107B` = RC5 1/59. Here is how Harmony names each code on Vestel sets:

| Code | Names in Harmony (distinct models) |
|---|---|
| `0x1069` (41) | Youtube/YouTube **149**, TeletextStop 24 (older Medion/Tevion) |
| `0x107B` (59) | **MyButton1 203**, Display 82 (older), Youtube/YouTube **57** |
| `0x105A` (26) | **MyButton2 202**, FreeviewPlay/FreeViewplay 14 |
| `0x106E` (46) | **Internet 354**, WebBrowser 75, SmartTv 15 (and TeletextMix/Reveal on old Medion) |

Within one code set, the names co-occur like this (models):
- **112 models** have Youtube=41 *and* MyButton1=59 *and* MyButton2=26 (Digihome, Finlux, JVC LT-39C740, Salora). These remotes carry a dedicated YouTube key plus two programmable My Buttons.
- **37 models** use only 59 and label it YouTube: Medion MD 31034, Polaroid P50UP2038A, Finlux FIN48PREMBK, Hitachi 43HBT42, JVC LT-43C860, Techwood 50AO4USB. These remotes print "YouTube" on the My Button 1 key.
- The manual for the Vestel-made Sharp C40LE362EN (https://personalcare.manualsonline.com/manuals/mfg/sharp/c40le362en.html?p=9) says: "**8. My button / YouTube (\*)** ... This button's main function is to run YouTube link." It also says "press MY BUTTON 1 for five seconds when on a desired source or channel, until the 'MY BUTTON IS SET' message is displayed" and "if you perform first time installation, MY BUTTON 1 will return to its default function."
- JP1 agrees. `TVs using RC5 device code 1.rmdu` (built from Hitachi 48HBT62UK, Sharp RC1910 LC19-LC46, Vestel LCD TV and Bush TV) has `YouTube=41` **and** `MyButton=59` (hex 58 -> 41, 10 -> 59; also Netflix 60 -> 39, Internet 44 -> 46, Search/picture 94 -> 26). `TV_Hitachi_48HBT62UK` has `MyButton=59`.
- **Recommendation**: show **41** as YouTube on every Vestel RC5 1 code set. Offer 59 as "My Button 1 (YouTube by default)", labelled as a fallback, because the user may have reprogrammed it. Open question: no source shows whether sets whose remote lacks the 41 key still accept 41. The firmware key table looks shared (the network key map below is common), but that is inference.

**Internet / portal key 46 (new rows, SMART_HUB):** Harmony has it on 440 Vestel-platform models (Medion 180, Telefunken 138, Finlux 25, Hitachi 23, JVC 19, Polaroid 7, Techwood 6, Digihome 5, Salora 5, Teac 4, plus others). JP1 has `Internet=46` in the composite file and in Hitachi 48HBT62UK. Round 1 had only Telefunken 46 from one Flipper file (low), so that row is upgraded to high.

**Netflix 39 / YouTube 41** are upgraded to high for Finlux, Hitachi, Haier and JVC (RC5 1) and for Medion 41, using JP1 as a third source (the composite file: Netflix hex 60 -> 39, YouTube hex 58 -> 41).

**Hitachi `RC5 3`**: Harmony has a "HITACHITest" device (manufacturer "Harmony Beta") with Netflix `0x10E7` = RC5 3/39, Youtube `0x10E9` = 3/41 and FreeViewplay `0x10DA` = 3/26. That is independent of Flipper's Hitachi_43140 files, so YouTube 41 and Netflix 39 on RC5 3 are now high. FREEVIEW 3/26 is medium.

**Vestel network remote (port 56789, `<remote><key code='XXXX'/>`)**: key codes are 1000 + the RC5 command for every classic key I checked. That covers 25 keys, including Power 1012, Mute 1013, Vol 1016/1017, arrows 1019-1022, OK 1053, Menu 1048, Back 1010, Exit 1037, Source 1056, EPG 1047, Media 1057 and colours 1050-1055. **App keys do not follow this rule**: YouTube / MY_BUTTON_1 = 1062, Mainscreen / MY_BUTTON_2 = 1063, NETFLIX = 1064, WEB_BROWSER = 1065, Rakuten = 1073. The IR codes are 59, 26, 39 and 46. So the network codes cannot be used to derive IR app keys. They do confirm that "My Button 1" is the YouTube key.

**Anomalies (not added as rows):**
- Harmony Telefunken D40F280N4CW/D43F287N4CW use **RC5 address 17**. I verified this from the Pronto: InputNext decodes as bits `1 1 0 10001 111000`. Their Youtube is 17/59 and Guide 17/47, while their Internet is 1/46.
- JP1 `TV/1700_telefunken on Dream IR.rmdu` (a 49" Telefunken captured through a Dreambox) uses **RC5 address 0**, with `fav1 / youtube`=59, `Apps / Store`=46 and `fav2 / search`=26.
- Both point to remote-address variants on Vestel sets. Treat them as open questions.
- Rakuten 29, Google Play 44 and Prime 62: no new source beyond round 1. Prime 62 appears only in Medion's Harmony and Flipper entries.

### Grundig (RC5 0, Harmony "ThuleV1")

- Harmony Grundig: Netflix `0x102E` (0/46) on 72 models is the only app key. The same code is CEC on 221 older models and LiveShare on 77. No YouTube, and no app keys for Beko/Arcelik/Altus either.
- GitHub code search ("Grundig Youtube RC5", "Grundig Netflix Youtube Prime", "Beko Youtube Netflix", "Arcelik Youtube") turned up only copies of Flipper-IRDB's `Grundig_AndroidTV.ir`. A web search found nothing.
- **`Grundig_AndroidTV.ir` re-decoded** ("Grundig Android TV Remote", raw at 38 kHz) with my own RC5 decoder. YouTube 0/40, Netflix 0/46, PrimeVideo 0/47, Disney+ 0/58, Spotify 0/59, GooglePlay 0/45, Apps 0/15, Home 0/25. Toggle bits alternate across presses, which looks like a live capture. Power 12, Home 25, OK 53, Source 56, colours 55/54/50/52 and Netflix 46 all match Harmony's Grundig codes.
- So YouTube 40 is still **single-source**. It meets the round-2 "capture from a real remote with the key printed, fits the family" test for grade A, but that is a re-grade, not new evidence, so no round-2 row was written and round 1's rows stay as they are.

### Haier

- **Caveat:** PR #1191 is AI-assisted (its body ends "Generated with Claude Code"), and it is a command sweep, not a remote capture. So it never carries a grade on its own. **Sweep-only codes (Prime 188, Apps 90, Assistant 116) are graded C / low.** Netflix 102, YouTube 149 and Home 146 stay high only because Harmony names the same codes independently.
- **PR #1191** (https://github.com/Lucaslhm/Flipper-IRDB/pull/1191, file `TVs/Haier/Haier_H55S80FUX.ir`): Haier H55S80FUX Google TV (MediaTek, Google TV 14), NEC address 4. The PR text: "I swept every NEC command on address `0x04` with an IR transmitter and read the TV's IR receiver as each code landed (`adb shell getevent`) ... `Netflix` 0x66, `YouTube` 0x95, `Prime_video` 0xBC: launch their apps. `Assistant` 0x74 ... `Input` 0x0B". The file also has Home 0x92, All_apps 0x5A, Settings 0x55, Back 0x47, colours 0x76/77/78/7A, and Haier-specific keys 0x64/0x67/0x23/0x0D.
- Independent agreement from Harmony (`LG 32 Bit`/`Toshiba 32 Bit` keycodes, converted as in section 3):
  - `0x20DF6699`: bytes 20 DF 66 99, bit-reversed 04 FB 66 99, so NEC1 4,251 F=102. Named **Netflix** on Haier LE32N1620/LE32N1620W and Kogan KALED43RF9000SUA/RF9100SUA/58RU9210SUA/SUB.
  - `0x20DFA956`: 04 FB 95 6A, so F=149. Named **Youtube** on those 4 Kogan models.
  - `0x20DF49B6`: F=146. Named Home on 47 Haier + 4 Kogan.
  - The Kogan code set's Back (F=71), Red/Green/Yellow/Blue (118/119/120/122) and OK also equal the Haier sweep. So these Kogan models are Haier-made, and the YouTube 149 grade A rests on Haier (sweep) + Kogan (Harmony) for the same platform.
- Prime 188, Apps 90 and Assistant 116 come only from the sweep: **low**. Note that on old Haier sets 90 is InputVideo1 (Harmony x26).
- Round 1's warning stands: LG, Vizio and Hisense also use 4,251 with different numbers. Keep these keys brand-scoped (Haier, Kogan).

### Thomson

- TCL-made Thomson (RCA-38 15). Flipper `Thomson_40FS3003.ir` (remote RC3000E02) and `Thomson_UnknownModel1.ir` have no app keys.
- Harmony **SmartTv** `RCAV1 LF 24 Bit 0x015FEA` is RCA-38 15/234: the word is `~A ~C A C` = 0, 0x15, F, 0xEA. It appears on **73 Thomson** and 281 TCL models, which round 1's name regex missed. That gives the new Thomson SMART_HUB row (high, with the Flipper TCL "Smart"=234). **For the TCL owner: TCL SMART_HUB 234 should go from low to high (Harmony x281).**
- Thomson Netflix 239 and Home 238 are as in round 1.
- Thomson YouTube: no Thomson-specific capture. The TCL family value is RCA-38 15/226.
- The Vestel-made Thomson TVLED40FHD has RC5 1 Netflix 39 / YouTube 41 (Harmony x1, medium).

### Sansui, Changhong, Kogan

- **Sansui**: Harmony's Sansui TVs are legacy sets with no app keys. Flipper-IRDB has no Sansui TV folder. JP1 has only `Sansui SAN2701` (old). **Not found.**
- **Changhong**: nothing new. Its Harmony NEC1 64,191 Netflix 88 / YouTube 85 (5 models) is the same code as the Flipper capture `Kogan_KALED50XU9210STB.ir`, so the family is A even though Changhong itself has a single source.
- **Kogan**: new Haier-platform rows (above). The JP1 `Kogan KGNFHD42HVAA` (NEC1 4, old) has no app keys.

### Set-top boxes

#### onn. 4K / 4K Pro and other Android TV operator boxes: IR app keys exist (`NEC1 136,119`, Flipper `NEC 88`)

- Harmony `Toshiba 32 Bit 0x11EE....`: bytes 11 EE xx yy, reversed 88 77 ... The devices are ONN "4k Pro Streaming Device" (type 12), ONN 100026240 (the 2021 onn 4K box), Strong LEAP-S3+, MECOOL KM2 Plus, DUNE HD Box R 4K Plus, HOMATICS Box R 4K Plus, and SVICLOUD 9 MAX.
- Netflix `0x11EEC639` -> F=99 (6 models). Youtube `0x11EE26D9` -> F=100 (6 models). Home `0x11EEE21D` -> 71. Power `0x11EE847B` -> 33.
- `0x11EEE619` -> **103** is "Disney +" on onn but "Prime/PrimeVideo" on Dune HD/Homatics/Strong. `0x11EE16E9` -> **104** is "Paramoun(t+)" on onn, "Disney+" on Strong/SVICLOUD and "Rocket" on Dune HD. These are re-assignable app slots, like Fire TV's 162.
- Flipper `onn_4K_Pro.ir` (FCC ID OZ5C008) has YouTube 0x64, Disney+ 0x67, Paramount+ 0x68 and Home 0x47, which agree. Its Netflix entry is malformed.
- Upgrades: onn YouTube 100, Disney+ 103, Paramount+ 104 and Home 71 go from low to high. onn Netflix 99 is new (medium). New "Android" family rows are added.

#### Roku players (`234,194`): many app keys confirmed (JP1)
- JP1 `Digital STBs/Roku (official).rmdu` and `Media Players/Roku2023.rmdu` ("All available apps as of Oct 2023") give:
  - Netflix 75, YouTube 66, Prime 16, Hulu 77, HBO Now 78, HBO Max 19, Showtime 79, Spotify 81, Sling 39, Disney+ 17, AppleTV 22, Paramount+/CBS AA 106, ESPN 124, Google Play 65, Vudu 15 and a second Vudu 8.
  - Pandora 82, Starz 89, Roku Channel 105, Discovery+ 53, DirecTV Now 101, Crackle 127, Deezer 113, YuppTV 104, TED 83, PS Vue 87, Red Bull 80, Rdio 64, The CW 121, HappyKids 122, WWE 123, Walmart 31, ViX 54, NBA 96, Sling (2nd) 32, Channel Store 23.
- Upgraded to high: Disney+ 17, Apple TV 22, Paramount+ 106, ESPN 124, Max 19, Google Play 65 (Harmony's value was folded; JP1's is not), Vudu 15, Vudu 8 (Harmony folded 136 on ONN 9100X/Streambar), Showtime 79, Pandora 82 (Harmony x23 + JP1).
- New keys, medium: Starz, Roku Channel, Discovery+.

#### Roku TVs (`234,199`): YouTube 86 confirmed
- JP1 `TV/Roku TV Master File (complete).rmdu`. Its notes say "Added additional keys identified through Roku's Key Test sub-menu" and "this protocol only supports OBCs up to 127, after that they loop around". Partner apps:
  - Netflix 82, Pandora 87, VUDU 8, Amazon 75, DISH/Sling 6, Hulu 77, **YouTube 86**, HBO Now/Max 78, Showtime 79, Spotify 91, CBS News 80, Starz 95, DirecTV Now 108, YuppTV 101, EstrellaTV 103, Roku FreeTV 110, FuboTV 105, **PlutoTV 106**, **CBS AA/Paramount+ 107**, TuneIn 109, **ESPN+ 114**, Dazn 11, **Disney+ 12**, HBO Go LATAM 116, **Apple TV+ 119**, Discovery+ 53, Vix 54, **Peacock 56**.
  - Bracketed entries got "no response": Google Play 84, Rakuten 31, Walmart 47.
  - Also PowerOn 22, PowerOff 24, InputHDMI1-4 33-36.
- JP1 `TV/TCL_4-Series_43S423_THAA_ROKU TV - All Codes.rmdu` ("Learned signals from the remote that came with the TCL 4-Series 43S423") has YouTube 86 (and 214 = 86+128, a repeat frame), Netflix 82, Hulu 77, Sling 6, ESPN 242 (=114+128), Pluto 234 (=106+128), CBS All Access 107/235, HBO Now 206 (=78+128) and Showtime 207 (=79+128).
- YouTube 86 goes from low to **high** (Flipper TCL_Roku_TV + Onn_Roku_TV + JP1). That affects every Roku TV brand (TCL, Hisense, Sharp, Insignia, Hitachi, JVC, RCA, Sanyo, Onn, Element, Philips). ESPN 114, Apple TV 119, Disney+ 12 and Sling 6 go to high. Max, Paramount+, Pluto, Peacock, Showtime and Spotify are new (medium). Power and HDMI 1-3 go to high, and HDMI_4 36 is new.

#### Fire TV Edition TVs (`NEC1 2,125`)
- **Hulu = 163**, from Harmony `0x40BEC53A` (02 7D A3 5C) on B08P3QB66R/K24NE5, JP1 `TV/Pioneer ... PN43951-22U.rmdu` (signals learned from remote **CP-RC1NA-22**, "Blue ... hulu" hex 3A -> 163), and JP1 `TV/Amazon Fire TV Edition TV.rmdu` Hulu 3A -> 163. **This conflicts with Flipper FireTV_Omni's 165** (round 1). I fetched that file. Besides remote keys it lists service codes no remote has: Reboot `ca 35`, Factory_reset `c9 36`, Resolution `ce 31`, Networking `cf 30`, Magnifier, Voice_view, Bluetooth. So it is at least partly compiled, not a clean capture. The TV may accept both 163 and 165; that is unverified.
- On 2017-18 Fire TV Editions, 163 was "PlaystationVue" (Harmony x27: Insignia, Toshiba, JVC Fire TV). The slot was re-branded, just as 162 went from HBO/Max to Disney+.
- The Pioneer capture also gives Netflix 95, Prime **161**, Disney+ 162, Voice/Alexa 160 and Home 159. Harmony "Pioneer Fire TV" has Prime 94 (older remote). So Prime 161 vs 94 depends on the remote generation: 94 on Westinghouse, Element and older Pioneer.
- AmazonMusic `0x40BEDC23` -> F=59 on 29 Westinghouse/Element/Amazon Fire TV models. On non-Fire Element/Seiki sets 59 is AccuWeather and 94 is ToonGoggles, so scope these by brand. New key name AMAZON_MUSIC.

#### Negative results (no IR app keys)
- **Fire TV Stick / Stick 4K Max / Cube / Fire TV box**:
  - Harmony code set `c10dcd00eaf376c7` covers "Fire TV", "Fire TV Cube", "Fire TV Stick" and "Fire TV Stick 4K Max". It contains only a placeholder (`Saitek 11 Bit 0x000`, Pronto `0000 006D 0001 0000 0047 010E`, one burst) for Home and Power. Harmony uses this placeholder for devices its Hub drives over Bluetooth.
  - Flipper `Streaming_Devices/Amazon/FireTV_Stick_4K_Max.ir` contains only POWER/VOL+/VOL- (`NEC 03/1D, 03/11, 03/15`) and MUTE (`NECext 00 7F / 4E B1`). Those are TV/soundbar codes the remote emits in its IR mode. Harmony's placeholder = Bluetooth reading is my inference.
  - Amazon developer docs (https://developer.amazon.com/docs/fire-tv/remote-input.html): "All controllers must be paired with the device to be used", and app buttons "can't be mapped to events in third-party apps".
  - **Grade B.**
- **NVIDIA SHIELD TV / Pro (2015-2019)**:
  - Harmony "SHIELD TV" and "SHIELD TV PRO" share placeholder code set `a3a03eb697ecf1df` with "Chromecast With Google Tv".
  - NVIDIA FAQ (https://www.nvidia.com/en-au/shield/support/shield-tv/): "Newer models of the Logitech Harmony remotes that use the Harmony Hub can control SHIELD TV via Bluetooth. Also you can use USB IR receivers."
  - The Harmony "NVIDIA SHIELD" IR set NEC1 128,126 (Power toggle 6, PowerOn 69, PowerOff 65, Home 9) is for USB IR receivers. JP1 `IReTV nVidia Shield.rmdu` was "Learned from Inteset 422-3 remote with code 04918 - for IReTV / nVidia Shield" (Home 6F -> 9). It has no app keys.
  - **Grade B.**
- **Chromecast with Google TV / Google TV Streamer**:
  - Harmony uses the placeholder (above).
  - Google support (https://support.google.com/chromecast/answer/12934376): "If the remote can navigate around the TV but can't turn the TV on and off or control the volume, then it's probably an IR issue". From https://support.google.com/chromecast/answer/10094150: "You must point your remote at the device for the volume buttons to work."
  - So IR is used for TV power, volume and input only. **Grade B.**
- **Mi Box S**: Harmony placeholder code set `c21ab426e2ac1bae` (inference as above). Older Mi Box / Mi Box 3 / MDZ-16-AB have Xiaomi-protocol IR with no app keys (above). **Grade B.**
- **Apple TV**: no app keys in any source. That covers JP1 `Apple TV 4K Media Player.rmdu` (A1842 Siri Remote, Apple protocol, 13 functions: arrows, Select, Menu, Play, system keys), Flipper `Apple_TV_4K_Gen2.ir` (Power_off/Power_on `E5 87`/2A,2C; TV `E5 87`/40; nav and Play `EE 87`) and Harmony. The "TV" key opens the Home/TV app, not a streaming service. **Grade A.**

## 9. Contradictions with round 1, and corrections the TSV cannot express

A TSV row can add or upgrade a code but cannot delete one. These round-1 rows should be **dropped or restricted** by
hand:

| Round-1 row | Problem | Action |
|---|---|---|
| Samsung YOUTUBE "no IR code in any source" (section 3 quick picks) | NECx2 7,7,250 is YouTube (section 4) | replace with 250 |
| LG LIVE_TV `NEC1 4,251,177` (medium) | LG firmware: `IR_KEY_STOP`; Flipper calls 177 "Stop" in 11 LG files. Harmony duplicated Stop under a LiveTv label | drop. The TV/live key is F=15 (`IR_KEY_TV`, round-2 row) and 158 is "Live Menu" |
| LG HOME `NEC1 4,251,67` (high) | on webOS it is `IR_KEY_MENU` -> Settings. It was Home only on 2011-2013 NetCast remotes | prefer 124 for webOS-era sets |
| TCL APPS `RCA-38 15,236` (low) | 236 is Menu/Options (Harmony 552 models, a TCL remote capture, TCL firmware `KEY_MENU`) | drop. The new candidate 127 ("apps" in one capture; Flipper calls it "Tv services", Harmony "TCLHome") is held as B. TCL has three generation-specific Apps codes: 214, 127, 159 |
| TCL ASSISTANT `RCA-38 15,92` (low, Flipper) | TCL's firmware names 92 `KEY_RC_RF_UNCONNECT`: the voice remote sends it over IR when unpaired, and on the TV it most likely opens the remote-pairing prompt, not Google Assistant | relabel as "pair remote" or drop |
| LG LIVE_TV: round-2 F=15 | the code is certain (`IR_KEY_TV` -> InputTV, Flipper x6 "TV"), but calling the TV key "Live TV" is an interpretation | written as B and held. Ship it only if the project accepts the label |
| Hisense YOUTUBE `NEC1 0,191,90` (low) | 90 is Stop (Harmony 339 models, a Tasmota capture, Flipper EN3Y39H) | drop |
| Philips TUBI `RC6 0,180` (low) | 180 is Search on EU TP Vision remotes (TPV firmware table, 65OLED803 list) | US remotes only |
| Sharp YOUTUBE `NEC1 0,127,5` | Subtitle/DVD on newer UMC remotes | only the 2014-15 CHE/CFF models |
| Amazon Fire TV Edition HULU `NEC1 2,125,165` (low) | Harmony, a JP1 learned Pioneer CP-RC1NA-22 remote and a JP1 Fire TV file all give **163**. The Flipper Omni file behind 165 is partly compiled (service codes no remote has) | merge now picks 163. The TV may accept both; unverified |
| Fire TV PRIME 161 vs 94 | remote generation: 94 on older Element/Westinghouse/Pioneer remotes | keep both, by brand |
| Vizio PEACOCK 81 / TUBI 90 / PLUTO 96 / MAX 97 / WATCHFREE 247 / CRACKLE 248 / HULU 249 | re-used codes: on pre-SmartCast Vizio sets they are AV input, Component input, PIP keys and XRT500 keyboard keys | show only on 2016+ (SmartCast) Vizio code sets |
| LG region-gated app keys 62, 74, 85, 93, 106, 107, 108, 110 | pre-webOS LG sets use the same codes for Keylock, Auto, Freeze, ZoomOut, WinPosition, TwinPicture, SoundSelect, PSM | show only on webOS-era LG code sets |
| Samsung DISNEY_PLUS 223 | "Standard picture mode" on older Samsung sets (Harmony 320 models) | already gated in practice by Netflix/Prime presence |
| Vestel YouTube 59 | "My Button 1": YouTube by default, but user-reprogrammable. 41 is the dedicated YouTube key | prefer 41 |

Grade changes without new evidence were not written: the four Grundig `RC5 0` keys meet the capture rule for A, but
round 1 already had them.

## 10. Notes for the data engineer

- **New key names:** 56 rows use key ids that merge.py's `TSV_KEYS` does not have (list in section 2). They are
  dropped silently until ids are added. The most useful: IHEARTRADIO, CRACKLE, XUMO and WATCHFREE (Vizio, grade A),
  LG_CHANNELS and MOVIES (LG, grade A), GLOBOPLAY (Samsung, LG, TCL), STAN (LG, Hisense), TCL_CHANNEL (TCL, A).
- **New addresses:** merge only attaches a key when protocol + D + S match a code set's family. These rows sit on
  addresses a brand's code sets may not use, so they need explicit placement:
  - Sony `Sony20 31/64` (Prime Video F=4, Disney+ F=5).
  - Hisense `NEC1 0,186` (Binge, VIDAA, NBA, Kids).
  - Skyworth/Metz `NECx2 14,14`, onn `NEC1 136,119`, Haier `NEC1 4,251`. Haier uses Haier numbering on LG's
    address, so key strictly by brand.
- **Rows written one grade lower on purpose:**
  - Roku player VUDU `234,194,8` is grade A but written `medium`, so that merge.py keeps F=15. Equal-confidence rows
    with different F cancel each other, and both codes open Vudu.
  - Roku player MAX `234,194,19` (JP1: "HBO Max") is written `medium`, so that round-1 F=78 (high) stays.
- **flipper_files:** counts only files in Flipper-IRDB's `TVs/` and `Streaming_Devices/` folders at commit 677dcea,
  as in round 1. Captures from other repositories and from Flipper's `Universal_TV_Remotes/` are cited in
  `flipper_example` but counted as 0, so they do not trip the "bundled source" rule.
- **Duplicates:** the TSV has one row per brand + key + code. Where two research threads produced the same code, the
  stronger row was kept.
- **Dry run:** section 2. Loading `app-keys.tsv` + `app-keys-round2.tsv` together causes no new cancellations and
  loses nothing. It adds 82 shipped entries and changes one (Amazon Hulu 165 -> 163).
- **Hazards:**
  - Never send a Vizio-only code to an LG TV. Vizio 238/249/132/133 are LG factory codes (USB check, tilt, fixed
    volume presets).
  - On old sets: Samsung 250 is an input key, and Haier 90 is InputVideo1.
  - LG F=250-255 are service/factory codes; never emit them for LG.

## 11. Open questions (cheapest test first)

1. **Samsung 250 from the phone:** send `NECx2 7,7,250` to any 2019+ Samsung TV and see whether YouTube opens. A
   capture of the printed YouTube key on BN59-01483C (2025 remote with numeric keypad) would show whether the remote sends the same
   code.
2. LG 2026 (MR26GA/GC) YouTube key: capture an unpaired MR26 with an IR receiver, or extract the webOS 11 IR table the
   way the LG gist was made.
3. Samsung Global Caché "APP 3" 192 and "APP 4" 193, and JP1's unknown app launchers 60, 64, 81, 218, 219 and 221:
   which apps? Try them on a TV set to a region where those apps exist.
4. Samsung voice key: Bixby 160 (JP1 S90D/QN75Q70) vs round-1 ASSISTANT 253 (smart-remote mic captures). These may be
   different keys.
5. Sony partner-app slots `Sony20 31/64 F=0..19`: only Prime (4) and Disney+ (5) are proven. Crunchyroll / BRAVIA
   CORE keys on 2022+ remotes are unmapped.
6. Toshiba VIDAA (CT-95068/CT-95079 remotes) probably uses Hisense's `0,191`/`0,186` codes. This is unverified, and
   no Hisense row was attached to Toshiba.
7. Vestel sets whose remote has only the My Button 1 YouTube key: do they also accept 41? (Likely; unverified.)
8. Whether paired Bluetooth remotes (Sony RMF-TX800/900, Philips with a Disney+ key, Xiaomi XMRM) emit any IR for app
   keys. It does not matter for the phone, which only needs the TV-side code.
9. Fire TV Edition YouTube 93 and Prime 161 still have one source each for the newest remotes.
