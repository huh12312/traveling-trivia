# Traveling Trivia — visual and interaction design

This is the design reference for the app's UI. It is an original design: the patterns are drawn from
research into how well-regarded quiz and party games handle answer tiles, timers, reveals, lobbies and
scoreboards (Kahoot!, Jackbox, Quizizz/Wayground, Sporcle, Duolingo, Trivia Crack reviews, and
Android's adaptive-layout, haptics and accessibility guidance), not from any one app's look.
Items marked **[J]** are design judgement rather than something with a source behind it.

No franchise artwork, logos or trade dress anywhere: each theme gets an original palette and a generic icon.

## 1. Direction

Night drive: light on a dark road. The look is drawn from the owner's logo (`docs/brand/traveling-trivia-logo.png`): a deep navy
ground, cyan light for what is there, orange for what matters now, thin luminous lines and cut corners like the logo's banner.
Beyond the logo, only the general vocabulary of neon science fiction is used (a horizon, a grid, light that falls off). No film's
lettering, vehicles, characters or suits, and no other quiz product's look.

1. **One task per screen.** A phone screen asks the player to pick, or to type, never both.
2. **Read first, then race.** Never make the player fight an animation while the clock runs.
3. **Never colour alone.** Every state also has a letter, icon or word.
4. **Pace over spectacle.** Interstitials are short and skippable by the host.
5. **Legibility beats atmosphere.** Text sits on a flat surface. Glow and grid stay behind it or outside its edges.
6. **Steps before lines.** What matters is told by how light a surface is, then by one glow. An outline means chosen or pressed, never "here is a card".

**The logo** is on Home, in Settings under About, on the TV page's waiting screens, on the web page and in the README. The launcher icon is
the same artwork: its neon frame is 52 of the adaptive icon's 108 dp, inside the 66 dp circle every mask leaves alone, on the artwork's own
near-black. A drawn outline version (`ic_launcher_monochrome.xml`) serves themed icons. `tools/make_logo.sh` makes every size from the
original; never edit those by hand, and never recolour, crop into or redraw the logo.

## 2. Colour

Settings has **Appearance**: Neon (the default, whatever the system says), Light, and Follow system (Neon when the system is dark). Light
is for bright sunlight and for eyes that prefer dark on light. It has the same shapes and the same accents, deep enough to be text on white, and no glow.

| Role | Neon | Light | Used for |
|---|---|---|---|
| background | #050A14 | #EFF6FB | every screen |
| surface | #0A1424 | #FFFFFF | sheets (Neon), cards (Light) |
| surfaceContainer / High / Highest | #0E1B2E / #12233A / #182C46 | #E6F0F7 / #DCE9F2 / #D0E0EB | cards / Home's second rank / buttons, chips and fields (Neon); Light uses the first for all three of those |
| primary / on | #35E0FF / #002530 | #006880 / #FFFFFF | the main button, the clock, selection, links |
| primaryContainer / on | #073B4F / #C4F4FF | #C2EEFA / #002C38 | selected chips and rows, own row, room code |
| secondary / on | #FFA62B / #261300 | #9A4A00 / #FFFFFF | what matters now: an update waiting, current segment, last seconds, winner, tie-break |
| secondaryContainer / on | #4A2800 / #FFDDB3 | #FFDDB8 / #341700 | hints, update banner, chosen tab |
| tertiary / on | #7DB2FF / #00214D | #1D55B8 / #FFFFFF | the logo's blue, third place |
| tertiaryContainer / on | #123A73 / #D6E5FF | #D8E4FF / #001A47 | the light in the background, a breath of it in hints |
| success / on | #5CE68A / #00301A | #0B6B3A / #FFFFFF | right |
| successContainer / on | #083722 / #C6F9D6 | #C3F0D2 / #00391C | the banner for right |
| error / on | #FF8A94 / #48000D | #B3142D / #FFFFFF | wrong, errors |
| errorContainer / on | #4E0A18 / #FFDADD | #FFDADD / #41000A | the banner for wrong |
| onBackground, onSurface | #E6F6FF | #071523 | text |
| onSurfaceVariant | #A8C3D8 | #3A5266 | quiet text |
| outline | #5A87A8 | #54738B | edges of things to press, 3:1 |
| outlineVariant | #21405C | #B5CBDA | slider tracks and, with more contrast, the edge of everything at rest |

`Color.kt` fills every Material role. `ColorSchemeTest` holds each text role to 4.5:1 on every surface it can land on, and `outline` to 3:1.

**More contrast:** with the system's contrast at medium or above (Android 14 and later), Neon gets a black ground, white text and brighter
lines, Light gets black text and darker lines. Nothing glows, the background is one flat colour, and every card and control gets a plain edge all round.

**Answer tiles.** An open tile is outlined in its colour over a breath of it, with the answer in ordinary text colour. The picked tile fills with the
colour. The badge is always filled.

| Tile | Neon edge / inside | Light edge / inside | Badge shape |
|---|---|---|---|
| A | Blue #2E9BFF / #102A47 | #1533C9 / #EAEDFA | circle |
| B | Yellow #FFD61F / #313323 | #7D5C00 / #F3F0E8 | hexagon |
| C | Magenta #FF35A8 / #311939 | #7A0550 / #F3E8EF | square |
| D | Ice #BCF8FF / #263847 | #007894 / #E8F3F5 | four-point star |

- Text on a tile, open or picked, is at least 4.5:1, and an edge at least 3:1 against both sides.
- Each tile shows its letter inside its badge shape, so colour is never the only cue. The four also differ in brightness, and stay
  apart under simulated colour-vision deficiencies (`PaletteMathTest`).
- No tile is green, so none reads as "correct" before the reveal. None is orange, which means "now".

**Bundled themes [J].** On dark surfaces a theme's badge is one step of the surface with a breath of its colour, and the icon takes that colour
*calmed*: six tenths of its strength and half as far from a shared brightness, measured in OKLab (`PaletteMath.calm`). Sixty at full strength side by side are a rainbow; calmed, they are a set,
and themes under the same heading still differ, also the pale ones that differ by brightness and not by hue (`PaletteMathTest`). The table's neon colour at full strength is for where one theme stands alone. On light surfaces the icon takes the
palette's first colour, over a breath of it. Every badge has the banner's two cuts in proportion to its size, and the same faint edge of its own colour.

| Theme | Neon | Light palette (primary, dark, accent) | Icon |
|---|---|---|---|
| Harry Potter | candlelight #FEDB74 | ink #1E2A4A, gold #D9A441, parchment #EBDDB8 | wand with sparkles (`AutoFixHigh`) |
| Sailor Moon | petal #FFA8D0 | rose #C73A7C, midnight #1B1F5E, cream #FFE9A8 | crescent (`Bedtime`) and star |
| Lord of the Rings | moss #71AB57 | moss #4F6B3A, slate #2E3436, bronze #D9953F | mountain range (`Landscape`) |
| Pokémon | meadow #35BB6E | meadow #2A7D3C, spark #F6C945, pond #1F7A99 | paw print (`Pets`) |
| Disney | twilight #9F99FE | twilight #5B3FA8, night #1D1B4C, starlight #F4D58D | wishing-star sparkles (`AutoAwesome`) |
| Cars | brake light #FB6106 | asphalt #3A3F47, signal red #D9412B, lane yellow #F4C542 | finish flag (`SportsScore`) |
| Shrek | swamp lily #ADC806 | swamp #5F7318, mud #3A2E1E, lily #E9D97A | fairy-tale castle (`Castle`) |
| Frozen | glacier #09BBCF | glacier #1F6CA6, fjord #14284B, frost #DDF1FA | snowflake (`AcUnit`) |
| Pixar | lagoon #33E9D9 | lagoon #0E7C86, dusk #17324A, sunbeam #FFD166 | friendly robot (`SmartToy`) |
| Super Mario | coral #FF9083 | brick red #B52B2B, soil #5A3A22, coin #F7C948 | gamepad (`SportsEsports`) |
| The Legend of Zelda | glade #80E8C1 | bronze #8A5A1C, deep wood #1F3A2E, glade #BFE3D0 | shield (`Shield`) |
| Futurama | apricot #FFAF73 | ember #D3340A, plum #3B1D4A, mint #C9F2E7 | rocket (`RocketLaunch`) |
| Rick and Morty | orchid #E06ACF | orchid #B21FA6, aubergine #2A1540, apricot #FFD9A0 | spiral (`Cyclone`) |
| The Matrix | aqua #52FBF0 | petrol #054E4E, ink #1B1F24, linen #E8D9B5 | terminal prompt (`Terminal`) |
| Marvel Movies | cherry #FF6B7E | wine #6E0C1E, damson #2B1626, peach #FFCF99 | lightning bolt (`Bolt`) |
| DC Movies | dusk blue #599DE2 | harbour #2F5F9E, night #1C2230, cream #F3EBC8 | city skyline (`LocationCity`) |
| 2000s Movies | lavender #B7A9FE | lavender #7166B3, night #23233F, apricot #FFE0B8 | clapperboard (`Movie`) |
| Entertainment | copper #E58F3C | terracotta #AD5837, maroon #3B1A22, butter #FFE9B0 | theatre masks (`TheaterComedy`) |
| Pop Culture | bubblegum #F888D7 | raspberry #B21B52, plum #3A1230, lemon #FFE27A | flame (`Whatshot`) |
| The Big Bang Theory | rosewood #E989A7 | rosewood #9E4C5C, navy #2C2A4A, custard #FFE3A3 | linked nodes (`Hub`) |
| Battlestar Galactica | steel #97AFE3 | gunmetal #646B87, midnight #1A2130, peach #F7D3A6 | satellite (`SatelliteAlt`) |
| Breaking Bad | straw #DAD154 | sand #7D6946, cactus #2F3B1F, straw #F5E08A | microscope (`Biotech`) |
| American History | chestnut #C88761 | chestnut #6F3A24, navy #22304F, parchment #F0DFC0 | columned building (`AccountBalance`) |
| World History | mulberry #F0B4F0 | mulberry #4F1F48, dusk #2A1D2E, vellum #E9D3A8 | quill and scroll (`HistoryEdu`) |
| Geography | fern #7FF18F | fern #397E0C, pine #1D3322, sand #F6E3A1 | globe (`Public`) |
| Science & Nature | ice #A3EBFF | petrol blue #0B5270, ink #10314A, lime #D4F27A | flask (`Science`) |
| Artificial Intelligence | ultramarine #8788FC | ultramarine #4030DC, midnight #1A1A55, mint #A8F0E0 | chip (`Memory`) |
| Arts & Literature | crimson #F25D88 | crimson #CE2149, ink #2B2238, blush #FFE6C7 | painter's palette (`Palette`) |
| Sports & Leisure | sky #7EB7FE | cobalt #1767D4, navy #14264F, lime #D9F36B | tennis racket and ball (`SportsTennis`) |
| International Cuisines | mustard #CCAA05 | paprika #B45400, cocoa #3D2314, saffron #FFE08A | fork and knife (`Restaurant`) |
| Financial Services | mint #62D28A | bottle green #08421C, spruce #12302A, gold #F2D479 | piggy bank (`Savings`) |
| Corporate America | mauve #CC83D2 | mauve #94498A, aubergine #241C33, peach #FFD3B0 | briefcase (`BusinessCenter`) |
| 2010s EDM | ultraviolet #C06BFE | ultraviolet #5A17D2, midnight #1E1238, mint #B8F5E6 | headphones (`Headphones`) |
| Classic Rock | amber glow #FB9A61 | tobacco #7E3E1A, walnut #2A1A16, cream #F3DDB0 | loudspeaker (`Speaker`) |
| Pop Hits | sherbet #E099D8 | magenta #C2197B, plum #33143A, peach #FFE3C2 | music note (`MusicNote`) |
| Hip-Hop & R&B | lime #A9E842 | olive #5A6709, soot #22261A, sand #F2E3B3 | microphone (`Mic`) |
| 80s Pop Culture | laser violet #EE56FD | violet #8F0FA2, night #25123F, ice #BDF3F0 | radio (`Radio`) |
| 90s Pop Culture | spearmint #1DE499 | bottle green #0C5B21, ink #16283A, peach #FFD9C2 | compact disc (`Album`) |
| Star Wars | starlight #C9DBFF | hull grey #5D6470, void #171B26, dust #F6E2CF | star in a disc (`Stars`) |
| Friends | wisteria #B381FF | wisteria #6C46AA, aubergine #2B2140, latte #F7DFC1 | coffee cup (`LocalCafe`) |
| The Office | sage #A8D8C8 | spruce #39675E, slate #1D2B2C, paper #F4EBD2 | printer (`Print`) |
| Game of Thrones | ember #FC7C22 | rust #8A2C0D, char #261A1A, ash #E6DFD3 | fortress (`Fort`) |
| The Simpsons | butter #FFE753 | ochre #966C1E, cocoa #36281A, cream #FFF0C9 | sofa (`Weekend`) |
| Video Games | periwinkle #7D99F2 | cobalt #3351B8, midnight #171E40, mint #C6F5DA | direction pad (`Gamepad`) |
| General Knowledge | citron #E3FF2E | olive #48591D, forest #20281A, vanilla #FBEBB5 | light bulb (`Lightbulb`) |
| Animals | marigold #FFCE1F | bronze #856A03, bark #30280F, straw #FFF1C4 | rabbit (`CrueltyFree`) |
| Space & Astronomy | nebula #D886FE | nebula #59228B, deep space #170F2E, sunrise #FFE1B0 | rocket standing upright (`Rocket`) |
| Mythology | marble #F3ECB8 | stone #6A6253, basalt #2A2622, marble #F2E6C6 | storm cloud (`Thunderstorm`) |
| The Human Body | peach #EFB99A | rose #8F3A4F, garnet #33161F, blush #FFDCCB | heart monitor (`MonitorHeart`) |
| Technology & the Internet | jade #79CAA8 | jade #116F5E, deep teal #10292B, lime #E3F5B8 | screen and phone (`Devices`) |
| NFL Football | leather #C98F3E | saddle #66451F, peat #2B1D12, chalk #F5E9D0 | American football (`SportsFootball`) |
| World Soccer | turf #58FDB7 | pitch green #13703E, hedge #12291F, floodlight #F3F0C4 | soccer ball (`SportsSoccer`) |
| Bluey | sky #A6CBFF | heeler blue #2F6FB5, dusk #14233F, biscuit #FFE3B8 | family house (`Cottage`) |
| The Mummy | linen #BFBBA3 | sandstone #7A6A3A, tomb #2A2418, papyrus #F4E6C2 | compass (`Explore`) |
| Corporate Jargon | memo blue #2693FF | boardroom blue #1D5FBF, after hours #121E3A, sticky note #FFDDB8 | speech bubbles (`Forum`) |
| Studio Ghibli | camphor leaf #30BA3C | forest #2F6B3A, shade #1B2A1E, rice paper #F3E9C6 | trees (`Forest`) |
| Avatar: The Last Airbender | cloud #F3F6FF | saffron #A8501A, ember #2B1A12, mist #DCE9F5 | gust of wind (`Air`) |
| SpongeBob SquarePants | kelp #24F684 | reef #0B7A4B, deep water #0F2A2A, sand #FFE49A | bubbles (`BubbleChart`) |
| Jurassic Park | fern #9CFF2A | jungle #3F6212, undergrowth #1F2414, amber #FFC857 | fence (`Fence`) |
| Indiana Jones | parchment #FFFFDE | saddle leather #7A4A22, crate wood #2A1C12, old map #F2DDB0 | folded map (`Map`) |
| 90s Movies | rental-store teal #00CFE1 | grape #6A2FA0, midnight #1C1638, ice #9BF0F2 | camcorder (`Videocam`) |
| Star Trek | console teal #06C9AE | deep space blue #1D4E8C, void #101F2B, starlight #F4E9C8 | starburst (`Flare`) |
| Stranger Things | torch beam #FFFF87 | brick #8E1B1B, cellar #1E1418, bulb #FFF3A6 | flashlight (`FlashlightOn`) |
| Minecraft | meadow #87DB4B | stone #4F5A63, cave #20262B, torchlight #FFD98A | cube (`ViewInAr`) |
| The Beatles | sky #45C3FF | marine #2B4C9B, night #161B36, sunshine #FFE066 | piano keys (`Piano`) |
| NBA Basketball | hardwood #FFAE1E | burnt orange #A8430F, scoreboard #2B1810, maple #FFD9A0 | basketball (`SportsBasketball`) |
| Dinosaurs | cycad #63A812 | moss #4A6B0F, peat #23281A, amber #F4D27A | egg (`Egg`) |
| US Presidents | ballot blue #0CB1FC | navy #1F3F7A, ink #141C33, ivory #F4EBD0 | ballot box (`HowToVote`) |
| Words & Language | highlighter #FF28FF | magenta ink #A0238F, blot #2A1633, paper #FFF1C9 | two scripts (`Translate`) |

Each neon colour is at least 4.5:1 on every dark surface, so it can also be text. Each light primary takes white text. Avoid trade-dress cues (bolt-and-glasses, house colour pairs,
red-and-white ball, ring script, red cap with a letter, three stacked triangles, a desk lamp, a
bat or a lettered shield, green code rain, a green portal, periodic-table tiles). The general-knowledge themes stay clear of
board games too: no wedges or pies, and none of them has the colour a well-known trivia game gives its subject. An icon is used
once. Themes under the same heading have clearly different first colours.

**Generated themes [J]:** hue = hash(pack id) mod 12 × 30°, stepping 30° past any installed theme
within 30° (once the bundled themes fill the wheel, only past other generated ones); derive the theme colour from that hue at a saturation/lightness that takes white text at
4.5:1 or better; the icon is the theme's initial letter.

## 3. Type, shape and light

- **Fonts:** Oxanium for display text, headings, buttons and numerals; Atkinson Hyperlegible Next for questions, answers
  and body. Oxanium's cut corners match the logo's banner, its letters stay open at small sizes, and its digits are truly tabular. It is never used for a
  question, an explanation or a paragraph. Both are bundled in `res/font` (downloadable fonts need Play services), and again for
  the TV page. Keep each font's licence file in the repo.
- **Sizes [J]:** question 22/28sp, 28/36sp from 600dp width, 18sp beyond 140 characters; answers 18sp
  SemiBold; timer numeral 20sp; score rows 16sp; points delta 28sp; winner 45sp. Use tabular
  (fixed-width) digits wherever a number counts up or down.
- **Labels:** the heading over a group is 13sp Oxanium capitals, tracked 0.08em, in quiet text (`SectionTitle`). A heading inside a card is a title in
  ordinary case. Two sizes of the same thing never sit next to each other.
- **Rhythm [J]:** everything sits on 4dp, most of it on 8: 20dp screen margins and card padding, 12dp between cards, 28dp before a new group, 8dp
  between chips.
- **Shape [J]:** corners are cut, not rounded, at three sizes: 8, 14 and 20dp. Things to press or type in are cut at all four corners (buttons 14, chips,
  fields and text buttons 8). Things that hold content take the logo's banner: cut at the top start and bottom end, square at the others (rows and
  badges 14, cards, dialogs and sheets 20). Podium blocks are cut at the top. Avatars, switches, radio buttons and the four answer badges keep their own shapes.
