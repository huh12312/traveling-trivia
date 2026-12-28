# Make your own theme

A theme is a plain text file of questions. You can write one by hand, or have an AI chat write it for you with the
prompt below, and then add it to the app from a link, from a file or by pasting the text.

## The format

```
Theme: Rivers of the world
About: Long, short, famous and odd.

Easy

Q: Which river runs through Paris?
A: Seine
X: Loire | Rhône | Thames
Why: It flows through the city for about 13 kilometres.

Q: Which river is the longest in South America?
A: Amazon
Also: Amazon River | Rio Amazonas
X: Orinoco | Paraná | Magdalena

Hard

Q: Which two rivers meet at Khartoum?
A: The Blue Nile and the White Nile
X: The Tigris and the Euphrates | The Niger and the Benue | The Congo and the Kasai
```

| Line | What it is | Needed? |
|---|---|---|
| `Theme:` | The name of the theme, once, at the top | Yes |
| `About:` | One sentence shown under the name | No |
| `Category:` | The heading the theme is listed under, at the top: `animation`, `movies`, `tv`, `games`, `music`, `sports`, `knowledge` or `business` | No ("My themes" if left out) |
| `Easy`, `Medium`, `Hard`, `Expert` | A line of its own: the level of the questions that follow | No (Medium if left out) |
| `Q:` | The question, 10 to 160 characters | Yes |
| `A:` | The right answer, at most 40 characters | Yes |
| `X:` | Three wrong answers, with `\|` between them or on three `X:` lines, each at most 40 characters | Yes |
| `Also:` | Other answers to accept when the answer is typed, with `\|` between them | No |
| `Why:` | One sentence shown after the answer, at most 180 characters | No |
| `Type: choice` | Never ask players to type this answer. The app decides for itself when you leave it out: short answers may be typed, long ones are multiple choice | No |

That is all of it. Blank lines and the order of the lines under a `Q:` do not matter. A question with something missing is
left out when the theme is added, and the app tells you which line it was on; the rest still load. A theme can hold up to
1,000 questions.

When an answer is typed the app already forgives capitals, punctuation, accents, a leading "the", small typos and
`7` for `seven`, so `Also:` is only for answers that are really different words.

## Have an AI write it

Paste this into any AI chat, with your subject and numbers filled in. The app has the same text: **Themes → + → Copy the
prompt for an AI chat**. Ask for about 40 questions at a time; longer answers tend to be cut off, and you can ask for
"40 more, none repeated" as often as you like and put the pieces in one file.

```
Write trivia questions for a quiz game about: [YOUR SUBJECT]

Write [10] easy, [10] medium, [10] hard and [10] expert questions.
- Easy: most people with a passing interest would know.
- Medium: someone who follows the subject would know.
- Hard: someone who knows the subject well would know.
- Expert: only an enthusiast would know. Still fair and checkable, never a trick.

Rules for every question:
- One clear question with exactly one right answer that will still be right in ten years.
- Only facts you are confident are true. If you are unsure, leave the question out.
- The right answer is at most 40 characters. Each question is at most 160 characters.
- Three wrong answers that are plausible, clearly wrong, of the same kind and about the same length as the
  right one. Never "all of the above" or "none of the above".
- The question must not give the answer away, and no question may give away the answer to another.
- "Why" is one true sentence of at most 180 characters that adds something the question did not say.
- Add an "Also" line only when people might correctly type the answer in different words.
- Write your own sentences. Do not quote song lyrics, lines of dialogue or passages from books.

Reply with only the questions in exactly this format, inside one code block, with nothing before or after:

Theme: [name of the theme]
About: [one sentence about it]

Easy

Q: [question]
A: [right answer]
Also: [another accepted answer] | [another]
X: [wrong answer] | [wrong answer] | [wrong answer]
Why: [one sentence]

Medium

(and so on for Hard and Expert)
```

Then:

1. **Check the answers.** AI chats state wrong things with confidence. Read every question, and look up the ones you
   do not know.
2. Copy the reply.
3. In the app: **Themes → + → Paste text**, or save it as a `.txt` file and use **From a file** or **From a link**.

The app shows what it read before anything is added: the name, which you can change, how many questions there are at each
level, and what was wrong with those it left out.

## Share a theme

Put the file anywhere that gives it a link: a GitHub or GitLab project, a gist, your own website, Dropbox or Google
Drive (shared so that anyone with the link can read it). In the app, **Themes → + → From a link** takes:

- the link to one file,
- the link to a GitHub or GitLab project, or to a folder in one, to choose from every theme in it,
- `owner/project` as short for a GitHub project.

The link has to start with `https://`, and one file can be at most 1 MB. For a folder the app says how much there is to
download before it does.

The app remembers where a theme came from: open the theme in **Themes** and tap **Check for a new version** to fetch it
again when you have changed it. Questions players added to it themselves stay. A project of themes needs no list or index:
every `.txt` (or `.trivia` or `.json`) file in the folder is offered.

To pass on a theme you have in the app, open it and tap **Share as text** or **Save to a file**. What you get is this same
format.

A theme with the name of one that comes with the app does not become a second one: the app adds the questions it does not
have yet to its own.

Themes you publish are your own responsibility. Write your own questions about things that are true, and leave out
other people's lyrics, scripts, artwork and logos.

## The other format

The app's bundled themes are JSON files (`content/SCHEMA.md`). Those can be added the same way, and so can JSON with
only `name` and `questions`, each question having `q`, `a` and `wrong`. Text is easier to write and to correct.
