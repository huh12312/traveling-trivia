/*
 * Feeds render.js from the room server this page came from. The address of the page says which room: /tv?code=BCDF.
 * Frames come over a WebSocket, and keep coming every few seconds when nothing changes; silence means the server is gone.
 */
(function () {
  'use strict';

  const SILENCE_MS = 12000;
  const RETRY_MS = { OFF: 4000, FULL: 10000 };
  const code = (/[?&]code=([A-Za-z]*)/.exec(location.search) || [])[1];
  const secure = location.protocol === 'https:';

  let failures = 0;
  let watchdog = 0;
  let live = null;
  let sound = false;

  /** The room only sends a TV sound, and counts on it, once it has heard that somebody will hear it. */
  function reportSound() {
    if (live) live.send(JSON.stringify({ type: 'sound', on: sound }));
  }

  function connect() {
    // Relative to the page, in case a proxy serves it below another path.
    const url = (secure ? 'wss://' : 'ws://') + location.host + location.pathname.replace(/\/*$/, '') + '/ws?code=' + code;
    const socket = new WebSocket(url);
    let over = false;

    function done(retryMs) {
      if (over) return;
      over = true;
      if (live === socket) live = null;
      clearTimeout(watchdog);
      socket.onopen = socket.onmessage = socket.onclose = socket.onerror = null;
      try { socket.close(); } catch (e) { /* it never opened */ }
      if (retryMs) setTimeout(connect, retryMs);
    }

    function lost() {
      failures++;
      window.TV.status(failures > 12 ? 'Can’t find the game. Still trying…' : 'Reconnecting…');
      done(Math.min(5000, 500 * failures));
    }

    function expectMore() {
      clearTimeout(watchdog);
      watchdog = setTimeout(lost, SILENCE_MS);
    }

    socket.onopen = function () {
      live = socket;
      reportSound();
    };
    socket.onmessage = function (event) {
      let message;
      try { message = JSON.parse(event.data); } catch (e) { return; }
      failures = 0;
      window.TV.status(null);
      expectMore();
      window.TV.receive(message);
      if (message.type === 'closed') done(RETRY_MS[message.reason]);
    };
    socket.onclose = socket.onerror = lost;
    expectMore();
  }

  /** What to type in the app to reach the server this page came from. 47600 goes without saying there. */
  window.TV.address = secure ? location.origin : location.host.replace(/:47600$/, '');

  // Only works over https; elsewhere the TV's own settings decide when its screen saver starts.
  function stayAwake() {
    if (navigator.wakeLock && !document.hidden) navigator.wakeLock.request('screen').catch(function () {});
  }
  document.addEventListener('visibilitychange', stayAwake);
  stayAwake();

  window.TVSound.report = function (on) {
    sound = on;
    reportSound();
  };
  window.TVSound.check();

  if (code) {
    window.TV.notice('Looking for the game…', 'Room ' + code.toUpperCase());
    connect();
  } else {
    window.TV.notice('Which game?', 'Type the four letters in the host’s lobby.', { askCode: true });
  }
})();