- **Surfaces:** ground, sheet, card, control: each a step lighter than what it lies on in Neon. In Light cards are white on a tinted ground and controls
  are tinted on the card. Ask `cardColor()`, `sheetColor()` and `controlColor()`; do not name a scheme role. A sheet is a
  `TriviaSheet`, which stops below the status bar, and a dialog a `TriviaDialog`.
- **Edges:** at rest a single pixel that catches a little light along the top and fades down the sides (`quietEdge`). 1dp of primary (`litEdge`) means
  chosen, focused, or the one card that matters. A pixel of orange (`attentionEdge`) means news. Selected list rows are filled, without an edge. Answer tiles keep their 2dp.
- **Buttons, three ranks:** *primary*, solid cyan with a glow, one per screen; *secondary* (`TONAL`), the control step with a cyan label; *tertiary*, a text
  button, or `OUTLINED` with a quiet edge where it stands beside another button. A button that is off keeps its shape and size and loses its colour and glow.
- **Chips** are 40dp high in a 48dp target. The tick takes the place of padding, so choosing one never moves the others. They wrap (`ChipRow`), or
  scroll in one row that fades out at the cut-off end (`fadingEdges`).
- **Glow:** light spills only from what the player should look at first: the main button, the locked-in answer, the correct answer, the room code, the
  winner. At most two or three on a screen, never on body text. `Modifier.neonGlow` is a crisp shape, a tight bright halo and a wide faint one. The halos are
  blurred once, in software, into small cached masks and then only stretched, so they cost the same on Android 8 as on 16. A glow draws outside its bounds: never put
  one in something that clips (`Surface`, `clip`), and fade it with `CompositingStrategy.ModulateAlpha`, or it is cut off square.
