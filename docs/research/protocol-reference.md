# IR protocol reference for Infra encoders

Status: COMPLETE (2026-12-19). Golden test vectors are in `golden-vectors.md` / `golden-vectors.json` (section 7).

Sources read (as text):
- `IrpProtocols.xml` from bengtmartensson/IrpTransmogrifier, file version `2026-08-15` (commit c945e76). Local copy: `docs/research/IrpProtocols.xml`. URL: https://github.com/bengtmartensson/IrpTransmogrifier/blob/master/src/main/resources/IrpProtocols.xml
- Flipper Zero firmware infrared encoders/decoders, branch `dev` at commit 17eb22c (2026-12-16): https://github.com/flipperdevices/flipperzero-firmware/tree/dev/lib/infrared/encoder_decoder
- probonopd/irdb tarball at commit a3e3400: https://github.com/probonopd/irdb (CSV columns `functionname,protocol,device,subdevice,function`)
- Lucaslhm/Flipper-IRDB tarball at commit 677dcea (used for cross-checks)
- IRremoteESP8266 `src/IRremoteESP8266.h` (enum `decode_type_t`), Arduino-IRremote `src/IRProtocol.h` (enum `decode_type_t`)

## 1. Licence of IrpProtocols.xml

The file header says, verbatim:

```
Copying and distribution of this file, with or without modification,
are permitted in any medium without royalty provided the copyright
notice and this notice are preserved.  This file is offered as-is,
without any warranty.
```

