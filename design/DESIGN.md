# Infra: design specification

Version 1.0 · 2026-12-19 · Owner: product design. Implementation target: Kotlin + Jetpack Compose, target Android 16. (minSdk is the engineer's call; this spec assumes 26+ and gives a fallback where it matters.)

This document plus the files below are the complete hand-off. Build from them without guessing. **Authority:** for geometry (sizes, spacing, colours, type) `tokens.css` and `components.css`, and the mockups rendered from them, win; for behaviour, states, rules and copy, this document wins. If text and tokens ever disagree on a number, the token value is correct.

| Source of truth | Path |
|---|---|
| Tokens (colour, type, spacing, sizes, motion) | `design/mockups/tokens.css` (tables in section 3 are generated from it by `tools/tokens_md.py`) |
| Component styling as built in the mockups | `design/mockups/components.css` |
| Screen mockups (412×915 dp at 2×) | `design/mockups/*.html` + `*-dark.png` / `*-light.png` |
| In-app glyphs (VectorDrawable) | `design/icons/ic_*.xml`, sources `design/icons-src/*.svg`, sheet `design/icons/contact-sheet.png` |
| Launcher icon | `design/icon/` (layers, adaptive XML, master SVG, previews, store PNG) |
| Font | `design/fonts/HostGrotesk-Variable.ttf` (or `design/fonts/static/*.ttf`) + `OFL.txt` |

Rebuild commands (from `design/`): glyphs `tools/render_glyphs.sh` (build, Android path check, contact sheet); mockups `tools/render.sh` (or `tools/render.sh tv-rich:both`); icon `tools/render_icon.sh`; token tables + contrast check `python3 tools/tokens_md.py`.

---

## 1. Direction

**Quiet hardware.** Infra should feel like a well-made physical remote that happens to live in your phone: a near-black body, round tonal keys you can find without looking hard, warm-white printing, and exactly one colour, a vermilion "signal", which appears only where the infrared signal lives (the power key, the status light, the one primary action). Everything else is typography, spacing and touch: no shadows, no gradients, no decoration, and every press answered by a tap you feel and a light you see.

### Principles

1. **The remote is the app.** Launch lands on the last-used remote, ready in under a second. The only chrome on a remote screen is the name pill at the top. Everything about remotes (switching, adding, editing, settings) lives behind it.
2. **One signal colour.** `--c-signal` is allowed in exactly these places: power keys, the transmit LED, the primary button of a screen (max one per screen), the text caret, destructive text. Never for selection, never for decoration, never for links. Selection is shown by inversion (ink fill).
3. **Thumb first, bottom anchored.** Remote layouts stack from the bottom edge up. Most-used keys (volume, channel, mute, d-pad) sit in the lower two thirds. Spare space collects at the top, never in the middle.
4. **Show only what the device has.** Keys a code set lacks are not drawn. Rows and zones collapse and re-flow by fixed rules (section 5). No disabled placeholders on remote screens, no holes.
5. **Feel every press.** Each key press = haptic tick + key tone change + LED flash. Holding repeats like a physical remote.
6. **Plain words.** "Remote", "Try next", "Did the TV turn on or off?". Never "code set", "protocol", "IR code", "NEC", "learn".
7. **Two taps to anything.** Any function on any device is reachable in at most two taps from its remote (key, or More then key).

### References and what we took

| Reference | Taken | Left behind |
|---|---|---|
| Dieter Rams / Braun (ET66, SK-series) | Round keys, one functional colour, strict grid, labels as small printed type | Skeuomorphic plastic textures |
| Teenage Engineering (OP-1, TX-6) | Fixed core controls that never move (the bottom rail), small uppercase "silkscreen" labels, max two levels deep | Monospace everywhere, toy colours |
| Apple TV remote (Control Center) | Tonal grey keys on black, no borders, very few keys on the main surface | Touch-surface clickpad (IR TVs need discrete arrows) |
| Google TV phone remote | Full-page remote; their M3E update broke long-press OK, so in Infra every key keeps transmitting while held | Device-picker dropdown clutter |
| Nothing OS | Black/white plus one red as a status colour; the dot as a motif | Dot-matrix type |
| Family (Benji Taylor) | Sheets that size to their content; transitions only when they explain where something went | Playful extras |
| (Not Boring) apps | Haptics as a first-class part of the design | 3D, sound |
| Material 3 Expressive | Spring-based press and release, fully rounded shapes, tonal elevation | Stock purple, dynamic colour (Infra keeps its own palette) |
| Mi Remote, IR Blaster (F-Droid), Nope Remote, ad-funded "universal remote" apps | The pairing question loop (works) | Tabs of devices, dense identical grids, "Code 3 of 37", ads, wizard jargon |

---

## 2. Brand

- **Name:** Infra. Wordmark = the word "Infra" in Host Grotesk SemiBold 19sp, preceded by an 8dp LED dot (see empty and no-IR mockups). No logo lockup beyond that.
- **Mark:** "the sent dot": a lowercase *i* whose stem is a warm-white stadium (the remote) and whose dot is vermilion and has left the stem at 45° up-right (the signal). Files in `design/icon/`. In-app use: only on the no-IR screen, drawn in `--c-ink-dim` with the dot in `--c-led-off` (an unlit remote).

---

## 3. Foundations

The tables in this section are generated from `mockups/tokens.css`. Edit the CSS, then run `python3 tools/tokens_md.py`; never edit the tables by hand.

<!-- TOKENS:BEGIN -->
### Colour roles

CSS variable = Kotlin `InfraColors` field (strip `--c-`, camelCase: `--c-key-pressed` -> `keyPressed`).

| Token | Dark | Light | Role |
|---|---|---|---|
| `--c-bg` | `#0B0B0C` | `#F4F3EF` | app body |
| `--c-surface` | `#161618` | `#FFFFFF` | sheets, dialogs, menus, snackbars |
| `--c-key` | `#222225` | `#E3E2DD` | key face, chips, fields |
| `--c-key-pressed` | `#34343A` | `#D1D0CA` | key face while pressed / held |
| `--c-line` | `#2A2A2E` | `#DEDDD7` | hairline dividers |
| `--c-ink` | `#F3F2EE` | `#131313` | primary text + glyphs |
| `--c-ink-2` | `#B8B8BD` | `#47474C` | secondary text |
| `--c-ink-3` | `#8A8A90` | `#636368` | tertiary text: hints, counters, placeholders, micro labels (>= 4.5:1 on bg, surface, key) |
| `--c-ink-dim` | `#6B6B71` | `#8A8A8F` | disabled glyphs/labels; dimmed large readout only (>= 3:1 on bg) |
| `--c-led-off` | `#3A3A40` | `#B9B8B1` | transmit LED idle |
| `--c-signal` | `#FF4D1F` | `#F64619` | THE accent: power, LED lit, primary button, destructive |
| `--c-signal-pressed` | `#E8431A` | `#DE3F15` | signal fills while pressed |
| `--c-signal-ink` | `#FF5C33` | `#C4310A` | signal used as text on bg/surface |
| `--c-on-signal` | `#1A0A04` | `#1A0A04` | glyph/text on signal fills |
| `--c-selected` | `#F3F2EE` | `#131313` | selected chip / segment fill (inverted) |
| `--c-on-selected` | `#0B0B0C` | `#F4F3EF` | text/glyph on selected fill |
| `--c-scrim` | `rgba(0, 0, 0, 0.62)` | `rgba(20, 20, 18, 0.42)` | behind sheets and dialogs |
| `--c-key-red` | `#F2555A` | `#E5383F` | colour-key bar |
| `--c-key-green` | `#3DBB78` | `#1F9D5B` | colour-key bar |
| `--c-key-yellow` | `#F2C230` | `#E0A800` | colour-key bar |
| `--c-key-blue` | `#4A86FF` | `#2F6FF0` | colour-key bar |

### Contrast (WCAG 2.x, computed by tools/tokens_md.py)

| Pair | Dark | Light | Need | Use |
|---|---|---|---|---|
| `--c-ink` on `--c-bg` | 17.56 | 16.73 | 4.5 | body text |
| `--c-ink` on `--c-surface` | 16.13 | 18.58 | 4.5 | text on sheets |
| `--c-ink` on `--c-key` | 14.16 | 14.32 | 4.5 | key labels and glyphs |
| `--c-ink` on `--c-key-pressed` | 11.04 | 12.02 | 4.5 | pressed key labels |
| `--c-ink-2` on `--c-bg` | 9.96 | 8.32 | 4.5 | secondary text |
| `--c-ink-2` on `--c-surface` | 9.15 | 9.24 | 4.5 | secondary text on sheets |
| `--c-ink-2` on `--c-key` | 8.03 | 7.12 | 4.5 | secondary on keys |
| `--c-ink-3` on `--c-bg` | 5.73 | 5.38 | 4.5 | hints, counters, placeholders, micro labels |
| `--c-ink-3` on `--c-surface` | 5.27 | 5.97 | 4.5 | same on sheets |
| `--c-ink-3` on `--c-key` | 4.62 | 4.61 | 4.5 | placeholders in fields, rocker labels (VOL, CH, TEMP) |
| `--c-ink-dim` on `--c-bg` | 3.72 | 3.09 | 3.0 | disabled (exempt) and the dimmed 168sp AC readout (large text) |
| `--c-signal-ink` on `--c-bg` | 6.40 | 4.99 | 4.5 | destructive text |
| `--c-signal-ink` on `--c-surface` | 5.88 | 5.54 | 4.5 | destructive text on sheets |
| `--c-on-signal` on `--c-signal` | 5.82 | 5.33 | 4.5 | glyph/text on power key and primary button |
| `--c-on-selected` on `--c-selected` | 17.56 | 16.73 | 4.5 | selected chip text |
| `--c-signal` on `--c-bg` | 5.93 | 3.26 | 3.0 | power key / LED against body (non-text) |
| `--c-key` on `--c-bg` | 1.24 | 1.17 | 1.15 | key face vs body (tonal, not a boundary requirement) |

### App shortcut swatches (10dp rounded square on the key face; need >= 3:1 against `--c-key`)

| Service | Label (short) | Dark | Light | vs key (D / L) |
|---|---|---|---|---|
| Netflix | Netflix | `#E50914` | `#E50914` | 3.3 / 3.7 |
| YouTube | YouTube | `#FF0033` | `#FF0033` | 4.0 / 3.1 |
| Prime Video | Prime | `#1A98FF` | `#0F79D0` | 5.3 / 3.5 |
| Disney+ | Disney+ | `#3F7BFF` | `#0050D0` | 4.1 / 5.3 |
| Hulu | Hulu | `#1CE783` | `#078A49` | 9.7 / 3.4 |
| HBO Max | Max | `#5468FF` | `#002BE7` | 3.6 / 6.5 |
| Apple TV | Apple TV | `#F3F2EE` | `#131313` | 14.2 / 14.3 |
| Spotify | Spotify | `#1ED760` | `#0B8A3C` | 8.3 / 3.4 |
| Paramount+ | Paramount+ | `#2F7BFF` | `#0057E5` | 4.1 / 4.6 |
| Peacock | Peacock | `#F3F2EE` | `#131313` | 14.2 / 14.3 |
| Rakuten TV | Rakuten | `#FF2E2E` | `#BF0000` | 4.3 / 5.0 |
| Twitch | Twitch | `#A970FF` | `#7B3FE4` | 4.9 / 4.4 |
| Crunchyroll | Crunchy | `#F47521` | `#C25000` | 5.6 / 3.6 |
| Shahid | Shahid | `#19D3A3` | `#068A69` | 8.2 / 3.3 |
| OSN+ | OSN+ | `#B6A0FF` | `#6B4FD8` | 7.1 / 4.3 |
| Plex | Plex | `#EBAF00` | `#9A7100` | 8.1 / 3.4 |
| (any other app) |  | `#6B6B71` | `#8A8A8F` | 3.0 / 2.6 |

### Colour keys (22x6dp bar on a neutral key)

| Token | Dark | Light |
|---|---|---|
| `--c-key-red` | `#F2555A` | `#E5383F` |
| `--c-key-green` | `#3DBB78` | `#1F9D5B` |
| `--c-key-yellow` | `#F2C230` | `#E0A800` |
| `--c-key-blue` | `#4A86FF` | `#2F6FF0` |

### Type scale (Host Grotesk; size and line height in sp, tracking in em)

| Role | Size | Line | Weight | Tracking | Use |
|---|---|---|---|---|---|
| `readout` | 168 | 168 | 300 | -0.045em | AC temperature |
| `display` | 34 | 40 | 500 | -0.02em | Empty state / no-IR headline |
| `title` | 26 | 32 | 600 | -0.015em | Screen titles in flows, Settings, Remotes |
| `heading` | 19 | 24 | 600 | -0.01em | Remote name pill, sheet titles, dialog titles, tile labels |
| `body-lg` | 17 | 24 | 400 | 0 | List row titles, field text, intro copy |
| `body` | 15 | 21 | 400 | 0 | Secondary paragraphs, snackbar |
| `label` | 15 | 20 | 600 | 0 | Buttons, app keys |
| `key` | 14 | 18 | 600 | 0.005em | Labelled keys, chips, segments |
| `caption` | 13 | 18 | 400 | 0 | Row subtitles, hints, step counter |
| `micro` | 11 | 14 | 600 | 0.09em | UPPERCASE section labels, rocker labels |
| `digit` | 30 | 34 | 400 | 0 | Number pad digits |

### Spacing, radius, sizes (dp)

| Token | Value | Note |
|---|---|---|
| `--s-1` | `4` |  |
| `--s-2` | `8` |  |
| `--s-3` | `12` |  |
| `--s-4` | `16` |  |
| `--s-5` | `20` |  |
| `--s-6` | `24` |  |
| `--s-8` | `32` |  |
| `--s-10` | `40` |  |
| `--s-12` | `48` |  |
| `--s-16` | `64` |  |
| `--s-margin` | `20` | screen side margin (16dp when width < 380dp) |
| `--r-round` | `999` | keys, chips, buttons, pills: always fully rounded |
| `--r-sheet` | `28` | bottom sheet top corners, dialogs |
| `--r-tile` | `24` | type tiles (add device) |
| `--r-field` | `18` | search + text field |
| `--r-group` | `20` | lifted (dragged) row container in Manage |
| `--r-swatch` | `3` | app brand swatch |
| `--z-key` | `60` | round key (56 when width < 380dp) |
| `--z-key-lg` | `72` | AC power key + temperature rocker height, pairing confirm keys |
| `--z-key-sm` | `48` | labelled key height, colour keys, fan segments |
| `--z-rocker-w` | `64` | vertical rocker (60 compact) |
| `--z-rocker-h` | `176` | (160 compact) |
| `--z-dpad` | `clamp(200, calc(var(--vw) - 172), 256)` | = clamp(200dp, width - 172dp, 256dp); 240 at 412 |
| `--z-dpad-ok` | `92` |  |
| `--z-app` | `52` | app shortcut key height |
| `--z-header` | `56` |  |
| `--z-row` | `64` | list row |
| `--z-row-lg` | `72` | list row with subtitle |
| `--z-field` | `52` |  |
| `--z-button` | `56` | primary / secondary buttons |
| `--z-glyph` | `24` |  |
| `--z-glyph-lg` | `28` | d-pad chevrons, AC power + rocker glyphs |
| `--z-led` | `8` | transmit LED dot |
| `--z-swatch` | `10` | app brand swatch |
| `--z-status` | `36` | mock status bar |
| `--z-gesture` | `24` | mock gesture-nav inset |
| `--hairline` | `1` | dividers, outlines: 1dp |
| `--glyph-stroke` | `1.75` | on 24dp grid |

Compact width (< 380dp) overrides: `--s-margin` = 16, `--z-key` = 56, `--z-rocker-w` = 60, `--z-rocker-h` = 160, `--z-app` = 48.

### Motion tokens (ms)

| Token | Value | Note |
|---|---|---|
| `--m-press-in` | 40 | tone + scale down, linear-out |
| `--m-release` | 160 | tone fade back; scale uses spring |
| `--m-led-hold` | 90 |  |
| `--m-led-decay` | 260 |  |
| `--m-fade` | 150 |  |
| `--m-sheet` | 300 | spring approx |
| `--m-step` | 280 | add-flow step transition |
| `--m-digit` | 200 | AC digit roll |
<!-- TOKENS:END -->

### 3.1 Colour usage rules

- Body is `--c-bg`. Keys, fields, chips, tiles and list-row leading circles are `--c-key`. Sheets, dialogs and menus are `--c-surface` (tonal elevation; keys keep `--c-key` on sheets).
- Dark theme is the reference design; light theme is a full equal (both rendered for the main screens).
- Theme setting: Auto (default, follows system, which also covers scheduled night mode) / Dark / Light.
- Status bar and navigation bar are transparent (edge-to-edge). Status icons: light in dark theme, dark in light theme.
- Do not use Material dynamic colour. Map tokens into a custom `ColorScheme` only for components you borrow from Material 3 (text selection handles, ripple-free indications); all Infra components read `InfraColors` directly.
- Ripples are off everywhere. Pressed state is the tone change specified per component.
- Text tiers: `--c-ink` (primary), `--c-ink-2` (secondary), `--c-ink-3` (tertiary: hints, counters, placeholders, micro labels). `--c-ink-dim` is never used for readable information, only for disabled states.

### 3.2 Typography

- **Font:** Host Grotesk by Element Type (Doğukan Karapınar, İbrahim Kaçtıoğlu). Licence: SIL Open Font License 1.1 (`design/fonts/OFL.txt`; ship the licence text in the app's licences screen). Source: Google Fonts repository `ofl/hostgrotesk/HostGrotesk[wght].ttf` (github.com/google/fonts), upstream github.com/Element-Type/HostGrotesk. Bundled file: `design/fonts/HostGrotesk-Variable.ttf`, 81 KB, variable weight axis 300–800. No other font files.
- **Why:** calm neo-grotesk with a slightly engineered feel; digits are tabular by default (all 650 units), so the AC readout, number pad and counters never jitter.
- **Compose (preferred, API 26+):** copy to `res/font/host_grotesk.ttf` and declare one `FontFamily` with `Font(R.font.host_grotesk, weight = FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))` for w = 300, 400, 500, 600.
- **Fallback (minSdk < 26, or if variation rendering misbehaves on a device):** use the four static instances in `design/fonts/static/` (Light 300, Regular 400, Medium 500, SemiBold 600; 240 KB total, generated from the variable file with fontTools). Ship one approach, not both.
- Never use italics, never use weights other than 300/400/500/600, never letter-space body text.
- `micro` is always UPPERCASE with +0.09em tracking (labels such as MODE, FAN, VOL, POPULAR).
- Font scale: body, list, title and flow text scale fully (wrap, rows grow). Text inside keys (labelled keys, app keys, segments, chips, rocker labels, number-pad digits) scales up to **1.3×** and no further (`min(fontScale, 1.3f)`). The AC readout is fixed in dp (it is already 168dp tall). Glyphs never scale with font size.

### 3.3 Spacing, shape, stroke, elevation

- 4dp grid. Screen side margin 20dp (16dp below 380dp width).
- Shapes are binary: **fully round** (keys, chips, buttons, pills, segments, fields' ends are 18dp) or **28dp sheet/dialog corners**. Tiles 24dp. No other radii except the 3dp app swatch and 20dp settings/drag container.
- Hairlines: 1dp `--c-line`, inset 20dp from both screen edges; when rows have a 40dp leading circle the left inset is 76dp (20 margin + 40 circle + 16 gap, i.e. aligned with the title).
- Glyph stroke 1.75dp on a 24dp grid, round caps and joins (section 3.4).
- **Elevation is tonal only.** No drop shadows anywhere, including sheets, dialogs, snackbars and the dragged row. Scrim behind modal surfaces: `--c-scrim`.

### 3.4 Iconography

- Family: **Lucide** (ISC licence, `design/icons-src/LICENSE-lucide.txt`; some Lucide glyphs derive from Feather, MIT; both permissive) adapted to stroke 1.75, plus 8 custom glyphs drawn on the same grid (`keypad`, `play_pause`, `record`, `auto`, `device_box`, `device_soundbar`, `channel_up`, `channel_down`). 71 glyphs in total; `tools/check_paths.py` verifies every pathData uses only Android-parsable commands with separated arc flags. `record` is the only filled glyph (convention).
- Files: `design/icons/ic_<name>.xml`, 24dp viewport, black stroke/fill, tint at use site (`Icon(painterResource(...), tint = InfraColors.ink)`).
- Sizes: 24dp default; 28dp for d-pad chevrons and AC rocker; 20dp inside labelled keys, buttons, the name-pill chevron and list trailing chevrons; 18dp inside chips and segments; 22dp in stacked AC mode segments; 32dp on type tiles; 40dp on the pairing power key.
- Canonical key → glyph (keys not listed are text-only labelled keys):

| Key(s) | Glyph | Key(s) | Glyph |
|---|---|---|---|
| POWER, POWER_ON, POWER_OFF | `ic_power` | PLAY / PAUSE / PLAY_PAUSE | `ic_play` / `ic_pause` / `ic_play_pause` |
| VOL_UP / VOL_DOWN (standalone) | `ic_vol_up` / `ic_vol_down` | STOP / RECORD | `ic_stop` / `ic_record` |
| VOL rocker halves | `ic_plus` / `ic_minus` | REWIND / FAST_FORWARD | `ic_rewind` / `ic_fast_forward` |
| MUTE | `ic_mute` | PREVIOUS / NEXT | `ic_previous` / `ic_next` |
| CH_UP / CH_DOWN: rocker halves / standalone keys | `ic_chevron_up` / `ic_chevron_down` (with the CH label); standalone: `ic_channel_up` / `ic_channel_down` | INFO / GUIDE / EXIT | `ic_info` / `ic_guide` / `ic_exit` |
| CH_PREV | `ic_channel_prev` | SUBTITLE / AUDIO / TEXT | `ic_subtitle` / `ic_audio` / `ic_text` |
| CH_LIST | `ic_channel_list` | ASPECT / PICTURE_MODE / SOUND_MODE | `ic_aspect` / `ic_picture_mode` / `ic_sound_mode` |
| UP / DOWN / LEFT / RIGHT | `ic_chevron_*` (28dp) | SLEEP / PIP | `ic_sleep` / `ic_pip` |
| BACK | `ic_back` | OPTIONS | `ic_options` |
| HOME | `ic_home` | SETTINGS (TV menu) | `ic_settings` |
| MENU | `ic_menu` | APPS (smart hub) | `ic_apps` |
| INPUT | `ic_input` | ENTER | `ic_enter` |
| Digits sheet opener | `ic_keypad` | More sheet opener | `ic_more` |
| AC modes cool/heat/dry/fan/auto | `ic_cool` / `ic_heat` / `ic_dry` / `ic_fan` / `ic_auto` | AC swing v / h | `ic_swing_vertical` / `ic_swing_horizontal` |
| AC timer, fan device timer | `ic_timer` | Fan speed, light, zoom | `ic_fan_speed`, `ic_light`, `ic_zoom` |
| Device types | `ic_device_tv`, `ic_device_ac`, `ic_device_box`, `ic_device_projector`, `ic_device_soundbar` (soundbar/audio), `ic_device_speaker` (spare), `ic_device_fan` | UI | `ic_arrow_back`, `ic_close`, `ic_check`, `ic_search`, `ic_plus`, `ic_edit`, `ic_delete`, `ic_drag_handle`, `ic_chevron_right`, `ic_restart`, `ic_external` |

### 3.5 Motion

Purposeful only: press feedback, the LED, sheets, flow steps, the AC digit roll. Nothing loops, nothing bounces for fun.

| What | Spec (Compose) |
|---|---|
| Key press (down) | Background snaps to `--c-key-pressed` (tween 40ms, LinearOutSlowIn). Scale to 0.94 (tween 40ms). Round keys, labelled keys, app keys, number-pad keys, power key, OK disc. |
| Key release | Scale back with `spring(dampingRatio = 0.7f, stiffness = 1000f)`; background fades back over 160ms (FastOutSlowIn). |
| Rocker / d-pad press | No scale. Only the pressed half (rocker) or the pressed wedge (d-pad, a 90° sector) takes `--c-key-pressed`, same timings. |
| Held / repeating | Pressed visuals stay on while held. No pulsing. |
| Transmit LED | On every IR transmission start: colour = `--c-signal` instantly, hold 90ms, animate to `--c-led-off` over 260ms (LinearOutSlowIn). Re-triggered by each repeat frame, so it stays lit while holding. |
| Sheet open | Slide up from bottom with `spring(dampingRatio = 0.9f, stiffness = 600f)`; scrim fades in 200ms. Close: 200ms FastOutLinearIn slide down, scrim out 150ms. Drag down to dismiss (threshold 25% of height or fling). |
| Dialog | Fade + scale from 0.96, 180ms EmphasizedDecelerate `CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)`. |
| Flow step forward | Incoming: slide from +24dp X and fade 0→1, 280ms EmphasizedDecelerate. Outgoing: fade 1→0 in 120ms with −24dp X. Back is mirrored. |
| Remote switch | Incoming remote: fade 0→1 + rise 12dp, 180ms EmphasizedDecelerate. Old remote: fade out 100ms. |
| AC temperature change | Each changed digit rolls: on increase the old digit moves up and out (−100% Y) while the new enters from below; on decrease the reverse. 200ms EmphasizedDecelerate, clipped to the digit box. Unchanged digits stay still. |
| AC mode line | Crossfade 150ms. Power off: readout colour animates to `--c-ink-dim` over 200ms. |
| Pairing answer area | After the first press on a candidate: question + buttons fade in and rise 12dp, 220ms EmphasizedDecelerate. Hidden again (100ms fade) when moving to the next candidate. |
| Pairing counter | "Remote 2 of 14" crossfades 150ms on change. |
| Snackbar | Rise 16dp + fade, 200ms; auto-dismiss after 4s (undo snackbars 6s). |
| Reduce motion | If `Settings.Global.ANIMATOR_DURATION_SCALE == 0f`: no scale, slide, rise or roll; tone and colour changes still happen instantly. |

### 3.6 Haptics

Use `View.performHapticFeedback(constant)` (via `LocalView.current`), not the Compose `HapticFeedback` enum, so we can use API 30/34 constants with fallbacks. Respect the in-app "Vibrate on press" setting (off = no haptics at all) and the system touch-feedback setting (the platform handles that).

| Event | Constant | API | Fallback below API |
|---|---|---|---|
| Any IR key pressed (down), incl. power, d-pad, rockers, app keys, digits, presets | `VIRTUAL_KEY` | 5 | – |
| Any IR key released | `VIRTUAL_KEY_RELEASE` | 27 | none |
| Each hold-to-repeat step (VOL, CH, arrows, AC temp, other rockers), max 1 per 110ms | `SEGMENT_FREQUENT_TICK` | 34 | `CLOCK_TICK` |
| AC mode / fan / swing selection, segmented controls, room chips, theme/unit segments | `SEGMENT_TICK` | 34 | `CLOCK_TICK` |
| Toggle on / off (settings switch, swing toggle chips, AC extras) | `TOGGLE_ON` / `TOGGLE_OFF` | 34 | `CLOCK_TICK` |
| AC temperature at limit (press on disabled half) | `REJECT` | 30 | `LONG_PRESS` |
| Pairing "Yes" / "All worked", remote saved | `CONFIRM` | 30 | `VIRTUAL_KEY` |
| Pairing: no more remotes to try | `REJECT` | 30 | `LONG_PRESS` |
| Key pressed on a phone without IR blaster | `REJECT` | 30 | `LONG_PRESS` |
| Drag to reorder: pick up / each swap / drop | `DRAG_START` / `SEGMENT_TICK` / `GESTURE_END` | 34 / 34 / 30 | `LONG_PRESS` / `CLOCK_TICK` / none |
| Remote switched from the sheet | `CLOCK_TICK` | 21 | – |
| Brand index scrub, each new letter | `SEGMENT_TICK` | 34 | `CLOCK_TICK` |

### 3.7 Transmission behaviour the UI depends on

- **Hold-to-repeat keys:** VOL±, CH±, the four arrows, generic ± rocker halves (BASS, SPEED, ZOOM…) and AC temperature ±. While held they keep sending (protocol repeat frames, or the full frame again for protocols without repeat frames), with a tick haptic per step. **OK** also keeps sending while held (so long-press OK opens menus, the regression Google's TV app shipped) but without ticks.
- **Every other key sends once per press** (one press = one transmission, whatever the protocol needs for a single press). This prevents double digits and toggling Power, Mute or Input on and off when a finger rests on a key.
- Repeat cadence: first repeat after 400ms, then every 110ms (or the protocol's repeat period if longer).
- **AC coalescing:** every AC change updates the UI immediately. Transmission is leading + trailing: send immediately on the first change after 350ms of quiet, then at most once per 350ms while changes continue, and always once 350ms after the last change. The LED flashes on each actual send.
- If the IR blaster call fails or is missing: no LED flash, `REJECT` haptic, snackbar (copy deck `snack_no_ir` / `snack_send_failed`).

---

## 4. Components

All sizes in dp. "Touch target" is the hit area; it may be larger than the visual. Every interactive element has a touch target of at least 48×48dp (`Modifier.minimumInteractiveComponentSize()` or explicit padding).

States used throughout: **default**, **pressed** (finger down), **held** (pressed > 400ms on a repeating key), **disabled** (visible but inert: only used on AC controls at limits and while a device is off, and on pairing keys before a candidate loads), **missing** (the code set lacks the key: the component is not composed at all; layout rules in section 5 apply).

### 4.1 Round key
- 60×60 circle (56 below 380dp width), fill `--c-key`, glyph 24dp `--c-ink`, centred.
- Pressed/held: fill `--c-key-pressed`, scale 0.94 (section 3.5). Disabled: glyph `--c-ink-dim`, no press response, `REJECT` haptic on tap only where specified.
- Large variant (pairing confirm keys, AC power): 72×72, glyph 24dp (AC power glyph 28dp).
- Content description from the copy deck (`key_*`). Role = Button.

### 4.2 Power key
- Same geometry as the round key, fill `--c-signal`, glyph `--c-on-signal`. Pressed: `--c-signal-pressed` + scale.
- AC remote: power key reflects state. On = signal fill; off = plain round key (`--c-key`, glyph `--c-ink`). It is a toggle (`Role.Switch`, state description "On"/"Off").
- Split power (code set has POWER_ON and POWER_OFF but no POWER): one 116×60 stadium in the left column, signal fill, divided into two halves by a 2dp `--c-bg` gap; labels "On" and "Off" in `key` type, `--c-on-signal`. Each half is its own button. If POWER exists, it wins and ON/OFF go to More.
- Pairing variant: 120×120, glyph 40dp.

### 4.3 Labelled key
- Height 48, min width 88, horizontal padding 18, fully round, fill `--c-key`. Optional leading glyph 20dp + 8dp gap. Label `key` type (14/18, 600), `--c-ink`, single line.
- Tall variant (preset keys, feature grid): height 52 (app/feature grid) or 64 (AC presets), label `label` type 15/20.
- Long labels: auto-shrink down to 12sp, then ellipsize at the end. In flow layouts (More sheet) the key simply grows to the text width (max: full row width, then two lines, then ellipsize).
- Pressed: `--c-key-pressed` + scale 0.94.

### 4.4 Rocker (vertical)
- 64×176 stadium (60×160 compact), fill `--c-key`. Two halves, each a separate button covering half the height. Glyphs 24dp, 18dp from the top and bottom ends. Centre label in `micro` type, `--c-ink-3` ("VOL", "CH", "BASS", "SPEED", "ZOOM", "FOCUS"). The label is decorative (each half has its own content description).
- Pressed/held: only the pressed half fills `--c-key-pressed` (clip to the stadium); no scale. Hold repeats with ticks.
- If only one half's key exists, render a round key instead (only VOL_UP → `ic_vol_up`; only CH_UP → `ic_channel_up`, never a bare chevron that reads as an arrow).

### 4.5 Horizontal rocker (AC temperature)
- Height 72, fills the remaining row width next to the AC power key (16dp gap), fill `--c-key`. Left half "−" (`ic_minus` 28dp), right half "+" (`ic_plus` 28dp), glyphs 26dp from the ends. Centre label "TEMP" `micro` `--c-ink-3`.
- At the device's minimum, the − half is disabled (glyph `--c-ink-dim`; tap = `REJECT`); same for + at maximum. While the mode has no temperature (fan-only), both halves are disabled.

### 4.6 D-pad
- Circle, diameter `clamp(200, screenWidth − 172, 256)` (240 at 412dp), fill `--c-key`.
- OK disc: 92 diameter, centred, fill `--c-key`, separated from the ring by a 5dp ring of `--c-bg` (draw as a 102dp `--c-bg` circle under the disc). Label "OK" in `label` type, 600, +0.02em.
- Four wedges (90° sectors centred on up/down/left/right) between the OK gap and the outer edge are the arrow buttons; chevron glyphs 28dp whose outer edge sits 22dp inside the circle (glyph centre 36dp from the edge).
- Pressed: the pressed wedge (sector minus the OK area) fills `--c-key-pressed`; OK disc fills `--c-key-pressed` and scales 0.96. Arrows repeat while held with ticks; OK keeps sending while held without ticks (3.7).
- Partial d-pad: a missing arrow keeps its wedge surface but has no chevron and no action (it's part of one object). Missing OK: the disc is drawn but empty and inert. If no arrows exist at all, the d-pad is not drawn.

### 4.7 App shortcut key
- Fully round pill, height 52 (48 compact), fill `--c-key`. Content centred: 10×10 swatch (3dp radius) in the service's colour, 10dp gap, service name in `label` type `--c-ink`.
- The swatch is a rounded square on purpose: it reads as "an app tile", and never as the circular transmit LED.
- **No logos, no brand fonts, no coloured text.** Names are set in Host Grotesk, sentence case as the service writes it. Swatch colours per theme are in section 3 ("App shortcut swatches"). Unknown apps: generic swatch `--app-generic` with the cleaned label.
- Short labels (column count 3 or compact height): Prime Video → "Prime", HBO Max → "Max", Paramount+ stays, Rakuten TV → "Rakuten", Crunchyroll → "Crunchy". If the short label still doesn't fit at 1.3× font scale, ellipsize.
- Pressed: `--c-key-pressed` + scale 0.94.

### 4.8 Number pad
- Grid of 3 columns, gap 8, keys are full-width pills: 64 tall in the sheet, 56 tall when inline on a remote. Digits in `digit` type (30/34, 400), `--c-ink`.
- Bottom row: left = DIGIT_DASH ("−/−−") if present, else CH_PREV ("Last" + `ic_channel_prev`); centre = 0; right = ENTER ("Enter" + `ic_enter`) if present, else CH_PREV if not already used. A slot with nothing is left empty (normal for a dial pad).
- Sheet version: title "Numbers", close button, stays open between presses (channel numbers are multi-digit).

### 4.9 Colour keys
- Row of 4 equal pills, height 48, gap 8, fill `--c-key`. Centred bar 22×6dp, 3dp radius, in `--c-key-red/green/yellow/blue`. Only in the More sheet (never on the main remote). Content descriptions "Red key", etc. Missing colours: remaining keys keep their order and the row stays 4 columns (an empty cell is acceptable here because colour position carries meaning).

### 4.10 Name pill + transmit LED
- Header row 56 tall, 12dp side padding. The pill: height 48, padding 10 left / 12 right, fully round, transparent fill (pressed: `--c-key`). Contents: LED 8dp circle, 10dp gap, remote name in `heading` type (19/24, 600) `--c-ink`, single line ellipsized (max width = screen − 96), 8dp gap, `ic_chevron_down` 20dp `--c-ink-2`.
- LED idle `--c-led-off`; on transmit `--c-signal` (section 3.5 timing). The LED is the transmit indicator: there is no other.
- Tap: opens the Remotes sheet. Content description "{name}, switch remote".
- Optional accelerator: horizontal swipe on the pill (> 48dp) switches to the next/previous remote in list order, with the remote-switch motion.

### 4.11 AC readout
- Mode line: glyph 20dp + mode word in `label` type, `--c-ink-2` ("Cooling", "Heating", "Drying", "Fan only", "Auto", or "Off" with `ic_power`).
- Temperature: integer in `readout` type (168/168, 300, −0.045em), `--c-ink`, shifted 6dp left of the mode line for optical alignment of the large digits; degree sign "°" at 104sp, weight 300, `--c-ink-3`, 4dp after the digits, top-aligned 10dp down. Half degrees: ".5" at 56sp weight 300 `--c-ink`, top-aligned after the integer, before the degree sign. °F is display-only conversion: `round(c × 9 / 5 + 32)`.
- Off: temperature `--c-ink-dim`, degree `--c-led-off`. After any change while off, show caption below the number: "Changes apply when you turn it on." (`caption`, `--c-ink-3`).
- Accessibility: the readout is a polite live region announcing "24 degrees, cooling".

### 4.12 AC selectors
- **Mode** (stacked segments): equal-width segments in one row, gap 6, height 64, fully round; glyph 22dp above label (12/14, 600). Selected: `--c-selected` fill, `--c-on-selected` content. Up to 6 modes in the row; extra mode-like functions go to the AC extras row.
- **Fan** (text segments): equal widths, height 48, gap 6, label `key` type. 2 to 5 options: one row. 6 to 10 options: two rows of `ceil(n/2)`. More than 10: one horizontally scrolling row of 48-tall chips (rare).
- **Swing**: independent vertical/horizontal swing → toggle chips ("Up-down" + `ic_swing_vertical`, "Side to side" + `ic_swing_horizontal`); single on/off swing → one toggle chip "Swing"; positional swing (Off, Auto, 1–5) → text segments with the fan rules. A swing the remote sends as a command of its own (LG: Off, Swing, six vane heights) looks the same and is offered in every mode. A swing key the unit only toggles (no state to show) → a labelled key (4.3, 48 tall, `ic_swing_vertical` + "Swing") under the SWING label, sent on every press like any key.
- **Extras** (only if present: Turbo, Quiet, Sleep, Eco, Light, Clean, Timer): one wrap row of toggle chips under SWING with label EXTRAS; if more than 4, show 3 + a "More" chip opening the AC more sheet.
- Each selector has a `micro` label (MODE, FAN, SWING, EXTRAS) 4dp in from the left, 8dp above. A selector the device lacks is removed with its label.
- Radio semantics (one choice) for mode/fan/positional swing; toggle semantics for swing chips and extras.

### 4.13 List rows
- Height 64 (single line) or 72 (with subtitle), padding 20 sides, 16 gap. Title `body-lg` 17/24 weight 500 `--c-ink`; subtitle `caption` `--c-ink-2`. Optional leading circle 40dp `--c-key` with a 24dp glyph; optional trailing (chevron 20dp `--c-ink-3`, check 24dp `--c-ink`, value text `body` `--c-ink-3`, drag handle 24dp `--c-ink-3`, toggle, segmented control).
- Dividers: 1dp `--c-line`, left 20 (76 with a leading circle), right 20. Pressed: row background `--c-key` at full width (no ripple).
- Brand rows: 56 tall, title only.

### 4.14 Search field / text field
- Height 52, radius 18, fill `--c-key`, padding 16, 10dp gap. Leading `ic_search` 24dp `--c-ink-2`. Text `body-lg` 17sp `--c-ink`; placeholder `--c-ink-3`. Caret 2dp `--c-signal`. Focused: inner 1.5dp outline `--c-ink-3`. Clear button (`ic_close` 20dp in a 48dp target) appears when non-empty.
- Name field variant: height 60, text 20sp weight 500.
- More-sheet filter variant: height 44, radius 14, text 15sp.

### 4.15 Chips
- Height 40 (touch target 48), padding 16, fully round, fill `--c-key`, label `key` type, optional 18dp leading glyph. Selected: `--c-selected` / `--c-on-selected`. Used for room suggestions, swing and extras toggles.

### 4.16 Buttons
- Height 56, fully round, padding 28, label `label` type. Optional 20dp leading glyph.
- Primary: `--c-signal` / `--c-on-signal` (max one per screen). Secondary: `--c-key` / `--c-ink`. Ghost: transparent / `--c-ink`. Danger text: transparent / `--c-signal-ink`.
- Paired answers (pairing): two equal columns, gap 8, secondary left (negative), primary right (positive).
- Pressed: primary `--c-signal-pressed`, others `--c-key-pressed`; scale 0.97.

### 4.17 Sheets
- `--c-surface`, top corners 28, no shadow, scrim `--c-scrim`. Grab handle 36×4, `--c-ink-3` at 50%, 10dp from top. Header 52 tall: title `heading`, trailing close (`ic_close` in 48dp) or text action ("Edit").
- Height = content height, max 90% of screen (More sheet: starts 64dp below the top, i.e. nearly full). Content scrolls inside. Bottom padding = gesture inset + 8.
- Dismiss: close button, drag down, system back, tap scrim.

### 4.18 Dialogs
- Rare (only "Stop testing?" in pairing). Vertically centred, 24dp side margins, `--c-surface`, radius 28, padding 24. Title `heading`, body `body` `--c-ink-2`, actions right-aligned, 48 tall buttons: dismissive ghost left, preferred secondary right. No primary signal button in dialogs.

### 4.19 Snackbar
- Inverted: fill `--c-ink`, text `--c-bg`, radius 16, min height 52, 12dp side margins, placed 12dp above the bottom-most control (or above the gesture inset + 16). Action text 600 weight. One line preferred, max two.
- Used for undo (delete remote) and errors (no IR, send failed). Never for success confirmations.

### 4.20 Toggle (switch)
- 52×32 track. Off: track `--c-key` with 1.5dp inner `--c-ink-3` outline, 16dp knob `--c-ink-3` at left. On: track `--c-ink`, 24dp knob `--c-bg` at right. 150ms knob slide. No colour other than ink (selection is inversion, never signal).

### 4.21 Type tiles
- 2-column grid, gap 8. Tile height 152 (add flow) / 168 (empty state), radius 24, fill `--c-key`, padding 20. Glyph 32dp top-left; bottom-left: label `heading` + caption `--c-ink-2` (brand examples on the empty state, brand count in the add flow).

---

## 5. Remote layout system

### 5.1 Canvas
- Edge-to-edge. Content area = screen minus status-bar inset (top) and navigation-bar inset (bottom), read from `WindowInsets` at runtime. Mockups draw a 36dp status bar and a 24dp gesture area as stand-ins.
- Remote screen = header (56) + remote body. Body padding: side margin 20 (16 compact), bottom 16 above the navigation inset.
- Reference phone: POCO X8 Pro Max, gesture navigation, HyperOS on Android 16. **Its exact dp size is an assumption** (≈412×915dp, typical for a 6.8–6.9" 20:9 panel at default display size). Never hard-code it: lay out from the real window width/height and `WindowInsets` (status bars, navigation bars, display cutout); the rules in 5.5–5.7 cover 360–440dp widths.

### 5.2 The three-column grid
Rows of round keys use three columns whose **centres** are at `margin + 32`, `screenWidth / 2`, `screenWidth − margin − 32` (52 / 206 / 360 at 412dp). The left and right columns line up with the centres of the vertical rockers. Top row, nav row, media row and rail all share this grid, so keys stack in clean vertical lines (see `tv-rich-dark.png`).

Row placement rule for rows with three slots (left, centre, right):
- 3 keys → left, centre, right.
- 2 keys → left and right (outer columns), centre empty. A wide key (labelled key) in an outer column aligns its outer edge to the margin instead of centring.
- 1 key → the row's anchor slot (top row: left; nav row: centre; media row: centre).

### 5.3 Zones and the bottom-anchored stack
The remote body is a vertical stack laid out **from the bottom up**; unused height collects above the top-most zone.

| Order from bottom | Zone | Contents |
|---|---|---|
| 1 | Rail | Left rocker · centre column · right rocker |
| 2 | Nav row | BACK · HOME · MENU |
| 3 | Media row (boxes, soundbars only) | REWIND/PREVIOUS · PLAY_PAUSE/PLAY · FAST_FORWARD/NEXT |
| 4 | D-pad | arrows + OK |
| 5 | Spill zone | inline number pad, or feature grid (section 5.6) |
| 6 | Apps | app shortcut keys |
| 7 | Top row | POWER · INPUT · MORE |

Vertical gaps, read top to bottom: **top row ·20· apps ·24· spill ·24· d-pad ·24· media ·24· nav row ·32· rail ·16· bottom inset**. The gap directly above the rail is always 32 whatever zone sits there; the gap directly under the top row is 20 when apps follow it and 24 otherwise; every other gap is 24. A zone with no keys is removed together with the gap above it.

### 5.4 TV slot map (canonical key, then fallbacks in order)

| Slot | Key | Fallbacks |
|---|---|---|
| Top-left | POWER | split POWER_ON/POWER_OFF; POWER_OFF alone; POWER_ON alone |
| Top-centre | INPUT (labelled key "Input") | INPUT_TV/HDMI* keys are never promoted; they live in More → Inputs |
| Top-right | MORE (`ic_more`) | shown only if the More sheet has at least one key |
| Apps | APP_* keys in this priority: Netflix, YouTube, Prime Video, Disney+, HBO Max, Hulu, Apple TV, Spotify, Paramount+, Peacock, Rakuten TV, Shahid, OSN+, Crunchyroll, Twitch, Plex, then other APP_* alphabetically; APPS (smart hub) only if no APP_* exists, as a labelled key "Apps" | – |
| D-pad | UP, DOWN, LEFT, RIGHT, OK | OK ← ENTER if no OK |
| Nav-left | BACK | EXIT (if BACK missing) |
| Nav-centre | HOME | APPS (if not used above); GUIDE |
| Nav-right | MENU | SETTINGS; OPTIONS |
| Rail-left rocker | VOL_UP / VOL_DOWN | – |
| Rail-centre top | MUTE | – |
| Rail-centre bottom | keypad key (opens Numbers sheet) | only if DIGIT_0…9 exist and the pad is not inline |
| Rail-right rocker | CH_UP / CH_DOWN | – |

A key used in a slot is not repeated in the More sheet.

### 5.5 Adapting to missing keys (TV and all generic types)

1. **Rows**: apply the 3/2/1 placement rule (5.2). A row with zero keys disappears with its gap.
2. **Apps**: count n after priority ordering.
   - n = 0: zone removed.
   - n = 1: one full-width app key (the app stays prominent; no holes).
   - n = 2: one row, 2 equal columns. n = 3: one row, 3 equal columns with short labels (the Netflix · YouTube · Prime case: `tv-rich-three-*.png`, verified to fit at 360 and 412dp). n = 4: 2×2. n = 5–6: 2 rows × 3 columns (short labels). n > 6: first five, and the sixth cell becomes "More apps" (opens More scrolled to Apps).
   - Grid gap 8; keys stretch to equal widths across the full content width.
3. **D-pad**: drawn if at least one arrow exists (partial rules in 4.6). If absent, the nav row still renders (as a normal row) if it has keys.
4. **Rail**: both rockers present → `SpaceBetween` (rockers at the outer columns, centre column in the middle). One rocker missing → the remaining rocker and the centre column sit as a centred group with 32dp between them. No rockers → the centre column keys become a normal three-slot row (MUTE centre, keypad right).
5. **Single halves**: a rocker with only one key becomes a round key in the rocker's column.
6. **Nothing but power** (or ≤ 3 keys total): show the keys as a centred column of labelled keys at the bottom; nothing else.

### 5.6 Spill: using free space instead of leaving it empty
After placing zones 1–7, measure the free height above the top row. Then, in this order, add inline zones while they fit **with their gap and with 24dp of air left above the top row**:
1. **Number pad inline** (TV/box with digits and no d-pad, or with enough room): 4 rows × 56 + 3 × 8 = 248 + gap 24. When inline, remove the rail keypad key. See `tv-sparse-dark.png`.
2. **Feature grid** (generic types; TVs only if they have no d-pad and no digits): the remaining keys in type priority order (5.8) as 2-column labelled keys 52 tall, gap 8, whole rows only, up to 3 rows.
3. Everything not placed goes to the More sheet (sections in 6.5).
Spill never pushes the top row closer than 24dp to the header and never introduces scrolling.

### 5.7 Width and height scaling
- Width 360–440dp: margins 16 (< 380) / 20; key 56 / 60; rocker 60×160 / 64×176; app key 48 / 52; d-pad `clamp(200, width − 172, 256)` (200 at 360, 240 at 412, 256 at 440); columns per 5.2. Checked at 360×780, 412×915 and 440×956.
- When the stack is taller than the body (small or short screens, large display size), shrink in this order until it fits: (a) zone gaps 24 → 16 and rail gap 32 → 20; (b) d-pad down to 184; (c) apps 2×2 → one row of up to 4 with short labels (the rest into More); (d) as a last resort the body scrolls vertically (rail stays at the bottom of the scroll content). Never scale glyphs or text down.
- Large font scale only affects labelled text inside keys up to 1.3× (3.2); key geometry does not change, so the remote layout is font-scale stable.

### 5.8 Generic device types (same engine, different slot maps)

| Type | Top row | Rail rockers (left / right) | Middle zones | Feature-grid priority |
|---|---|---|---|---|
| TV box / set-top / streaming stick | POWER · INPUT · MORE | VOL / CH | apps; d-pad + nav row; media row | GUIDE, INFO, RECORD, SUBTITLE, AUDIO, colour keys go to More |
| Projector | POWER · INPUT · MORE | VOL / ZOOM (or FOCUS, KEYSTONE) | d-pad + nav row (MENU, BACK) | Blank/AV mute, Freeze, Focus, Zoom, Keystone, Picture mode, Aspect, Eco |
| Soundbar / speaker | POWER · INPUT · MORE | VOL / BASS (or SUB, TREBLE) | media row | sound modes (Movie, Music, Night, Voice, Surround), inputs (Bluetooth, Optical, HDMI ARC, TV, AUX) |
| Fan | POWER · (centre empty) · MORE | SPEED (if ± pair) / – | – | Speed, Oscillate, Timer, Mode, Light, Ionizer |

MUTE sits in the rail centre for every type that has it. Labels for unknown keys come from the cleaned function name (section 8.4). Soundbar example: `generic-dark.png`.

### 5.9 AC remote (stateful) layout
Bottom up: bottom row (power 72 + temperature rocker, gap 16) · 32 · SWING · 20 · FAN · 20 · MODE · 20 · EXTRAS (if any, above MODE) · readout block (fills the remaining height, content vertically centred, left-aligned at margin + 2). See `ac-dark.png`, `ac-off-dark.png`.
State per remote: power, mode, temperature, fan, swing(s), extras; persisted locally; restored on open. Defaults for a new AC remote: on = false, mode Cool (or the first supported), 24 °C (clamped), fan Auto (or first), swing off.
While off: controls remain adjustable and preview the next "on", but do not transmit (4.11 caption). Pressing power sends the full current state with power on. A swing sent as a command of its own follows the state after 150 ms when switching on (unless it is Off and was not changed), and goes out alone when only the swing changes. A stateless swing key always transmits.

### 5.10 AC simple fallback (fixed buttons)
For AC entries that only expose fixed commands (e.g., Off, Cool high, Cool low, Heat high, Heat low, Dry, Fan only).
- Bottom up: "Turn off" key (full width, 72 tall, signal fill, `ic_power` + label; this is the power key style) · 8 · preset grid (2 columns, 64-tall labelled keys with mode glyph, left-aligned content, gap 8), in the order the code set lists them, with "Off" pulled out into the Turn-off key.
- Readout block (fills the remaining space, vertically centred): `micro` "LAST SENT", `display` text of the last preset pressed (persisted per remote; "Nothing sent yet" before the first press), then `body` `--c-ink-2`: "This air conditioner uses fixed buttons, so Infra can’t show its current setting." See `ac-simple-dark.png`.

---

## 6. Screens and flows

### 6.0 Navigation map
```
Launch ──(no IR emitter)──────────────► No-IR screen ──► [Browse remotes anyway] ► Add flow (test keys disabled, see 6.16)
   │
   ├─(0 remotes)────────────────────────► Empty state ──► Add flow (type preselected when a tile is tapped)
   │
   └─(≥1 remote)────────────────────────► Last-used remote  (TV / AC / AC simple / generic)
                                              │ tap name pill
                                              ▼
                                         Remotes sheet ──► switch remote
                                              ├──► Add device ► Add flow: Type → Brand → Test → Name → (new remote opens)
                                              ├──► Edit ► Manage remotes ► Edit-remote sheet (rename / test again / delete)
                                              └──► Settings
Remote ──► [⋯] More keys sheet       Remote ──► [keypad] Numbers sheet
```
- Android back: closes the top sheet/dialog; in the add flow goes one step back (Type step closes the flow); on a remote screen exits the app (no confirmation).
- Predictive back is supported (sheets and flow steps follow the gesture).
- Launcher shortcuts: up to 4 dynamic shortcuts, one per most recently used remote ("Living room TV"), icon = device-type glyph on `--c-key` adaptive background, opening straight into that remote.
- Splash (Android 12+ SplashScreen API): background `--c-bg` of the active theme, icon = the launcher foreground layer, no branding image, dismissed as soon as the first frame is ready (target < 400ms).

### 6.1 Launch logic
1. Check `ConsumerIrManager.hasIrEmitter()`. False → No-IR screen (6.16).
2. Load remotes (local DB). 0 → Empty state. Otherwise open the last-used remote (stored id; fall back to the first in order).

### 6.2 Empty state (`empty-dark.png`, `empty-light.png`)
- Header: wordmark (LED dot + "Infra") left; settings icon button right.
- Bottom-anchored content: `display` "Add your first remote"; 12dp; `body-lg` `--c-ink-2` "Your phone’s IR blaster can control almost any TV or air conditioner. Pick one to start."; 32dp; two type tiles (TV / Air conditioner, captions "Samsung, LG, Sony…" / "Gree, Daikin, Midea…"); 8dp; outlined button "Other device" (`ic_plus`), outline = 1.5dp `--c-line`, no fill.
- TV tile → Brand step with type TV (the step counter then reads "2 of 4"; back returns to the empty state). "Other device" → Type step.

### 6.3 TV remote (`tv-rich-*.png`, `tv-sparse-dark.png`; 360/440 checks described in 5.7)
- Header: name pill. Body: section 5 engine.
- `tv-rich` shows: Power, Input, More; Netflix, YouTube, Prime Video, Disney+ (2×2); d-pad; Back, Home, Menu; VOL rocker (top half shown held, LED lit), Mute, keypad, CH rocker.
- `tv-sparse` shows a 12-function TV: Power and Input (two-key row: outer columns), number pad spilled inline, Exit (BACK fallback) and Menu (two-key nav row), VOL · Mute · CH rail.
- Holding a key follows 3.7 (repeat keys repeat, OK keeps sending, everything else sends once). No long-press menus on remote keys.

### 6.4 Numbers sheet (`number-pad-dark.png`)
- Sheet title "Numbers", close button. 3×4 pad per 4.8. Height = content. The remote stays visible above the scrim. Sheet stays open after presses.

### 6.5 More keys sheet (`more-keys-dark.png`)
- Opens nearly full height (top at 64dp). Title "More keys", close button.
- Filter field "Find a key" when the sheet holds more than 16 keys. Typing filters across all sections into one flowing list of matching keys (same key components); empty result: "No key called “{query}”".
- Sections in order, each hidden when empty, each with a `micro` label: **Playback** (round keys, 5 per row in canonical order PREVIOUS, REWIND, PLAY_PAUSE or PLAY, FAST_FORWARD, NEXT, then STOP, PAUSE, RECORD), **Colour keys** (4.9), **Inputs** (labelled text keys: TV, HDMI 1–4, AV, Component, USB, in that order, then others), **Apps** (app keys beyond those on the main surface, labelled keys with swatch), **Power** (POWER_ON/POWER_OFF when POWER is on the main surface), **Other** (everything else, labelled keys with glyph when one is mapped in 3.4, alphabetical by label).
- Pressing a key transmits and keeps the sheet open (the user may press several). The sheet remembers its scroll position per remote during the session.

### 6.6 Remotes sheet / switcher (`remotes-sheet-dark.png`, `-light.png`)
- Title "Remotes", trailing text button "Edit" (opens Manage).
- Rows (72): leading device-type circle, name, subtitle = brand. Current remote: leading circle inverted (`--c-selected` / `--c-on-selected`) + trailing `ic_check`. Order = user order.
- After the list: hairline, then rows "Add device" (leading 40dp circle with 1.5dp `--c-line` outline and `ic_plus`) and "Settings" (leading `ic_settings` `--c-ink-2`, no circle fill).
- Tap a remote: sheet closes, remote switches (motion 3.5), becomes "last used". Max height 90%; list scrolls if long.

### 6.7 AC remote (`ac-dark.png`, `ac-light.png`, `ac-off-dark.png`)
- Layout 5.9, components 4.5, 4.11, 4.12. Mock shows a Gree-style unit: modes Cool/Heat/Dry/Fan/Auto, fan Auto/Low/Mid/High, swing up-down and side-to-side.
- Interactions: tap mode/fan/swing → selection updates instantly, transmits (coalesced). Temperature ± → digit roll, transmits (coalesced), hold repeats at the tick cadence (each step = one tick, transmission still coalesced). Power toggles and transmits immediately.

### 6.8 AC simple fallback (`ac-simple-dark.png`): see 5.10.

### 6.9 Generic remote (`generic-dark.png`, soundbar)
- Power · Input · More; feature grid (Movie, Music, Night, Clear voice, Surround, Bluetooth); media row (Previous, Play/Pause, Next); rail VOL · Mute · BASS.

### 6.10 Add device, step 1: Type (`add-type-dark.png`)
- App bar: close (`ic_close`) left, step counter "1 of 4" (`caption` `--c-ink-3`) right. Title "What are you adding?".
- Tiles: TV ("1,180 brands"), Air conditioner ("640 brands"); counts come from the library (round down to the nearest 10; hide the caption if unknown).
- `micro` "OTHER DEVICES", rows with leading glyph circles and trailing chevrons: "TV box or set-top box", "Soundbar or speaker", "Projector", "Fan".

### 6.11 Step 2: Brand (`add-brand-*.png`, typing state `add-brand-search-dark.png`)
- App bar: back, "2 of 4". Title "Which brand is your {device}?" ({device} = "TV", "air conditioner", "TV box", "soundbar", "projector", "fan").
- Search field, placeholder "Search {count} brands". **Not auto-focused** (most people tap a popular brand); typing starts on tap.
- Default list: `micro` POPULAR (8 curated brands per type, below), then A–Z with `micro` letter headers. Right-edge index (★, A–Z, #): 20dp wide strip, 10sp 600 letters `--c-ink-3`, current letter `--c-ink`; drag or tap to jump (haptic per letter). The index hides while searching.
  - TV: Samsung, LG, Sony, TCL, Hisense, Philips, Panasonic, Xiaomi. AC: Gree, Daikin, Midea, LG, Samsung, Mitsubishi Electric, Carrier, Haier. Box: Xiaomi, Apple, Amazon, Google, Nvidia, Roku, Humax, Sky. Soundbar: Samsung, LG, Sony, Bose, JBL, Yamaha, Philips, Xiaomi. Projector: Epson, BenQ, Optoma, ViewSonic, Xiaomi, Sony, LG, Acer. Fan: Dyson, Xiaomi, Midea, Honeywell, Vornado, Lasko, Rowenta, Tefal.
- Searching: filter on every keystroke (no debounce needed for < 5,000 items). Normalise both sides: lowercase, strip diacritics, drop spaces and punctuation, `&`→`and`. Rank: name starts with query > a word starts with query > contains query; popular brands first within a rank; then alphabetical. Aliases match too (e.g., "mi" → Xiaomi, "b&o" → Bang & Olufsen). Result rows show the matched part in `--c-ink` weight 600 and the rest `--c-ink-2` weight 400; popular brands get a trailing `caption` "Popular".
- No results: centred-left text block in the list area: `heading` "No brand called “{query}”", `body` `--c-ink-2` "Check the spelling, or try the name on the back of your remote." 
- Tap a brand → Test step. The keyboard closes on scroll.

### 6.12 Step 3: Test (`pairing-*.png`, confirm `pairing-confirm-dark.png`, dialog `pairing-stop-dark.png`)
States:
1. **Ready** (new candidate): title "Point at your {device} and press Power", body "Infra will try each {brand} remote until one works." Big power key (120) centred in the free area, counter below "Remote {i} of {n}" (`caption` `--c-ink-2`). Answer area replaced by `caption` `--c-ink-3` "Press the button, then tell us what happened." For AC: title "Point at your air conditioner and press Power", the key sends "on, cool, 24°" (or the unit's default) and the question is "Did the air conditioner beep or turn on?".
2. **Asked** (after ≥ 1 press on this candidate): answer area shows `heading` "Did the TV turn on or off?", optional `caption` `--c-ink-3` "Fits models like {m1}, {m2}" (max two model names; hidden if none), then [No, try next] (secondary) [Yes] (primary). The power key can be pressed again any time.
3. **Confirm** (after Yes, if the candidate has at least two of VOL_DOWN, VOL_UP, MUTE, CH_UP; AC: always): title "Power works. Try a few more.", body "Some remotes share a power button but differ elsewhere." Up to four 72dp round keys with `micro` captions (VOL −, VOL +, MUTE, CH +). AC confirm: "Now try the temperature" with − and + keys and a 64sp readout between them. Question "Did they all work?" [Not all] [All worked].
4. **Exhausted**: title "No more {brand} remotes to try", body "Your {device} may be listed under another brand name, or it may not use infrared." Buttons: [Start over] (secondary) [Choose another brand] (primary). `REJECT` haptic on entering.
- No, try next / Not all → next candidate, back to Ready (counter crossfades, answer area hides).
- Yes with no confirm keys, or All worked → `CONFIRM` haptic → Name step.
- Back during Test with ≥ 3 candidates tried → dialog "Stop testing?" / "You’ve tried {i} of {n} {brand} remotes. If you leave now, you’ll start again from the first one." [Stop] [Keep testing]. Fewer than 3 → go back without asking.

### 6.13 Step 4: Name (`add-name-dark.png`)
- Title "Name this remote". Name field prefilled "{Brand} {short type}" (short types: TV, AC, TV box, Soundbar, Projector, Fan), not focused.
- `micro` "OR PICK A ROOM", chips: Living room, Bedroom, Kitchen, Office, Kids’ room. Tapping a chip selects it and sets the name to "{Room} {short type}"; tapping the selected chip restores the brand name. Editing the field deselects chips.
- Primary button "Save remote" at the bottom (above the keyboard when it is open). Empty name → button disabled (`--c-key` fill, `--c-ink-dim` label). Duplicate names get " 2", " 3" appended.
- Save → `CONFIRM` haptic, flow closes, the new remote opens and becomes last-used; its LED blinks once (standard LED animation) as a quiet "ready".

### 6.14 Manage remotes (`manage-dark.png`, `-light.png`) and Edit sheet (`edit-remote-*.png`)
- App bar back; title "Remotes". Rows (72): device circle, name, subtitle "{Brand} · {Type}", trailing drag handle. Hint caption below the list: "Tap a remote to rename it. Hold and drag to reorder." Bottom: secondary button "Add device" (`ic_plus`).
- Reorder: long-press anywhere on a row (or press the handle) lifts it: row gets a `--c-key` 20dp-radius container inset 8dp, scale 1.02, leading circle `--c-key-pressed`, handle `--c-ink`; neighbours slide (200ms). Haptics per 3.6. Order is saved on drop and used by the Remotes sheet and shortcuts.
- Edit sheet (tap a row): title "Edit remote", close; name field (focused, keyboard open in practice); caption "{Brand} · {Type}"; rows "Test buttons again" (`ic_restart`, subtitle "Find a better match for this device"; opens Test for the same brand starting after the current candidate) and "Delete remote" (`ic_delete`, `--c-signal-ink`); primary "Save".
- Delete: no confirmation dialog. The sheet closes, the row animates out, snackbar "{name} deleted" with "Undo" (6s). If the deleted remote was the last one, Undo is still offered over the empty state.

### 6.15 Settings (`settings-dark.png`, `-light.png`)
- App bar back; title "Settings".
- Rows: "Vibrate on press" + subtitle "A small tap you can feel" + toggle (default on). "Theme" + segmented Auto / Dark / Light (default Auto; 196 wide, 40 tall segments with 48 targets). "Temperature" + segmented °C / °F (default from locale: °F for US, Liberia, Myanmar; else °C).
- `micro` ABOUT: "Where the codes come from" (opens a plain text page crediting the IR databases used, with links), "Open-source licences" (Host Grotesk OFL, Lucide ISC, libraries), "Version" with value.
- Footer `caption` `--c-ink-3`: "Infra is free. No ads, no account, no tracking."

### 6.16 No IR blaster (`no-ir-dark.png`)
- Header: wordmark + settings. Bottom-anchored: the unlit mark (44dp wide), `display` "This phone can’t send infrared", `body-lg` `--c-ink-2` "Infra works like a physical remote, so it needs a built-in IR blaster. Many Xiaomi, Redmi, POCO, Honor and Huawei phones have one.", secondary block button "Browse remotes anyway".
- Browsing anyway: the add flow works, the Test step shows the keys but pressing them shows snackbar `snack_no_ir` with `REJECT` haptic; saved remotes behave the same way. The LED never lights.

---

## 7. Accessibility

- Touch targets ≥ 48×48dp everywhere (chips and 40dp segments extend their hit area). The brand index is an accelerator with ~14dp letter targets; the list itself is fully usable without it.
- Contrast: see the generated table in section 3 (the generator fails the build below the thresholds). Every text colour (`--c-ink`, `--c-ink-2`, `--c-ink-3`, `--c-signal-ink`, on-colours) is ≥ 4.5:1 on every surface it is used on, in both themes. `--c-ink-dim` is only for disabled elements (exempt) and the dimmed 168sp AC readout while off (large text, ≥ 3:1). Signal fills ≥ 3:1 against the body.
- Colour is never the only carrier: app keys have names, colour keys have descriptions, selection uses inversion plus semantics.
- TalkBack: every key is a Button with a content description from section 8.2 (`"Volume up"`, not `"plus"`). Rocker halves and d-pad wedges are separate nodes. AC mode/fan/positional swing are radio groups; swing chips and extras are toggles with state descriptions. The AC readout is a polite live region. The name pill reads "{name}, switch remote". Custom accessibility action "Hold" on repeating keys sends a 1-second hold.
- Focus order on a remote: name pill, then zones top to bottom, left to right within rows.
- Reduce motion honoured (3.5). Font scale honoured (3.2). Haptics can be turned off (3.6).
- Keyboard / D-pad navigation (for accessibility switch users): standard focus indication = 2dp `--c-ink` outline offset 3dp around the focused element.

---
## 8. Copy deck

Voice: short, plain, friendly, second person, sentence case, no exclamation marks, no jargon (never "code", "code set", "IR code", "protocol", "learn", "pair"). Curly quotes and apostrophes (’ “ ”), real minus sign (−) on keys, "…" single character. Placeholders in `{braces}`.

### 8.1 Screens and components

| Id | String |
|---|---|
| app_name | Infra |
| remote_switch_cd | {name}, switch remote |
| sheet_remotes_title | Remotes |
| sheet_remotes_edit | Edit |
| row_add_device | Add device |
| row_settings | Settings |
| empty_title | Add your first remote |
| empty_body | Your phone’s IR blaster can control almost any TV or air conditioner. Pick one to start. |
| empty_tile_tv / empty_tile_tv_caption | TV / Samsung, LG, Sony… |
| empty_tile_ac / empty_tile_ac_caption | Air conditioner / Gree, Daikin, Midea… |
| empty_other | Other device |
| add_step | {i} of 4 |
| add_type_title | What are you adding? |
| add_type_brands | {count} brands |
| add_type_other | Other devices |
| type_tv / type_ac / type_box / type_soundbar / type_projector / type_fan (long) | TV / Air conditioner / TV box or set-top box / Soundbar or speaker / Projector / Fan |
| type_*_short (names, subtitles) | TV / AC / TV box / Soundbar / Projector / Fan |
| type_*_inline (sentences) | TV / air conditioner / TV box / soundbar / projector / fan |
| brand_title | Which brand is your {device}? |
| brand_search_hint | Search {count} brands |
| brand_popular | Popular |
| brand_popular_tag | Popular |
| brand_none_title | No brand called “{query}” |
| brand_none_body | Check the spelling, or try the name on the back of your remote. |
| test_title_power | Point at your {device} and press Power |
| test_body_power | Infra will try each {brand} remote until one works. |
| test_counter | Remote {i} of {n} |
| test_hint_press | Press the button, then tell us what happened. |
| test_q_power_tv | Did the {device} turn on or off? |
| test_q_power_ac | Did the air conditioner beep or turn on? |
| test_models | Fits models like {m1}, {m2} |
| test_no | No, try next |
| test_yes | Yes |
| test_confirm_title | Power works. Try a few more. |
| test_confirm_body | Some remotes share a power button but differ elsewhere. |
| test_confirm_title_ac | Now try the temperature |
| test_q_confirm | Did they all work? |
| test_confirm_no | Not all |
| test_confirm_yes | All worked |
| test_done_title | No more {brand} remotes to try |
| test_done_body | Your {device} may be listed under another brand name, or it may not use infrared. |
| test_done_restart | Start over |
| test_done_other_brand | Choose another brand |
| test_stop_title | Stop testing? |
| test_stop_body | You’ve tried {i} of {n} {brand} remotes. If you leave now, you’ll start again from the first one. |
| test_stop_leave / test_stop_stay | Stop / Keep testing |
| name_title | Name this remote |
| name_rooms | Or pick a room |
| room_living / room_bedroom / room_kitchen / room_office / room_kids | Living room / Bedroom / Kitchen / Office / Kids’ room |
| name_save | Save remote |
| manage_title | Remotes |
| manage_hint | Tap a remote to rename it. Hold and drag to reorder. |
| manage_add | Add device |
| manage_subtitle | {brand} · {type_short} (AC: {brand} · Air conditioner; type only when the brand is blank) |
| edit_title | Edit remote |
| edit_retest / edit_retest_sub | Test buttons again / Find a better match for this device |
| edit_delete | Delete remote |
| edit_save | Save |
| snack_deleted / snack_undo | {name} deleted / Undo |
| numbers_title | Numbers |
| more_title | More keys |
| more_find | Find a key |
| more_none | No key called “{query}” |
| more_sec_playback / _colours / _inputs / _apps / _power / _other | Playback / Colour keys / Inputs / Apps / Power / Other |
| more_apps_cell | More apps |
| ac_mode / ac_fan / ac_swing / ac_extras / ac_temp | Mode / Fan / Swing / Extras / Temp |
| ac_state_cool / heat / dry / fan / auto / off | Cooling / Heating / Drying / Fan only / Auto / Off |
| ac_mode_cool / heat / dry / fan / auto | Cool / Heat / Dry / Fan / Auto |
| ac_fan_auto / low / mid / high / quiet / turbo | Auto / Low / Mid / High / Quiet / Turbo |
| ac_fan_level | {n} (for numeric levels) |
| ac_swing_v / ac_swing_h / ac_swing | Up-down / Side to side / Swing |
| ac_off_hint | Changes apply when you turn it on. |
| ac_readout_cd | {temp} degrees, {state} |
| acs_last | Last sent |
| acs_nothing | Nothing sent yet |
| acs_explain | This air conditioner uses fixed buttons, so Infra can’t show its current setting. |
| acs_off | Turn off |
| acs_preset_* | Cool, high / Cool, low / Heat, high / Heat, low / Dry / Fan only (else cleaned label) |
| settings_title | Settings |
| settings_vibrate / _sub | Vibrate on press / A small tap you can feel |
| settings_theme / _auto / _dark / _light | Theme / Auto / Dark / Light |
| settings_temp | Temperature |
| settings_about | About |
| settings_sources | Where the codes come from |
| settings_licences | Open-source licences |
| settings_version | Version |
| settings_footer | Infra is free. No ads, no account, no tracking. |
| noir_title | This phone can’t send infrared |
| noir_body | Infra works like a physical remote, so it needs a built-in IR blaster. Many Xiaomi, Redmi, POCO, Honor and Huawei phones have one. |
| noir_browse | Browse remotes anyway |
| snack_no_ir | This phone can’t send infrared |
| snack_send_failed | Couldn’t send. Try again. |
| shortcut_label | {name} |

### 8.2 Key labels and content descriptions

Label = text on labelled keys / More sheet; CD = TalkBack description (also used for glyph-only keys).

| Key | Label | CD |
|---|---|---|
| POWER / POWER_ON / POWER_OFF | Power / On / Off | Power / Power on / Power off |
| VOL_UP / VOL_DOWN / MUTE | Vol + / Vol − / Mute | Volume up / Volume down / Mute |
| CH_UP / CH_DOWN / CH_PREV / CH_LIST | Ch + / Ch − / Last / Channels | Channel up / Channel down / Last channel / Channel list |
| DIGIT_0..9 / DIGIT_DASH / ENTER | 0–9 / −/−− / Enter | {digit} / Dash / Enter |
| UP / DOWN / LEFT / RIGHT / OK | – | Up / Down / Left / Right / OK |
| BACK / HOME / MENU / EXIT | Back / Home / Menu / Exit | Back / Home / Menu / Exit |
| INFO / GUIDE / OPTIONS / SETTINGS | Info / Guide / Options / Settings | same |
| INPUT / INPUT_HDMI1..4 / INPUT_TV / INPUT_AV / INPUT_USB | Input / HDMI 1–4 / TV / AV / USB | Input / HDMI {n} / TV input / AV input / USB input |
| PLAY / PAUSE / PLAY_PAUSE / STOP | Play / Pause / Play/Pause / Stop | Play / Pause / Play or pause / Stop |
| REWIND / FAST_FORWARD / PREVIOUS / NEXT / RECORD | Rewind / Forward / Previous / Next / Record | Rewind / Fast forward / Previous / Next / Record |
| RED / GREEN / YELLOW / BLUE | – | Red key / Green key / Yellow key / Blue key |
| SUBTITLE / AUDIO / TEXT | Subtitles / Audio / Teletext | same |
| ASPECT / PICTURE_MODE / SOUND_MODE / SLEEP / PIP | Aspect / Picture / Sound / Sleep / PIP | Aspect ratio / Picture mode / Sound mode / Sleep timer / Picture in picture |
| APPS | Apps | Apps |
| APP_NETFLIX … | service name (4.7) | Open {service} |
| keypad key / more key | – | Number pad / More keys |

### 8.3 Units and numbers
- Temperatures: "24°" in the readout; "24 degrees" in CDs. Half steps "24.5°".
- Counts use grouping separators per locale ("1,180"). Library counts rounded down to the nearest 10.

### 8.4 Cleaning messy function names (custom keys and leftovers)
1. Replace `_` and `-` with spaces; strip prefixes `KEY_`, `BTN_`, `IR_`.
2. Split letter/digit runs ("HDMI2" → "HDMI 2", "3D" stays).
3. Title case each word, except known acronyms kept upper case: TV, HDMI, USB, AV, PIP, DVD, EPG, CEC, ARC, HDR, 3D, 4K, AUX, BT, PC, VGA, DVI, OSD, ECO.
4. Map synonyms to canonical keys when exact: "Source" → INPUT, "Return" → BACK, "Vol+" → VOL_UP, "Pre-Ch" → CH_PREV, "Smart Hub" → APPS, "Text" → TEXT, "Subtitle(s)/SUB-T" → SUBTITLE.
5. Max 18 characters; ellipsize beyond.

---

## 9. Mockup index (`design/mockups/`)

All at 412×915dp, rendered 2× (824×1830 PNG). Dark is the reference; light where listed.

| File(s) | Screen |
|---|---|
| `empty-dark.png`, `empty-light.png` | Empty state |
| `tv-rich-dark.png`, `tv-rich-light.png` | TV remote, rich code set with app keys (VOL+ held, LED lit) |
| `tv-rich-idle-*.png` | Same, idle (used beneath sheets) |
| `tv-rich-three-dark.png`, `-light.png` | TV remote with three app keys (Netflix, YouTube, Prime: the Samsung reference case) |
| `tv-sparse-dark.png`, `-light.png` | TV remote, sparse code set, inline number pad |
| `number-pad-dark.png`, `-light.png` | Numbers sheet |
| `more-keys-dark.png` | More keys sheet |
| `remotes-sheet-dark.png`, `-light.png` | Remote switcher |
| `ac-dark.png`, `ac-light.png`, `ac-off-dark.png` | AC remote, on and off |
| `ac-simple-dark.png` | AC simple fallback |
| `generic-dark.png`, `-light.png` | Generic remote (soundbar) |
| `add-type-dark.png` | Add device: type |
| `add-brand-dark.png`, `-light.png` | Add device: brand (default) |
| `add-brand-search-dark.png` | Add device: brand (typing, keyboard open) |
| `pairing-dark.png`, `-light.png` | Add device: test, power asked |
| `pairing-confirm-dark.png` | Add device: test, confirm more keys (CH + uses `ic_channel_up`) |
| `pairing-stop-dark.png` | Dialog: stop testing |
| `add-name-dark.png` | Add device: name |
| `manage-dark.png`, `-light.png` (+ `manage-base-*`) | Manage remotes (drag + undo snackbar) |
| `edit-remote-dark.png`, `-light.png` | Edit remote sheet |
| `settings-dark.png`, `-light.png` | Settings |
| `no-ir-dark.png` | No IR blaster |

The mock keyboard in `add-brand-search` and the status bar are stand-ins for system UI.

---

## 10. Easy to miss

1. **No ripples, no shadows, no dynamic colour.** Press feedback is tone + scale (3.5). Turn off `LocalIndication` ripples.
2. **Signal colour whitelist** (principle 2). Selected chips/segments/toggles are ink-inverted, never vermilion.
3. **Bottom anchoring and spill** (5.3, 5.6) are what make sparse remotes look intentional; do not centre the stack.
4. **Hold rules** (3.7): VOL/CH/arrows/± rockers/AC temp repeat with ticks; OK keeps sending (long-press OK must work); every other key sends exactly once per press.
5. **AC coalescing** (3.7) and **off-state preview** (5.9).
6. **App keys: never logos.** Name + 10dp rounded-square swatch only. "HBO Max" and "Apple TV" are the current service names (2025 rebrands).
7. **Two-key rows use the outer columns**, one-key rows use the row's anchor (5.2).
8. Host Grotesk's digits are tabular; don't enable `tnum` (the feature doesn't exist in this font and isn't needed).
9. Text inside keys caps at 1.3× font scale; key geometry never changes with font scale.
10. The LED is the only transmit indicator. Don't add toasts or "Sent" labels.
11. Light theme `--c-signal` is slightly deeper (`#F64619`) than dark (`#FF4D1F`) to keep 3:1 on the light body; use the per-theme token.
12. The brand search field is not auto-focused; popular brands are one tap.
13. The remote screen has no top-right action; settings live in the Remotes sheet (and on the empty/no-IR headers).
14. Launcher icon: use the provided layers as-is (artwork is already sized inside the safe zone); `ic_launcher_round` = same adaptive XML.

---

## Appendix A: token code sketch (Kotlin)

> **Superseded (design QA L8):** the token tables above and `design/mockups/tokens.css` are the source of truth. The ink and LED values below were brought in line on 2026-12-20; `inkDim` and the key/app colours live only in the tables and `ui/theme/Colors.kt`.
> **Superseded (review 3, R3-A1):** 6.16's no-emitter Test step ("shows the keys but pressing them shows snack_no_ir") is replaced by a statement page with "Save without testing" (`test_noir_*`, `test_save_untested`).
> **Superseded (design re-verification 2026-12-20, N1/N3/N4/N5/N11):** the top row no longer follows the 3/2/1 rule: Power left, Input/Mode centre, ⋯ right, empty slots stay empty. A transport bar needs all three keys or a symmetric pair; other media keys are round keys in their columns. The d-pad circle needs 3+ arrows; fewer get round keys, a 64dp Left/Right rocker or the MENU rocker. The name hint is a caption only with 34dp free, otherwise a one-time 6s top snackbar. Before a body scrolls the transport keys move to More; a scrolling body pins the rail.

```kotlin
@Immutable data class InfraColors(
    val bg: Color, val surface: Color, val key: Color, val keyPressed: Color, val line: Color,
    val ink: Color, val ink2: Color, val ink3: Color, val ledOff: Color,
    val signal: Color, val signalPressed: Color, val signalInk: Color, val onSignal: Color,
    val selected: Color, val onSelected: Color, val scrim: Color,
)
val InfraDark = InfraColors(
    bg = Color(0xFF0B0B0C), surface = Color(0xFF161618), key = Color(0xFF222225), keyPressed = Color(0xFF34343A),
    line = Color(0xFF2A2A2E), ink = Color(0xFFF3F2EE), ink2 = Color(0xFFB8B8BD), ink3 = Color(0xFF8A8A90),
    ledOff = Color(0xFF3A3A40), signal = Color(0xFFFF4D1F), signalPressed = Color(0xFFE8431A),
    signalInk = Color(0xFFFF5C33), onSignal = Color(0xFF1A0A04), selected = Color(0xFFF3F2EE),
    onSelected = Color(0xFF0B0B0C), scrim = Color(0x9E000000),
)
val InfraLight = InfraColors(
    bg = Color(0xFFF4F3EF), surface = Color(0xFFFFFFFF), key = Color(0xFFE3E2DD), keyPressed = Color(0xFFD1D0CA),
    line = Color(0xFFDEDDD7), ink = Color(0xFF131313), ink2 = Color(0xFF47474C), ink3 = Color(0xFF636368),
    ledOff = Color(0xFFB9B8B1), signal = Color(0xFFF64619), signalPressed = Color(0xFFDE3F15),
    signalInk = Color(0xFFC4310A), onSignal = Color(0xFF1A0A04), selected = Color(0xFF131313),
    onSelected = Color(0xFFF4F3EF), scrim = Color(0x6B141412),
)
// Type: one FontFamily (Host Grotesk variable, weights 300/400/500/600); roles per section 3 type table.
// e.g. val readout = TextStyle(fontFamily = Host, fontWeight = FontWeight.Light, fontSize = 168.sp, lineHeight = 168.sp, letterSpacing = (-0.045).em)
```
(If this sketch and the generated tables ever disagree, the tables, i.e. `tokens.css`, win.)