- **Ground:** every screen lies on `Modifier.nightGround`: a slow gradient, one soft light at the top right, and still grain so that neither shows bands. Home, the
  lobby and the final scores have `Modifier.neonHorizon` instead: a light behind a hairline horizon and a faint floor of squares running to it. On Home the
  horizon is where the logo stands. It runs right across, brightest under the light and gone at the sides. Both are drawn once, into a layer, and nothing in them moves. The app has no light trails: next to the logo's own they
  looked like clip art. The TV's waiting screens still have the older horizon with trails (`tv.css`). No question screen has a horizon.
  Put a horizon beside what moves on a screen, not around it, or every step of the movement draws it again.
- **The logo on Home** is the artwork as it is, 216dp, with the rest of its frame's glow drawn around it so that the light ends in the screen and not at the picture's edge.
- **The ground of a game** (`Modifier.playGround`): question screens have a darkening ground, one wide, very soft light in the theme's own colour above
  the question, and a fine grain that keeps the gradient from banding. One ground lies under the whole game, so nothing flashes between two screens.
  It is flat with more contrast.
- **Surfaces in a game:** the reveal panel, score rows, awards and the room-code card are told from the ground by a step in tone, not by an outline. Answer
  tiles keep their edge, because they are what can be pressed.

| Do | Don't |
|---|---|
| Put text on a flat surface | Put body text on the grid, a gradient or a glow |
| Keep orange for what matters now | Use orange to decorate |
| Let one thing on a screen glow the most | Outline what is merely there |
| Pair every colour with a letter, icon or word | Tell right from wrong by colour |
| Take colours from the scheme | Write a hex value in a screen |
| Pressed state scales to 0.97 | Animate a glow |

