/*
 * What this browser remembers, and the choice between the app's two looks. Loaded in the head, so that the page never shows
 * in the wrong one first.
 */
(function () {
  'use strict';

  /** localStorage, or just this page's memory where the browser does not let us (some private windows). */
  const memory = {};
  const store = {
    get: function (key) {
      let text = null;
      try { text = window.localStorage.getItem('tt.' + key); } catch (e) { /* not allowed */ }
      if (text === null) text = memory[key];
      if (text === undefined) return null;
      try { return JSON.parse(text); } catch (e) { return null; }
    },
    set: function (key, value) {
      memory[key] = JSON.stringify(value);
      try { window.localStorage.setItem('tt.' + key, memory[key]); } catch (e) { /* full, or not allowed */ }
    },
  };

  const look = {
    get light() { return document.documentElement.className === 'light'; },
    set: function (light) {
      document.documentElement.className = light ? 'light' : '';
      document.querySelector('meta[name="theme-color"]').content = light ? '#EFF6FB' : '#050A14';
    },
    toggle: function () {
      look.set(!look.light);
      store.set('look', look.light ? 'light' : 'neon');
    },
  };
  // Neon whatever the system says, as in the app.
  look.set(store.get('look') === 'light');

  window.TT = { store: store, look: look };
})();
