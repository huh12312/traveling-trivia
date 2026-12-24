/*
 * Decides which screen is up. A snapshot is the whole picture, so any one can follow any other, as after a dropped connection.
 */
(function () {
  'use strict';

  const TT = window.TT;
  const S = TT.screens;
  const app = document.getElementById('app');
  const statusPill = document.getElementById('status');
  const say = (id, text) => { document.getElementById(id).textContent = text; };

  let screen = null;
  let key = '';
  let room = null;
  let at = 0;
  let offline = false;
  let code = ((/[?&]code=([A-Za-z]{4})(?:&|$)/.exec(location.search) || [])[1] || '').toUpperCase();
  let memory = {};
  let asking = null;

  /** @param focus where a screen reader should start reading; not wanted where something is announced instead */
  function show(newKey, made, focus) {
    key = newKey;
    screen = made;
    app.textContent = '';
    app.appendChild(made.node);
    if (!focus) return;
    window.scrollTo(0, 0);
    const heading = app.querySelector('h1');
    if (heading) heading.focus({ preventScroll: true });
  }

  // ---- coming and going ----

  function entrance(problem, typedCode) {
    const known = code && TT.link.known(code);
    room = null;
    show('entrance', S.entrance({ code: code, typedCode: typedCode, name: (known && known.name) || TT.store.get('name') || '', problem: problem }, {
      join: join,
      otherRoom: () => { setCode(''); entrance(); },
    }), !problem);
    const empty = Array.from(app.querySelectorAll('input')).filter((i) => !i.value)[0];
    if (empty) empty.focus();
  }

  /** The address always says which room this is, so that a reload comes back to it. */
  function setCode(to) {
    code = to;
    try { history.replaceState(null, '', location.pathname + (code ? '?code=' + code : '')); } catch (e) { /* cosmetic */ }
  }

  function join(toCode, name) {
    TT.store.set('name', name);
    setCode(toCode);
    room = null;
    show('connecting', S.connecting(code, { cancel: () => { TT.link.leave(); entrance(); } }), true);
    TT.link.join(code, name);
  }

  /** The page's own question, as a browser's confirm() is not to be had everywhere. */
  function askToLeave() {
    if (asking) return;
    const before = document.activeElement;
    const close = () => {
      asking.remove();
      asking = null;
      app.inert = false;
      if (before && before.focus) before.focus();
    };
    const stay = S.button('main', 'Keep playing', close);
    asking = S.el('div', 'veil', S.el('div', 'card', [
      S.el('h2', '', 'Leave the game?', { id: 'leave-title' }),
      S.el('p', '', 'The others carry on without you. You can come back with the same link while the game is open.'),
      stay,
      S.button('second', 'Leave', () => {
        close();
        TT.link.leave();
        reconnecting(false);
        entrance();
      }),
    ], { role: 'dialog', 'aria-modal': 'true', 'aria-labelledby': 'leave-title' }));
    asking.addEventListener('keydown', (event) => { if (event.key === 'Escape') close(); });
    document.body.appendChild(asking);
    app.inert = true;
    stay.focus();
  }

  const actions = { leave: askToLeave, answer: (text) => TT.link.answer(text) };

  function reconnecting(on) {
    offline = on;
    statusPill.hidden = !on;
    statusPill.textContent = on ? 'Reconnecting…' : '';
  }

  // ---- the game ----

  function draw() {
    const round = room.round;
    // Whatever changes how a finished round is drawn is worth drawing it again for.
    const people = JSON.stringify(room.players.map((p) => [p.id, p.connected, p.score]));
    const which = round ? round.index + '/' + round.questionId + '/' + round.prompt : '';
    if (room.phase === 'QUESTION' && round) {
      if (memory.of !== which) memory = { of: which };
      const wanted = 'question ' + which + round.tieBreak + JSON.stringify(round.eligiblePlayerIds);
      if (key !== wanted) show(wanted, S.question(room, actions), true);
    } else if (room.phase === 'REVEAL' && round && round.reveal) {
      const first = memory.of !== which || !memory.tab;
      if (first) memory = { of: which, tab: 'answer', held: false, at: performance.now(), fresh: true };
      const wanted = 'reveal ' + which + people;
      if (key !== wanted) show(wanted, S.reveal(room, actions, memory), false);
      if (first) {
        window.scrollTo(0, 0);
        say('shout', S.spokenReveal(room));
      }
    } else if (room.phase === 'FINISHED') {
      const first = memory.of !== 'finished';
      if (first) memory = { of: 'finished', fresh: true };
      if (key !== 'finished' + people) show('finished' + people, S.results(room, actions, memory), first);
    } else if (key !== 'lobby') {
      memory = {};
      show('lobby', S.lobby(room, actions), true);
    }
    if (screen.update) screen.update(room, at, offline);
  }

  TT.link.onRoom = (now, when) => {
    const before = room;
    room = now;
    at = when;
    S.log.record(room);
    draw();
    const opened = room.phase === 'QUESTION' && room.round.leadInMs <= 0;
    const wasOpen = before && room.round && before.phase === 'QUESTION' && before.round.index === room.round.index && before.round.leadInMs <= 0;
    if (opened && !wasOpen) say('say', 'The clock is running.');
    else if (!opened) say('say', '');
    if (room.phase !== 'REVEAL') say('shout', '');
  };

  TT.link.onOffline = (on) => {
    reconnecting(on);
    if (room && screen && screen.update) screen.update(room, at, offline);
  };

  TT.link.onClosed = (message, unknownRoom) => {
    const wasIn = room !== null;
    reconnecting(false);
    if (asking) { asking.remove(); asking = null; app.inert = false; }
    S.log.clear();
    memory = {};
    if (unknownRoom) {
      const typed = code;
      setCode('');
      return entrance(message, typed);
    }
    room = null;
    show('over', S.over(message, wasIn, { again: () => entrance(), otherRoom: () => { setCode(''); entrance(); } }), true);
  };

  (function loop() {
    if (screen && screen.tick) screen.tick(performance.now());
    window.requestAnimationFrame(loop);
  })();

  // Only to be had over https; elsewhere the phone's own settings decide when its screen goes dark.
  function stayAwake() {
    if (navigator.wakeLock && !document.hidden) navigator.wakeLock.request('screen').catch(() => {});
  }
  document.addEventListener('visibilitychange', stayAwake);
  stayAwake();

  // A reload in the middle of a game goes straight back to it.
  const known = code && TT.link.known(code);
  if (known && known.active && known.name) join(code, known.name);
  else entrance();
})();