## 4. Screens

Width classes: compact < 600dp, medium 600–839, expanded 840+. Reading columns cap at 640dp.

**Home** — One primary, Play solo, 68dp. Under it a quiet "Quick play" row with a summary of what it starts, once a solo game has been set
up before; hidden until then, and its place is kept while the themes load. Hosted games keep their own settings and never change it. Then Host a game and
Join a game as a pair, then Themes and Settings as text buttons; an update waiting is an orange badge inside Settings. On a phone the logo is up and the actions
are down by the thumb. On its side: logo left, actions right. Wide tablet: the logo on the middle of the screen, under it the actions left and nearby
games right, both starting at the top of Play solo, so joining is one tap; the right side says it is looking when there is nothing to join. Above 1.3× text the pairs stack.

**Theme picker** — One theme per row, 60dp or taller: a 40dp badge, the name (up to two lines) and a quiet line with the
question count and where an own, saved, fetched or extended theme came from. One column on phones, two on their side or on an upright
tablet, three on a wide one (`GridCells.Adaptive(320.dp)`, 440dp when the font is large); pulsing shapes while themes load.
When choosing, the whole row is a checkbox: a tick and a tinted row show it is on, and the overflow button or a long-press
opens the theme's details. From Home a tap opens them. TalkBack stops once per row, with the details as an action. Sticky
"3 themes · Next" bar; "Add a theme" as the last row of the full list and of "My themes", and as a + in the top bar. A search
field and one row of chips stay put above the list (side by side on tablets and in landscape):

