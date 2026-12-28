# Question pack format

Each theme is one JSON file, `<pack-id>.json`, in one of two folders:

- `content/packs/`: in every edition of the app. `content/play-packs.txt` lists them, and the build of the edition for Google
  Play fails when the folder and the list differ, so that nothing gets in there by accident. A new pack here has to be added
  to the list, and may not be about a franchise, a band or anything else that belongs to somebody.
- `content/more/packs/`: only in the edition from GitHub. A new pack here needs a look in `MoreLooks.kt`.

In the app both end up in `packs/`. Packs generated on a device use exactly the same format. To write a theme of your own, use the simpler text
format in [docs/MAKE_A_THEME.md](../docs/MAKE_A_THEME.md).

```json
{
  "id": "harry-potter",
  "name": "Harry Potter",
  "category": "movies",
  "description": "One short sentence shown under the theme name.",
  "version": 1,
  "questions": [
    {
      "id": "hp-e-001",
      "difficulty": "easy",
      "prompt": "What is the name of Harry Potter's owl?",
      "answer": "Hedwig",
      "aliases": [],
      "distractors": ["Errol", "Pigwidgeon", "Crookshanks"],
      "fillIn": true,
      "explanation": "Hagrid buys Hedwig for Harry's eleventh birthday.",
      "tags": ["creatures"]
    }
  ]
}
```

## Fields

| Field | Rules |
|---|---|
| `id` (pack) | lowercase kebab-case, matches the file name |
| `category` | The heading the theme is listed under, one of the keys below. Required for bundled packs; themes made on a device are listed under "My themes" unless their author named one |
| `id` (question) | `<prefix>-<e\|m\|h\|x>-<NNN>`, unique in the pack. `e/m/h/x` = easy/medium/hard/expert |
| `difficulty` | `easy`, `medium`, `hard` or `expert` |
| `prompt` | One question, at most 160 characters, ends with `?` (or is a clear "Name the..." instruction) |
| `answer` | The canonical correct answer, at most 40 characters. Shown as the correct multiple-choice option |
| `aliases` | Other strings accepted in fill-in mode (alternate names, spellings, with/without titles). May be empty; at most 50, of up to 200 characters |
| `distractors` | Exactly 3 wrong answers for multiple choice |
| `fillIn` | `true` if a player can reasonably type the answer; `false` forces multiple choice |
| `explanation` | One sentence, at most 180 characters, shown after the answer is revealed |
| `tags` | 1-2 lowercase subtopic labels (e.g. `characters`, `places`, `items`) |

## Categories

| Key | Shown as |
|---|---|
| `animation` | Animation |
| `movies` | Movies & pop culture |
| `tv` | TV shows |
| `games` | Video games |
| `music` | Music |
| `sports` | Sports |
| `knowledge` | Knowledge |
| `business` | Business & money |

## Fill-in matching (what the app already forgives)

The app ignores case, punctuation, accents, leading "the/a/an", and extra spaces, and tolerates
small typos. It also treats digits and number words up to twenty as equal (`7` = `seven`).
So aliases are only needed for genuinely different strings, for example `Voldemort` vs
`Lord Voldemort` vs `Tom Riddle`.

## Difficulty calibration

- **easy**: someone who has seen/read/played it once would know.
- **medium**: a regular fan would know.
- **hard**: a dedicated fan who has revisited the material would know.
- **expert**: deep cuts; only serious lore fans would know. Still fair and verifiable, never trick questions.
