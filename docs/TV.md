# TV view

A big-screen, read-only picture of a hosted game for everyone in the room: the lobby with its code, the question and its
countdown, who has answered, then the answer, the scores and the podium. The host plays on their phone as usual.

One web page draws it, and frames reach that page in one of two ways:

- **Any browser on the network** (built): the room server serves the page at `/tv?code=BCDF` and feeds it over a WebSocket.
- **Chromecast** (to come): the host's app passes the same frames to the same page over the Cast channel.

There is no switch for it in the app yet.

## The rule

Until the reveal, nothing sent to a TV says anything about the answer: not the correct one, its aliases or the
explanation, nor what anyone has picked or whether it is right, the host included. A frame has no field for a pick, only
`answered`. `TvFramesTest` checks every frame of a game for it, and that the frames are the same, byte for byte, whatever people pick.

After the reveal a TV shows what the phones show, with one exception: what each player *typed* is left out. Phones list
it, but a wrong guess on the living-room wall is another matter.

Options are in the same order for every player, so the TV's A to D are the phones' A to D.

## Frames

`core/.../tv/TvFrame.kt` has every field. Messages are JSON with a `type`:

| Message | Meaning |
|---|---|
| `{"type":"frame","frame":{…}}` | The whole picture. It replaces what was showing. |
| `{"type":"closed","reason":"…","message":"…"}` | The last message. Reasons: `ENDED`, `OFF`, `FULL`, `UNKNOWN_ROOM`. |

| Phase | What a frame has, besides `phase`, `roomCode`, `joinAddresses`, `game` and `players` |
|---|---|
| `LOBBY` | Nothing more; `game` is what the host is lining up |
| `QUESTION` | `question`, with `leadInMs` above 0 and no options until the clock starts |
| `REVEAL` | `question`, `reveal`, and a `result` per player who took part |
| `FINISHED` | `results`, with the awards. The podium follows from each player's `rank` |

- **Complete, not incremental.** Any frame can follow any other or come twice, so a TV that connects halfway is right at once.
- **Clocks are durations** as of the moment a frame arrives, to be anchored to a local monotonic clock, as in the players'
  protocol. `shownMs` says how long a reveal or the results have been up, so a late TV does not play them from the start.
- **Size:** a full room takes about 4 KB. Texts are cut to a maximum length, so that no question can take a frame near
  the 64 KB of a Cast message.
- `TvFrames` makes them out of `RoomSnapshot`s and is the only place that does, on the server and in the app alike.
- Avatar colours and awards follow the app's rules, for now in a second copy (`TvLooks`, `TvAwards`): change both.

## Connections

- `GET /tv?code=BCDF` is the page: static files from `core/src/main/resources/tvpage`, no build step. It loads nothing from
  elsewhere, and its Content-Security-Policy would not let it.
- `/tv/ws?code=BCDF` is a WebSocket on which the server only talks. What a TV sends is thrown away. A slow TV skips frames
  rather than falling behind. The current frame is repeated every 5 seconds, so that silence means the server is gone.
- The host switches it on per room with `{"type":"tvView","on":true}`. It is off in a new room, and switching it off
  disconnects every TV. Snapshots carry the state as `tvView`.
- At most 4 TVs per room. They take no seat, do not keep a room open and are counted apart from the players' connections.
- The protocol version stays 2. Older servers ignore the command, and send no `tvView`, by which an app can tell. Older apps
  ignore the field, and get no message they do not know: TVs have their own endpoint and message types.

As for joining, the code is all it takes to watch, and on plain `http` anyone on the same network could listen in.

## In the app

On `GameSession`: `setTvView(on)`, `RoomSnapshot.tvView` (null: this server cannot) and `tvMessages()`. The address to show
is `HostedGame.tvUrls()` or, for a game on a room server, `Net.tvUrl(address, roomCode)`.

## Adding a Cast receiver

- **Sender:** collect `session.tvMessages()` while a Cast session is on and send each `toJson()` on a custom channel, such as
  `urn:x-cast:io.github.huh12312.travelingtrivia`. Collect afresh for every (re)connected receiver, which gets it the whole
  picture. It needs neither `setTvView` nor a new server, as the frames come from the host's own snapshots.
- **Receiver:** a copy of `tv.html` and `tv/` on an HTTPS host, with the Cast receiver SDK and this in place of `tv/socket.js`:

  ```js
  const context = cast.framework.CastReceiverContext.getInstance();
  context.addCustomMessageListener('urn:x-cast:io.github.huh12312.travelingtrivia', (event) => TV.receive(event.data));
  context.start({ disableIdleTimeout: true }); // there is no media playing to keep it open
  ```

- `render.js` neither knows nor cares where messages come from. Its first comment lists what a transport may call.
- The hosted copy can be older or newer than the app that talks to it: only ever add fields, and never change what one means.
- **Reading questions aloud:** `question.audioUrl` is reserved for a clip and always null today. The TV has to be able to
  fetch it. A receiver on HTTPS may refuse a clip from the phone's plain `http` address, so try that first. The page's policy
  will need a `media-src`.
