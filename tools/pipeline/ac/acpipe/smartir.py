"""Parser for SmartIR climate code files (upstream and forks) into intermediate state tables.

File shape: {manufacturer, supportedModels, supportedController, commandsEncoding, minTemperature,
maxTemperature, precision, operationModes, fanModes, [swingModes], commands} with
commands.off and commands[mode][fan][temp] or commands[mode][fan][swing][temp]; some files put a
string directly at a shallower level (no fan or no temperature for that mode).
"""
import glob
import hashlib
import os
import re

from . import decoders
from .util import load_json_lenient, log

SKIP_ENCODINGS = {("Xiaomi", "Raw")}  # proprietary compressed blobs, no public decoder spec


def _num(s):
    try:
        v = float(str(s).strip())
    except ValueError:
        return None
    if v != v or v < -50 or v > 150:
        return None
    return v


def _decode(controller, encoding, value):
    if encoding == "Base64":
        frame, repeat = decoders.broadlink(value)
        if 0 < repeat <= 3:
            frame = frame * (repeat + 1)
        return frame
    if encoding in ("Raw", "raw"):
        return decoders.signed_raw(value)
    if encoding == "Pronto":
        _, once, rep = decoders.pronto(value)
        return once or rep
    raise decoders.DecodeError("unsupported encoding %s/%s" % (controller, encoding))


def _leaves(node, path):
    if isinstance(node, dict):
        for k, v in node.items():
            yield from _leaves(v, path + [str(k)])
    elif isinstance(node, (str, list)):
        yield path, node


def parse_file(path, source, source_ref, stats):
    try:
        d = load_json_lenient(path)
    except Exception as e:
        stats.drop(source, source_ref, "unparseable JSON: %s" % e)
        return None
    if not isinstance(d, dict) or "commands" not in d:
        stats.drop(source, source_ref, "no commands")
        return None
    controller = d.get("supportedController", "Broadlink")
    encoding = d.get("commandsEncoding", "Base64")
    if (controller, encoding) in SKIP_ENCODINGS:
        stats.drop(source, source_ref, "encoding %s/%s not decodable" % (controller, encoding))
        return None
    modes = [str(m) for m in d.get("operationModes", [])]
    fans = [str(f) for f in d.get("fanModes", [])]
    swings = [str(s) for s in (d.get("swingModes") or [])]
    lower_fans = {f.lower(): f for f in fans}
    lower_swings = {s.lower(): s for s in swings}
    unit = str(d.get("temperatureUnit", "C")).upper()[:1] or "C"

    off = None
    on = None
    states = []
    errors = 0
    for p, value in _leaves(d["commands"], []):
        try:
            frame = _decode(controller, encoding, value)
        except decoders.DecodeError as e:
            errors += 1
            stats.count("decode_error")
            continue
        if not frame:
            errors += 1
            continue
        head = p[0]
        if len(p) == 1 and head.lower() == "off":
            off = frame
            continue
        if len(p) == 1 and head.lower() == "on":
            on = frame
            continue
        mode = head
        fan = swing = ""
        temp = None
        bad = False
        for k in p[1:]:
            t = _num(k)
            kl = k.lower()
            if t is not None and temp is None and kl not in lower_fans and kl not in lower_swings:
                temp = t
            elif not fan and kl in lower_fans:
                fan = lower_fans[kl]
            elif not swing and kl in lower_swings:
                swing = lower_swings[kl]
            elif not fan:
                fan = k
            elif not swing:
                swing = k
            else:
                bad = True
        if bad:
            stats.count("unplaceable_path")
            continue
        states.append({"mode": mode, "fan": fan, "swing": swing, "temp": temp, "frame": frame})
    if off is None:
        stats.drop(source, source_ref, "no off command")
        return None
    if not states:
        stats.drop(source, source_ref, "no state commands")
        return None
    models = d.get("supportedModels") or []
    if isinstance(models, str):
        models = [models]
    table = {
        "schema": "infra.ac.table/1",
        "source": source,
        "sourceRef": source_ref,
        "license": "MIT",
        "manufacturer": str(d.get("manufacturer", "")).strip(),
        "models": [str(m).strip() for m in models if str(m).strip()],
        "carrierHz": 38000,
        "kind": "table",
        "temperatureUnit": "F" if unit == "F" else "C",
        "minTemperature": _num(d.get("minTemperature")),
        "maxTemperature": _num(d.get("maxTemperature")),
        "temperatureStep": _num(d.get("precision")),
        "modes": modes,
        "fans": fans,
        "swings": swings,
        "off": off,
        "states": states,
        "provenance": {"controller": controller, "encoding": encoding, "decodeErrors": errors},
    }
    if on is not None:
        table["on"] = on
    return table


def climate_dir(xroot):
    hits = glob.glob(os.path.join(xroot, "*", "*", "codes", "climate"))
    return hits[0] if hits else None


def parse_source(source, cache_dir, stats, skip_same_as=None, blacklist=()):
    """Yields tables. skip_same_as: dict name->sha1 of another source's files; identical files are
    skipped (the other source already provides them)."""
    cdir = climate_dir(os.path.join(cache_dir, "x"))
    if not cdir:
        log("smartir %s: no extracted climate directory" % source)
        return
    files = sorted(glob.glob(os.path.join(cdir, "*.json")), key=lambda p: (len(os.path.basename(p)), p))
    for path in files:
        name = os.path.basename(path)
        ref = "codes/climate/" + name
        if name[:-5] in blacklist:
            stats.drop(source, ref, "listed as invalid by the litinoveweedle fork")
            continue
        if skip_same_as is not None:
            h = hashlib.sha1(open(path, "rb").read()).hexdigest()
            if skip_same_as.get(name) == h:
                continue
        t = parse_file(path, source, ref, stats)
        if t:
            yield t


def file_hashes(cache_dir):
    cdir = climate_dir(os.path.join(cache_dir, "x"))
    out = {}
    if cdir:
        for path in glob.glob(os.path.join(cdir, "*.json")):
            out[os.path.basename(path)] = hashlib.sha1(open(path, "rb").read()).hexdigest()
    return out


def invalid_list(cache_dir):
    """Climate files a fork renamed to .invalid (known broken upstream)."""
    cdir = climate_dir(os.path.join(cache_dir, "x"))
    if not cdir:
        return set()
    return {re.sub(r"\.json\.invalid$|\.invalid$", "", os.path.basename(p))
            for p in glob.glob(os.path.join(cdir, "*.invalid"))}
