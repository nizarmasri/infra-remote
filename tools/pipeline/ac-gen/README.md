# tools/pipeline/ac-gen: build-time AC state-table generator

Produces air-conditioner state tables in the `infra.ac.table/1` hand-off format
(`tools/pipeline/ac/INTERMEDIATE.md`) for the AC data engineer's pipeline:

- `tools/pipeline/ac/extra/irext/` : IRext AC binaries decoded by `irext_ac.py`, an own Python
  port of the MIT IRext decoder (validated bit for bit against SmartIR captures).
- `tools/pipeline/ac/extra/gen/` : own protocol generators (`gen_*.py`), delivered only where
  validated against real captures of the same protocol (see `out/REPORT.md` section 2).

Python 3.13, standard library only. Nothing downloaded is executed; scripts that read downloads
run with `python3 -I`. Results and evidence: `out/REPORT.md`.

## Regenerate everything

From the project root:

```sh
python3 -I tools/pipeline/ac-gen/fetch.py              # downloads into tools/pipeline/ac-gen/.cache/ (resumable, retries)
python3 -I tools/pipeline/ac-gen/irext_meta.py         # IRext SQLite -> .cache/irext_meta.json.gz (the DB may be deleted after)
python3 -I tools/pipeline/ac-gen/gen_irext.py expand   # decode all IRext AC binaries -> out/work/irext_expanded.json.gz
python3 -I tools/pipeline/ac-gen/validate.py           # SmartIR bit-level validation -> out/work/validation.json (~10-15 min)
python3 -I tools/pipeline/ac-gen/gen_protocols.py      # stretch generators: validate + write tools/pipeline/ac/extra/gen/
python3 -I tools/pipeline/ac-gen/timingcheck.py        # repeats/gaps vs captures -> out/work/timingcheck.json (read by emit)
python3 -I tools/pipeline/ac-gen/gen_irext.py emit     # write tools/pipeline/ac/extra/irext/*.json.gz + SOURCE.json
python3 -I tools/pipeline/ac-gen/speccheck.py          # public protocol rules -> out/work/speccheck.json
python3 -I tools/pipeline/ac-gen/report.py             # out/REPORT.md
python3 -I tools/pipeline/ac/build.py check-extra      # acceptance check by the AC pipeline
```

`fetch.py` accepts item names (`irext_data irext_core smartir irremoteesp8266 flipper_irdb`).
The IRext SQLite database (113 MB) is only needed by `irext_meta.py`; the raw downloads can be
deleted after a run (`rm -rf tools/pipeline/ac-gen/.cache/*/x tools/pipeline/ac-gen/.cache/irext_data/irext_db_*`)
and `fetch.py` brings them back.

## Files

| file | role |
|---|---|
| `fetch.py` | downloads (IRext binaries/DB via the LFS media host, GitHub tarballs via `gh api`) |
| `irext_ac.py` | the decoder port: binary parse, state application, checksums, frame timing |
| `irext_meta.py` | AC rows of IRext `remote_index` + brand table |
| `irext_brands.py` | clean English brand names for IRext's Chinese/pinyin names |
| `gen_irext.py` | state enumeration, key policy, degeneracy/locality/protocol checks, emission |
| `captures.py` | SmartIR climate loader (Broadlink base64 at 8192/269 us per tick, raw) |
| `validate.py` | bit-level comparison of captures with decoded tables |
| `timingcheck.py` | frame structure (repeats, header, inter-section gaps) vs captures |
| `protorules.py`, `speccheck.py` | published checksum / inverted-pair rules per protocol family |
| `swingkeys.py` | prints the words IRext's LG 28-bit binaries send for their swing keys (evidence for the AC pipeline's `augment` stage; writes nothing) |
| `gen_protocols.py` | stretch: own generators for protocol families, validated against captures |
| `report.py` | `out/REPORT.md` |
| `NOTICE` | MIT notice of IRext (port) and references of the generators |

## Key decisions

- **States**: IRext's status model (modes cool/heat/auto/fan/dry, 16-30 C, fan auto/low/medium/
  high, swing index 0 = swinging / 1 = first fixed position) mapped to the contract tokens
  (`mid` for medium, swing `on`/`off`). Values banned by the binary or with empty segments are
  not listed; axes that do not change the frame in a mode are collapsed to `""`/`null`.
- **Which key a state frame represents**: IRext frames depend on the key pressed for ~120
  binaries. Default: temperature-up key (mode key without temperature). Per table, captures
  decide when available (e.g. LG power-on-with-state frames); family evidence carries a
  power-key choice to unvalidated tables of the same family. The power key is never used where
  it toggles power.
- **Excluded**: no default code, decoder undefined behaviour, off frame that is really a power
  key frame for an on state (unless a capture confirms it), frames breaking inverted byte pairs or
  their family's public checksum rule, an off frame that lacks the power-off bits of a matched
  capture's off frame, frame limits (1.9 s, 1,600 entries, pulses >= 80 us). Only index rows
  with status 1 are used (status 4 marks mostly broken entries).
- **Validation verdicts**: a capture counts only when nothing but identical repeats follows the
  decoded frame; captures with further sections give `prefix-only` (quality 50, no key or
  toggle evidence, a doubt note on tables of the same layout).
- **Toggle tables** (power key toggles, `on` carried): quality 60, since `on` is not used by the
  pipeline yet.
- **Stretch generators**: a variant ships only if the delivered path (state -> frame, nothing
  passed through) reproduces >= 95% of the captured states of at least two SmartIR tables.
- **Carrier**: 38 kHz (IRext stores none); 36.7 kHz for the Panasonic AC family.
- Tables are written atomically (temporary name, then rename).
