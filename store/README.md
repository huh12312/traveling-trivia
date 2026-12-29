# Publishing on Google Play

What to enter in the Play Console for the two apps, and in which order. The texts and images are in this folder.
The answers below were written on 29 December 2026 from the apps as built and from Google's help pages as they read
that day. They are not legal advice, and the Console's wording changes: where a question differs from what is here,
answer from the facts given.

| | Traveling Trivia | Traveling Trivia Voice |
|---|---|---|
| Package | `org.thebrutus.travelingtrivia` | `org.thebrutus.travelingtrivia.voice` |
| Folder | `store/trivia/` | `store/voice/` |
| Bundle | artifact `TravelingTrivia-play-bundle` of the **Build** run of a `v` tag | artifact `TravelingTriviaVoice-play` of the **Voice pack** run of a `voice-v` tag |
| Type, category | Game, Trivia | App, Tools |
| Price | Free | Free |

## Order of work

1. **Create both apps** in the Console (default language English (United States), free). The package name is fixed by
   the first bundle you upload and can never be changed.
2. **Fill in "App content"** for each (the sections below).
3. **Fill in the main store listing** for each from `title.txt`, `short-description.txt`, `full-description.txt`,
   `icon-512.png`, `feature-1024x500.png` and the screenshots. Contact email `trivia@thebrutus.org`, website
   `https://huh12312.github.io/traveling-trivia/`.
   The screenshots in `phone/` go under "Phone", and those in `tablet/` under both "7-inch tablet" and "10-inch tablet".
   They are captures of the apps as they are, in upload order, and show no theme named after a brand.
4. **Upload the bundles to a closed testing track**, one release per app. Accept Play App Signing when asked. The
   bundles are signed with the project's existing release key, which then serves as the upload key.
5. **Add at least 12 testers** to the closed track (a list of Google account emails, or a Google Group) and send them the
   opt-in link. A new personal account may apply for production only after 12 testers have been opted in for 14 days
   without a break. The same people can test both apps at once.
6. **Publish the voice app first, or both together.** The trivia app's "Get it on Google Play" button leads to the voice
   app's page, which does not exist until that app is public.
7. **Apply for production access** for each app when the 14 days are over. The Console asks how the test went.

### Getting the bundles

```sh
gh run download <run id> -R huh12312/traveling-trivia -n TravelingTrivia-play-bundle
gh run download <run id> -R huh12312/traveling-trivia -n TravelingTriviaVoice-play
```

- Take the trivia bundle from a `v` tag's run (0.12.0 is run 52393998682), not from a run on `main`: those are called
  `0.0.N-dev`. Its version code is the run number, so every later run is a higher version.
- Take the voice bundle **only** from a `voice-v` tag's run (1.0.1 is run 52541172250). The app tells its users where
  the source code of exactly that version is, and for any other build that link is dead.
- GitHub deletes artifacts after 90 days. Run the workflow again if one has gone.

## App content: Traveling Trivia

| Section | Answer |
|---|---|
| Privacy policy | `https://huh12312.github.io/traveling-trivia/privacy.html` |
| App access | All functionality is available without special access. There is no sign-in. |
| Ads | No, the app contains no ads. |
| Content rating | See below. |
| Target audience | Ages 13-15, 16-17 and 18 and over. Not designed for children; the listing does not appeal to children. |
| News app | No. |
| Data safety | See below. |
| Government app | No. |
| Financial features | None. |
| Health | None. |
| Advertising ID | No. The app does not use it and its manifest has no `AD_ID` permission. |

Google's page says the 13-15 group "may be considered to include children in some locales". If the Console asks more
because of that group and you would rather not answer, 16 and over avoids it.

### Content rating questionnaire

Category: game (trivia or quiz, if it asks). The facts to answer from:

- **Violence, blood, fear:** none shown. The app is text. About 100 of the 6,800 questions mention a killing, an
  assassination, a war or an execution as a fact of history.
- **Sexual content, nudity:** none.
- **Language:** no profanity. One question names the album "DAMN.".
- **Alcohol, tobacco, drugs:** no use shown or encouraged. About 40 questions mention them as facts (Prohibition, a wine
  region, a tobacco company in business history, the Opium Wars).
- **Gambling:** no gambling and no simulated gambling. About 18 questions mention poker, a lottery or a casino as a fact.
- **Users interacting:** yes. Players in the same game see each other's chosen names, and a host can hand themes that
  they wrote to the guests. There is no chat. Nothing is moderated, and it happens only between people who joined the
  same room.
