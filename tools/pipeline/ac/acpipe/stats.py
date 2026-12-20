"""Collects what was dropped/repaired and why, for REPORT.md."""
import collections


class Stats:
    def __init__(self):
        self.counts = collections.Counter()
        self.drops = []          # (source, ref, reason) whole tables
        self.frame_drops = []    # (source, ref, cell, reason)
        self.notes = []          # (source, ref, text)
        self.extra = {}

    def count(self, key, n=1):
        self.counts[key] += n

    def drop(self, source, ref, reason):
        self.drops.append((source, ref, reason))
        self.counts["tables_dropped"] += 1

    def frame_drop(self, source, ref, cell, reason):
        self.frame_drops.append((source, ref, str(cell), reason))

    def note(self, source, ref, text):
        self.notes.append((source, ref, text))

    def to_json(self):
        return {"counts": dict(self.counts), "drops": self.drops, "frame_drops": self.frame_drops,
                "notes": self.notes, "extra": self.extra}

    @classmethod
    def from_json(cls, d):
        s = cls()
        s.counts.update(d.get("counts", {}))
        s.drops = [tuple(x) for x in d.get("drops", [])]
        s.frame_drops = [tuple(x) for x in d.get("frame_drops", [])]
        s.notes = [tuple(x) for x in d.get("notes", [])]
        s.extra = d.get("extra", {})
        return s

    def merge(self, other):
        self.counts.update(other.counts)
        self.drops += other.drops
        self.frame_drops += other.frame_drops
        self.notes += other.notes
        for k, v in other.extra.items():
            if k not in self.extra:
                self.extra[k] = v
            elif isinstance(v, list):
                self.extra[k] = self.extra[k] + v
            elif isinstance(v, (int, float)):
                self.extra[k] = max(self.extra[k], v) if "max" in k else self.extra[k] + v
            else:
                self.extra[k] = v
