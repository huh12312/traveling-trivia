/*
 * Plays the clips that a room sends its TVs, such as a question being read out. render.js passes on every message and
 * frame; a transport uses these:
 *
 *   TVSound.report = function (on) {...}   called with whether this TV can play sound, whenever that becomes known
 *   TVSound.check()                        for browsers, which keep quiet until somebody has touched the page: finds out,
 *                                          and if so offers "Turn on sound". Without it, sound is taken to be allowed.
 *
 * A clip comes in pieces: {type: 'clip', id, mime, index, count, data, question}. Pieces are in order; index 0 starts a new
 * clip, and one that misses a piece is forgotten. A clip with a question number plays only while that question is up: it
 * waits if it is early and is dropped if it is late. {type: 'stopClip'} silences everything. Whatever plays stops
 * when the question changes, is revealed, or another clip starts.
 */
(function () {
  'use strict';

  /** Of the TV's own volume, which is never touched. Speech at full scale would be louder than what was on before. */
  const VOLUME = 0.8;

  /** Never put into the page: the Cast SDK would take it for the player that it is supposed to run. */
  const audio = new Audio();
  audio.volume = VOLUME;

  let coming = null;   // the clip whose pieces are arriving
  let waiting = null;  // complete, but its question is not up yet
  let current = null;  // playing, or refused for want of a touch
  let url = '';

  let phase = '';
  let number = 0;
  let allowed = true;
  let reported = null;
  let button = null;

  function clear() {
    current = null;
    if (!url) return;
    audio.pause();
    audio.removeAttribute('src');
    URL.revokeObjectURL(url);
    url = '';
  }

  function forget() {
    if (!current || !current.silent) clear(); // a check under way may finish
  }

  function start(clip) {
    clear();
    current = clip;
    url = URL.createObjectURL(clip.blob);
    audio.src = url;
    attempt(clip, 2);
  }

  function attempt(clip, tries) {
    const started = audio.play();
    if (!started || !started.then) return allow(true); // a browser this old does not say, nor does it block anything
    clip.trying = true;
    started.then(function () {
      clip.trying = false;
      if (current === clip) allow(true);
    }, function (e) {
      clip.trying = false;
      if (current !== clip) return; // something else came along
      if (e.name === 'NotAllowedError') allow(false);
      // Chrome can blame the new clip for the pause that ended the last one.
      else if (e.name === 'AbortError' && tries > 1) attempt(clip, tries - 1);
      else drop(clip);
    });
  }

  function drop(clip) {
    if (current !== clip) return;
    clear();
    showButton();
  }

  function allow(on) {
    allowed = on;
    if (reported !== on) api.report(on);
    reported = on;
    // The clip that was refused stays current, to be played on a touch if its question is still up by then.
    if (!on && current && current.silent) drop(current);
    showButton();
  }

  audio.addEventListener('ended', function () { drop(current); });
  audio.addEventListener('error', function () { if (url) drop(current); });

  /** A twentieth of a second of nothing. */
  function silentClip() {
    const samples = 400;
    const view = new DataView(new ArrayBuffer(44 + samples * 2));
    const text = function (at, s) { for (let i = 0; i < s.length; i++) view.setUint8(at + i, s.charCodeAt(i)); };
    text(0, 'RIFF'); view.setUint32(4, 36 + samples * 2, true); text(8, 'WAVEfmt ');
    view.setUint32(16, 16, true); view.setUint16(20, 1, true); view.setUint16(22, 1, true);
    view.setUint32(24, 8000, true); view.setUint32(28, 16000, true); view.setUint16(32, 2, true); view.setUint16(34, 16, true);
    text(36, 'data'); view.setUint32(40, samples * 2, true);
    return { id: 'silence', silent: true, blob: new Blob([view.buffer], { type: 'audio/wav' }) };
  }

  /** In the lobby, before anyone minds; later only once there was something to hear. */
  function showButton() {
    if (!button) return;
    const show = !allowed && (phase === 'LOBBY' || !!current);
    if (button.hidden === !show) return;
    button.hidden = !show;
    document.documentElement.className = show ? 'mouse' : '';
    if (show && !(document.activeElement && document.activeElement.tagName === 'INPUT')) button.focus(); // OK on a remote presses it
  }

  /** Has to happen within the event that is somebody touching the page. */
  function touched() {
    // A press on the button counts twice, as a key and as a click.
    if (!allowed && !(current && current.trying)) start(current || silentClip());
  }

  function bytes(base64) {
    const text = atob(base64);
    const out = new Uint8Array(text.length);
    for (let i = 0; i < text.length; i++) out[i] = text.charCodeAt(i);
    return out;
  }

  function piece(m) {
    if (m.index === 0) coming = { id: m.id, mime: m.mime, count: m.count, question: m.question, parts: [] };
    if (!coming || coming.id !== m.id || coming.parts.length !== m.index) {
      coming = null;
      return;
    }
    try { coming.parts.push(bytes(m.data)); } catch (e) { coming = null; return; }
    if (coming.parts.length < coming.count) return;
    const clip = { id: coming.id, question: coming.question, blob: new Blob(coming.parts, { type: coming.mime }) };
    coming = null;
    if (!clip.question || isUp(clip)) start(clip);
    else if (!isPast(clip)) waiting = clip;
  }

  const isUp = (clip) => phase === 'QUESTION' && clip.question === number;
  const isPast = (clip) => number > 0 && clip.question <= number;

  const api = {
    report: function () {},

    check: function () {
      button = document.createElement('button');
      button.id = 'sound';
      button.type = 'button';
      button.hidden = true;
      button.textContent = 'Turn on sound';
      document.body.insertBefore(button, document.getElementById('stage'));
      document.addEventListener('click', touched);
      document.addEventListener('keydown', touched);
      start(silentClip());
    },

    receive: function (m) {
      if (m.type === 'clip') piece(m);
      else if (m.type === 'stopClip') api.stop();
    },

    /** Every frame, before it is drawn. */
    frame: function (f) {
      const nowNumber = f.question ? f.question.number : 0;
      if (f.phase === phase && nowNumber === number) return;
      const newGame = f.phase === 'LOBBY';
      phase = f.phase;
      number = nowNumber;
      forget();
      if (coming && (newGame || !coming.question || (isPast(coming) && !isUp(coming)))) coming = null;
      if (waiting && isUp(waiting)) {
        const clip = waiting;
        waiting = null;
        start(clip);
      } else if (waiting && (newGame || isPast(waiting))) {
        waiting = null;
      }
      showButton();
    },

    stop: function () {
      coming = waiting = null;
      forget();
      showButton();
    },

    /** For a look from outside. */
    audio: audio,
  };
  window.TVSound = api;
})();