- **Chips:** All, "Selected (3)" once anything is, then the categories that have themes: My themes, Animation, Movies & pop culture,
  TV shows, Video games, Music, Sports, Knowledge, Business & money. One at a time; the row scrolls sideways. A theme made or saved here is
  under My themes, unless its author named one of the other categories. TalkBack reads "Animation, 8 themes".
- **All, no search:** the same categories as headings, each list by name, ignoring a leading "The". A heading shows
  how many themes it has ("2 of 8" once some are selected), stays at the top while they scroll, and folds them away when
  tapped. All start unfolded; a chip or a search shows its themes either way. When choosing, a heading has "Select all" / "Clear".
- **Searching:** one list by name, with the number found. Each word typed has to start a word of the theme's name or category, or be
  the name's initials ("ai"); case and accents do not matter. It searches within the chip that is on. Nothing found offers "Clear
  search", and "Search all themes" if a chip is what hides the matches.
- **Selected** shows only the selection, with "Clear".
- On phones the bottom bar makes way for the keyboard; tapping a theme or dragging the list puts the keyboard away.
- Wherever several themes are named (setup, lobby, Quick play), they are in the same name order.

**Add a theme** — The + opens a sheet with one row per way in: Make one with AI (not in the edition for Google Play), From a link, From a file, Paste text; and How to write
a theme, which leaves the app and says so with its icon. "Copy the prompt for an AI chat" stands above Paste text and leaves the sheet
open, so the reply can go in with the next row; its own second line says that it is copied. The link, the file and the text share one screen that takes one step at a time, and Back
undoes one step:

- **Form:** one field and "Next", or Android's own file screen. The app names no places to get themes from. What went wrong stands in a
  card under the field, as a sentence that says what to do next; what was typed stays.
- **One theme:** its name in a field (required), its sentence, the four level counts of the theme's details, and a line on what adding it does if it is here already.
  Problems come last, each with its line in the text; more than three fold away behind their number. The button says which it is:
  "Add theme", "Update theme" or "Add new questions".
- **A folder:** the picker's rows with checkboxes, then its sub-folders. The selection carries across folders. The bar says how much there is to
  download before anything is ("3 themes, 310 kB to download"), or the most it can be when the site does not say.
- **Adding:** a bar, the theme's name and Stop; what has been added stays. Then one row per theme with what became of it, those that failed with a reason and
  "Try again" for them.

An own theme's details add "Share as text" and "Save to a file", and for one from a link its address and "Check for a new version", with the
outcome in a sentence under the button.

**Game setup** — Phone: one scroll with a question-count slider (5–30, marked every five), difficulty chips, answer mode,
timer. Multiplayer adds how the game moves on and "Tie-break if scores are level" (on by default).
Expanded: 70/30 supporting pane, controls left, live summary and Start right.

**Loading** — The play screen in outline: the same four tiles with their letters, bars where the question will be. The first question fills them
in where they stand; nothing is swapped.

**Reading lead-in** — The prompt shows first and the clock has not started. The timer bar draws itself in and then stands full and
still; tiles are outlines with their letter badges and a bar where the text will be; the text field is disabled and says so.
Answers open, with a soft sound, only when the game says the clock is running: each tile then takes its colour and its text, one shortly after
another. Typed answers get half as long again, so the timer always uses the round's own length.

**Progress** — One segment per question, up to 30 in one row (its own row on an upright phone, inside the
top bar elsewhere), with "4 / 10" beside it and "Question 4 of 10" for TalkBack. The current segment is
orange and taller. Solo colours the past ones: right is tall green, wrong is a thinner red line, missed is a
hairline, so height says it too. Multiplayer only fills them. Tie-breaks add no segment; the label becomes
"Tie-break 1". The top bar also has a one-tap sound toggle.

