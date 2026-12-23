/*
 * Draws a Traveling Trivia game on a TV. It knows nothing about where the messages come from; a transport calls:
 *
 *   TV.receive(message)   a message from the room, as JSON text or already parsed: {type: 'frame', frame: {...}} or
 *                         {type: 'closed', reason: '...', message: '...'}. See TvFrame.kt for every field.
 *   TV.render(frame)      just the frame. A frame is the whole picture, so any frame can follow any other, the same one
 *                         can come twice, and a TV that connects halfway through needs only one.
 *   TV.notice(title, text, options)   a message in place of the game. options.askCode adds a field for the room code.
 *   TV.status(text)       a small note over whatever is showing, such as "Reconnecting…"; null takes it away.
 *   TV.address            what to tell people to type to join when a frame does not say.
 *
 *   TV.asksCode           false where nobody can type: a TV that has nothing to show then does not ask for a room code.
 *
 * socket.js is the transport for a browser. On a Chromecast it is web/cast/cast.js, which loads this same file, sound.js
 * and tv.css (docs/TV.md). Messages of a type this does not know are ignored; sound.js plays the clips among them.
 *
 * Browsers inside TVs can be years old, so this keeps to ES2015. Text from the room only ever goes in as text nodes.
 */
(function () {
  'use strict';

  const SVG = 'http://www.w3.org/2000/svg';
  const LETTERS = 'ABCDEF';
  const SEATS = 8;
  const LAST_SECONDS = 5;
  const DIFFICULTY = { easy: 'Easy', medium: 'Medium', hard: 'Hard', expert: 'Expert' };
  const MODE = { MULTIPLE_CHOICE: 'Multiple choice', FILL_IN: 'Type the answer', MIXED: 'Mix of both' };
  const SHAPES = [
    'M50 0a50 50 0 1 0 0 100a50 50 0 1 0 0-100z',
    'M50 0L95 25V75L50 100L5 75V25z',
    'M16 4H84Q96 4 96 16V84Q96 96 84 96H16Q4 96 4 84V16Q4 4 16 4z',
    'M50-6Q62 38 106 50Q62 62 50 106Q38 62-6 50Q38 38 50-6z',
  ];
  const TICK = 'M24 53L42 70L77 32';
  const CROSS = 'M30 30L70 70M70 30L30 70';
  const DASH = 'M28 50H72';

  const stage = document.getElementById('stage');
  const statusPill = document.getElementById('status');

  /** The latest frame, when it came, and the screen that shows it. */
  let frame = null;
  let at = 0;
  let screen = null;
  let refit = [];

  /** Pixels per rem. */
  let rem = 16;

  // ---- small helpers ----

  function el(tag, className, content) {
    const node = document.createElement(tag);
    if (className) node.className = className;
    add(node, content);
    return node;
  }

  function add(node, content) {
    if (content === undefined || content === null) return;
    if (Array.isArray(content)) content.forEach((c) => add(node, c));
    else node.appendChild(content.nodeType ? content : document.createTextNode(String(content)));
  }

  function fill(node, content) {
    node.textContent = '';
    add(node, content);
  }

  /** Touches the page only when something is different. */
  function setText(node, text) {
    if (node.textContent !== String(text)) node.textContent = text;
  }

  function icon(path, stroked) {
    const svg = document.createElementNS(SVG, 'svg');
    svg.setAttribute('viewBox', '0 0 100 100');
    svg.setAttribute('aria-hidden', 'true');
    const p = document.createElementNS(SVG, 'path');
    p.setAttribute('d', path);
    if (stroked) {
      p.setAttribute('fill', 'none');
      p.setAttribute('stroke', 'currentColor');
      p.setAttribute('stroke-width', stroked);
      p.setAttribute('stroke-linecap', 'round');
      p.setAttribute('stroke-linejoin', 'round');
    }
    svg.appendChild(p);
    return svg;
  }

  function phoneIcon() {
    return icon('M32 6H68Q76 6 76 14V86Q76 94 68 94H32Q24 94 24 86V14Q24 6 32 6zM44 82H56M36 34H37M50 34H51M64 34H65M36 48H37M50 48H51M64 48H65M40 62H60', 5);
  }

  /** To be called once everything around the text is in place. Makes the text of each of nodes as large as fits its height and width, from max down to min rem, all the same size. */
  function fit(nodes, box, max, min) {
    const run = () => {
      for (let size = max; ; size -= 0.1) {
        nodes.forEach((n) => { n.style.fontSize = size.toFixed(2) + 'rem'; });
        // Letters reach a little beyond tightly set lines, which counts as overflow without being any.
        const slack = 1 + 0.25 * size * rem;
        const fits = nodes.every((n) => {
          const b = box || n;
          return n.scrollHeight <= b.clientHeight + slack && n.scrollWidth <= b.clientWidth + 1;
        });
        if (fits || size <= min) return;
      }
    };
    refit.push(run);
    run();
  }

  /** One line each: a long name gets smaller before it loses its end. */
  function fitNames(box, max) {
    Array.from(box.querySelectorAll('.one-line')).forEach((n) => fit([n], null, max, 1));
  }

  /** The app's logo, beside this file on every server that has it. */
  function logo() {
    const img = el('img', 'logo');
    img.src = 'tv/logo.jpg';
    img.alt = 'Traveling Trivia';
    return img;
  }

  function names(players) {
    const list = players.map((p) => p.name);
    if (list.length < 2) return list.join('');
    return list.slice(0, -1).join(', ') + ' and ' + list[list.length - 1];
  }

  function avatar(p) {
    const node = el('div', 'avatar' + (Array.from(p.letters).length > 1 ? ' two' : ''), el('b', '', p.letters));
    node.style.background = p.color;
    return node;
  }

  function mark(kind) {
    return el('span', 'mark ' + kind, icon(kind === 'bad' ? CROSS : kind === 'none' ? DASH : TICK, 13));
  }

  function host(f) {
    const p = f.players.filter((x) => x.host)[0];
    return p ? p.name : 'the host';
  }

  const waiting = (f) => (f.reveal.autoAdvanceMs > 0 ? '' : 'Waiting for ' + host(f) + '…');

  // ---- the parts that several screens share ----

  function top(f) {
    const q = f.question;
    const count = q.tieBreak > 0 ? 'Tie-break ' + q.tieBreak : 'Question ' + q.number + ' of ' + q.count;
    const parts = [el('div', 'top', [
      el('div', 'theme one-line', q.theme),
      el('div', 'count display', count),
      el('div', 'chip', DIFFICULTY[q.difficulty] || ''),
      el('div', 'chip', ['Room ', el('b', '', f.roomCode)]),
    ])];
    if (q.tieBreak > 0) {
      const playing = names(f.players.filter((p) => p.playing));
      parts.push(el('div', 'banner', [el('h2', '', 'Tie-break!'), el('span', 'one-line', playing + ' are playing off for first place.')]));
    } else if (q.count <= 30) {
      const segments = el('div', 'segments');
      for (let i = 1; i <= q.count; i++) segments.appendChild(el('i', i < q.number ? 'done' : i === q.number ? 'now' : ''));
      parts.push(segments);
    }
    return parts;
  }

  function tile(i) {
    const node = el('div', 'tile t' + (i % 4), [el('div', 'badge', [icon(SHAPES[i % 4]), el('b', '', LETTERS[i])]), el('div', 'text')]);
    return node;
  }

  // ---- screens: each builds its elements once and returns {node, update(frame), tick(now)} ----

  function lobbyScreen(f) {
    const code = el('div', 'code', Array.from(f.roomCode).map((c) => el('b', '', c)));
    const how = el('p', 'how muted');
    const title = el('h2');
    const grid = el('div', 'grid');
    const next = el('div', 'next');
    const node = el('div', 'screen lobby', [
      el('div', 'cols', [el('div', 'join', [el('div', 'brand', [logo(), el('h1', '', 'Join the game')]), code, how]), el('div', 'who', [title, grid])]),
      next,
    ]);
    const known = {};
    let first = true;
    let shown = '';
    let themes = null;

    function update(now) {
      const address = now.joinAddresses[0] || api.address;
      fill(how, ['Open Traveling Trivia and tap ', el('b', '', 'Join a game'), '. '].concat(
        address ? ['Not in the list? Type ', el('b', '', address), ' and the code above.'] : ['Then pick this game and type the code above.']));

      setText(title, 'Players (' + now.players.length + ' of ' + SEATS + ')');
      grid.textContent = '';
      now.players.forEach((p) => {
        const seat = el('div', 'guest', [avatar(p), el('div', 'name', [el('div', 'one-line', p.name), p.host ? el('small', '', 'Host') : null])]);
        if (!first && !known[p.id]) seat.className += ' new';
        if (!p.connected) seat.className += ' off';
        known[p.id] = true;
        grid.appendChild(seat);
      });
      for (let i = now.players.length; i < SEATS; i++) grid.appendChild(el('div', 'guest empty'));
      first = false;
      refit = [];
      fitNames(grid, 1.5);
      if (themes) fit([themes], null, 1.9, 1.2);

      const text = JSON.stringify([now.game, host(now)]);
      if (text === shown) return;
      shown = text;
      const g = now.game;
      themes = null;
      if (!g) {
        fill(next, el('div', 'what', [el('div', 'label', 'Coming up'), el('div', 'themes', host(now) + ' is picking the themes and settings.')]));
        return;
      }
      const more = g.themeCount - g.themes.length;
      themes = el('div', 'themes', g.themes.join(', ') + (more > 0 ? ' and ' + more + ' more' : ''));
      const levels = g.difficulties.length === 4 ? 'All levels' : g.difficulties.map((d) => DIFFICULTY[d]).join(', ');
      fill(next, [
        el('div', 'what', [el('div', 'label', 'Coming up'), themes]),
        el('div', 'facts', [el('div', '', g.questionCount + ' questions · ' + g.secondsPerQuestion + ' s each'), el('div', '', levels + ' · ' + MODE[g.answerMode])]),
      ]);
      fit([themes], null, 1.9, 1.2);
    }
    return { node: node, update: update };
  }

  function questionScreen(f) {
    const typed = f.question.kind === 'FILL_IN';
    const prompt = el('p', '', f.question.prompt);
    const promptBox = el('div', 'prompt', prompt);
    const bar = el('i');
    const seconds = el('div', 'num');
    const clock = el('div', 'clock', [el('div', 'bar', bar), seconds]);
    const answers = typed
      ? el('div', 'typed', [phoneIcon(), el('span')])
      : el('div', 'tiles');
    const strip = el('div', 'strip');
    const node = el('div', 'screen', top(f).concat([promptBox, clock, answers, strip]));
    let count = -1;
    let lastSecond = null;
    let seats = '';

    function update(now) {
      const q = now.question;
      if (typed) {
        setText(answers.lastChild, q.leadInMs > 0 ? 'Get ready to type…' : 'Type your answer on your phone');
      } else if (q.options.length !== count) {
        // During the lead-in nobody has the options yet: outlines hold their places.
        count = q.options.length;
        answers.textContent = '';
        const tiles = (count ? q.options : ['', '', '', '']).map((text, i) => {
          const t = tile(i);
          if (count) t.lastChild.textContent = text; else t.className += ' waiting';
          answers.appendChild(t);
          return t.lastChild;
        });
        if (count) fit(tiles, null, 2.7, 1.3);
      }
      const drawn = JSON.stringify(now.players.map((p) => [p.id, p.answered, p.connected, p.playing]));
      if (drawn !== seats) {
        seats = drawn;
        strip.textContent = '';
        now.players.forEach((p) => {
          const face = avatar(p);
          if (p.answered) face.appendChild(mark('ok'));
          strip.appendChild(el('div', 'seat' + (p.connected && p.playing ? '' : ' off'), [face, el('div', 'name one-line', p.name)]));
        });
        fitNames(strip, 1.35);
      }
    }

    function tick(now) {
      const q = frame.question;
      clock.hidden = !(q.durationMs > 0);
      if (clock.hidden) return;
      // The clock stands still until the lead-in is over.
      const running = Math.max(0, now - at - q.leadInMs);
      const left = Math.max(0, q.remainingMs - running);
      bar.style.transform = 'scaleX(' + (left / q.durationMs).toFixed(4) + ')';
      const second = Math.ceil(left / 1000);
      if (second === lastSecond) return;
      const last = second <= LAST_SECONDS;
      setText(seconds, second);
      clock.className = 'clock' + (last ? ' last' : '');
      if (last && lastSecond !== null && second > 0) {
        void clock.offsetWidth; // restarts the animation
        clock.className += ' beat';
      }
      lastSecond = second;
    }
    return { node: node, update: update, tick: tick, ready: () => fit([prompt], promptBox, 4.4, 1.6) };
  }

  /** The answer, and who had it. */
  function answerScreen(f) {
    const q = f.question;
    const r = f.reveal;
    const prompt = el('p', '', q.prompt);
    const promptBox = el('div', 'prompt', prompt);
    const why = el('p', '', r.explanation);
    const whyBox = el('div', 'why', why);
    const strip = el('div', 'strip big');
    let answers;
    let texts;
    if (r.option !== null && r.option !== undefined) {
      texts = [];
      answers = el('div', 'tiles', q.options.map((text, i) => {
        const t = tile(i);
        const right = i === r.option;
        t.className += right ? ' right' + (r.shownMs < 1000 ? ' pop' : '') : ' other';
        if (right) fill(t.firstChild, [icon(SHAPES[i % 4]), el('b', '', icon(TICK, 11))]);
        t.lastChild.textContent = text;
        texts.push(t.lastChild);
        const pickers = f.players.filter((p) => p.result && p.result.option === i);
        if (pickers.length) {
          t.appendChild(el('div', 'pickers', pickers.slice(0, 5).map(avatar)
            .concat(pickers.length > 5 ? el('span', 'more num', '+' + (pickers.length - 5)) : [])));
        }
        return t;
      }));
    } else {
      texts = [el('p', '', r.answer)];
      answers = el('div', 'answer', [icon(TICK, 11), texts[0]]);
    }
    f.players.forEach((p) => {
      const face = avatar(p);
      const res = p.result;
      if (res) face.appendChild(mark(res.correct ? 'ok' : res.answered ? 'bad' : 'none'));
      const got = !res ? 'Watched' : res.points > 0 ? '+' + res.points : res.correct ? 'Correct' : res.answered ? 'Not quite' : 'Out of time';
      strip.appendChild(el('div', 'seat' + (p.connected && res ? '' : ' off'),
        [face, el('div', 'name one-line', p.name), el('div', 'got num' + (res && res.points > 0 ? '' : ' zero'), got)]));
    });
    return {
      node: el('div', 'screen', top(f).concat([promptBox, answers, whyBox, strip])),
      ready: () => {
        if (!r.explanation) whyBox.style.height = 0;
        fit([prompt], promptBox, 3.4, 1.4);
        fit(texts, null, texts.length > 1 ? 2.5 : 4, 1.2);
        fit([why], whyBox, 2.2, 1.3);
        fitNames(strip, 1.35);
      },
    };
  }

  function scoresScreen(f) {
    const n = f.players.length;
    const rowHeight = Math.min(4.6, (n > 6 ? 29.4 : 30) / n);
    const box = el('div', 'rows');
    box.style.height = rowHeight * n + 'rem';
    // Nobody can lose a place before anyone has scored.
    const fresh = f.players.every((p) => p.score === (p.result ? p.result.points : 0));
    const order = (key) => f.players.map((p, i) => ({ p: p, i: i })).sort((a, b) => key(a.p) - key(b.p) || a.i - b.i).map((x) => x.p.id);
    const before = order((p) => p.previousRank);
    const after = order((p) => p.rank);
    const rows = f.players.map((p) => {
      const points = p.result ? p.result.points : 0;
      const rank = el('div', 'rank num');
      const score = el('div', 'score num');
      const gained = fresh ? 0 : p.previousRank - p.rank;
      const row = el('div', 'row' + (p.connected ? '' : ' off'), [
        rank, avatar(p), el('div', 'name one-line', p.name),
        p.streak >= 3 ? el('div', 'streak', p.streak + ' in a row') : null,
        el('div', 'move num' + (gained < 0 ? ' down' : ''), gained > 0 ? '▲ ' + gained : gained < 0 ? '▼ ' + -gained : ''),
        el('div', 'delta num', points > 0 ? '+' + points : ''), score,
      ]);
      row.style.height = rowHeight - 0.35 + 'rem';
      box.appendChild(row);
      return { p: p, points: points, row: row, rank: rank, score: score };
    });
    const foot = el('div', 'foot' + (f.reveal.tieBreakNext ? ' loud' : ''));
    const startsAt = holdMs(f);
    let moved = null;

    function tick(now) {
      const since = now - at + frame.reveal.shownMs - startsAt;
      const counted = Math.max(0, Math.min(1, (since - 250) / 600));
      const settled = since >= 1000;
      rows.forEach((r) => {
        setText(r.score, r.p.score - Math.round(r.points * (1 - counted)));
        if (moved === settled) return;
        const place = (settled ? after : before).indexOf(r.p.id);
        r.row.style.transform = 'translateY(' + (place * rowHeight).toFixed(3) + 'rem)';
        setText(r.rank, settled ? r.p.rank : r.p.previousRank);
        r.row.className = r.row.className.replace(' first', '') + (settled && r.p.rank === 1 && r.p.score > 0 ? ' first' : '');
      });
      moved = settled;
    }
    return {
      node: el('div', 'screen', top(f).concat([el('div', 'middle', box), foot])),
      update: (now) => setText(foot, now.reveal.tieBreakNext
        ? (now.question.tieBreak > 0 ? 'Still level! Another tie-break is next.' : 'It’s level at the top! A tie-break is next.')
        : waiting(now)),
      tick: tick,
    };
  }

  function resultsScreen(f) {
    const ranked = f.players.slice().sort((a, b) => a.rank - b.rank);
    const winners = ranked.filter((p) => p.rank === 1);
    const scored = winners.length > 0 && winners[0].score > 0;
    const title = el('h1', 'one-line', !scored ? 'Final scores' : winners.length > 1 ? 'It’s a tie!' : winners[0].name + ' wins!');
    const step = (p) => el('div', 'step', p ? [
      avatar(p), el('div', 'name one-line', p.name), el('div', 'score num', p.score),
      el('div', 'block num p' + Math.min(3, p.rank), p.rank),
    ] : []);
    const steps = [step(ranked[0]), step(ranked[1]), step(ranked[2])];
    const list = el('div', 'list', ranked.map((p) => el('div', 'row' + (p.rank === 1 && scored ? ' first' : '') + (p.connected ? '' : ' off'), [
      el('div', 'rank num', p.rank), avatar(p), el('div', 'name one-line', p.name),
      el('div', 'correct', p.correctCount + ' right'), el('div', 'score num', p.score),
    ])));
    const awards = el('div', 'awards', f.results.awards.map((a) => {
      const what = a.kind === 'MOST_CORRECT' ? ['Most correct', a.value + ' right']
        : a.kind === 'FASTEST' ? ['Fastest finger', (a.value / 10).toFixed(1) + ' s on average'] : ['Longest streak', a.value + ' in a row'];
      return el('div', 'award', [
        el('div', 'what', [what[0], el('span', '', what[1])]),
        el('div', 'who one-line', names(f.players.filter((p) => a.winners.indexOf(p.id) >= 0))),
      ]);
    }));
    awards.hidden = !f.results.awards.length;
    // Third place, second, first, and only then who won. Someone who tunes in later sees it all at once.
    const cues = [[steps[2], 0], [steps[1], 800], [steps[0], 1600], [title, 2200], [list, 2200], [awards, 2200]];
    function tick(now) {
      const since = now - at + frame.results.shownMs;
      cues.forEach((c) => c[0].classList.toggle('unseen', since < c[1]));
    }
    return { node: el('div', 'screen final', [title, el('div', 'body', [el('div', 'podium', [steps[1], steps[0], steps[2]]), list]), awards]), tick: tick };
  }

  // ---- which screen, and when ----

  /** How long the answer stays up before the scores: long enough to read it, but the scores get their turn as well. */
  function holdMs(f) {
    const r = f.reveal;
    const length = Math.max(40, Math.min(240, r.explanation.length + r.answer.length));
    const wanted = 5000 + 4000 * (length - 40) / 200;
    if (!r.autoAdvanceMs) return wanted;
    const total = r.shownMs + r.autoAdvanceMs;
    return Math.min(wanted, Math.max(total - 3000, total / 2));
  }

  function wantedScreen(f, now) {
    // Whatever changes how a finished round is drawn (someone was removed, say) is worth drawing it again for.
    const people = () => JSON.stringify(f.players.map((p) => [p.id, p.connected, p.score]));
    const q = f.question;
    if (f.phase === 'QUESTION' && q) return ['question' + q.number + q.prompt, questionScreen];
    if (f.phase === 'REVEAL' && q && f.reveal) {
      const scores = now - at + f.reveal.shownMs >= holdMs(f);
      return [(scores ? 'scores' : 'answer') + q.number + q.prompt + people(), scores ? scoresScreen : answerScreen];
    }
    if (f.phase === 'FINISHED' && f.results) return ['results' + people(), resultsScreen];
    return ['lobby' + f.roomCode, lobbyScreen];
  }

  function show(key, made) {
    const kind = key.match(/^[a-z]+/)[0];
    // The same kind of screen with newer facts just replaces the old one; anything else fades in.
    const fade = !screen || screen.kind !== kind || kind === 'question';
    stage.textContent = '';
    refit = [];
    if (fade) made.node.className += ' enter';
    stage.appendChild(made.node);
    screen = { key: key, kind: kind, update: made.update, tick: made.tick, ready: made.ready };
  }

  function draw() {
    if (!frame) return;
    const now = performance.now();
    const wanted = wantedScreen(frame, now);
    if (!screen || screen.key !== wanted[0]) {
      show(wanted[0], wanted[1](frame));
      if (screen.update) screen.update(frame);
      if (screen.ready) screen.ready();
    }
    if (screen.tick) screen.tick(now);
  }

  function resize() {
    rem = Math.min(window.innerWidth / 80, window.innerHeight / 45);
    document.documentElement.style.fontSize = rem + 'px';
    refit.forEach((run) => run());
  }

  const sound = window.TVSound;

  const api = {
    address: '',
    asksCode: true,

    receive: function (message) {
      let m = message;
      if (typeof m === 'string') {
        try { m = JSON.parse(m); } catch (e) { return; }
      }
      if (m && m.type === 'frame' && m.frame) api.render(m.frame);
      else if (m && m.type === 'closed') api.closed(m.reason, m.message);
      else if (m) sound.receive(m);
    },

    render: function (f) {
      sound.frame(f);
      const key = screen && screen.key;
      frame = f;
      at = performance.now();
      document.body.className = '';
      draw();
      if (screen.key === key && screen.update) screen.update(f);
    },

    closed: function (reason, message) {
      sound.stop();
      if (reason === 'OFF') api.notice('TV view is off', 'The host can switch it on in the app. This screen will notice.');
      else if (reason === 'FULL') api.notice('Enough screens already', 'This game is showing on as many screens as it can. This one will join in when another leaves.');
      else if (reason === 'UNKNOWN_ROOM') api.notice('No game with that code', 'Check the four letters in the host’s lobby.', { askCode: true });
      else if (api.asksCode) api.notice(message || 'This game has ended', 'Thanks for playing! To watch another game, type its room code.', { askCode: true });
      else api.notice(message || 'This game has ended', 'Thanks for playing!');
    },

    notice: function (title, text, options) {
      frame = null;
      const ask = options && options.askCode;
      const parts = [logo(), el('h1', '', title), el('p', '', text)];
      if (ask) {
        const input = el('input');
        input.name = 'code';
        input.maxLength = 4;
        input.required = true;
        input.autocomplete = 'off';
        input.setAttribute('aria-label', 'Room code');
        const form = el('form', '', [input, el('button', '', 'Show the game')]);
        form.method = 'get';
        parts.push(form);
      }
      const key = 'notice' + title + text + !!ask;
      if (screen && screen.key === key) return;
      document.body.className = ask ? 'typing' : '';
      show(key, { node: el('div', 'screen notice', parts) });
      const field = stage.querySelector('input');
      if (field) field.focus();
    },

    status: function (text) {
      statusPill.hidden = !text;
      if (text) setText(statusPill, text);
    },
  };

  window.TV = api;
  window.addEventListener('resize', resize);
  resize();
  if (document.fonts && document.fonts.load) {
    // Text is measured to make it fit, so it has to be measured again once it is in the right font.
    Promise.all([document.fonts.load('600 1em Oxanium'), document.fonts.load('500 1em "Atkinson Hyperlegible Next"')]).then(resize, resize);
  }
  (function loop() {
    draw();
    window.requestAnimationFrame(loop);
  })();
})();
