#!/usr/bin/env python3
"""Validate question packs in content/packs and content/more/packs against content/SCHEMA.md.

Usage: python3 tools/validate_packs.py [pack.json ...] [--expect-per-difficulty N] [--spoilers]
With no files, validates every pack in both folders. Exits non-zero on any error.

Warnings never fail the run. Among them is how many pairs of questions give each other's answers
away; --spoilers lists the pairs. The game keeps such pairs in a safe order, or apart, by itself
(QuestionSelector), so they only need fixing where a pack has very many.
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
CATEGORIES = ("animation", "movies", "tv", "games", "music", "sports", "knowledge", "business")
CONTENT = Path(__file__).resolve().parent.parent / "content"
BUNDLED_DIRS = (CONTENT / "packs", CONTENT / "more" / "packs")
Q_KEYS = {"id", "difficulty", "prompt", "answer", "aliases", "distractors", "fillIn", "explanation", "tags"}


def norm(s: str) -> str:
    s = unicodedata.normalize("NFKD", s)
    s = "".join(c for c in s if not unicodedata.combining(c)).lower()
    s = re.sub(r"[^a-z0-9 ]+", " ", s)
    s = re.sub(r"^(the|a|an) ", "", s.strip())
    return re.sub(r"\s+", " ", s).strip()


MAX_TAG_SHARE = 0.25
MAX_TAGS = 14
MIN_SPOILER_LENGTH = 4

# The app's own limits, from PackValidator.kt.
MAX_ALIASES = 50
MAX_ENTRY = 200
MAX_QUESTIONS = 1000
MAX_PACK_BYTES = 1024 * 1024


def spoiler_pairs(questions: list[dict]) -> list[tuple[dict, dict, str]]:
    """(a, b, giveaway) where a's prompt or explanation contains b's answer or an alias of it.

    The rule Spoilers.kt applies when a game is put together: whole words, normalised, ignoring
    answers under four characters and plain numbers.
    """
    texts = [(f" {norm(q['prompt'])} ", f" {norm(q['explanation'])} ") for q in questions]
    giveaways = []
    for q in questions:
        answers = dict.fromkeys(norm(a) for a in [q["answer"], *q["aliases"]])
        giveaways.append([a for a in answers if len(a) >= MIN_SPOILER_LENGTH and not re.fullmatch(r"[0-9 ]+", a)])
    pairs = []
    for i, a in enumerate(questions):
        for j, b in enumerate(questions):
            if i == j:
                continue
            hit = next((g for g in giveaways[j] if any(f" {g} " in t for t in texts[i])), None)
            if hit:
                pairs.append((a, b, hit))
    return pairs


def tag_warnings(questions: list[dict]) -> list[str]:
    warns = []
    for tag, n in Counter(q["tags"][0] for q in questions).most_common():
        if n > MAX_TAG_SHARE * len(questions):
            warns.append(f"{n} of {len(questions)} questions have '{tag}' as their first tag (over {MAX_TAG_SHARE:.0%})")
    distinct = {t for q in questions for t in q["tags"]}
    if len(distinct) > MAX_TAGS:
        warns.append(f"{len(distinct)} distinct tags (over {MAX_TAGS})")
    return warns


def validate(path: Path, expect: int | None, list_spoilers: bool = False) -> tuple[list[str], list[str]]:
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
    if "category" in pack:
        if pack["category"] not in CATEGORIES:
            errs.append(f"unknown category {pack['category']!r}; use one of {', '.join(CATEGORIES)}")
    elif path.resolve().parent in BUNDLED_DIRS:
        errs.append(f"bundled packs need a 'category', one of {', '.join(CATEGORIES)}")
    if len(pack["questions"]) > MAX_QUESTIONS:
        errs.append(f"{len(pack['questions'])} questions (over {MAX_QUESTIONS})")
    if path.stat().st_size > MAX_PACK_BYTES:
        errs.append(f"file is {path.stat().st_size} bytes (over {MAX_PACK_BYTES})")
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
        if len(q["aliases"]) > MAX_ALIASES or any(len(a) > MAX_ENTRY for a in q["aliases"]):
            errs.append(f"{where}: more than {MAX_ALIASES} aliases, or one longer than {MAX_ENTRY} chars")
        if not isinstance(q["tags"], list) or not (1 <= len(q["tags"]) <= 2):
            errs.append(f"{where}: tags must have 1-2 entries")
        elif any(not isinstance(t, str) or len(t) > MAX_ENTRY for t in q["tags"]):
            errs.append(f"{where}: tags must be strings of at most {MAX_ENTRY} chars")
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
    if not errs:  # these need well-formed questions
        warns += tag_warnings(pack["questions"])
        pairs = spoiler_pairs(pack["questions"])
        if pairs:
            found = {(a["id"], b["id"]) for a, b, _ in pairs}
            mutual = sum((y, x) in found for x, y in found) // 2
            hint = "" if list_spoilers else "; list them with --spoilers"
            warns.append(f"{len(pairs)} spoiler pairs, {mutual} of them mutual{hint}")
            if list_spoilers:
                warns += [f"{a['id']} gives away {b['id']}: '{hit}'" for a, b, hit in pairs]
    print(f"{path.name}: {len(pack['questions'])} questions " + " ".join(f"{d}={per_diff[d]}" for d in DIFFS))
    return errs, warns


def main() -> int:
    args = sys.argv[1:]
    expect = None
    if "--expect-per-difficulty" in args:
        i = args.index("--expect-per-difficulty")
        expect = int(args[i + 1])
        del args[i : i + 2]
    list_spoilers = "--spoilers" in args
    args = [a for a in args if a != "--spoilers"]
    files = [Path(a) for a in args] or sorted((f for d in BUNDLED_DIRS for f in d.glob("*.json")), key=lambda f: f.name)
    if not files:
        print("no packs found")
        return 1
    failed = False
    for f in files:
        errs, warns = validate(f, expect, list_spoilers)
        for w in warns:
            print(f"  warn: {w}")
        for e in errs:
            print(f"  ERROR: {e}")
        failed = failed or bool(errs)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