**Question, multiple choice** — Phone: progress and timer bar on top, four stacked tiles (64dp minimum, 12dp gaps) at the bottom, within reach of a
thumb, and the question in between, a little above the middle of what is left. Short questions are set larger. Tablet: 2×2 grid, 88dp tiles, and in
multiplayer the scoreboard beside the question from the start. One tap locks
in: the tile fills with its own colour and gets a lock, the others dim. In multiplayer "Locked in" has its line under the tiles from the start, so that
answering moves nothing.

**Question, typed** — Question pinned on top; one 56dp auto-focused field (480dp wide on tablets),
`imePadding`, keyboard action submits, autocorrect off. Near-miss spellings are accepted and the
reveal says "Accepted as …".

**Answer reveal** — The same tiles, in the same order. Success sweeps across the right one, its edge leaning like the cut corners, and its text turns
dark exactly where the green has got to; then a tick. A wrong pick gets an error outline and a cross, the rest go neutral. The panel comes up from below and pushes the
tiles and the question up ahead of it: one movement, no jump. Where the
tiles scroll, the correct one is brought into view, along with the player's own pick if both fit.
The panel is a neutral raised surface; only its rail, icon, title and points carry the verdict's colour.
It has the verdict word, points (with the speed/streak split), canonical answer, explanation, and
"Flag question". The
button to move on is pinned; at large font sizes the text above it scrolls. Verdicts come from small pools
of original phrases, chosen from the question id so everyone in a room sees the same one and it never
reshuffles. Running out of time is its own outcome: a stopped-clock icon and a neutral rail, never red.

**Who picked what (multiplayer reveal only)** — Small avatars on the tile each player chose, your own first
and ringed, five at most and then "+3". Typed rounds list what each player wrote with a tick, a cross or
"No answer". In a room every player has a different avatar colour, and players who share an initial show
two letters.

**Answer, then scores (phones)** — The answer stays 3.5 to 7 seconds depending on how much there is to
read, longer if the system's accessibility timeout asks for it, and shorter only when the game itself moves
on sooner. Touching or scrolling holds it; a tap skips ahead; the tabs, which take the place of the clock, switch back and forth. Tablets show
both at once.

**Tie-break** — When first place is shared, the reveal says a tie-break is next. The round opens under an
orange "Tie-break!" banner that names who is playing off. Everyone else sees the same question with inert,
neutral tiles and "You're watching".

**Flagging** — Asks why: wrong answer, more than one right answer, unclear wording, out of date, or (typed
answers only) "My answer should have counted", which keeps what was typed. A flagged question is not asked
on this device again. Settings lists them, with "Bring it back", "Share report" (share sheet, plain text with
times seen and times right) and "Open an issue" (a prefilled public GitHub form, under 6,000 characters).
In the edition for Google Play the last one is "Send by email", and the shared report keeps to the flagged questions. Nothing is sent by itself.

**Scoreboard (multiplayer, part of the reveal)** — all eight rows (rank, avatar, name, score, delta),
own row tinted; 52dp rows, 64dp and 560dp wide on tablets. Host can skip ahead.

**Final results** — Podium for the top three above the full list; side by side on tablets. Players level on
points stand level on the podium. If the host moves on while a player is reading "Review answers", they are
taken back to the game. Awards: Most correct, Fastest finger (mean time over right answers) and
Longest streak (two or more); ties share an award, and one with no real winner is left out. A device that
joined late leaves out the two that need every round. Solo shows a strip of numbered right, wrong and
out-of-time chips instead; tapping one opens the review at that question. Actions:
Play again (same settings), New game, Review answers.

**Lobby, host** — Room code at 57sp with the address beneath, and the players right under it, so that whoever comes in is seen to come in; the other
ways to join follow. Someone who leaves fades where they stood, and then the others close up. Tablets put a
4×2 player grid on the right. The game-settings summary stays visible.

**Lobby, joiner** — Nearby games list (host name, themes, 3/8); fallback form with an address field
and four auto-advancing letter boxes for the code. Nickname pre-filled as adjective + animal. Then
"Waiting for Sam to start". A "Coming up" card shows the host's current themes, question count, difficulty,
answer type and timer, updating as the host changes them, with a friendly placeholder until there are any.

**Create a theme** — Name and optional notes, then named stages (Researching, Writing, Checking) with
live status; cancellable. "Double-check questions" (on by default) has a second pass re-answer every question;
the cost confirmation includes it; survives leaving the screen. Then a review list before saving.

**Settings** — List on phones; list-detail on expanded. Groups: Player; Appearance (Neon, Light, Follow system); Play (timer, sound, haptics); Voice;
AI provider (Claude, OpenAI, OpenRouter; masked key; "Test key"; model); Help and feedback (How to play,
Flagged questions); App updates; About, with the privacy policy. Removing a key asks first. The edition for Google Play has no AI provider and no App updates.

**Voice** — In Settings: "Read questions aloud" (off until first turned on, then remembered), "Wait for the voice before
starting the clock" (on), "Read explanations too" (off), the voice with "Test voice", and three speeds. Picking a voice plays it. The host's lobby has the
same switch, with what is in the way under it; during a game it is a button beside the sound toggle, for the host only.
What is said and when is in [VOICE.md](VOICE.md).

**App updates** — Installed version, "Check for updates", and one outcome in the same card: up to date, a newer
version (size, plain-text notes, "Download and install"), or what went wrong and a way on. A download shows a bar
and Cancel. If the player has left the app or started a game or an AI request meanwhile, it waits at "Install now" instead of closing the app
under them. A known update puts a small download mark on Home's Settings button and a banner at the top of
Settings; the daily check is otherwise silent, failures included. "Open the release page" is always there.

