"""Validate the v5 audit export. No network or agent calls, and no dependencies."""

import argparse
from collections import Counter
import json
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
FIELDS = {
    "domain_id", "shard_idx", "cluster_title", "overlap_with_existing",
    "gap_found", "concrete_fix", "sample_triggers", "adversarial_utterance",
}
WAVES = range(1, 34)
SHARDS = range(32)


def verify(path: Path, partial=False):
    """Reject malformed, empty, failed, duplicate and missing rows before counting."""
    seen = set()
    findings = set()
    waves = Counter()
    with path.open(encoding="utf-8") as stream:
        for line_number, line in enumerate(stream, 1):
            row = json.loads(line)
            if not isinstance(row, dict) or set(row) != FIELDS:
                raise ValueError(f"Line {line_number} has an invalid schema")
            domain = row["domain_id"]
            index = row["shard_idx"]
            if type(domain) is not int or domain not in WAVES or type(index) is not int or index not in SHARDS:
                raise ValueError(f"Invalid wave or index on line {line_number}")
            if (domain, index) in seen:
                raise ValueError(f"Duplicate shard {domain}/{index}")
            for field in FIELDS - {"domain_id", "shard_idx", "sample_triggers"}:
                value = row[field]
                if not isinstance(value, str) or len(value.strip()) < 4:
                    raise ValueError(f"Missing {field} at {domain}/{index}")
            samples = row["sample_triggers"]
            if (not isinstance(samples, list) or len(samples) != 3
                    or not all(isinstance(s, str) and len(s.strip()) >= 3 for s in samples)
                    or len(set(samples)) != 3 or not re.search("[a-zA-Z]", samples[0])
                    or not re.search("[a-zA-Z]", samples[1])
                    or not re.search("[\u0900-\u0dff]", samples[2])):
                raise ValueError(f"Invalid trigger examples at {domain}/{index}")
            fingerprint = (row["gap_found"], row["concrete_fix"], row["adversarial_utterance"])
            if fingerprint in findings:
                raise ValueError(f"Repeated audit content at {domain}/{index}")
            findings.add(fingerprint)
            seen.add((domain, index))
            waves[domain] += 1
    missing = {(wave, index) for wave in WAVES for index in SHARDS} - seen
    if not partial and missing:
        raise ValueError(f"{len(missing)} missing shards, first {min(missing)}")
    return waves


def verify_attempts(path: Path, counts):
    """Check that every successful receipt covers exactly one exported slot."""
    totals = Counter()
    receipts = set()
    completed = set()
    with path.open(encoding="utf-8") as stream:
        for line in stream:
            item = json.loads(line)
            key = item["domain_id"], item["shard_idx"]
            if key[0] not in WAVES or key[1] not in SHARDS or key in completed:
                raise ValueError(f"Unexpected attempt at {key}")
            status = item["status"]
            if status not in {"passed", "failed", "timed_out"}:
                raise ValueError(f"Invalid status at {key}")
            if status == "passed":
                receipt = item["receipt"]
                if not re.fullmatch("[0-9a-f]{24}", receipt) or receipt in receipts:
                    raise ValueError(f"Invalid receipt at {key}")
                receipts.add(receipt)
                completed.add(key)
            elif "receipt" in item:
                raise ValueError(f"Unsuccessful attempt with success receipt at {key}")
            totals[status] += 1
    if Counter(d for d, i in completed) != counts:
        raise ValueError("The attempts ledger does not match the export")
    return {status: totals[status] for status in ("passed", "failed", "timed_out")}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--partial", action="store_true", help="Allow incomplete coverage during collection")
    parser.add_argument("--file", type=Path, default=ROOT / "docs/subagent_shards_v5.jsonl")
    args = parser.parse_args()
    counts = verify(args.file, args.partial)
    result = {"validated": sum(counts.values()), "by_wave": dict(sorted(counts.items()))}
    if not args.partial:
        result["attempts"] = verify_attempts(args.file.with_name("subagent_attempts_v5.jsonl"), counts)
    print(json.dumps(result))
