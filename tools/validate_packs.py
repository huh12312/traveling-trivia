#!/usr/bin/env python3
"""Validate question packs in content/packs against content/SCHEMA.md.

Usage: python3 tools/validate_packs.py [pack.json ...] [--expect-per-difficulty N]
With no files, validates every pack in content/packs. Exits non-zero on any error.
"""
import json
import re
import sys
import unicodedata
from collections import Counter
from pathlib import Path

DIFFS = {"easy": "e", "medium": "m", "hard": "h", "expert": "x"}
QID = re.compile(r"^[a-z0-9]+(-[a-z0-9]+)*-[emhx]-\d{3}$")
PACK_ID = re.compile(r"^[a-z0-9]+(-[a-z0-9]+)*$")
Q_KEYS = {"id", "difficulty", "prompt", "answer", "aliases", "distractors", "fillIn", "explanation", "tags"}


def norm(s: str) -> str:
    s = unicodedata.normalize("NFKD", s)
    s = "".join(c for c in s if not unicodedata.combining(c)).lower()
    s = re.sub(r"[^a-z0-9 ]+", " ", s)
    s = re.sub(r"^(the|a|an) ", "", s.strip())
    return re.sub(r"\s+", " ", s).strip()


def validate(path: Path, expect: int | None) -> tuple[list[str], list[str]]:
    errs, warns = [], []
    try:
        pack = json.loads(path.read_text(encoding="utf-8"))
    except Exception as e:  # noqa: BLE001
        return [f"not valid JSON: {e}"], warns
    for k in ("id", "name", "description", "version", "questions"):
        if k not in pack:
            errs.append(f"pack missing '{k}'")
    if errs:
        return errs, warns
    if not PACK_ID.match(pack["id"]) or pack["id"] != path.stem:
        errs.append(f"pack id '{pack['id']}' must be kebab-case and match file name '{path.stem}'")
    ids, prompts = Counter(), Counter()
    per_diff = Counter()
    for i, q in enumerate(pack["questions"]):
        where = q.get("id", f"#{i}")
        missing = Q_KEYS - q.keys()
        extra = q.keys() - Q_KEYS
        if missing:
            errs.append(f"{where}: missing {sorted(missing)}")
            continue
        if extra:
            errs.append(f"{where}: unknown keys {sorted(extra)}")
        ids[q["id"]] += 1
        prompts[norm(q["prompt"])] += 1
        d = q["difficulty"]
        if d not in DIFFS:
            errs.append(f"{where}: bad difficulty '{d}'")
            continue
        per_diff[d] += 1
        if not QID.match(q["id"]) or f"-{DIFFS[d]}-" not in q["id"]:
            errs.append(f"{where}: id must look like <prefix>-{DIFFS[d]}-NNN")
        if not (10 <= len(q["prompt"]) <= 160):
            errs.append(f"{where}: prompt length {len(q['prompt'])} outside 10..160")
        if not (1 <= len(q["answer"]) <= 40):
            errs.append(f"{where}: answer length {len(q['answer'])} outside 1..40")
        if not (5 <= len(q["explanation"]) <= 180):
            errs.append(f"{where}: explanation length {len(q['explanation'])} outside 5..180")
        if not isinstance(q["fillIn"], bool):
            errs.append(f"{where}: fillIn must be true/false")
        if not isinstance(q["aliases"], list) or any(not isinstance(a, str) or not a.strip() for a in q["aliases"]):
            errs.append(f"{where}: aliases must be a list of non-empty strings")
            continue
        if not isinstance(q["tags"], list) or not (1 <= len(q["tags"]) <= 2):
            errs.append(f"{where}: tags must have 1-2 entries")
        ds = q["distractors"]
        if not isinstance(ds, list) or len(ds) != 3 or any(not isinstance(x, str) or not x.strip() for x in ds):
            errs.append(f"{where}: needs exactly 3 non-empty distractors")
            continue
        accepted = {norm(q["answer"])} | {norm(a) for a in q["aliases"]}
        nd = [norm(x) for x in ds]
        if len(set(nd)) != 3:
            errs.append(f"{where}: duplicate distractors")
        for x, raw in zip(nd, ds):
            if x in accepted:
                errs.append(f"{where}: distractor '{raw}' equals an accepted answer")
            if len(raw) > 40:
                errs.append(f"{where}: distractor '{raw}' longer than 40 chars")
        na = norm(q["answer"])
        if len(na) >= 4 and re.search(rf"\b{re.escape(na)}\b", norm(q["prompt"])):
            warns.append(f"{where}: answer text appears in the prompt")
        lens = [len(q["answer"])] + [len(x) for x in ds]
        if len(q["answer"]) > 2 * max(len(x) for x in ds) + 6:
            warns.append(f"{where}: correct answer is much longer than every distractor (gives it away)")
        if max(lens) > 0 and q["fillIn"] and len(q["answer"].split()) > 5:
            warns.append(f"{where}: fillIn=true but the answer is {len(q['answer'].split())} words long")
    for qid, n in ids.items():
        if n > 1:
            errs.append(f"duplicate question id {qid}")
    for p, n in prompts.items():
        if n > 1:
            errs.append(f"duplicate prompt: {p[:60]}")
    if expect is not None:
        for d in DIFFS:
            if per_diff[d] != expect:
                errs.append(f"expected {expect} {d} questions, found {per_diff[d]}")
    print(f"{path.name}: {len(pack['questions'])} questions " + " ".join(f"{d}={per_diff[d]}" for d in DIFFS))
    return errs, warns


def main() -> int:
    args = sys.argv[1:]
    expect = None
    if "--expect-per-difficulty" in args:
        i = args.index("--expect-per-difficulty")
        expect = int(args[i + 1])
        del args[i : i + 2]
    root = Path(__file__).resolve().parent.parent
    files = [Path(a) for a in args] or sorted((root / "content" / "packs").glob("*.json"))
    if not files:
        print("no packs found")
        return 1
    failed = False
    for f in files:
        errs, warns = validate(f, expect)
        for w in warns:
            print(f"  warn: {w}")
        for e in errs:
            print(f"  ERROR: {e}")
        failed = failed or bool(errs)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