**Hints and How to play** — Four one-time, dismissible hints where they matter: speed bonus and streak
bonus on the first reveal that earns one, typed answers in setup, joining on the join screen. "How to play"
covers the same ground. Its numbers are read from the scoring rules, never written out by hand.

## 5. Motion and feedback

Everything that moves takes its times and curves from `ui/motion/` (`Motion`), never from a number in a screen.

| | Time | Curve |
|---|---|---|
| Press | 90 ms | |
| Leaving | 120 ms | speeds up |
| Small changes | 180 ms | moves: eased at both ends |
| Panels, a question coming in | 280–360 ms | arrives fast, settles slowly |
| Between parts of one arrival | 50 ms | |
| Counting | 600 ms | |
| Celebration | 1.5 s, once | |

- **Fades have their own curve.** On the arriving curve a fade is over in two or three frames and looks like a cut, so opacity uses a gentler one
  (`Motion.Appear`) while position keeps the other.
- **Motion never holds the game up.** What is shown follows the latest snapshot; the new screen is there and takes touches from its first frame, and
  what is leaving takes none and is not read out (`Handover`). No clock, rule or tap waits for an animation.
- **One arrival, one clock.** The parts of a question or of the results ask one `Choreography` how far along they are, so dropped frames cannot
  pull them apart. It plays once: not after a rotation or on coming back.
- **Nothing jumps.** What changes size pushes its neighbours gradually, and room for something that will appear is kept from the start.
- **Between screens:** a fade-through with a slide of a fourteenth of the width, the other way round on the way back. Entering a game and reaching the results
  come a little towards the player instead.
- **Timer [J]:** a trail of light with a bright tip drains in primary. For a player who has not answered yet, the last 5 s turn it orange and then red,
  with a numeral and one soft swell a second; no flashing. Those seconds also tick (light haptic and sound). Reduced motion stops the swell, not the ticks
  or the colour. Solo offers "no timer".
- **Reveal [J]:** the right tile is filled in 360 ms and its tick pops in as the sweep gets there; a wrong pick shakes ±6dp, once to each side in
  460 ms; 200 ms in, the panel starts up and is there after another 360 ms.
- **Score:** counts up over 600 ms, starting with the reveal so it never gives the answer away, with one small pulse of the total. Streak badge from three in a row.
- **Results [J]:** the only overshoot meant to be noticed is the winner's podium block, once, with one burst of short streaks of light in the scheme's own colours
  (`Modifier.burst`). Solo gets the burst for half right or better.
- **Haptics and sound:** `HapticFeedbackConstants.CONFIRM` / `REJECT` for right and wrong, a key-press
  tick on lock-in, a double pulse for out of time; never long buzzes. Silent whenever the app is not in front. Sound is on by default at the media
  volume, with the toggle in the top bar and in Settings. Eleven short original effects; one per moment, so
  a streak of three or more replaces the "correct" sound rather than adding to it.
- **Press:** 0.97 and a lighter tone within 80 ms, on everything that has a surface.
- **Home's entrance [J]:** once per launch: the logo, its line, then the actions from the top down, each fading in and settling 14dp, 760 ms in all. Everything can be
  tapped from the first frame. Coming back to Home shows it as it was left.
- **Reduced motion [J]:** when the system animator scale is 0, every state is simply there in its final form: nothing slides, counts, shakes or bursts.

## 6. Multiplayer

- **Presence:** an avatar strip with a tick as each player locks in, never showing which answer. The
  round ends early once everyone has answered.
- **Losing the connection:** the last question stays up under a "Reconnecting…" pill, with input closed and a note
  saying so. An answer is "locked in" only once the game confirms it; until then it is being sent. One lost with
  the connection is sent again on return if its question is still open, and otherwise did not count.
- **Speed bonus:** show the split ("Correct 200 + Speed 64 + Streak 20"); the timer bar doubles as the
  bonus meter.
- **Scoreboard [J]:** show all eight players. Staging, from when the scores come into view: old order; the points of the round appear and scores count up over 600 ms;
  rows slide to their new places, the ones moving up passing over the others; rank arrows; your own device adds "40 behind Sam".
- **Podium [J]:** third at 200 ms, second at 520 ms, first at 960 ms, each block rising out of the floor with its player on top; then the headline, the
  awards and the list.
- **Removing a player:** host only, because anyone nearby can walk in. In the lobby each other player has an ×;
  during a game one quiet button beside the scoreboard and final-scores headings opens a list to pick from, so the
  rows and the question itself stay uncluttered. Both ask first. The player vanishes for everyone, from the
  scores too (someone who leaves by themselves mid-game stays, greyed out), and their device reads "The host removed
  you from the game". The room refuses that device for as long as it is open (it remembers the last 32). It is known by
  an id derived from a secret of the install and the room code, so reinstalling the app gets round it.
- **Without Wi-Fi:** a Bluetooth guest is just a guest; nothing after the join list looks different. The host
  lobby has one switch, "Let friends join without Wi-Fi": off until first turned on, then remembered. Under it goes
  one status line ("Bluetooth on") or the one thing in the way, with a button to the right system screen. With no
  Wi-Fi address the room-code card points to Bluetooth instead of showing an empty address.
- **Finding Bluetooth games:** they share the list with Wi-Fi games on the Join screen, marked "Bluetooth" and
  without a player count, which is not known until you join. A room found both ways shows once, as a
  Wi-Fi game. Permission is only asked for on a tap; until then, or after a refusal, a quiet row offers it. The search
  stops while connecting and connected. Home does not search over Bluetooth. Without Google Play services
  the feature is absent; "How to play" says why.