- **Sharing the user's location with others:** no.
- **Purchases:** none.
- **Unrestricted web access:** no. Links open the device's browser.

### Data safety

The developer receives nothing from the app. Two Google libraries inside it send Google some anonymous usage data, and
Google's form counts what libraries send. Google's pages for those libraries do not say which boxes to tick, so the
table below is a careful reading and not Google's own instruction.

- **Does the app collect or share any of the required user data types?** Yes.
- **Is all of the collected data encrypted in transit?** Yes.
- **Do you provide a way for users to request that their data is deleted?** No. (The developer holds no data.)

| Data type | Collected | Shared | Processed ephemerally | Required or optional | Purpose |
|---|---|---|---|---|---|
| App activity: App interactions | Yes | No | No | Required | Analytics |
| App info and performance: Diagnostics | Yes | No | No | Required | Analytics |

Why these two:

- **Google Cast** logs "discovery events, session management events, mobile device information, and client Cast app
  information", anonymously and encrypted, and says neither the developer nor the user can switch it off.
- **Nearby Connections** collects "discovery and connection latency, reliability and throughput" and "device model,
  country, build version and the application package name". Users can switch it off under Settings > Google > Usage &
  diagnostics, which is outside the app, hence "required".

What is left out, and why:

- **What players send each other** (names, answers, scores, themes). It goes to the other devices in the game and to
  nobody else. Google's page does not say how to treat this. It is described in the privacy policy.
- **A theme from a link.** The app fetches the address the player typed. No user data is sent with it.
- **A report by email.** The player's own email app sends it, after the player has read it.

### Notes for the reviewer

Paste where the Console offers a field for notes or instructions:

> Traveling Trivia is a trivia game with no sign-in. "Play solo" starts a game on one device. "Host a game" opens a room
> on this device; a second device with the app on the same Wi-Fi sees it under "Join a game", and any browser on that
> network can join through the link or code the lobby shows. The app asks for the Bluetooth and nearby-devices
> permissions only to find other players when there is no Wi-Fi; it does not read location.
>
> "Themes > Add a theme" lets a player add their own questions as plain text, from a link they type, a file or the
> clipboard. The app suggests no sources. A host can hand a theme they added to the guests of their game; a guest can
> remove it under Themes.
>
> "Settings > Voice > Better voice" opens the Play page of our separate app Traveling Trivia Voice
> (org.thebrutus.travelingtrivia.voice). The app downloads and installs nothing itself.

## App content: Traveling Trivia Voice

| Section | Answer |
|---|---|
| Privacy policy | `https://huh12312.github.io/traveling-trivia/privacy.html` (it has a section on this app) |
| App access | All functionality is available without special access. |
| Ads | No. |
| Content rating | Utility or tool. No violence, sexual content, profanity, drugs or gambling; users do not interact; no location; no purchases. |
| Target audience | Ages 13-15, 16-17 and 18 and over. |
| News app, government app | No. |
| Data safety | **No** data collected, **no** data shared. The app has no permissions and cannot reach the network. |
| Financial features, health | None. |
| Advertising ID | No. |

Under **Reach and devices > Device catalogue** you can exclude devices with less than 3 GB of memory, where the voices do
not start. The app is 64-bit only, so Play does not offer it to 32-bit-only devices in any case.

Notes for the reviewer:

> Traveling Trivia Voice is a text-to-speech engine. Open it, choose a voice and press "Play a sample": the first sample
> takes a few seconds while the voice loads. It needs a device with at least 3 GB of memory and says so on devices with
> less. "Text-to-speech settings" opens Android's settings, where it appears as an engine that any app can use. The app
> has no permissions. It is free software under the GPL-3.0; the licence and the place to get the source code are at the
> bottom of its screen.

## Images made with AI

Google asks you to tick a box for store images that were made or edited with AI, and then labels them. Tick it for the
icon and the feature graphic if the logo was made that way. The screenshots are plain captures of the apps.

## The name

Checked on 29 December 2026 in the USPTO's records:

- **TRAVEL TRIVIA**, registration 6398492 (serial 88809077), is live. It is on the **Supplemental Register**, in class 41,
  for a website, emails and social media with quizzes, games and facts. Its owner is listed as Inbox Studio, Inc.
- **TRAVELING TRIVIA**, serial 76078064, for trivia games on audio CDs, is abandoned.

The Supplemental Register is for marks the office found descriptive, and it gives weaker rights than the main register.
The registration does not cover downloadable game software, but an online quiz service is a neighbouring field. Whether
that matters for this app is a question for a trademark lawyer.
