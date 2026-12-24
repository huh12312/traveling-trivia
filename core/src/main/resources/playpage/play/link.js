/*
 * The connection to the room, over the same protocol as the app's (Protocol.kt), as a guest. It knows nothing about the screen:
 *
 *   TT.link.join(code, name)   enters the room, or comes back to it
 *   TT.link.answer(text)       locks in an answer to the question that is showing
 *   TT.link.leave()
 *   TT.link.onRoom(room, at)   a snapshot, and when it came by performance.now(). Clocks in it count from then.
 *   TT.link.onOffline(offline) the connection is gone and we are trying to get it back, or have
 *   TT.link.onClosed(message, unknownRoom)   it is over; nothing follows until the next join()
 *
 * A dropped connection is restored by itself, into the same seat.
 */
(function () {
  'use strict';

  const PROTOCOL = 2;

  /** The server says something at least every 5 seconds. */
  const SILENCE_MS = 12000;
  /** For a connection to open and the first answer to come. The server may make newcomers wait 2.5 s. */
  const FIRST_WORD_MS = 8000;
  const FIRST_TRIES = 3;
  /** How long to look for a lost game while somebody is watching. */
  const GIVE_UP_MS = 60000;
  const DAY_MS = 24 * 60 * 60 * 1000;
  const MAX_ROOMS = 20;

  const store = window.TT.store;
  const LOST = 'Lost connection to the game';

  // ---- who we are ----

  function hex(bytes) {
    return Array.from(bytes, (b) => ('0' + b.toString(16)).slice(-2)).join('');
  }

  function randomId(bytes) {
    return hex(crypto.getRandomValues(new Uint8Array(bytes)));
  }

  /** What is remembered about recent rooms, by code. */
  function rooms() {
    const all = store.get('rooms') || {};
    const now = Date.now();
    const recent = Object.keys(all).filter((c) => all[c] && Math.abs(now - all[c].at) < DAY_MS).sort((a, b) => all[b].at - all[a].at).slice(0, MAX_ROOMS);
    const kept = {};
    recent.forEach((c) => { kept[c] = all[c]; });
    return kept;
  }

  function remember(code, facts) {
    const all = rooms();
    all[code] = Object.assign({}, all[code], facts, { at: Date.now() });
    store.set('rooms', all);
  }

  /**
   * The id that gets us back into our seat. It is good for this room only, so whoever runs one room learns nothing that is of use
   * in another. The same way as the app (PlayerIds.kt): a keyed hash of the room code, with a secret that never leaves this browser.
   *
   * Browsers only offer the hash on secure pages, and http://192.168.1.20 is not one. There it is a random id for each room,
   * remembered under the room's code. That also leaves no secret lying around at an address where, on another network, another
   * server may be tomorrow.
   */
  async function seatId(code) {
    if (window.isSecureContext && crypto.subtle) {
      try {
        let secret = store.get('secret');
        if (typeof secret !== 'string' || secret.length < 64) {
          secret = randomId(32);
          store.set('secret', secret);
        }
        const bytes = (text) => new TextEncoder().encode(text);
        const key = await crypto.subtle.importKey('raw', bytes(secret), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
        const mac = await crypto.subtle.sign('HMAC', key, bytes('room:' + code));
        return hex(new Uint8Array(mac).slice(0, 16));
      } catch (e) { /* then the other way */ }
    }
    const known = rooms()[code];
    if (known && /^[0-9a-f]{32}$/.test(known.id)) return known.id;
    const id = randomId(16);
    remember(code, { id: id });
    return id;
  }

  // ---- the game we are in ----

  /** Everything about one join(). A new one, or null, makes whatever is still going on for the old one stop. */
  let game = null;

  function join(code, name) {
    drop();
    const mine = { code: code, name: name, id: null, socket: null, joined: false, tries: 0, lostAt: 0, retry: 0, watchdog: 0, heardAt: 0, room: null, unconfirmed: null, savedAt: 0 };
    game = mine;
    seatId(code).then((id) => {
      if (game !== mine) return;
      mine.id = id;
      connect(mine);
    });
  }

  /** Lets go of the current game without a word. */
  function drop() {
    if (!game) return;
    hangUp(game);
    clearTimeout(game.retry);
    game = null;
  }

  function hangUp(g) {
    clearTimeout(g.watchdog);
    const socket = g.socket;
    g.socket = null;
    if (!socket) return;
    socket.onopen = socket.onmessage = socket.onclose = socket.onerror = null;
    try { socket.close(); } catch (e) { /* it never opened */ }
  }

  function connect(g) {
    clearTimeout(g.retry);
    hangUp(g);
    // Relative to the page, in case a proxy serves it below another path.
    const url = (location.protocol === 'https:' ? 'wss://' : 'ws://') + location.host + location.pathname.replace(/\/*$/, '') + '/ws';
    let socket;
    try { socket = new WebSocket(url); } catch (e) { return lost(g); }
    g.socket = socket;
    let entered = false;

    const expect = (ms) => {
      clearTimeout(g.watchdog);
      g.watchdog = setTimeout(() => lost(g), ms);
    };
    expect(FIRST_WORD_MS);

    socket.onopen = () => send(g, { type: 'join', protocol: PROTOCOL, roomCode: g.code, playerId: g.id, name: g.name });
    socket.onclose = socket.onerror = () => lost(g);
    socket.onmessage = (event) => {
      let message;
      try { message = JSON.parse(event.data); } catch (e) { return; }
      const at = performance.now();
      g.heardAt = at;
      if (message.type === 'closed') {
        // Coming back to find no trace of the room is, to the player, a lost game.
        const gone = message.unknownRoom === true && g.joined;
        return finish(g, gone ? LOST : message.message, message.unknownRoom === true && !g.joined);
      }
      if (entered || message.type === 'snapshot') expect(SILENCE_MS);
      if (message.type !== 'snapshot' || !message.room) return;
      const first = !entered;
      entered = true;
      g.joined = true;
      g.tries = 0;
      g.lostAt = 0;
      g.room = message.room;
      if (first || Date.now() - g.savedAt > 60000) {
        g.savedAt = Date.now();
        remember(g.code, { name: g.name, active: true });
      }
      const again = stillUnconfirmed(g);
      if (first) link.onOffline(false);
      link.onRoom(g.room, at);
      // The answer may have been lost with the connection.
      if (first && again) send(g, again);
    };
  }

  function send(g, message) {
    if (g.socket && g.socket.readyState === 1) g.socket.send(JSON.stringify(message));
  }

  function lost(g) {
    if (game !== g) return;
    hangUp(g);
    g.tries++;
    const now = performance.now();
    if (!g.joined) {
      if (g.tries >= FIRST_TRIES) return finish(g, 'Couldn’t reach the game. Check that it’s still open and that you’re on the same Wi-Fi as the host.', false);
    } else {
      if (!g.lostAt) {
        g.lostAt = now;
        link.onOffline(true);
      }
      // With the phone in a pocket there is nobody to tell, and coming back tries again anyway.
      if (now - g.lostAt > GIVE_UP_MS && !document.hidden) return finish(g, LOST, false);
    }
    clearTimeout(g.retry);
    g.retry = setTimeout(() => connect(g), Math.min(3000, 400 * Math.pow(2, g.tries - 1)));
  }

  function finish(g, message, unknownRoom) {
    if (game !== g) return;
    // After a lost connection a reload may well find the game again.
    if (message !== LOST || unknownRoom) remember(g.code, { active: false });
    drop();
    link.onClosed(message || null, unknownRoom);
  }

  /** Phones cut the connections of a page nobody is looking at, often without telling it. */
  function awake() {
    const g = game;
    if (!g || !g.id || document.hidden) return;
    if (g.lostAt) g.lostAt = performance.now();
    const dead = !g.socket || g.socket.readyState > 1 || (g.joined && performance.now() - g.heardAt > 7000);
    if (!dead) return;
    if (g.joined && !g.lostAt) {
      g.lostAt = performance.now();
      link.onOffline(true);
    }
    connect(g);
  }
  document.addEventListener('visibilitychange', awake);
  window.addEventListener('pageshow', awake);
  window.addEventListener('online', awake);

  // ---- answers ----

  /** The number alone would also match a question of the next game. */
  function sameQuestion(a, b) {
    return a.index === b.index && a.packId === b.packId && a.questionId === b.questionId && a.prompt === b.prompt;
  }

  function answer(text) {
    const g = game;
    const round = g && g.room && g.room.round;
    if (!round || g.lostAt) return;
    const message = { type: 'answer', answer: text, questionIndex: round.index };
    // The first answer is the one that counts, so it is also the one to keep.
    if (!g.unconfirmed || !sameQuestion(g.unconfirmed.round, round)) g.unconfirmed = { message: message, round: round };
    send(g, message);
  }

  /** Forgets the answer once a snapshot shows that it arrived or no longer matters; otherwise returns it. */
  function stillUnconfirmed(g) {
    const waiting = g.unconfirmed;
    if (!waiting) return null;
    const round = g.room.round;
    if (g.room.phase === 'QUESTION' && round && !round.yourAnswer && sameQuestion(round, waiting.round)) return waiting.message;
    g.unconfirmed = null;
    return null;
  }

  function leave() {
    if (!game) return;
    remember(game.code, { active: false });
    send(game, { type: 'leave' });
    drop();
  }

  const link = {
    join: join,
    answer: answer,
    leave: leave,
    /** What is known about a room from before: {name, active}, or null. */
    known: (code) => rooms()[code] || null,
    onRoom: () => {},
    onOffline: () => {},
    onClosed: () => {},
  };
  window.TT.link = link;
})();