- **One tap tries every way in:** being listed does not mean being reachable (guest Wi-Fi that keeps devices apart, a
  VPN that swallows local addresses). A tap tries the addresses found by mDNS, then the others the host advertises
  (TXT entry `addrs`: up to 4 IPv4 addresses, comma-separated, Tailscale included), then Bluetooth if the room was seen
  that way too. An address gets 4 s to connect when there is something else to try. Any answer from the host, a refusal
  included, ends the search. After the first failure the connecting screen adds "Trying another way to reach the
  game…"; an error appears only once everything has failed. Reconnecting starts with the way that worked, then tries
  the rest, but Bluetooth in place of a network only after 5 s. An address typed by hand is tried alone.
- **How it is wired:** Nearby Connections in a star around the host, one message per payload, behind the small
  `NearbyRadio` interface (`app/.../net/nearby/`). The room code and game handshake decide who gets in, as on Wi-Fi.
  The host keeps listening for 6 s after closing, so a guest who had dropped out still hears how it ended.
- **Keeping the host's themes:** a host with own themes, or own additions to a bundled one, in the game gets a switch in the
  lobby, "Let friends keep my themes" (on by default, remembered), with what is being shared below it. Guests get a card
  in the lobby and on the final scores with **Save** per theme; nothing is saved without a tap. During a game a line under
  the scores says it can be saved afterwards, because a theme holds the game's answers and the room refuses to
  send one until the game is over. Bundled questions are never sent.
- **What saving does:** a theme that is new here becomes a user theme tagged "From Quiet Tiger". One that is here already
  (same name, or additions to the same bundled theme) only gains the questions it lacks; nothing existing changes. The app
  numbers questions, so different questions can share an id: the one already here keeps it and the newcomer gets
  another. Where things came from is noted in `shared-themes.json`, apart from the themes.
- **How themes travel:** the host uploads them (`share`, `keepShared`), snapshots list only name, size and a fingerprint
  (`sharedThemes`), and a guest asks for one (`getTheme`, answered by `theme`). The room holds them in memory: at
  most 10 themes, 256 KB each and 1 MB together, 15 requests per player per minute. Host, room and guest each check them with
  `ThemeSharing` and `PackValidator`. The protocol version stays 2: older builds ignore all of this and offer nothing.

- **On a TV:** a read-only page for the whole room, in the app's neon look (always, whatever the host's Appearance) with the same tiles and shapes, set in very
  large type and clear of the 5% a TV may cut off. It shows the answer for 5 to 9 seconds and then the scores.
  What it may show, and when, is in [TV.md](TV.md).
- **Show on a TV:** host only. A row in the lobby, and one icon button in the top bar during the game and beside the
  final scores. It opens a sheet with a Chromecast list and a switch for the web page with its address, set large
  because someone will type it with a remote. While a TV is being fed the row says how ("Showing on Living room TV", "TV page is
  on") and the button is filled; nothing else is added to the screen. Without Play services the Chromecast part says so.
  Opening the sheet during a question does not stop the clock.
- **Invite by link or QR code:** host only, in the lobby. A sheet with the switch, one QR code (black on white in both schemes, 280 dp at
  most), the link, **Share link** and **Copy link**. Several networks are chips above the code, never two codes at once. Without a network it
  says that browsers can't use Bluetooth, and shows no code. A browser player's chip has a small globe.
- **In a browser:** the guest's screens as a web page, in both schemes, with the same tiles, shapes and type. See [WEB.md](WEB.md).

## 7. Accessibility and pitfalls

- Text contrast 4.5:1, non-text 3:1; touch targets 48dp with 8dp gaps. Verdicts are always icon plus word.
- At 200% font scale tiles grow and the question scrolls. Names take two lines; one that still does not fit is
  ellipsized, and TalkBack reads it in full.
- TalkBack reads "A, answer text" and announces verdicts.
- Avoid (from user reviews of trivia apps): clocks that start before the question is readable; short
  timers on long questions; rejected correct spellings; wrong or repeated questions with no way to
  report them; light text on yellow; slow interstitials; top-N-only leaderboards; hidden lobby settings.

## 8. Two editions

`app` is built twice, as the flavors `full` (GitHub releases) and `play` (Google Play). Google Play allows neither an app that updates
itself or leads to installs from elsewhere, nor themes named after other people's franchises.

- **What only one edition has is in its source set**, `src/full` or `src/play`, and so is not in the other app at all. `src/main` never
  names it. The two meet in `Edition`: what every edition does in its own way (where the better voice comes from, where a report goes, which
  guide opens), and slots for what one has on top (sections of Settings, rows of "Add a theme", screens, looks). A small difference in
  wording is a string of the same name in the edition's own `strings.xml`.
- **Packs:** `content/packs` is in both, `content/more/packs` in `full` only. A task (`bundle…Packs`) puts them in the app, and fails if `play`
  would get anything but the packs in `content/play-packs.txt`. Colours and icons for the others are in `MoreLooks` in `src/full`; in `play` a theme
  with such an id gets a generated look, like any other imported one.
- **What makes games work together is the same constant in both,** never the package name: the Nearby service id (`Net.NEARBY_SERVICE_ID`), the
  network service type, the ports, the Cast app id and namespace. They have to stay what they are, or older versions no longer find newer ones.
- **What Android wants only once per device** (provider authorities, the receiver permission) comes from the application id, which differs.
- **`play` opens only the project's own pages** (`Site`): the privacy policy and the guide to writing a theme, both without a link to a
  download. The one other place it leads to is the voice app's page on Google Play.
- **The better voice** is another app in both editions, under another package name in each. `full` installs it and checks that it is signed like
  itself; `play` sends the player to Google Play, and knows it by its name only (`StoreVoiceApp.isTrusted` is the place to compare a certificate).
