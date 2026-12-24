/*
 * What the player sees. Every screen is a function that builds its elements once and returns {node, update(room), tick(now)}; main.js
 * decides which one is up. The words and rules are the app's: Phrases, Standings, Awards, GameLog and PlayerLooks over there.
 *
 * Names, themes and questions are other people's text. They only ever go in as text nodes, never through anything that reads HTML.
 */
(function () {
  'use strict';

  const TT = window.TT;
  const SVG = 'http://www.w3.org/2000/svg';
  const SEATS = 8;
  const LAST_SECONDS = 5;
  const STREAK_FROM = 3;
  const LETTERS = 'ABCD';
  const DIFFICULTY = { easy: 'Easy', medium: 'Medium', hard: 'Hard', expert: 'Expert' };
  const MODE = { MULTIPLE_CHOICE: 'Multiple choice', FILL_IN: 'Type the answer', MIXED: 'Mix of both' };
  const SHAPES = [
    'M50 0a50 50 0 1 0 0 100a50 50 0 1 0 0-100z',
    'M50 0L95 25V75L50 100L5 75V25z',
    'M16 4H84Q96 4 96 16V84Q96 96 84 96H16Q4 96 4 84V16Q4 4 16 4z',
    'M50-6Q62 38 106 50Q62 62 50 106Q38 62-6 50Q38 38 50-6z',
  ];
  const ICONS = {
    tick: 'M24 53L42 70L77 32',
    cross: 'M30 30L70 70M70 30L30 70',
    dash: 'M28 50H72',
    clock: 'M50 26V52L66 62M50 8a42 42 0 1 0 .1 0z',
    eye: 'M6 50Q50 2 94 50Q50 98 6 50zM50 38a12 12 0 1 0 .1 0z',
    lock: 'M28 46V32a22 22 0 0 1 44 0V46M20 46H80V88H20z',
    look: 'M50 30a20 20 0 1 0 .1 0zM50 6V14M50 86V94M6 50H14M86 50H94M19 19L25 25M75 75L81 81M81 19L75 25M25 75L19 81',
    star: 'M50 10L62 38L92 40L69 60L76 90L50 74L24 90L31 60L8 40L38 38z',
  };
  const COLORS = ['#B12F2F', '#A9612D', '#817122', '#22812A', '#248189', '#2F5BB1', '#652FB1', '#B12F91'];
  const PHRASES = {
    CORRECT: ['Correct!', 'That’s right!', 'You got it!', 'Spot on!', 'Right answer!'],
    CLOSE: ['Close enough, it counts!', 'We knew what you meant!', 'That counts!'],
    STREAK: ['Right again!', 'Correct, and on a roll!', 'Another one right!', 'Correct! Keep it going!'],
    WRONG: ['Not quite', 'Not this time', 'Good try, not the one', 'That one got away'],
    TIME_UP: ['Out of time', 'Time’s up', 'The clock got there first'],
    WATCHED: ['You sat this one out', 'Watching this one'],
  };

  // ---- small helpers ----

  function add(node, content) {
    if (content === undefined || content === null || content === false) return;
    if (Array.isArray(content)) content.forEach((c) => add(node, c));
    else node.appendChild(content.nodeType ? content : document.createTextNode(String(content)));
  }

  function el(tag, className, content, attributes) {
    const node = document.createElement(tag);
    if (className) node.className = className;
    add(node, content);
    if (attributes) Object.keys(attributes).forEach((name) => node.setAttribute(name, attributes[name]));
    return node;
  }

  function fill(node, content) {
    node.textContent = '';
    add(node, content);
  }

  /** Touches the page only when something is different, which also keeps screen readers from repeating themselves. */
  function setText(node, text) {
    if (node.textContent !== String(text)) node.textContent = text;
  }

  function shape(path, stroke) {
    const svg = document.createElementNS(SVG, 'svg');
    svg.setAttribute('viewBox', '0 0 100 100');
    svg.setAttribute('aria-hidden', 'true');
    const p = document.createElementNS(SVG, 'path');
    p.setAttribute('d', path);
    if (stroke) {
      p.setAttribute('class', 'line');
      p.setAttribute('stroke-width', stroke);
    }
    svg.appendChild(p);
    return svg;
  }

  const icon = (name) => shape(ICONS[name], 10);

  function button(className, content, action, attributes) {
    const node = el('button', className, content, attributes);
    node.type = 'button';
    node.addEventListener('click', action);
    return node;
  }

  const hidden = (text) => el('span', 'unseen', text);

  function joinNames(list) {
    return list.length < 2 ? list.join('') : list.slice(0, -1).join(', ') + ' and ' + list[list.length - 1];
  }

  const plural = (n, one) => n + ' ' + one + (n === 1 ? '' : 's');
  const you = (room) => room.players.filter((p) => p.id === room.youId)[0] || null;
  const hostName = (room) => (room.players.filter((p) => p.id === room.hostId)[0] || { name: 'the host' }).name;
  const label = (room, p) => (p.id === room.youId ? p.name + ' (you)' : p.name);
  const mayAnswer = (round, id) => !round.eligiblePlayerIds.length || round.eligiblePlayerIds.indexOf(id) >= 0;

  /** String.hashCode() as in Java, for everything that every device in the room has to agree on. */
  function hash(text) {
    let h = 0;
    for (let i = 0; i < text.length; i++) h = (Math.imul(31, h) + text.charCodeAt(i)) | 0;
    return h;
  }
  const mod = (n, size) => ((n % size) + size) % size;

  // ---- players ----

  function firstLetters(name, count) {
    const text = Array.from(name.trim()).slice(0, count).join('').trim();
    return text ? text[0].toUpperCase() + text.slice(1) : '?';
  }

  /** A colour nobody else in the room has, and one or two letters, by player id. */
  function looks(players) {
    const used = {};
    const initials = {};
    players.forEach((p) => { const l = firstLetters(p.name, 1); initials[l] = (initials[l] || 0) + 1; });
    const result = {};
    players.forEach((p) => {
      const wanted = mod(hash(p.id), COLORS.length);
      let slot = wanted;
      for (let i = 0; i < COLORS.length; i++) if (!used[(wanted + i) % COLORS.length]) { slot = (wanted + i) % COLORS.length; break; }
      used[slot] = true;
      const one = firstLetters(p.name, 1);
      const words = p.name.trim().split(/\s+/);
      const two = words.length < 2 ? firstLetters(p.name, 2) : firstLetters(words[0], 1) + firstLetters(words[1], 1);
      result[p.id] = { color: COLORS[slot], letters: initials[one] > 1 ? two : one };
    });
    return result;
  }

  function avatar(room, p, mark) {
    const look = looks(room.players)[p.id];
    const node = el('span', 'avatar' + (Array.from(look.letters).length > 1 ? ' two' : ''), el('b', '', look.letters), { 'aria-hidden': 'true' });
    node.style.background = look.color;
    if (mark) node.appendChild(el('span', 'mark ' + mark, icon(mark === 'bad' ? 'cross' : mark === 'none' ? 'dash' : 'tick')));
    return node;
  }

  /** Highest score first, in join order when level. Players level on points share a rank. */
  function ranked(players, score) {
    let rank = 0;
    let previous = null;
    return players.map((p, i) => ({ p: p, i: i })).sort((a, b) => score(b.p) - score(a.p) || a.i - b.i).map((x, i) => {
      if (score(x.p) !== previous) rank = i + 1;
      previous = score(x.p);
      return { p: x.p, rank: rank };
    });
  }

  function standing(room) {
    const me = you(room);
    if (!me || room.players.length < 2) return '';
    const sorted = ranked(room.players, (p) => p.score).map((x) => x.p);
    if (sorted[0].score === me.score) {
      const rival = sorted.filter((p) => p.id !== me.id)[0];
      return me.score === rival.score ? 'Level with ' + rival.name : 'In the lead by ' + (me.score - rival.score);
    }
    const ahead = sorted.filter((p) => p.score > me.score).pop();
    return ahead.score - me.score + ' behind ' + ahead.name;
  }

  function scoreRows(room, withRound) {
    const points = (p) => (p.lastRound ? p.lastRound.points : 0);
    const before = {};
    ranked(room.players, (p) => p.score - points(p)).forEach((x) => { before[x.p.id] = x.rank; });
    // Nobody can lose a place before anyone has scored.
    const fresh = room.players.every((p) => p.score === points(p));
    return el('ol', 'rows', ranked(room.players, (p) => p.score).map((x) => {
      const p = x.p;
      const moved = withRound && !fresh ? before[p.id] - x.rank : 0;
      return el('li', 'row' + (p.id === room.youId ? ' me' : '') + (p.connected ? '' : ' away'), [
        hidden('Place '), el('span', 'rank num', x.rank),
        withRound && el('span', 'move' + (moved < 0 ? ' down' : ''), moved > 0 ? '▲' : moved < 0 ? '▼' : '–', { 'aria-hidden': 'true' }),
        avatar(room, p),
        el('span', 'name', [label(room, p), p.connected ? null : el('small', '', 'Not connected'), p.connected && p.streak >= STREAK_FROM && withRound ? el('small', '', p.streak + ' in a row') : null]),
        withRound && points(p) > 0 && el('span', 'delta num', '+' + points(p)),
        el('span', 'score num', p.score), hidden(' points'),
      ]);
    }));
  }

  // ---- the parts that several screens share ----

  function lookButton() {
    const node = button('icon', icon('look'), () => { TT.look.toggle(); name(); });
    const name = () => node.setAttribute('aria-label', TT.look.light ? 'Switch to the dark look' : 'Switch to the light look');
    name();
    return node;
  }

  function leaveButton(actions) {
    return button('icon', icon('cross'), actions.leave, { 'aria-label': 'Leave the game' });
  }

  function logo() {
    return el('img', 'logo', null, { src: 'play/logo.jpg', alt: '', width: '96', height: '96' });
  }

  /** How many regular questions there are. While a tie-break is on, the summary counts it as well. */
  function regularTotal(room) {
    const round = room.round;
    const total = room.game ? room.game.totalQuestions : 0;
    return round.tieBreak ? Math.max(1, round.index + 1 - Math.max(1, round.tieBreakNumber)) : Math.max(total, round.index + 1);
  }

  const counter = (room) => (room.round.tieBreak ? 'Tie-break ' + Math.max(1, room.round.tieBreakNumber) : 'Question ' + (room.round.index + 1) + ' of ' + regularTotal(room));

  /** @param score what to show as this player's score: at the reveal the new one, before that the old */
  function gameTop(room, actions) {
    const total = regularTotal(room);
    const me = you(room);
    const segments = el('div', 'segments', null, { 'aria-hidden': 'true' });
    for (let i = 0; i < Math.min(30, total); i++) segments.appendChild(el('i', i < room.round.index ? 'done' : i === room.round.index ? 'now' : ''));
    return el('header', 'top', [
      el('div', 'bar', [
        leaveButton(actions),
        el('span', 'count', counter(room)),
        el('span', 'mine num', [hidden('Your score: '), me ? me.score : 0]),
        lookButton(),
      ]),
      segments,
    ]);
  }

  const ticket = (round) => el('p', 'ticket', [el('span', '', round.packName), ' · ', DIFFICULTY[round.difficulty] || '']);

  function promptOf(round) {
    return el('h1', 'prompt' + (round.prompt.length > 140 ? ' long' : ''), round.prompt, { tabindex: '-1' });
  }

  function tile(i, tag) {
    const text = el('span', 'text');
    const words = el('span', 'words', text);
    const node = el(tag, 'tile t' + (i % 4), [el('span', 'badge', [shape(SHAPES[i % 4]), el('b', '', LETTERS[i % 4])]), words]);
    return { node: node, text: text, words: words };
  }

  function facts(room) {
    const plan = room.planned;
    if (!plan) return el('p', 'muted', hostName(room) + ' is picking the themes and settings. They’ll show up here.');
    const c = plan.config;
    const levels = c.difficulties.length === 4 ? 'All levels' : Object.keys(DIFFICULTY).filter((d) => c.difficulties.indexOf(d) >= 0).map((d) => DIFFICULTY[d]).join(', ');
    return el('dl', 'facts', [
      ['Themes', plan.packNames.join(', ')], ['Questions', plan.totalQuestions], ['Difficulty', levels],
      ['Answers', MODE[c.answerMode] || ''], ['Timer', c.secondsPerQuestion > 0 ? plural(c.secondsPerQuestion, 'second') : 'No timer'],
    ].map((f) => el('div', '', [el('dt', '', f[0]), el('dd', '', f[1])])));
  }

  // ---- before the game ----

  /** Asks for whatever is not known yet: the room, the player's name, or both. */
  function entrance(options, actions) {
    const problem = el('p', 'problem', options.problem || '', { role: 'alert', id: 'problem' });
    problem.hidden = !options.problem;
    const complain = (field, text) => {
      problem.hidden = false;
      problem.textContent = text;
      field.focus();
    };
    const common = { autocomplete: 'off', autocorrect: 'off', spellcheck: 'false', 'aria-describedby': 'problem' };
    let code = null;
    if (!options.code) {
      code = el('input', 'letters', null, Object.assign({ id: 'code', maxlength: '4', autocapitalize: 'characters', enterkeyhint: 'next' }, common));
      code.value = options.typedCode || '';
    }
    const name = el('input', '', null, Object.assign({ id: 'name', maxlength: '16', autocapitalize: 'words', enterkeyhint: 'go' }, common));
    name.value = options.name || '';
    const form = el('form', 'card', [
      code ? [el('label', '', 'Room code', { for: 'code' }), code]
        : [el('p', 'muted', 'Room code'), el('p', 'code', [el('span', '', options.code, { 'aria-hidden': 'true' }), hidden(options.code.split('').join(' '))])],
      el('label', '', 'Your name', { for: 'name' }), name,
      problem,
      el('button', 'main', 'Join the game', { type: 'submit' }),
    ]);
    form.noValidate = true;
    form.addEventListener('submit', (event) => {
      event.preventDefault();
      const room = code ? code.value.trim().toUpperCase() : options.code;
      if (!/^[A-Z]{4}$/.test(room)) return complain(code, 'The room code is the four letters on the host’s screen.');
      const who = name.value.trim();
      if (!who) return complain(name, 'Type a name so your friends know who you are.');
      actions.join(room, who);
    });
    return {
      node: el('div', 'screen narrow', [
        el('header', 'bar', [el('span', 'count'), lookButton()]),
        el('div', 'brand', [logo(), el('h1', '', 'Traveling Trivia', { tabindex: '-1' })]),
        form,
        options.code && button('quiet', 'Join a different room', actions.otherRoom),
      ]),
    };
  }

  function connecting(code, actions) {
    return {
      node: el('div', 'screen narrow center', [logo(), el('h1', '', 'Joining the game…', { tabindex: '-1' }), el('p', 'muted', 'Room ' + code), button('second', 'Cancel', actions.cancel)]),
    };
  }

  /** The end of the connection, whatever the reason. */
  function over(message, wasIn, actions) {
    return {
      node: el('div', 'screen narrow center', [
        logo(), el('h1', '', wasIn ? 'You’re out of the game' : 'Couldn’t join the game', { tabindex: '-1' }),
        el('p', '', message || 'The game has ended.', { role: 'alert' }),
        button('main', wasIn ? 'Join again' : 'Try again', actions.again),
        button('quiet', 'Join a different room', actions.otherRoom),
      ]),
    };
  }

  function lobby(room, actions) {
    const count = el('h2', '', '', { 'aria-live': 'polite' });
    const people = el('ul', 'people');
    const plan = el('div');
    const wait = el('p', 'wait');
    function update(now) {
      setText(count, 'Players (' + now.players.length + ' of ' + SEATS + ')');
      fill(people, now.players.map((p) => el('li', 'chip' + (p.id === now.youId ? ' me' : '') + (p.connected ? '' : ' away'), [
        avatar(now, p), el('span', 'name', label(now, p)), p.id === now.hostId ? [el('span', 'host', icon('star')), hidden(' (host)')] : null,
      ])));
      fill(plan, facts(now));
      setText(wait, 'Waiting for ' + hostName(now) + ' to start…');
    }
    return {
      node: el('div', 'screen lobby', [
        el('header', 'bar', [leaveButton(actions), el('span', 'count', 'Lobby'), lookButton()]),
        el('section', 'card lit', [
          el('h1', '', 'You’re in ' + hostName(room) + '’s game', { tabindex: '-1' }), el('p', '', 'Room code'),
          el('p', 'code', [el('span', '', room.roomCode, { 'aria-hidden': 'true' }), hidden(room.roomCode.split('').join(' '))]),
        ]),
        el('section', '', [count, people]),
        el('section', 'card', [el('h2', '', 'Coming up'), plan]),
        wait,
        el('p', 'muted small', 'Keep this page open. If your phone locks or you switch apps, you’re back in as soon as you return.'),
      ]),
      update: update,
    };
  }

  // ---- a question ----

  function tieBanner(room) {
    const round = room.round;
    if (!round.tieBreak) return null;
    const others = room.players.filter((p) => mayAnswer(round, p.id) && p.id !== room.youId).map((p) => p.name);
    return el('div', 'tie', [el('b', '', 'Tie-break!'), ' ', el('span', '', mayAnswer(round, room.youId)
      ? 'You’re playing off against ' + joinNames(others) + '. Miss one they get right and you’re out.'
      : joinNames(others) + ' are playing off for first place. You’re watching.')]);
  }

  function question(room, actions) {
    const typed = room.round.kind === 'FILL_IN';
    const taking = mayAnswer(room.round, room.youId);
    const trail = el('i');
    const seconds = el('span', 'num');
    const clock = el('div', 'clock', [el('div', 'track', trail), seconds], { role: 'timer', 'aria-label': 'Time left' });
    const strip = el('div', 'strip');
    const note = el('p', 'note', '', { role: 'status' });
    let latest = room;
    let at = performance.now();
    let offline = false;
    /** What was picked here and not confirmed yet. A tap closes the question, but only the game can say it is locked in. */
    let pending = null;
    let reopen = 0;
    let open = false;
    let lastSecond = null;

    let input = null;
    let submit = null;
    let tiles = [];
    let answers;
    if (typed && taking) {
      input = el('input', '', null, { id: 'answer', maxlength: '120', autocomplete: 'off', autocorrect: 'off', autocapitalize: 'none', spellcheck: 'false', enterkeyhint: 'done' });
      submit = el('button', 'main', 'Lock in', { type: 'submit' });
      const title = el('label', '', '', { for: 'answer' });
      answers = el('form', 'typing', [title, input, submit]);
      answers.addEventListener('submit', (event) => {
        event.preventDefault();
        if (input.value.trim()) give(input.value.trim());
      });
    } else if (typed) {
      answers = el('p', 'card muted', joinNames(room.players.filter((p) => mayAnswer(room.round, p.id)).map((p) => p.name)) + ' are typing their answers…');
    } else {
      answers = el('div', 'tiles');
    }

    function give(text) {
      const round = latest.round;
      if (!open || !text) return;
      pending = text;
      actions.answer(text);
      draw(round);
    }

    function drawTiles(round, chosen) {
      const count = round.options.length;
      if (tiles.length !== (count || 4) || tiles.shown !== count) {
        // During the lead-in nobody has the options yet: outlines hold their places.
        tiles = (count ? round.options : ['', '', '', '']).map((text, i) => {
          const t = tile(i, count && taking ? 'button' : 'div');
          t.value = text;
          t.state = hidden('');
          if (count) {
            t.text.textContent = text;
            t.node.appendChild(t.state);
          } else {
            t.node.setAttribute('aria-hidden', 'true');
          }
          if (count && taking) {
            t.node.type = 'button';
            t.node.addEventListener('click', () => give(text));
          }
          return t;
        });
        tiles.shown = count;
        fill(answers, tiles.map((t) => t.node));
      }
      tiles.forEach((t) => {
        const picked = chosen !== null && t.value.trim() === chosen.trim();
        const mood = !count ? ' waiting' : !taking ? ' other' : picked ? ' picked' : chosen !== null ? ' faded' : '';
        t.node.className = t.node.className.replace(/ (waiting|other|picked|faded)/g, '') + mood;
        if (count && taking) t.node.setAttribute('aria-disabled', String(!open));
        setText(t.state, picked ? (round.yourAnswer ? ', locked in' : ', sending') : '');
      });
    }

    function draw(round) {
      const reading = round.leadInMs > 0;
      const mine = typeof round.yourAnswer === 'string' ? round.yourAnswer : null;
      const chosen = mine !== null ? mine : pending;
      const wasOpen = open;
      open = !offline && !reading && taking && chosen === null;
      if (input) {
        input.disabled = !open;
        submit.disabled = !open;
        if (chosen !== null) input.value = chosen;
        setText(answers.firstChild, reading ? 'Read first. You can type in a moment' : mine !== null ? 'Locked in' : 'Type your answer');
        if (open && !wasOpen) input.focus({ preventScroll: true });
      } else if (!typed) {
        drawTiles(round, chosen);
      }
      setText(note, offline ? 'Answers are closed until you’re connected again.'
        : reading ? 'Answers open in a moment'
          : mine !== null ? 'Locked in. Waiting for the others…'
            : chosen !== null ? 'Sending your answer…'
              : !taking ? 'You’re watching this one' : typed ? 'Close spellings count.' : 'Pick an answer');
    }

    function update(now, when, isOffline) {
      latest = now;
      at = when;
      const back = offline && !isOffline;
      offline = isOffline;
      if (now.round.yourAnswer) pending = null;
      clearTimeout(reopen);
      // Back again: the answer is sent again if it was lost. Should even that fail, let the player answer again.
      if (back && pending !== null) reopen = setTimeout(() => { pending = null; draw(latest.round); }, 3000);
      draw(now.round);
      const taking2 = now.players.filter((p) => mayAnswer(now.round, p.id));
      fill(strip, [
        hidden(taking2.filter((p) => p.answered).length + ' of ' + taking2.length + ' answered'),
        taking2.map((p) => {
          const face = avatar(now, p, p.answered ? 'ok' : null);
          if (!p.connected) face.className += ' away';
          return face;
        }),
      ]);
    }

    function tick(now) {
      const round = latest.round;
      clock.hidden = !(round.durationMs > 0);
      if (clock.hidden) return;
      // The clock stands still until the game says that it runs, however long the lead-in takes.
      const left = round.leadInMs > 0 ? round.durationMs : Math.max(0, round.remainingMs - (now - at));
      trail.style.transform = 'scaleX(' + Math.min(1, left / round.durationMs).toFixed(4) + ')';
      const second = Math.ceil(left / 1000);
      if (second === lastSecond) return;
      lastSecond = second;
      setText(seconds, second);
      const last = second <= LAST_SECONDS && round.leadInMs <= 0;
      clock.className = 'clock' + (last ? ' last' : '') + (last && open ? ' beat' + (second % 2) : '');
    }

    return {
      node: el('div', 'screen game', [gameTop(room, actions), clock, tieBanner(room), strip, ticket(room.round), promptOf(room.round), answers, note]),
      update: update,
      tick: tick,
    };
  }

  // ---- the answer, and the scores ----

  function verdict(room) {
    const me = you(room);
    const round = room.round;
    const result = me && me.lastRound;
    const answered = result && typeof result.answer === 'string';
    const kind = !result ? 'WATCHED' : !answered ? 'TIME_UP' : result.correct ? 'CORRECT' : 'WRONG';
    const close = kind === 'CORRECT' && round.kind === 'FILL_IN' && result.answer.trim().toLowerCase() !== round.reveal.correctAnswer.trim().toLowerCase();
    const pool = kind !== 'CORRECT' ? kind : close ? 'CLOSE' : me.streak >= STREAK_FROM ? 'STREAK' : 'CORRECT';
    const words = PHRASES[pool];
    return { kind: kind, close: close, result: result, words: words[mod(hash(pool + '/' + (round.questionId.trim() || round.prompt)), words.length)] };
  }

  /** How long the answer stays up before the scores: long enough to read it. */
  function holdMs(round) {
    const extra = Math.max(40, Math.min(240, round.reveal.explanation.length + round.reveal.correctAnswer.length)) - 40;
    const wanted = 3500 + 3500 * extra / 200;
    const auto = round.reveal.autoAdvanceMs;
    return auto > 0 ? Math.min(wanted, Math.max(auto - 2000, 2000)) : wanted;
  }

  /** What to tell a screen reader, which hears it once and in one piece. */
  function spokenReveal(room) {
    const v = verdict(room);
    const reveal = room.round.reveal;
    return [
      v.words.replace(/([^.!?])$/, '$1.'), v.result && v.result.points > 0 ? 'Plus ' + plural(v.result.points, 'point') + '.' : '',
      'The answer is ' + reveal.correctAnswer + '.', reveal.explanation, reveal.tieBreakNext ? 'A tie-break is next.' : '',
    ].filter(Boolean).join(' ');
  }

  /** @param memory outlives the screen, which is built anew when somebody comes or goes: {tab, held, at} */
  function reveal(room, actions, memory) {
    const round = room.round;
    const r = round.reveal;
    const v = verdict(room);
    const mine = v.result && typeof v.result.answer === 'string' ? v.result.answer.trim() : null;
    const right = r.correctAnswer.trim();
    const picked = (text) => room.players.filter((p) => p.lastRound && typeof p.lastRound.answer === 'string' && p.lastRound.answer.trim() === text.trim())
      .sort((a, b) => (b.id === room.youId) - (a.id === room.youId));

    const points = v.result ? v.result.points : 0;
    const banner = el('div', 'verdict ' + v.kind.toLowerCase(), [
      icon({ CORRECT: 'tick', WRONG: 'cross', TIME_UP: 'clock', WATCHED: 'eye' }[v.kind]), el('b', '', v.words), points > 0 && el('span', 'num', '+' + points),
    ]);

    let answers;
    if (round.kind === 'FILL_IN') {
      answers = el('ul', 'typed', room.players.filter((p) => p.lastRound).sort((a, b) => (b.id === room.youId) - (a.id === room.youId)).map((p) => {
        const said = typeof p.lastRound.answer === 'string' ? p.lastRound.answer : null;
        const mark = said === null ? 'none' : p.lastRound.correct ? 'ok' : 'bad';
        return el('li', '', [avatar(room, p, mark), el('span', 'name', [el('small', '', label(room, p)), el('span', said === null ? 'muted' : '', said === null ? 'No answer' : said),
          hidden(said === null ? '' : p.lastRound.correct ? ', right' : ', wrong')])]);
      }));
    } else {
      answers = el('div', 'tiles', round.options.map((text, i) => {
        const t = tile(i, 'div');
        const isRight = text.trim() === right;
        const isMine = mine !== null && text.trim() === mine;
        t.node.className += isRight ? ' right' : isMine ? ' wrong' : ' other';
        const who = picked(text);
        t.text.textContent = text;
        t.node.appendChild(hidden((isRight ? ', correct answer' : isMine ? ', your answer, incorrect' : '') + (who.length ? '. Chosen by ' + joinNames(who.map((p) => label(room, p))) : '')));
        if (who.length) {
          t.words.appendChild(el('span', 'pickers', [who.slice(0, 5).map((p) => {
            const face = avatar(room, p);
            if (p.id === room.youId) face.className += ' ring';
            return face;
          }), who.length > 5 && el('span', 'num', '+' + (who.length - 5))], { 'aria-hidden': 'true' }));
        }
        if (isRight || isMine) t.node.appendChild(el('span', 'state', icon(isRight ? 'tick' : 'cross')));
        return t.node;
      }));
    }

    const split = [];
    if (v.kind === 'CORRECT' && points > 0) {
      split.push('Correct ' + (points - v.result.speedBonus - v.result.streakBonus));
      if (v.result.speedBonus > 0) split.push('Speed ' + v.result.speedBonus);
      if (v.result.streakBonus > 0) split.push('Streak ' + v.result.streakBonus);
    }
    const why = el('div', 'card why ' + v.kind.toLowerCase(), [
      split.length > 0 && el('p', 'split', split.join(' + ')),
      v.close ? el('p', 'said', ['Accepted as “', el('b', '', r.correctAnswer), '”']) : el('p', 'said', ['Answer: ', el('b', '', r.correctAnswer)]),
      r.explanation && el('p', '', r.explanation),
      r.tieBreakNext && el('p', 'level', round.tieBreak ? 'Still level! Another tie-break is next.' : 'It’s level at the top! A tie-break is next.'),
    ]);

    const answerSide = el('section', 'side answer', [banner, ticket(round), promptOf(round), answers, why], { 'aria-label': 'Answer' });
    const scoreSide = el('section', 'side scores', [el('h2', '', 'Scoreboard', { tabindex: '-1' }), el('p', 'muted', standing(room)), scoreRows(room, true)], { 'aria-label': 'Scores' });
    const tabs = {
      answer: button('tab', 'Answer', () => { memory.held = true; turn('answer'); }),
      scores: button('tab', 'Scores', () => { memory.held = true; turn('scores'); }),
    };
    const next = el('p', 'next');
    const sides = el('div', 'sides', [answerSide, scoreSide]);

    function turn(tab) {
      if (memory.tab !== tab) window.scrollTo(0, 0);
      memory.tab = tab;
      sides.className = 'sides show-' + tab;
      tabs.answer.setAttribute('aria-pressed', String(tab === 'answer'));
      tabs.scores.setAttribute('aria-pressed', String(tab === 'scores'));
    }
    turn(memory.tab);
    if (memory.fresh) {
      memory.fresh = false;
      sides.className += ' fresh';
    }
    // Somebody who is reading or scrolling is not hurried along.
    sides.addEventListener('pointerdown', () => { memory.held = true; });

    let latest = room;
    let at = performance.now();
    function tick(now) {
      if (memory.tab === 'answer' && !memory.held && now - memory.at > holdMs(round)) turn('scores');
      const auto = latest.round.reveal.autoAdvanceMs;
      const done = !round.tieBreak && round.index + 1 < regularTotal(latest) ? 'Next question' : r.tieBreakNext ? 'Tie-break' : 'Results';
      setText(next, auto > 0 ? done + ' in ' + Math.max(0, Math.ceil((auto - (now - at)) / 1000)) + '…' : 'Waiting for ' + hostName(latest) + '…');
    }
    return {
      node: el('div', 'screen game reveal', [
        gameTop(room, actions), sides, el('footer', '', [next, el('div', 'tabs', [tabs.answer, tabs.scores])]),
      ]),
      update: (now, when) => { latest = now; at = when; },
      tick: tick,
    };
  }

  // ---- the end ----

  /** Every player's result in each revealed round of the current game, by the rules of the app's GameLog. */
  const log = {
    rounds: [],
    over: false,
    last: null,
    clear: function () { log.rounds = []; log.over = false; log.last = null; },
    record: function (room) {
      if (room.phase === 'LOBBY' || room.phase === 'FINISHED') log.over = true;
      const round = room.round;
      if (!round) return;
      // The lobby in between can be missed during a dropped connection.
      if (log.over || (log.last && startedAfresh(log.last, room))) log.clear();
      log.last = room;
      if (room.phase !== 'REVEAL' || round.tieBreak || log.rounds.some((r) => r.index === round.index)) return;
      const results = {};
      room.players.forEach((p) => { if (p.lastRound) results[p.id] = p.lastRound; });
      log.rounds.push({ index: round.index, results: results });
    },
  };

  /** Within one game questions only move forward and scores only rise. */
  function startedAfresh(before, now) {
    const old = before.round;
    const round = now.round;
    return round.index < old.index
      || (round.index === old.index && (round.questionId !== old.questionId || round.prompt !== old.prompt || (!!old.reveal && !round.reveal)))
      || JSON.stringify([before.game && before.game.config, before.game && before.game.packNames]) !== JSON.stringify([now.game && now.game.config, now.game && now.game.packNames])
      || now.players.some((p) => before.players.some((q) => q.id === p.id && p.score < q.score));
  }

  function awards(room) {
    if (room.players.length < 2) return [];
    const total = room.game ? room.game.totalQuestions : 0;
    const rounds = log.rounds.slice().sort((a, b) => a.index - b.index);
    // Someone who missed a question cannot know who was fastest, so leaves that out rather than guess.
    const complete = total > 0 && rounds.length === total && rounds.every((r, i) => r.index === i);
    const best = (title, value, words, highest) => {
      const scored = room.players.map((p) => ({ p: p, n: value(p) })).filter((x) => x.n !== null);
      if (!scored.length) return null;
      const top = (highest ? Math.max : Math.min).apply(null, scored.map((x) => x.n));
      return { title: title, value: words(top), winners: scored.filter((x) => x.n === top).map((x) => x.p) };
    };
    const tenths = (p) => {
      const times = rounds.map((r) => r.results[p.id]).filter((x) => x && x.correct && typeof x.answerMs === 'number').map((x) => x.answerMs);
      return times.length ? Math.round(times.reduce((a, b) => a + b, 0) / times.length / 100) : null;
    };
    const streak = (p) => {
      let run = 0;
      let longest = 0;
      rounds.forEach((r) => { run = r.results[p.id] && r.results[p.id].correct ? run + 1 : 0; longest = Math.max(longest, run); });
      return longest >= 2 ? longest : null;
    };
    return [
      best('Most correct', (p) => p.correctCount || null, (n) => n + ' right', true),
      complete ? best('Fastest finger', tenths, (n) => (n / 10).toFixed(1) + ' s on average', false) : null,
      complete ? best('Longest streak', streak, (n) => n + ' in a row', true) : null,
    ].filter(Boolean);
  }

  function headline(room) {
    const first = ranked(room.players, (p) => p.score).filter((x) => x.rank === 1).map((x) => x.p);
    return !first.length || first[0].score === 0 ? 'Final scores' : first.length > 1 ? 'It’s a tie!' : first[0].id === room.youId ? 'You win!' : first[0].name + ' wins!';
  }

  function results(room, actions, memory) {
    const order = ranked(room.players, (p) => p.score);
    const step = (x, place) => el('li', 'step s' + place, x ? [
      avatar(room, x.p), el('span', 'name', label(room, x.p)), el('span', 'num', x.p.score), el('span', 'block num p' + Math.min(3, x.rank), [hidden('Place '), x.rank]),
    ] : null);
    const prizes = awards(room);
    const node = el('div', 'screen final' + (memory.fresh ? ' fresh' : ''), [
      el('header', 'bar', [leaveButton(actions), el('span', 'count', 'Results'), lookButton()]),
      el('div', 'columns', [
        el('section', '', [
          el('h1', 'winner', headline(room), { tabindex: '-1' }),
          el('ol', 'podium', [step(order[0], 1), step(order[1], 2), step(order[2], 3)]),
          prizes.length > 0 && el('div', 'awards', [el('h2', '', 'Awards'), prizes.map((a) => el('div', 'award', [
            el('p', '', [el('b', '', a.title), ' · ' + a.value]), el('p', 'who', joinNames(a.winners.map((p) => label(room, p)))),
          ]))]),
        ]),
        el('section', '', [
          el('h2', '', 'Final scores'), scoreRows(room, false),
          el('p', 'wait', 'Waiting for ' + hostName(room) + ' to start another game.'),
          button('second', 'Leave the game', actions.leave),
        ]),
      ]),
    ]);
    memory.fresh = false;
    return { node: node };
  }

  TT.screens = {
    entrance: entrance, connecting: connecting, over: over, lobby: lobby, question: question, reveal: reveal, results: results,
    spokenReveal: spokenReveal, headline: headline, counter: counter, log: log, el: el, button: button,
  };
})();
