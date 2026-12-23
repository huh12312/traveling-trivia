/*
 * Feeds render.js on a Chromecast: the host's app sends the same messages as the room server sends a browser, over a Cast
 * channel (app/.../tv/CastTv.kt). This page can be newer or older than that app, so it passes on whatever comes, and
 * render.js ignores what it does not know.
 */
(function () {
  'use strict';

  const NAMESPACE = 'urn:x-cast:io.github.huh12312.travelingtrivia'; // CastChannel.NAMESPACE in the app

  /** The app repeats the picture every 5 seconds, so a longer silence means that the phone is asleep or out of reach. */
  const SILENCE_MS = 12000;

  /** Nothing plays, so the TV would never close this page by itself. The app normally does; these are for when it cannot. */
  const GIVE_UP_MS = 10 * 60000;
  const AFTER_GOODBYE_MS = 60000;

  const TV = window.TV;
  TV.asksCode = false; // there is nothing to type on
  TV.notice('Waiting for the host…', 'The game will be here in a moment.');

  const context = cast.framework.CastReceiverContext.getInstance();
  let showing = false;
  let silence = 0;
  let leaving = 0;

  function leaveIn(ms) {
    clearTimeout(leaving);
    leaving = setTimeout(function () { context.stop(); }, ms);
  }

  function lost() {
    if (showing) TV.status('Waiting for the host’s phone…');
  }

  context.addCustomMessageListener(NAMESPACE, function (event) {
    let message = event.data;
    if (typeof message === 'string') {
      try { message = JSON.parse(message); } catch (e) { return; }
    }
    if (!message) return;
    clearTimeout(silence);
    TV.status(null);
    if (message.type === 'frame') showing = true;
    if (message.type === 'closed') showing = false; else silence = setTimeout(lost, SILENCE_MS);
    leaveIn(message.type === 'closed' ? AFTER_GOODBYE_MS : GIVE_UP_MS);
    TV.receive(message);
  });

  context.addEventListener(cast.framework.system.EventType.SENDER_DISCONNECTED, function () {
    if (!context.getSenders().length) lost();
  });

  // A Chromecast plays sound unasked, so the app counts on it unless it hears otherwise.
  window.TVSound.report = function (on) {
    try { context.sendCustomMessage(NAMESPACE, undefined, { type: 'sound', on: on }); } catch (e) { /* nobody is connected */ }
  };

  const options = new cast.framework.CastReceiverOptions();
  options.customNamespaces = {};
  options.customNamespaces[NAMESPACE] = cast.framework.system.MessageType.JSON;
  options.disableIdleTimeout = true;
  options.skipPlayersLoad = true; // no video, so none of the players for it
  context.start(options);
  leaveIn(GIVE_UP_MS);
})();
