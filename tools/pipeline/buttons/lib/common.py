"""Shared paths and helpers for the button-library pipeline (standard library only)."""
from __future__ import annotations

import gzip
import json
import os
import sys
import time

HERE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))  # tools/pipeline/buttons
ROOT = os.path.abspath(os.path.join(HERE, "..", "..", ".."))       # project root
CACHE = os.path.join(HERE, ".cache")
WORK = os.path.join(HERE, "work")
OUT = os.path.join(HERE, "out")
DATA = os.path.join(HERE, "data")
PACK_PATH = os.path.join(ROOT, "app", "src", "main", "assets", "irdb", "buttons.pack")
SUPPORTED_PROTOCOLS = os.path.join(ROOT, "ir", "SUPPORTED_PROTOCOLS.txt")
APP_KEYS_MD = os.path.join(ROOT, "docs", "research", "app-keys.md")
KEYS_KT = os.path.join(ROOT, "core", "src", "main", "kotlin", "app", "infra", "core", "Keys.kt")

CATEGORIES = ["tv", "box", "projector", "audio", "fan"]


def log(*args):
    print(time.strftime("%H:%M:%S"), *args, file=sys.stderr, flush=True)


def load_sources():
    with open(os.path.join(HERE, "sources.json"), encoding="utf-8") as f:
        return json.load(f)["sources"]


def write_json_atomic(path, obj, compress=False):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    tmp = path + ".tmp"
    data = json.dumps(obj, ensure_ascii=False, separators=(",", ":"), sort_keys=False).encode("utf-8")
    if compress:
        with gzip.open(tmp, "wb", compresslevel=5) as f:
            f.write(data)
    else:
        with open(tmp, "wb") as f:
            f.write(data)
    os.replace(tmp, path)


def read_json(path):
    if path.endswith(".gz"):
        with gzip.open(path, "rb") as f:
            return json.loads(f.read().decode("utf-8"))
    with open(path, encoding="utf-8") as f:
        return json.load(f)


def write_text_atomic(path, text):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    tmp = path + ".tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        f.write(text)
    os.replace(tmp, path)
