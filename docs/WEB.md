# Playing in a web browser

People without the app join a game from a web page that the room server itself serves. The host's phone runs that server for its
own games; the standalone room server runs the same code, so both offer the page.

| Path | What it is |
|---|---|
| `/play?code=BCDF` | The page. Files are in `core/src/main/resources/playpage`, served by `PlayPage`. Fonts and logo are the TV page's. |
| `/play/ws` | The WebSocket the page plays over. |
| `/ws` | The WebSocket of the app. It still refuses every request that comes from a web page. |

No framework, no build step, and nothing is loaded from anywhere else.

## The host's side

**Invite by link or QR code** in the lobby opens the entrance for browsers the first time in each room, provided there is an address
to give out. After that the switch **Play in a browser** decides. It is kept by the room (`webPlay` in the snapshot) and comes back with the
host after a dropped connection.

- Closed (the default): a browser that tries to join is told to ask the host.
- Switched off: every browser player is disconnected at once. In a game their seat and points stay, as for anyone who drops out, and
  they can return if the entrance opens again.
- `webPlay` is null on a room server too old to know about it. The app then says so and never sends the message.
- A browser's player has `web: true` in the snapshot. Older apps ignore both fields and see an ordinary player.

The QR code is drawn on the phone with ZXing (`com.google.zxing:core`, Apache License 2.0), black on white with four squares of border.

## Who may connect

The rules are in `WebGuard` and in `RoomServer`, and `WebPlayTest` pins them down. A request for `/play/ws` is accepted only if:

1. It has exactly one `Origin`, and that is an `http` or `https` one. Browsers always send it and pages cannot change it.
2. Its `Host` is a name this server trusts: an IP address, `*.ts.net`, a local name such as `my-pc` or `my-pc.local`, or a `PUBLIC_HOST`.
3. The `Origin` is that same host **and port**. The only exception is for a proxy that puts a `Host` of its own in the request: then the
   `Origin` has to be a `PUBLIC_HOST` on the usual port.

Then comes the same handshake as for the app, and on top of that:

4. The room's host has opened the entrance.
5. The first message has to be a join. A browser cannot create a room, and cannot take the host's seat even with the host's key.
6. After that only an answer and leaving count; anything else is ignored. A message over 4 KB ends the connection.

What this stops:

- **A page on another website** (cross-site WebSocket hijacking): its `Origin` is not this server's. 403.
- **DNS rebinding**, where a stranger's name is pointed at a local address: `Host` and `Origin` match, but the name is not trusted. 403 for
  the page and the connection.
- **A page on another device in the same network, or on another port of the same one:** a different host or port, so 403.

It does not stop a program that is not a browser: that can send any `Origin`, or simply use `/ws` as the app does. A room code is all it
takes to join, so the protection there is what it is for the app: the limits on guessing codes and opening rooms, the limit of
eight players, and the host's **Remove**. These, and the cleaning of names, are the same code for both.

A proxy in front of a room server has to pass on the `Host` the visitor used, port included if it is not the usual one, or the server
needs `PUBLIC_HOST`. Tailscale Funnel works as it is, going by its name; a domain of your own needs `PUBLIC_HOST` in any case.

## What the page is told

The same snapshots as a guest's app gets. During a question that is the prompt, the options once the clock runs, who has answered, and
the player's own answer. The right answer, the explanation and the accepted spellings are only in the snapshot of the reveal; `WebPlayTest`
reads every message to make sure.

Two things are only for browsers. The server sends `{"type":"beat"}` every five seconds, since a script does not get to see WebSocket
pings: after 12 seconds of silence the page reconnects. And if the page and the server speak different versions, it is asked to reload.

## The page itself

- Names, themes and questions are other people's text. They are only ever set as text; there is no HTML parsing anywhere, and
  `require-trusted-types-for 'script'` has browsers that support it enforce that.
- `Content-Security-Policy` allows this server's own files and connection, no inline script or style, and no framing. The connection is
  also spelled out as `ws://` and `wss://` with the host, because older versions of Safari do not count those as `'self'`.
- `Referrer-Policy: no-referrer` and `X-Content-Type-Options: nosniff` on every file. The page, whose address has the room code, is `no-store`.

### Who you are

The app derives a different id for every room from one secret (`PlayerIds`). The page does the same when it can: HMAC-SHA256 with
WebCrypto over a random secret in `localStorage`. Browsers only offer `crypto.subtle` in a secure context, meaning `https://` or
`localhost`, so not at `http://192.168.1.20:47600`. There the page keeps a random id of 128 bits for each room code instead, for 24
hours. Either way an id says nothing about any other room. Without `localStorage` at all, the id lasts as long as the page is open.

## Supported, and not

A browser player can join, answer both kinds of question, wait out the voice's lead-in, play tie-breaks, see the awards and stay for the next
game. It cannot host, create, save or flag anything, and it makes no sound. It starts in neon, as the app does; the light look can
be chosen on the page, which remembers it.

Not over Bluetooth: Nearby Connections is not available to a web page.

## Browser notes

- Tested: Chromium 158, at 390×844 and 1280×800.
- **Not tested: Safari, or any iPhone.** To check on one:
  - scanning the code with the camera opens the page, and `http://` is not blocked by "Not Secure Connection Warning", Private Relay or a VPN;
  - Chrome on iOS asks for access to the local network the first time; what happens if that is refused;
  - the page connects at all (its policy, and WebSockets on plain `http`);
  - the keyboard does not cover the button or zoom the page, for the name and for typed answers;
  - nothing hides behind the notch, the home bar or Safari's address bar, upright and sideways;
  - locking the phone, or switching apps, and coming back returns to the same seat;
  - VoiceOver reads the question, the options and the result;
  - private browsing: a reload keeps the seat.
- A phone may lock its screen while waiting in the lobby: keeping it awake is another thing browsers reserve for `https`. Unlocking it
  reconnects.