That is the FSF "GNU All-Permissive License". We may ship it, or data derived from it, inside the app as long as the notice is preserved (put it in the app's open-source notices screen). The rest of IrpTransmogrifier is GPL-3.0, but we only use this data file and do not link its code.

## 2. IRP notation, the parts we need

IRP ("IR Protocol" notation, by John Fine, maintained in IrpTransmogrifier) describes a protocol as:

```
{general spec} <bit spec> (bitspec-irstream) {definitions} [parameter specs]
```

### 2.1 General spec `{38.4k,564,msb,33%}`
- `38.4k`: carrier frequency in kHz. `0k` means unmodulated (cannot be sent by Android `ConsumerIrManager`, which always modulates). (Per the IRP notation documentation, an omitted carrier defaults to 38k; not re-verified here, and every protocol in section 3 states its carrier.)
- `564`: the time unit in microseconds. Plain numbers in durations are multiples of this unit. (An omitted unit means 1 µs per the IRP documentation; e.g. `Solidtek16` writes all durations in µs.)
- `msb` / `lsb`: bit order inside each bitfield. Default is `lsb` (least significant bit sent first).
- `33%`: duty cycle (informational; Android has no duty-cycle parameter).
- Order of items inside `{}` does not matter (`{36k,msb,889}` is fine; Dyson writes `{780,38k}`).

### 2.2 Durations
- `16` = 16 units of mark (carrier on). `-8` = 8 units of space (carrier off). A leading minus always means a gap.
- Suffixes: `u` microseconds, `m` milliseconds, `p` carrier periods (e.g. Nokia `{36k,1p}` uses periods as the unit). So `4500u`, `-13.8m`, `16p`.
- `^108m` is an **extent**: a gap long enough that the time from the start of the enclosing frame (or from the previous extent) up to the end of this gap equals 108 ms. NEC frames therefore repeat on a fixed 108 ms period no matter how many 1-bits they contain.

### 2.3 Bit spec `<1,-1|1,-3>`
Lists the waveform for each symbol value, separated by `|`. With two entries, each symbol is 1 bit: here bit 0 = mark 1 unit + space 1 unit, bit 1 = mark 1 unit + space 3 units (pulse-distance coding).
- Pulse-width (Sony): `<1,-1|2,-1>`: 0 = 600 mark 600 space, 1 = 1200 mark 600 space.
- Bi-phase / Manchester (RC5): `<1,-1|-1,1>` (bit 0 = mark then space, bit 1 = space then mark). Consecutive equal half-symbols merge into one longer duration when you render, and a leading gap at the very start of a signal is dropped.
- RC6 uses `<-1,1|1,-1>` (the opposite phase convention to RC5).
- Four entries mean 2 bits per symbol (Nokia `<6,-10|6,-16|6,-22|6,-28>`); sixteen entries mean 4 bits per symbol (XMP).
- A bit spec can be overridden locally: RC6's `<-2,2|2,-2>(T:1)` sends the toggle bit with double-length halves.

### 2.4 Bitfields
- `D:8` = the 8 low bits of D, sent in the protocol's bit order (lsb first by default).
- `~F:8` = the 8 low bits of the bitwise complement of F.
- `F:4:4` = 4 bits of F starting at bit 4, i.e. `(F >> 4) & 0xF`. `~F:1:6` = complement of bit 6 of F.
- `F:-6` = 6 bits in the reverse of the default order (Dish_Network uses this).
- Constants are allowed: `1:1` (one bit of value 1), `6:3`, `2:8,32:8` (the Panasonic vendor bytes), `0xE60396FFFFF:44`.
- `#x` = popcount (number of set bits), used for parity (Apple, Lumagen).
- `x::4` = x shifted right by 4 (used in checksum definitions, e.g. `C=chksum::4 ^ chksum`).

### 2.5 Repetition
- `( ... )` once.
- `( ... )*` zero or more times: the part sent repeatedly while the key is held (NEC1's ditto frame `(16,-4,1,^108m)*`).
- `( ... )+` at least once, then repeated while held. `( ... )3` exactly 3 times, `( ... )2+` at least twice.
- Practical rule for one short key press: send the intro part once plus the repeat part once if the repeat is `+`, zero times if `*`. Real senders usually add repeats anyway: Flipper's minimum `repeat_count` is 1 for NEC/Samsung32/RC5/RC6/Kaseikyo, 2 for Pioneer and 3 for SIRC, and Harmony's `pressMinRepeats` is usually 1 or 3. TVs accept both.
- `NEC1` (intro + ditto repeats) vs `NEC2` (the whole frame repeats): same first frame, different hold behaviour.

### 2.6 Toggles, variables, definitions, parameter specs
- `T` in RC5/RC6/Thomson is a toggle bit that must flip on every new key press but stay constant while a key is held. IRP writes it as `((...)*,T=1-T)` with `T@:0..1=0` in the parameter specs (`@` marks a persistent "memory" variable that survives between invocations). The app must keep one toggle state per protocol/device and flip it on each new press.
- `{C = -(D + F:4 + F:4:4)}` (G.I.Cable) or `{X=((M^N)::4)^(M^N), chksum=D^S^F^(E*16), C=chksum::4 ^ chksum}` (Kaseikyo): definitions computed before rendering, usually checksums.
- `[D:0..255,S:0..255=255-D,F:0..255]`: parameter names, legal ranges and defaults. `S=255-D` means "if no subdevice is given, S is the complement of D" (that is what makes NEC1 with `subdevice=-1` in irdb a standard NEC frame).

### 2.7 Worked example 1: NEC1, D=4, S=-1 (so S=251), F=8 (LG TV power)

```
{38.4k,564}<1,-1|1,-3>(16,-8,D:8,S:8,F:8,~F:8,1,^108m,(16,-4,1,^108m)*)
```

Bits on air (lsb first): D=0x04 -> 0,0,1,0,0,0,0,0; S=0xFB -> 1,1,0,1,1,1,1,1; F=0x08 -> 0,0,0,1,0,0,0,0; ~F=0xF7 -> 1,1,1,0,1,1,1,1.

Rendered microseconds (unit 564):
- Lead-in: +9024 -4512
- 32 data bits: each 0 is +564 -564, each 1 is +564 -1692 (16 ones, 16 zeros)
- Stop: +564
- Extent: the frame so far lasts 9024+4512+16*2256+16*1128+564 = 68244 µs, so the final gap is 108000-68244 = **-39756**.
- Each held-key ditto: +9024 -2256 +564 -96156 (since 9024+2256+564 = 11844 and 108000-11844 = 96156).

Every standard NEC frame (S=~D and fourth byte ~F) has exactly 16 ones, so its pre-gap length is always 68244 µs at a 564 unit.

### 2.8 Worked example 2: RC5, D=0, F=12 (Philips standby), T=0

```
{36k,msb,889}<1,-1|-1,1>((1,~F:1:6,T:1,D:5,F:6,^114m)*,T=1-T)
```

Bits (msb first): 1, ~bit6(F)=1, T=0, D=00000, F=001100 -> `1 1 0 00000 001100`. Bi-phase with 889 µs halves (bit 1 = -889,+889; bit 0 = +889,-889): drop the leading gap, merge adjacent same-level halves, then pad the frame to 114 ms. The next separate key press uses T=1.

### 2.9 Worked example 3: Sony12, D=1, F=21 (Sony TV power)

```
{40k,600}<1,-1|2,-1>(4,-1,F:7,D:5,^45m)*
```

+2400 -600, then F=21 lsb first (1,0,1,0,1,0,0), then D=1 (1,0,0,0,0); each 1 = +1200 -600, each 0 = +600 -600; pad to 45 ms. `*` with no intro means the frame itself repeats; Sony devices normally need the frame **at least 3 times** (Flipper's SIRC `repeat_count` minimum is 3; IRremoteESP8266's `kSonyMinRepeat` is 2 repeats after the first).

## 3. Protocol definitions for the encoders (verbatim IRP and carrier)

Generated by a script from the local `IrpProtocols.xml`; the last column is how often the name occurs in irdb (section 6). `|` inside IRP is escaped as `\|` for Markdown.

| IRP name | aliases | carrier | IRP (verbatim from IrpProtocols.xml) | irdb files / rows |
|---|---|---|---|---|
| NEC | - | 38.4k | `{38.4k,564}<1,-1\|1,-3>(16,-8,D:8,S:8,F:8,~F:8,1,^108m) [D:0..255,S:0..255=255-D,F:0..255]` | 743 / 22483 |
| NEC1 | - | 38.4k | `{38.4k,564}<1,-1\|1,-3>(16,-8,D:8,S:8,F:8,~F:8,1,^108m,(16,-4,1,^108m)*) [D:0..255,S:0..255=255-D,F:0..255]` | 524 / 22332 |
| NEC2 | - | 38.4k | `{38.4k,564}<1,-1\|1,-3>(16,-8,D:8,S:8,F:8,~F:8,1,^108m)* [D:0..255,S:0..255=255-D,F:0..255]` | 277 / 10120 |
| NEC1-f16 | - | 38.4k | `{38.4k,564}<1,-1\|1,-3>(16,-8,D:8,S:8,F:8,E:8,1,^108m,(16,-4,1,^108m)*) [D:0..255,S:0..255=255-D,F:0..255,E:0..255=255-F]` | 30 / 480 |
| NEC2-f16 | - | 38.4k | `{38.4k,564}<1,-1\|1,-3>(16,-8,D:8,S:8,F:8,E:8,1,^108m)* [D:0..255,S:0..255=255-D,F:0..255,E:0..255=255-F]` | 4 / 180 |
| NECx1 | - | 38.4k | `{38.4k,564}<1,-1\|1,-3>(8,-8,D:8,S:8,F:8,~F:8,1,^108m,(8,-8,~D:1,1,^108m)*) [D:0..255,S:0..255=255-D,F:0..255]` | 48 / 1279 |
| NECx2 | - | 38.4k | `{38.4k,564}<1,-1\|1,-3>(8,-8,D:8,S:8,F:8,~F:8,1,^108m)* [D:0..255,S:0..255=255-D,F:0..255]` | 48 / 1788 |
| NECx1-f16 | Samsung32 | 38.4k | `{38.4k,564}<1,-1\|1,-3>(8,-8,D:8,S:8,F:8,E:8,1,^108m,(8,-8,~D:1,1,^108m)*) [D:0..255,S:0..255=255-D,F:0..255,E:0..255=255-F]` | - |
| NECx2-f16 | - | 38.4k | `{38.4k,564}<1,-1\|1,-3>(8,-8,D:8,S:8,F:8,E:8,1,^108m)* [D:0..255,S:0..255=255-D,F:0..255,E:0..255=255-F]` | - |
| NEC1-rnc | - | 38.4k | `{38.4k,564}<1,-1\|1,-3>(16,-8,D:8,S:8,F:8,~F:4:4,~F:4,1,^108m,(16,-4,1,^108m)*) [D:0..255,S:0..255=255-D,F:0..255]` | 1 / 3 |
| NEC1-Yamaha | - | 38.4k | `{38.4k,564}<1,-1\|1,-3>(16,-8,D:8,S:8,F:8,E0:1,~F:6:1,E7:1,1,^108m,(16,-4,1,^108m)*) {E0=(~Y:1:1)^(F:1),E7=(~Y:1)^(F:1:7)}[D:0..255,S:0..255=255-D,F:0..255,Y:1..3]` | - |
| 48-NEC1 | - | 38.4k | `{38.4k,564}<1,-1\|1,-3>(16,-8,D:8,S:8,F:8,~F:8,E:8,~E:8,1,^108m,(16,-4,1,^108m)*)[D:0..255,S:0..255=255-D,F:0..255,E:0..255]` | 1 / 54 |
| 48-NEC2 | - | 38.4k | `{38.4k,564}<1,-1\|1,-3>(16,-8,D:8,S:8,F:8,~F:8,E:8,~E:8,1,^108m)*[D:0..255,S:0..255=255-D,F:0..255,E:0..255]` | 1 / 58 |
| Samsung20 | - | 38.4k | `{38.4k,564}<1,-1\|1,-3>(8,-8,D:6,S:6,F:8,1,^100m)*[D:0..63,S:0..63,F:0..255]` | 2 / 22 |
| Samsung36 | - | 37.9k | `{37.9k,560,33%}<1,-1\|1,-3>(4500u,-4500u,D:8,S:8,1,-9,E:4,F:8,~F:8,1,^108m)*[D:0..255,S:0..255,F:0..255,E:0..15]` | 1 / 39 |
| Apple | - | 38.4k | `{38.4k,564}<1,-1\|1,-3>(16,-8,D:8,S:8,C:1,F:7,PairID:8,1,^108m,(16,-4,1,^108m)*){C=1-(#D+#S+#F+#PairID)%2,S=135}[D:0..255=238,F:0..127,PairID:0..255]` | 6 / 89 |
| Roku | - | 38.0k | `{38.0k,564}<1,-1\|1,-3>(16,-8,D:8,S:8,F:7,0:1,~F:7,1:1,1,^108m, (16,-8,D:8,S:8,F:7,1:1,~F:7,0:1,1,^108m)*)[D:0..255,S:0..255=255-D,F:0..127]` | - |
| Tivo | - | 38.4k | `{38.4k,564}<1,-1\|1,-3>(16,-8,D:8,S:8,F:8,U:4,~F:4:4,1,-78,(16,-4,1,-173)*) [D:133..133=133,S:48..48=48,F:0..255,U:0..15]` | - |
| Dgtec | - | 38k | `{38k,560}<1,-1\|1,-3>(16,-8,D:8,F:8,~F:8,1,^108m,(16,-4,1,^108m)*) [D:0..255,F:0..255]` | 2 / 263 |
| RC5 | - | 36k | `{36k,msb,889}<1,-1\|-1,1>((1,~F:1:6,T:1,D:5,F:6,^114m)*,T=1-T)[D:0..31,F:0..127,T@:0..1=0]` | 426 / 12483 |
| RC5x | - | 36k | `{36k,msb,889}<1,-1\|-1,1>((1,~S:1:6,T:1,D:5,-4,S:6,F:6,^114m)*,T=1-T) [D:0..31,S:0..127,F:0..63,T@:0..1=0]` | - |
| RC5-7F | - | 36k | `{36k,msb,889}<1,-1\|-1,1>((1, ~D:1:5,T:1,D:5,F:7,^114m)*,T=1-T) [D:0..63,F:0..127,T@:0..1=0]` | 4 / 139 |
| StreamZap | - | 36k | `{36k,msb,889}<1,-1\|-1,1>(1,~F:1:6,T:1,D:6,F:6,^114m)*[D:0..63,F:0..127,T@:0..1=0]` | 2 / 101 |
| RC6 | - | 36k | `{36k,444,msb}<-1,1\|1,-1>((6,-2,1:1,0:3,<-2,2\|2,-2>(T:1),D:8,F:8,^107m)*,T=1-T) [D:0..255,F:0..255,T@:0..1=0]` | 47 / 2088 |
| RC6-6-20 | - | 36k | `{36k,444,msb}<-1,1\|1,-1>((6,-2,1:1,6:3,<-2,2\|2,-2>(T:1),D:8,S:4,F:8,-100m)*,T=1-T)[D:0..255,S:0..15,F:0..255,T@:0..1=0]` | 4 / 112 |
| Replay | RC6-6-24, RC6A | 36k | `{36k,444,msb}<-1,1\|1,-1>(6,-2,1:1,6:3,<-2,2\|2,-2>(T:1),D:8,S:8,F:8,-100m/*???*/)*[D:0..255,S:0..255,F:0..255,T@:0..1=0]` | 3 / 131 |
| MCE | RC6-6-32 | 36k | `{36k,444,msb}<-1,1\|1,-1>((6,-2,1:1,6:3,-2,2,OEM1:8,S:8,T:1,D:7,F:8,^107m)*,T=1-T) {OEM1=128}[D:0..127,S:0..255,F:0..255,T@:0..1=0]` | 53 / 2159 |
| RC6-M-16 | - | 36k | `{36k,444,msb}<-1,1\|1,-1>((6,-2,1:1,M:3,<-2,2\|2,-2>(T:1),D:8,F:8,^107m)*,T=1-T) [D:0..255,F:0..255,M:0..7,T@:0..1=0]` | - |
| RC6-M-24 | - | 36k | `{36k,444,msb}<-1,1\|1,-1>((6,-2,1:1,M:3,<-2,2\|2,-2>(T:1),D:8,S:8,F:8,^105m)*,T=1-T)[D:0..255,S:0..255,F:0..255,M:0..7,T@:0..1=0]` | - |
| RC6-M-32 | - | 36k | `{36k,444,msb}<-1,1\|1,-1>((6,-2,1:1,M:3,<-2,2\|2,-2>(T:1),OEM1:8,OEM2:8,D:8,F:8,^107m)*,T=1-T)[OEM1:0..255,OEM2:0..255,D:0..255,F:0..255,M:0..7,T@:0..1=0]` | - |
| Sony8 | - | 40k | `{40k,600}<1,-1\|2,-1>(4,-1,F:8,^45m)[F:0..255]` | - |
| Sony12 | - | 40k | `{40k,600}<1,-1\|2,-1>(4,-1,F:7,D:5,^45m)*[D:0..31,F:0..127]` | 134 / 3555 |
| Sony15 | - | 40k | `{40k,600}<1,-1\|2,-1>(4,-1,F:7,D:8,^45m)*[D:0..255,F:0..127]` | 61 / 1574 |
| Sony20 | - | 40k | `{40k,600}<1,-1\|2,-1>(4,-1,F:7,D:5,S:8,^45m)*[D:0..31,S:0..255,F:0..127]` | 56 / 1604 |
| Kaseikyo | - | 37k | `{37k,432}<1,-1\|1,-3>(8,-4,M:8,N:8,X:4,D:4,S:8,F:8,E:4,C:4,1,-173)* {X=((M^N)::4)^(M^N), chksum=D^S^F^(E*16), C=chksum::4 ^ chksum}[D:0..15,S:0..255,F:0..255,E:0..15,M:0..255,N:0..255]` | - |
| Kaseikyo56 | - | 37k | `{37k,432}<1,-1\|1,-3>(8,-4,M:8,N:8,H:4,D:4,S:8,E:8,F:8,G:8,1,-173)* {H=((M^N)::4)^(M^N), chksum=S^G^F^(E*16)^D, C=chksum::4 ^ chksum}[D:0..15,S:0..255,F:0..255,G:0..255,M:0..255,N:0..255,E:0..255]` | - |
| Panasonic | - | 37k | `{37k,432}<1,-1\|1,-3>(8,-4,2:8,32:8,D:8,S:8,F:8,(D^S^F):8,1,-173)* [D:0..255,S:0..255,F:0..255]` | 67 / 1850 |
| Panasonic2 | - | 37k | `{37k,432}<1,-1\|1,-3>(8,-4,2:8,32:8,D:8,S:8,X:8,F:8,(D^S^X^F):8,1,-173)* [D:0..255,S:0..255,F:0..255,X:0..255]` | 3 / 54 |
| Panasonic_Old | - | 57.6k | `{57.6k,833}<1,-1\|1,-3>(4,-4,D:5,F:6,~D:5,~F:6,1,-44m)* [D:0..31,F:0..63]` | 27 / 565 |
| JVC | - | 37.9k | `{37.9k,527,33%}<1,-1\|1,-3>(16,-8,D:8,F:8,1,^59.08m,(D:8,F:8,1,^46.42m)*) [D:0..255,F:0..255]` | 111 / 3906 |
| JVC{2} | - | 37.9k | `{37.9k,527,33%}<1,-1\|1,-3>(D:8,F:8,1,^46.42m)* [D:0..255,F:0..255]` | 12 / 426 |
| JVC_squashed | - | 37.9k | `{37.9k,527,33%}<1,-1\|1,-3>(16,-8,(D:8,F:8,1,^46.42m)*) [D:0..255,F:0..255]` | - |
| JVC-48 | - | 37k | `{37k,432}<1,-1\|1,-3>(8,-4,3:8,1:8,D:8,S:8,F:8,(D^S^F):8,1,-173)* [D:0..255,S:0..255,F:0..255]` | 5 / 99 |
| JVC-56 | - | 37k | `{37k,432}<1,-1\|1,-3>(8,-4,3:8,1:8,D:8,S:8,X:8,F:8,(D^S^X^F):8,1,-173)*[D:0..255,S:0..255,F:0..255,X:0..255]` | - |
| Sharp | - | 38k | `{38k,264}<1,-3\|1,-7>(D:5,F:8,1:2,1,^67m,(D:5,~F:8,2:2,1,^67m,D:5,F:8,1:2,1,^67m)*)[D:0..31,F:0..255]` | 19 / 358 |
| Sharp{1} | - | 38k | `{38k,264}<1,-3\|1,-7>(D:5,F:8,1:2,1,-165)*[D:0..31,F:0..255]` | 12 / 323 |
| Sharp{2} | - | 38k | `{38k,264}<1,-3\|1,-7>(D:5,~F:8,2:2,1,-165)*[D:0..31,F:0..255]` | 1 / 2 |
| SharpDVD | - | 38k | `{38k,400}<1,-1\|1,-3>(8,-4,170:8,90:8,15:4,D:4,S:8,F:8,E:4,C:4,1,-48)*{C = D ^ S:4:0 ^ S:4:4 ^ F:4:0 ^ F:4:4 ^ E:4}[D:0..15,S:0..255,F:0..255,E:0..15=1]` | 1 / 42 |
| Denon | - | 38k | `{38k,264}<1,-3\|1,-7>(D:5,F:8,0:2,1,^67m,(D:5,~F:8,3:2,1,^67m,D:5,F:8,0:2,1,^67m)*)[D:0..31,F:0..255]` | 45 / 1743 |
| Denon{1} | - | 38k | `{38k,264}<1,-3\|1,-7>(D:5,F:8,0:2,1,-165)* [D:0..31,F:0..255]` | 9 / 190 |
| Denon{2} | - | 38k | `{38k,264}<1,-3\|1,-7>(D:5,~F:8,3:2,1,-165)* [D:0..31,F:0..255]` | 3 / 7 |
| Denon-K | - | 37k | `{37k,432}<1,-1\|1,-3>(8,-4,84:8,50:8,0:4,D:4,S:4,F:12,((D*16)^S^(F*16)^(F:8:4)):8,1,-173)* [D:0..15,S:0..15,F:0..4095]` | 16 / 819 |
| RCA | - | 58k | `{58k,460,msb}<1,-2\|1,-4>(8,-8,D:4,F:8,~D:4,~F:8,1,-16)*[D:0..15,F:0..255]` | 24 / 573 |
| RCA-38 | - | 38.7k | `{38.7k,460,msb}<1,-2\|1,-4>(8,-8,D:4,F:8,~D:4,~F:8,1,-16)*[D:0..15,F:0..255]` | 23 / 387 |
| RCA(Old) | - | 58k | `{58k,460,msb}<1,-2\|1,-4>([40][8],-8,D:4,F:8,~D:4,~F:8,2,-16)+[D:0..15,F:0..255]` | 7 / 164 |
| RCA-38(Old) | - | 38.7k | `{38.7k,460,msb}<1,-2\|1,-4>([40][8],-8,D:4,F:8,~D:4,~F:8,2,-16)+[D:0..15,F:0..255]` | 5 / 57 |
| Pioneer | - | 40k | `{40k,564}<1,-1\|1,-3>(16,-8,D:8,S:8,F:8,~F:8,1,^108m)* [D:0..255,S:0..255=255-D,F:0..255]` | 50 / 1539 |
| Pioneer-2Part | Pioneer-Mix | 40k | `{40k,564}<1,-1\|1,-3>(16,-8,D0:8,~D0:8,F0:8,~F0:8,1,^90m,(16,-8,D:8,~D:8,F:8,~F:8,1,^90m)+) [D0:0..255,F0:0..255,D:0..255=D0,F:0..255=F0]` | - |
| Mitsubishi | - | 32.6k | `{32.6k,300}<1,-3\|1,-7>(D:8,F:8,1,-80)* [D:0..127,F:0..255]` | 46 / 2341 |
| Mitsubishi-K | - | 37k | `{37k,432}<1,-1\|1,-3>(8,-4,35:8,203:8,X:4,D:8,S:8,F:8,T:4,1,-100)* {X=6,T=-S:4:0-S:4:4-F:4:0-F:4:4+15}[D:0..255,F:0..255, S:0..255]` | - |
| Thomson | - | 33k | `{33k,500}<1,-4\|1,-9>((D:4,T:1,D:1:4,F:6,1,^80m)*,T=1-T)[D:0..31,F:0..63,T@:0..1=0]` | 5 / 156 |
| Thomson7 | - | 33k | `{33k,500}<1,-4\|1,-9>((D:4,T:1,F:7,1,^80m)*,T=1-T) [D:0..15,F:0..127,T@:0..1=0]` | 1 / 1 |
| Proton | - | 38.5k | `{38.5k,500}<1,-1\|1,-3>(16,-8,D:8,1,-8,F:8,1,^63m)*[D:0..255,F:0..255]` | 39 / 1151 |
| Proton-40 | - | 40.5k | `{40.5k,500}<1,-1\|1,-3>(16,-8,D:8,1,-8,F:8,1,^63m)*[D:0..255,F:0..255]` | - |
| Aiwa | - | 38.123k | `{38.123k,550}<1,-1\|1,-3>(16,-8,D:8,S:5,~D:8,~S:5,F:8,~F:8,1,-42,(16,-8,1,-165)*)[D:0..255,S:0..31,F:0..255]` | 80 / 2336 |
| Aiwa2 | - | 38k | `{38k,550}<1,-1\|1,-3>(16,-8,D:8,S:5,~D:8,~S:5,F:8,~F:8,1,-42)* [D:0..255,S:0..31,F:0..255]` | - |
| Nokia | - | 36k | `{36k,1p,msb}<6,-10\|6,-16\|6,-22\|6,-28>(15,-10,D:8,S:8,F:8,6,^100m)* [D:0..255,S:0..255,F:0..255]` | 3 / 138 |
| Nokia12 | - | 36k | `{36k,1p,msb}<6,-10\|6,-16\|6,-22\|6,-28>(15,-10,D:4,F:8,6,^100m)*[D:0..15,F:0..255]` | 2 / 70 |
| Nokia32 | RCMM32 | 36k | `{36k,1p,msb}<6,-10\|6,-16\|6,-22\|6,-28>((15,-10,D:8,S:8,T:1,X:7,F:8,6,^100m)*,T=1-T) [D:0..255,S:0..255,F:0..255,T@:0..1=0,X:0..127]` | 14 / 548 |
| XMP | - | 38k | `{38k,136,msb}<210u,-760u\|210u,-896u\|210u,-1032u\|210u,-1168u\|210u,-1304u\|210u,-1449u\|210u,-1576u\|210u,-1712u\|210u,-1848u\|210u,-1984u\|210u,-2120u\|210u,-2256u\|210u,-2392u\|210u,-2528u\|210u,-2664u\|210u,-2800u>([T=0][T=8],S:4:4,C1:4,S:4,15:4,OEM:8,D:8,210u,-13.8m,S:4:4,C2:4,T:4,S:4,F:16,210u,-80.4m)+{ C1=-(S+S::4+15+OEM+OEM::4+D+D::4), C2=-(S+S::4+T+F+F::4+F::8+F::12) }[F:0..65535,D:0..255,S:0..255,OEM:0..255=68]` | 3 / 8 |
| XMP-1 | - | 38k | `{38k,136,msb}<210u,-760u\|210u,-896u\|210u,-1032u\|210u,-1168u\|210u,-1304u\|210u,-1449u\|210u,-1576u\|210u,-1712u\|210u,-1848u\|210u,-1984u\|210u,-2120u\|210u,-2256u\|210u,-2392u\|210u,-2528u\|210u,-2664u\|210u,-2800u>([T=0][T=8],S:4:4,C1:4,S:4,15:4,OEM:8,D:8,210u,-13.8m,S:4:4,C2:4,T:4,S:4,(F*256):16,210u,-80.4m)+{ C1=-(S+S::4+15+OEM+OEM::4+D+D::4),C2=-(S + S::4 + T + 256*F + 16*F + F + F::4) }[D:0..255, S:0..255, F:0..255, OEM:0..255=68]` | 8 / 299 |
| XMP-2 | - | 38k | `{38k,136,msb}<210u,-760u\|210u,-896u\|210u,-1032u\|210u,-1168u\|210u,-1304u\|210u,-1449u\|210u,-1576u\|210u,-1712u\|210u,-1848u\|210u,-1984u\|210u,-2120u\|210u,-2256u\|210u,-2392u\|210u,-2528u\|210u,-2664u\|210u,-2800u>([T=0][T=8],S:4:4,C1:4,S:4,15:4,OEM:8,D:8,210u,-13.8m,S:4:4,C2:4,T:4,S:4,F:16,210u,-80.4m)+{ C1=-(S+S::4+15+OEM+OEM::4+D+D::4),C2=-(S+S::4+T+F+F::4+F::8+F::12) }[D:0..255, S:0..255, F:0..255, OEM:0..255=68]` | 6 / 289 |
| Dish_Network | - | 57.6k | `{57.6k,406}<1,-7\|1,-4>(1,-15,(F:-6,S:5,D:5,1,-15)+) [F:0..63,S:0..31,D:0..31]` | 63 / 1298 |
| Dishplayer | - | 38.4k | `{38.4k,535,msb}<1,-5\|1,-3>(1,-11,(F:6,S:5,D:2,1,-11)+) [F:0..63,S:0..31,D:0..3]` | 1 / 39 |
| G.I.Cable | GI Cable | 38.7k | `{38.7k,490}<1,-4.5\|1,-9>(18,-9,F:8,D:4,C:4,1,-84,(18,-4.5,1,-178)*){C = -(D + F:4 + F:4:4)} [D:0..15,F:0..255]` | 29 / 1416 |
| G.I.4DTV | - | 37.3k | `{37.3k,992}<1,-1\|1,-3>(5,-2,F:6,D:2,C0:1,C1:1,C2:1,C3:1,1,-60)* { C0=D:1:2 + #(F&25) + #(D&1), C1=D:1:2 + #(F&43) + #(D&3), C2=D:1:2 + #(F&22) + #(D&3), C3=D:1:2 + #(F&44) + #(D&2) }[D:0..7, F:0..63]` | 1 / 30 |
| DirecTV_P3 | DirecTV | 38k | `{38k,600,msb}<1,-1\|1,-2\|2,-1\|2,-2>([10][5],-2,D:4,F:8,C:4,1,-50)+{C=7*(F:2:6)+5*(F:2:4)+3*(F:2:2)+(F:2)}[D:0..15,F:0..255]` | 31 / 1044 |
| Fujitsu | - | 37k | `{37k,432}<1,-1\|1,-3>(8,-4,20:8,99:8,0:4,E:4,D:8,S:8,F:8,1,-110)* [D:0..255,S:0..255=D,F:0..255,E:0..15=0]` | 19 / 410 |
| Teac-K | - | 37k | `{37k,432}<1,-1\|1,-3>(8,-4,67:8,83:8,X:4,D:4,S:8,F:8,T:8,1,-100,(8,-8,1,-100)*) {T=D+S:4:0+S:4:4+F:4:0+F:4:4} [D:0..15,S:0..255,F:0..255,X:0..15=1]` | 2 / 37 |
| Akai | - | 38k | `{38k,289}<1,-2.6\|1,-6.3>(D:3,F:7,1,^25.3m)*[D:0..7,F:0..127]` | 15 / 338 |
| Emerson | - | 36.7k | `{36.7k,872}<1,-1\|1,-3>(4,-4,D:6,F:6,~D:6,~F:6,1,-39)* [D:0..63,F:0..63]` | 8 / 186 |
| Zenith | - | 40k | `{40k,520,msb}<1,-10\|1,-1,1,-8>(S:1,<1:2\|2:2>(F:D),-90m)*[S:0..1,F:0..255,D:5..8]` | 17 / 177 |
| Konka | - | 38k | `{38k,500,msb}<1,-3\|1,-5>(6,-6,D:8,F:8,1,-8,1,-46)* [D:0..255,F:0..255]` | 3 / 67 |
| Xiaomi | - | 36k | `{36k,290,msb}<2,-2\|2,-3\|2,-4\|2,-5>(1000u,-2,D:8,F:8,C:4,2,^30m)* {C=(D:4:4^D:4^F:4:4^F:4)} [D:0..255,F:0..255]` | - |
| Velleman | - | 38k | `{38k,msb}<700,-5060\|700,-7590>(1:1,T:1,D:3,F:6,700,-55m)* [D:0..7,F:0..63,T@:0..1=0]` | 9 / 202 |
| RECS80 | - | 38k | `{38k,158,msb}<1,-31\|1,-47>(1:1,T:1,D:3,F:6,1,-45m)* {}[D:0..7,F:0..63, T@:0..1=0]` | 62 / 1465 |
| Grundig16 | - | 35.7k | `{35.7k,578,msb}<-4,2\|-3,1,-1,1\|-2,1,-2,1\|-1,1,-3,1>(806u,-2960u,1346u,T:1,F:8,D:7,-100)*[D:0..127,F:0..255,T@:0..1=0]` | 1 / 2 |
| Grundig16-30 | - | 30.3k | `{30.3k,578,msb}<-4,2\|-3,1,-1,1\|-2,1,-2,1\|-1,1,-3,1>(806u,-2960u,1346u,T:1,F:8,D:7,-100)* [D:0..127,F:0..255,T:0..1]` | 1 / 23 |
| Blaupunkt | Motorola | 30.3k | `{30.3k,512}<-1,1\|1,-1>(1,-5,1023:10, -44, (1,-5,1:1,F:6,D:3,-236)+ ,1,-5,1023:10,-44)[F:0..63,D:0..7]` | 5 / 185 |
| NRC16 | - | 38k | `{38k,500}<-1,1\|1,-1>(1,-5,1:1,254:8,127:7,-15m,(1,-5,1:1,F:8,D:7,-110m)+,1,-5,1:1,254:8,127:7,-15m) [D:0..127,F:0..255]` | 1 / 29 |
| NRC17 | - | 38k | `{500,38k,25%}<-1,1\|1,-1>(1,-5,1:1,254:8,255:8,-28, (1,-5,1:1,F:8,D:8,-220)*, 1,-5,1:1,254:8,255:8,-200)[D:0..255,F:0..255]` | 2 / 60 |
| Bose | - | 38.0k | `{38.0k,500,msb}<1,-1\|1,-3>(2,-3,F:8,~F:8,1,-50m)* [F:0..255]` | 1 / 26 |
| Kathrein | - | 38k | `{38k,540}<1,-1\|1,-3>(16,-8,D:4,~D:4,F:8,~F:8,1,^105m,(16,-8,F:8,1,^105m)+)[D:0..15,F:0..255]` | 3 / 146 |
| Sejin-1-38 | - | 38.8k | `{38.8k,310,msb}<-1\|1>(<8:4\|4:4\|2:4\|1:4>(3,3:2,D:8,F:8,S:8,E:4,C:4,-77))* {C = D:4 + D:4:4 + F:4 + F:4:4 + S:4 + S:4:4 + E} [D:0..255, S:0..255, F:0..255, E:0..15=0]` | 2 / 10 |
| Sejin-1-56 | - | 56.3k | `{56.3k,310,msb}<-1\|1>(<8:4\|4:4\|2:4\|1:4>(3,3:2,D:8,F:8,S:8,E:4,C:4,-77))* {C = D:4 + D:4:4 + F:4 + F:4:4 + S:4 + S:4:4 + E} [D:0..255, S:0..255, F:0..255, E:0..15=0]` | 2 / 80 |
| Logitech | - | 38k | `{38k,127}<3,-4\|3,-8>(31,-36,D:4,~D:4,F:8,~F:8,3,-50m)*[D:0..15,F:0..255]` | 1 / 51 |
| Lumagen | - | 38.4k | `{38.4k,416,msb}<1,-6\|1,-12>(D:4,C:1,F:7,1,-26)* {C = (#F+1)&1} [D:0..15,F:0..127]` | 2 / 26 |
| Barco | - | 0k | `{0k,10}<1,-5\|1,-15>(1,-25, D:5,F:6, 1,-25,1,-120m)*[D:0..31,F:0..63]` | 9 / 143 |
| F12 | - | 37.9k | `{37.9k,422}<1,-3\|3,-1>((D:3,S:1,F:8,-80)2)* [D:0..7,S:0..1,F:0..255]` | 6 / 34 |
| GXB | - | 38.3k | `{38.3k,520,msb}<1,-3\|3,-1>(1,-1,D:4,F:8,P:1,1,^100m)*{P=1-#F%2}[D:0..15,F:0..255]` | 1 / 27 |
| CanalSat | ruwido r-step | 55.5k | `{55.5k,250,msb}<-1,1\|1,-1>(T=0,(1,-1,D:7,S:6,T:1,0:1,F:7,-89m,T=1)+)[D:0..127,S:0..63,F:0..127]` | 2 / 75 |
| ScAtl-6 | - | 57.6k | `{57.6k,846}<1,-1\|1,-3>(4,-4,D:6,F:6,~D:6,~F:6,1,-40)*[D:0..63,F:0..63]` | 3 / 64 |
| Jerrold | - | 0k | `{0k,44}<1,-7.5m\|1,-11.5m>(F:5,1,-23.5m)* [F:0..31]` | 2 / 54 |
| PaceMSS | Pace | 38k | `{38k,630,msb}<1,-7\|1,-11>(1,-5,1,-5,T:1,D:1,F:8,1,^120m)* [D:0..1,F:0..255,T:0..1]` | 1 / 58 |
| Zaptor-56 | - | 56k | `{56k,330,msb}<-1,1\|1,-1>([][T=0][T=1],8,-6,2,D:8,T:1,S:7,F:8,E:4,C:4,-74m)*{C = (D:4+D:4:4+S:4+S:3:4+8*T+F:4+F:4:4+E)&15}[D:0..255,S:0..127,F:0..127,E:0..15]` | 1 / 40 |

Notes on the table:
- IrpProtocols.xml lists `Samsung32` as an alias of **`NECx1-f16`** (NECx1 with an independent fourth byte). irdb writes Samsung TV sets as `NECx2` or `NECx1` with device 7, subdevice 7. All of these share the first frame `{38.4k,564}<1,-1|1,-3>(8,-8,D:8,S:8,F:8,~F:8,1,^108m)`; they differ only in what is sent while the key is held.
- `MCE` = `RC6-6-32` (Windows Media Center), `Replay` = `RC6-6-24`/`RC6A`, `DirecTV_P3` = `DirecTV`, `G.I.Cable` = `GI Cable`, `Nokia32` = `RCMM32`, `PaceMSS` = `Pace`, `Blaupunkt` = `Motorola`, `Pioneer-2Part` = `Pioneer-Mix` (aliases quoted from `irp:parameter name="alt_name"`).
- Protocols whose carrier a phone may not reproduce: `RCA` at 58k, `Dish_Network` at 57.6k, `Panasonic_Old` at 57.6k, `DirecTV_P4/P5` at 57k, `B&O` at 455k, and anything with `0k`. See `consumerir-notes.md` for carrier ranges.

## 4. Protocol names across sources

### 4.1 Cross-reference

| Family | irdb CSV `protocol` | IrpProtocols.xml | Flipper `.ir` `protocol:` | IRremoteESP8266 `decode_type_t` | Arduino-IRremote `decode_type_t` | LIRC |
|---|---|---|---|---|---|---|
| NEC, standard (S=~D, byte4=~F) | `NEC1`, `NEC`, `NEC2`, `nec1`, `nec` | `NEC1` (ditto repeat), `NEC2` (full-frame repeat), `NEC` (frame only) | `NEC` | `NEC` | `NEC` (`NEC2` = full-frame repeat) | `SPACE_ENC`, header 9000/4500, usually `pre_data` = first 16 bits |
| NEC, 16-bit address (S not ~D) | `NEC1`/`NEC2` with explicit subdevice | `NEC1`/`NEC2` with S given | `NECext` | `NEC` | `NEC` (16-bit address) or `ONKYO` | as above |
| NEC, byte4 not ~F | `NEC1-f16`, `NEC2-f16` | `NEC1-f16`, `NEC2-f16` | `NECext` | `NEC` (value as-is) | `ONKYO` | as above |
| NEC, Yamaha style | `NEC1-y1/y2/y3` | `NEC1-Yamaha` with Y=1..3 (irdb's `-yN` suffix is not an IRP name) | `NECext` | `NEC` | `NEC` | as above |
| NEC short leader (Samsung) | `NECx2`, `NECx1` (device 7, subdevice 7 on TVs) | `NECx1`, `NECx2`; alias `Samsung32` on `NECx1-f16` | `Samsung32` (only when S==D) else raw | `SAMSUNG` | `SAMSUNG` (`SAMSUNGLG`, `SAMSUNG48` variants) | header 4500/4500, `pre_data 0xE0E0` |
| 48-bit NEC | `48-NEC1`, `48-NEC2` | same | (none) | (none) | (none) | |
| Aiwa / 42-bit NEC | `Aiwa` | `Aiwa`, `Aiwa2` | `NEC42` (address = D \| S<<8; Flipper uses NEC 9000/4500/560 timing) | `AIWA_RC_T501`, `SANYO_LC7461` (42-bit) | (none) | |
| Sony | `Sony12`, `Sony15`, `Sony20` | `Sony12`, `Sony15`, `Sony20`, `Sony8` | `SIRC`, `SIRC15`, `SIRC20` | `SONY` (nbits 12/15/20), `SONY_38K` | `SONY` | pulse-width: `one 1200 600`, `zero 600 600`, `header 2400 600` |
| Philips RC5 | `RC5` | `RC5` (F 0..127), `RC5-7F`, `StreamZap` | `RC5` (F<64), `RC5X` (F>=64; stores F-64) | `RC5`, `RC5X` | `RC5` | flag `RC5` (+`CONST_LENGTH`) |
| Philips RC5x (20-bit, with gap) | `RC5x` (not present in irdb today) | `RC5x` | (none) | (none) | (none) | |
| Philips RC6 mode 0 | `RC6` | `RC6` (= RC6-0-16) | `RC6` | `RC6` (20 bits incl. mode/toggle) | `RC6` | flag `RC6` |
| RC6 mode 6 | `MCE`, `RC6-6-20`, `Replay` | `MCE` (RC6-6-32), `RC6-6-20`, `Replay` (RC6-6-24/RC6A), `RC6-M-xx` | (none, raw) | `RC6` with 36 bits | `RC6A` | flag `RC6` |
| Panasonic / Kaseikyo | `Panasonic`, `Panasonic2`, `Denon-K`, `JVC-48`, `Fujitsu`, `Teac-K`, `SharpDVD` | `Panasonic`, `Panasonic2`, `Kaseikyo`, `Kaseikyo56`, `Denon-K`, `JVC-48/56`, `Fujitsu*`, `Teac-K`, `Mitsubishi-K`, `SharpDVD` | `Kaseikyo` (any vendor) | `PANASONIC` (48-bit, manufacturer 0x4004), `DENON` (48-bit) | `PANASONIC`, `KASEIKYO`, `KASEIKYO_DENON/SHARP/JVC/MITSUBISHI` | header 3456/1728, 48 bits |
| Old Panasonic | `Panasonic_Old` | `Panasonic_Old` (57.6k) | (none) | (none) | (none) | |
| JVC | `JVC`, `JVC{2}` | `JVC`, `JVC{2}`, `JVC_squashed` | (none) | `JVC` | `JVC` | |
| Sharp | `Sharp`, `Sharp{1}`, `Sharp{2}` | `Sharp`, `Sharp{1}`, `Sharp{2}` | (none) | `SHARP` (15 bits) | `SHARP` | |
| Denon | `Denon`, `denon`, `Denon{1}`, `Denon{2}` | `Denon`, `Denon{1}`, `Denon{2}` | (none) | `DENON` (15/14 bits) | `DENON` | |
| RCA | `RCA`, `RCA-38`, `RCA(Old)`, `RCA-38(Old)` | same | `RCA` (38 kHz, **bit-reversed fields**, see 5.6) | (none) | (none) | |
| Pioneer | `Pioneer` | `Pioneer`, `Pioneer-2Part` | `Pioneer` | `PIONEER` (64 bits = two 32-bit frames) | (none) | |
| Mitsubishi TV | `Mitsubishi` | `Mitsubishi` (32.6k) | (none) | `MITSUBISHI` (16 bits, 33k) | (none) | |
| Thomson | `Thomson`, `Thomson7` | same | (none) | (none) | (none) | |
| Proton | `Proton` | `Proton`, `Proton-40` | (none) | (none) | (none) | |
| Nokia / RCMM | `Nokia`, `Nokia12`, `Nokia32` | same; `Nokia32` alias `RCMM32` | (none) | `RCMM` | (none) | |
| XMP | `XMP`, `XMP-1`, `XMP-2` | same, plus `XMPff*` | (none) | `XMP` | (none) | |
| Dish | `Dish_Network` | `Dish_Network` (57.6k) | (none) | `DISH` (16 bits) | (none) | |
| GI cable | `G.I.Cable`, `G.I.4DTV` | `G.I.Cable` (alias `GI Cable`), `G.I.4DTV` | (none) | `GICABLE` | (none) | |
| DirecTV | `DirecTV` | `DirecTV_P0..P5` (alias `DirecTV` = P3) | (none) | (none) | (none) | |
| TiVo | `Tivo unit=0` .. `Tivo unit=9` | `Tivo` (irdb encodes the U parameter in the name) | (none) | (none) | (none) | |
| Apple | `Apple` | `Apple` | `NECext` | `NEC` | `APPLE` | |

irdb protocol names that are **not** IrpProtocols.xml names (set difference, exact match): `NEC1-y1`, `NEC1-y2`, `NEC1-y3` (meaning `NEC1-Yamaha` with Y=1..3), `Tivo unit=0`..`Tivo unit=9` (meaning `Tivo` with U=0..9), and the lower-case spellings `nec1`, `nec`, `denon` (case-insensitive matches of `NEC1`, `NEC`, `Denon`). Every other irdb name, including `DirecTV` (alias), is an exact IrpProtocols name. A pipeline should normalise case and strip these suffixes into parameters.

### 4.2 Hex-value conventions (the main source of wrong data)

| Source | What a value means | Example: LG TV power (NEC1 D=4 S=251 F=8) |
|---|---|---|
| irdb CSV | decimal D, S, F as IRP parameters; S = `-1` means "default" (usually 255-D) | `POWER,NEC1,4,-1,8` |
| Flipper `.ir` (NEC) | `address: 04 00 00 00` (little-endian 32-bit field, value 0x04 = D), `command: 08 00 00 00` (= F) | `NEC`, `04 00 00 00`, `08 00 00 00` |
| Flipper `.ir` (NECext) | `address: 04 FB 00 00` = 16-bit 0xFB04 = D \| S<<8; `command: 08 F7 00 00` = F \| E<<8 | `NECext`, `04 FB 00 00`, `08 F7 00 00` |
| IRremoteESP8266 / Arduino `results.value`, LIRC code, many forum posts | the 32 bits as received, **first bit = MSB of the hex value**, so each byte is bit-reversed relative to IRP | `0x20DF10EF` (0x20 = rev8(0x04), 0xDF = rev8(0xFB), 0x10 = rev8(0x08), 0xEF = rev8(0xF7)) |
| Samsung forum lists (same convention) | Samsung power toggle | `0xE0E040BF` = rev8(7), rev8(7), rev8(0x02), rev8(0xFD) |
| Sony forum lists | 12/15/20 bits in transmit order, MSB of hex = first bit | Sony TV power `0xA90` = F=21, D=1 |
| Pronto hex | raw or "learned" format, carrier word `0000 006D` etc. | decode with the Pronto rules |


### 4.3 Logitech Harmony protocol names (if the pipeline ingests the Harmony archive)

Harmony protocol files carry a `standardProtocol` field naming the IrpTransmogrifier equivalent. The ones that matter for TVs, read from `protocols/*.json` in pickysysadmin/logitech-harmony-ir-archive:

| Harmony name | carrier | standardProtocol | Notes |
|---|---|---|---|
| `Toshiba 32 Bit` | 38000 | NEC1 | most NEC TVs (LG, Vizio, Hisense, Toshiba, Sharp-US, Fire TV editions); keycode `0x20DF10EF` style, MSB-first |
| `GoVideoO1 32 Bit` | 37900 | NECx | Samsung TVs (`0xE0E040BF` style) |
| `Roku 32 Bit 1` | 38000 | NEC | Roku; separate first and repeat codes (`0x57E34AB5` then `0x57E34BB4`), i.e. IRP `Roku` |
| `Sony 12/15/20 Bit` | 40000 | Sony12/15/20 | keycode MSB-first in transmit order |
| `Philips RC5 13 Bit Toggle` | 36000 | RC5 | 13-bit keycode = field bit, toggle, D:5, F:6 |
| `ThuleV1 13 Bit Toggle` | 38000 | RC5 | RC5 at **38 kHz** with 826/850 µs halves (Grundig/Vestel) |
| `Philips Hurd 16 Bit LongToggle` | 36000 | RC6-M-16 | keycode holds the **inverted** 16 data bits: `0x..FF89` = D 0, F 0x76 |
| `Microsoft 30 Bit` | 36000 | (MCE family) | Windows Media Center remotes |
| `RCAV1 LF 24 Bit` | 38200 | RCA-38 | keycode stored complement-first (`~D ~F D F`), waveform equals RCA-38 |
| `RCA 24 Bit 3` | 56000 | RCA | |
| `Sharp 15 Bit 2` | 37000 | Denon | Sharp/Denon 15-bit; keycode pair = frame and complement frame |
| `Panasonic` family | 36700-37000 | Panasonic / Kaseikyo | |

## 5. Exactly how Flipper `address`/`command` map to IRP parameters

All Flipper numeric fields are written in `.ir` files as 4 little-endian bytes (`address: 07 00 00 00` is the integer 7; `address: 02 7D 00 00` is 0x7D02). All encoders below transmit their `data[]` buffer **LSB first** (`infrared_common_encode_pdwm` and `infrared_common_encode_manchester` both use `shift = bits_encoded % 8; // LSB first`). Default carrier is `INFRARED_COMMON_CARRIER_FREQUENCY` = 38000 Hz with duty 0.33 unless the protocol defines its own.

### 5.1 NEC / NECext / NEC42 / NEC42ext (`nec/infrared_encoder_nec.c`)
- `NEC`: `data = address | (~address)<<8 | command<<16 | (~command)<<24`, 32 bits. **IRP: NEC1 with D=address, S=255-D, F=command.**
- `NECext`: `data = (uint16)address | (command & 0xFFFF)<<16`. **IRP: NEC1-f16 with D = address & 0xFF, S = address >> 8, F = command & 0xFF, E = command >> 8.** When E == ~F (the usual case) it is plain NEC1 with an explicit subdevice. The decoder falls back to NECext whenever either inverse check fails.
- `NEC42`: `data = address&0x1FFF | (~address&0x1FFF)<<13 | command<<26 ...`, 42 bits = 13-bit address, its complement, 8-bit command, its complement. **Equivalent bit layout to IRP `Aiwa` with D = address & 0xFF, S = address >> 8** (Aiwa: `D:8,S:5,~D:8,~S:5,F:8,~F:8`). Timing differs: Flipper uses NEC timing (9000/4500, 560/560/1690) while IRP Aiwa uses unit 550 (8800/4400).
- `NEC42ext`: 26-bit address field and 16-bit command written straight in.
- Timing constants: preamble 9000/4500, bit mark 560, spaces 560/1690, repeat = 9000 mark, 2250 space, 560 mark on a 110000 µs period (`INFRARED_NEC_REPEAT_PERIOD 110000`; IRP uses 108 ms). Carrier 38000.

### 5.2 Samsung32 (`samsung/infrared_encoder_samsung.c`)
- `data = address | address<<8 | command<<16 | (~command)<<24`. **IRP: NECx1/NECx2 with D = S = address, F = command.** irdb `NECx2,7,7,F` = Flipper `Samsung32`, `07 00 00 00`, `F`.
- Timing: 4500/4500 leader, mark 550, spaces 550/1650. Repeat: pause 46000 then `4500, 4500, 550, 1650, 550` with 97000 between repeats (always a "1" bit; IRP NECx1 sends `~D:1`, so for D=7 IRP would send a "0" bit there, a harmless difference).
- The decoder only reports Samsung32 if both address bytes are equal and byte4 == ~byte3; otherwise the same waveform is saved as raw.

### 5.3 SIRC / SIRC15 / SIRC20 (`sirc/infrared_encoder_sirc.c`)
- `SIRC`: `data = (command & 0x7F) | (address & 0x1F)<<7`, 12 bits. **IRP Sony12 with F = command, D = address.**
- `SIRC15`: address 8 bits, 15 bits. **IRP Sony15 with D = address.**
- `SIRC20`: address 13 bits. **IRP Sony20 with D = address & 0x1F, S = address >> 5.** Example: `5A 0E 00 00` = 0x0E5A gives D = 26, S = 114.
- Timing: 2400/600 leader, 1200 or 600 mark, 600 space, 45000 µs repeat period, carrier **40000**, `repeat_count` minimum **3**.

### 5.4 RC5 / RC5X (`rc5/infrared_encoder_rc5.c`, `infrared_decoder_rc5.c`)
- Frame bits: start 1, second start bit (1 for `RC5`, 0 for `RC5X`), toggle, 5 address bits, 6 command bits, sent MSB first (the encoder bit-reverses address and command, then the LSB-first engine sends them).
- **IRP RC5 with D = address, F = command for `RC5`; F = command + 64 for `RC5X`.** The Flipper `RC5X` command field holds only the low 6 bits; the 7th bit is the inverted second start bit (IRP `~F:1:6`). It is **not** IrpProtocols' 20-bit `RC5x`.
- Toggle bit flips on every encoder reset (each new press). Half-bit 888 µs, carrier 36000.

### 5.5 RC6 (`rc6/infrared_encoder_rc6.c`)
- Start bit, mode 000, toggle (double-length), 8 address bits, 8 command bits, MSB first. **IRP RC6 (mode 0) with D = address, F = command.** No RC6-6-xx/MCE support (those are stored raw).
- Leader 2666/889, half-bit 444, carrier 36000.

### 5.6 RCA (`rca/infrared_encoder_rca.c`) -- fields are bit-reversed
- `data = address&0xF | command<<4 | (~address&0xF)<<12 | (~command)<<16`, 24 bits sent **LSB first**, whereas IRP RCA is `msb`.
- **IRP RCA-38 with D = rev4(address), F = rev8(command)**, where rev4/rev8 reverse the bit order of a 4-/8-bit value. Verified against irdb `TCL/TV/15,-1.csv` (`RCA-38`): irdb POWER 42 = rev8(0x54) (Flipper TCL Power `54`), VOLUME+ 47 = rev8(0xF4), VOLUME- 46 = rev8(0x74), MUTE 63 = rev8(0xFC); address 15 = rev4(0xF).
- Flipper sends RCA at **38 kHz** (common carrier) with its own timing (4000/4000 leader, mark 500, spaces 1000/2000), so the matching IRP name is `RCA-38` (38.7k, unit 460), not `RCA` (58k).

### 5.7 Kaseikyo (`kaseikyo/infrared_encoder_kaseikyo.c`, decoder)
Flipper packs the whole 48-bit frame into a 26-bit address and a 10-bit command:
```
address = id<<24 | vendor_id<<8 | genre1<<4 | genre2     (.ir bytes: [genre1<<4|genre2] [vendor lo] [vendor hi] [id])
data[0] = vendor_id & 0xFF            -> IRP M
data[1] = vendor_id >> 8              -> IRP N
data[2] = vendor_parity | genre1<<4   -> IRP X:4 (low nibble) and Kaseikyo D:4 (high nibble)
data[3] = genre2 | (command & 0xF)<<4
data[4] = id<<6 | command>>4
data[5] = data[2] ^ data[3] ^ data[4]
vendor_parity = low nibble of (M^N) XOR high nibble of (M^N)
```
For Panasonic (vendor 0x2002, so M=2, N=32, parity 0) the irdb `Panasonic` parameters (IRP `{37k,432}(8,-4,2:8,32:8,D:8,S:8,F:8,(D^S^F):8,1,-173)*`) are:
- **D = genre1<<4** (data[2]; parity nibble is 0), **S = genre2 | (command & 0xF)<<4**, **F = id<<6 | command>>4**.
- Reverse: genre1 = D>>4, genre2 = S & 0xF, command = (F & 0x3F)<<4 | S>>4, id = F>>6.
- Verified: Flipper Netflix `89 02 20 03` / `20 03` gives D=128, S=9, F=242; irdb `Panasonic/TV/128,9.csv` has `NETFLIX,Panasonic,128,9,242`. Flipper Apps `89 02 20 02` / `F0 00` gives 128,9,143; irdb has `APPS,Panasonic,128,9,143`.
- Timing: unit 432 (3456/1728 leader), carrier 38000 in Flipper (IRP says 37k). No repeat frame.

### 5.8 Pioneer (`pioneer/infrared_encoder_pioneer.c`)
- `data = address, ~address, command, ~command` (+1 stop), LSB first. **IRP Pioneer with D = address, F = command (S = 255-D).** Leader 8500/4225, mark 500, spaces 500/1500, carrier **40000**, frame repeated with 26000 µs silence, `repeat_count` minimum 2.
- Two-part Pioneer codes (IRP `Pioneer-2Part`) are stored as raw in Flipper files.

### 5.9 Verification

Every mapping above was checked against the Flipper firmware's own unit-test captures (`applications/debug/unit_tests/resources/unit_tests/infrared/*.irtest`) with an independent decoder: NEC/NECext, Samsung32, SIRC/SIRC15/SIRC20, RC5, RC5X (F+64), RC6, RCA (bit-reversed, `0F/54` = RCA-38 D=15 F=42), Pioneer and Kaseikyo (`41 54 32 00`/27 = bytes `54 32 40 B1 01 F0`) all match. Details in `golden-vectors.md` section 4.

### 5.10 Raw signals
`type: raw` entries carry `frequency`, `duty_cycle` and `data:` = alternating mark/space durations in µs starting with a mark. They can be passed nearly verbatim to `ConsumerIrManager.transmit()` (add a trailing space if the count is odd and the receiver needs inter-frame silence before a repeat).

## 6. irdb protocol histogram

Computed by `count rows per protocol` over every `codes/**/*.csv` of probonopd/irdb at commit a3e3400 (645 brand folders), with a script kept outside the extracted tree. "files" = code-set CSV files containing at least one row of that protocol; "brands" = distinct top-level brand folders.

`TOTAL files=3245 rows=114150 malformed_rows=4 distinct_protocols=102`

| # | protocol name (as written in irdb CSV) | code-set files containing it | rows | brands |
|---|---|---|---|---|
| 1 | `NEC` | 743 | 22483 | 330 |
| 2 | `NEC1` | 524 | 22332 | 154 |
| 3 | `RC5` | 426 | 12483 | 126 |
| 4 | `NEC2` | 277 | 10120 | 47 |
| 5 | `JVC` | 111 | 3906 | 8 |
| 6 | `Sony12` | 134 | 3555 | 25 |
| 7 | `Mitsubishi` | 46 | 2341 | 13 |
| 8 | `Aiwa` | 80 | 2336 | 27 |
| 9 | `MCE` | 53 | 2159 | 25 |
| 10 | `RC6` | 47 | 2088 | 13 |
| 11 | `Panasonic` | 67 | 1850 | 13 |
| 12 | `NECx2` | 48 | 1788 | 2 |
| 13 | `Denon` | 45 | 1743 | 7 |
| 14 | `Sony20` | 56 | 1604 | 14 |
| 15 | `Sony15` | 61 | 1574 | 4 |
| 16 | `Pioneer` | 50 | 1539 | 14 |
| 17 | `RECS80` | 62 | 1465 | 33 |
| 18 | `G.I.Cable` | 29 | 1416 | 12 |
| 19 | `Dish_Network` | 63 | 1298 | 6 |
| 20 | `NECx1` | 48 | 1279 | 34 |
| 21 | `Proton` | 39 | 1151 | 20 |
| 22 | `DirecTV` | 31 | 1044 | 7 |
| 23 | `Denon-K` | 16 | 819 | 1 |
| 24 | `NEC1-y2` | 3 | 627 | 1 |
| 25 | `Tivo unit=0` | 17 | 612 | 6 |
| 26 | `NEC1-y1` | 3 | 577 | 1 |
| 27 | `RCA` | 24 | 573 | 11 |
| 28 | `Panasonic_Old` | 27 | 565 | 16 |
| 29 | `Nokia32` | 14 | 548 | 10 |
| 30 | `NEC1-f16` | 30 | 480 | 5 |
| 31 | `JVC{2}` | 12 | 426 | 5 |
| 32 | `Fujitsu` | 19 | 410 | 4 |
| 33 | `RCA-38` | 23 | 387 | 11 |
| 34 | `Sharp` | 19 | 358 | 10 |
| 35 | `Akai` | 15 | 338 | 11 |
| 36 | `Sharp{1}` | 12 | 323 | 4 |
| 37 | `nec1` | 13 | 314 | 11 |
| 38 | `XMP-1` | 8 | 299 | 4 |
| 39 | `XMP-2` | 6 | 289 | 1 |
| 40 | `Dgtec` | 2 | 263 | 2 |
| 41 | `NEC1-y3` | 3 | 207 | 1 |
| 42 | `Velleman` | 9 | 202 | 1 |
| 43 | `Denon{1}` | 9 | 190 | 2 |
| 44 | `Emerson` | 8 | 186 | 5 |
| 45 | `Blaupunkt` | 5 | 185 | 1 |
| 46 | `NEC2-f16` | 4 | 180 | 2 |
| 47 | `Zenith` | 17 | 177 | 10 |
| 48 | `RCA(Old)` | 7 | 164 | 3 |
| 49 | `Thomson` | 5 | 156 | 5 |
| 50 | `Kathrein` | 3 | 146 | 2 |
| 51 | `Barco` | 9 | 143 | 6 |
| 52 | `RC5-7F` | 4 | 139 | 3 |
| 53 | `Nokia` | 3 | 138 | 2 |
| 54 | `Replay` | 3 | 131 | 3 |
| 55 | `RC6-6-20` | 4 | 112 | 3 |
| 56 | `StreamZap` | 2 | 101 | 2 |
| 57 | `JVC-48` | 5 | 99 | 1 |
| 58 | `Apple` | 6 | 89 | 2 |
| 59 | `Sejin-1-56` | 2 | 80 | 1 |
| 60 | `CanalSat` | 2 | 75 | 1 |
| 61 | `Nokia12` | 2 | 70 | 1 |
| 62 | `Konka` | 3 | 67 | 1 |
| 63 | `Tivo unit=1` | 2 | 67 | 2 |
| 64 | `ScAtl-6` | 3 | 64 | 3 |
| 65 | `NRC17` | 2 | 60 | 1 |
| 66 | `48-NEC2` | 1 | 58 | 1 |
| 67 | `PaceMSS` | 1 | 58 | 1 |
| 68 | `RCA-38(Old)` | 5 | 57 | 5 |
| 69 | `48-NEC1` | 1 | 54 | 1 |
| 70 | `Jerrold` | 2 | 54 | 2 |
| 71 | `Panasonic2` | 3 | 54 | 1 |
| 72 | `Logitech` | 1 | 51 | 1 |
| 73 | `denon` | 2 | 44 | 2 |
| 74 | `SharpDVD` | 1 | 42 | 1 |
| 75 | `Zaptor-56` | 1 | 40 | 1 |
| 76 | `Dishplayer` | 1 | 39 | 1 |
| 77 | `Samsung36` | 1 | 39 | 1 |
| 78 | `Teac-K` | 2 | 37 | 2 |
| 79 | `nec` | 1 | 35 | 1 |
| 80 | `F12` | 6 | 34 | 6 |
| 81 | `Tivo unit=2` | 1 | 31 | 1 |
| 82 | `Tivo unit=3` | 1 | 31 | 1 |
| 83 | `Tivo unit=4` | 1 | 31 | 1 |
| 84 | `Tivo unit=5` | 1 | 31 | 1 |
| 85 | `Tivo unit=6` | 1 | 31 | 1 |
| 86 | `Tivo unit=7` | 1 | 31 | 1 |
| 87 | `Tivo unit=8` | 1 | 31 | 1 |
| 88 | `Tivo unit=9` | 1 | 31 | 1 |
| 89 | `G.I.4DTV` | 1 | 30 | 1 |
| 90 | `NRC16` | 1 | 29 | 1 |
| 91 | `GXB` | 1 | 27 | 1 |
| 92 | `Bose` | 1 | 26 | 1 |
| 93 | `Lumagen` | 2 | 26 | 2 |
| 94 | `Grundig16-30` | 1 | 23 | 1 |
| 95 | `Samsung20` | 2 | 22 | 1 |
| 96 | `Sejin-1-38` | 2 | 10 | 1 |
| 97 | `XMP` | 3 | 8 | 1 |
| 98 | `Denon{2}` | 3 | 7 | 1 |
| 99 | `NEC1-rnc` | 1 | 3 | 1 |
| 100 | `Grundig16` | 1 | 2 | 1 |
| 101 | `Sharp{2}` | 1 | 2 | 1 |
| 102 | `Thomson7` | 1 | 1 | 1 |

Take-aways for the encoder work:
- NEC family (`NEC`, `NEC1`, `NEC2`, `nec1`, `nec`, `NEC1-f16`, `NEC2-f16`, `NEC1-y*`, `NEC1-rnc`, `48-NEC*`) is **50.3%** of all irdb rows (57,470 of 114,150). Adding RC5, Sony12/15/20, JVC/JVC{2}, Aiwa, Mitsubishi, MCE, RC6, Panasonic, NECx1/NECx2 and Denon/Denon{1}/{2} brings it to 84.8%. By name: the top 10 protocol names cover 73.4% of rows, top 20 cover 87.0%, top 30 cover 93.2%, top 40 cover 96.2%.
- Every protocol name that appears in irdb has an IRP definition in IrpProtocols.xml (after the alias/suffix normalisation in 4.1), so a generic IRP renderer or a set of about 40 hand-written encoders covers the whole database.

## 7. Golden vectors

See `golden-vectors.md` (readable tables) and `golden-vectors.json` (all vectors): 16 spec-exact vectors rendered from the IRP definitions above (NEC1, NECx2, Sony12/15/20, RC5 incl. F>=64, RC6, Panasonic, JVC, Sharp, RCA-38), 128 IRremoteESP8266 encoder vectors (NEC, Samsung/Samsung36, Sony, RC5/RC5X, RC6 mode 0 and 36-bit MCE, Panasonic, Denon 15/48, Sharp, JVC, Mitsubishi, Aiwa, Sanyo LC7461, Dish, G.I.Cable, Pioneer, LG, RCMM, XMP), and 50 Flipper unit-test vectors (5 exact encoder outputs, 45 real captures with expected decodes).
