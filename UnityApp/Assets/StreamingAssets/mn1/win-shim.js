// win-shim.js: MN1 Browser for Windows only. Runs before mn1xr.js in every page and gives it the
// same MN1Native channel it has on Android, over WebView2's chrome.webview. The app's own pages
// also get MN1Home (bookmarks, opening an address, the QR reader).
// The app checks every message: which site sent it (only the top page's messages reach it) and
// whether that site was allowed a session.
(function () {
  'use strict';
  const wv = window.chrome && window.chrome.webview;
  if (!wv || window.MN1Native) return;
  const APP = 'https://appassets.mn1browser.example';
  const listeners = { n: [], h: [] };
  const deliver = (ch, obj) => {
    const data = JSON.stringify(obj);
    for (const f of listeners[ch]) { try { f({ data }); } catch (e) { console.error(e); } }
  };
  wv.addEventListener('message', e => {
    // From the app: 'n:granted', 'n:denied', 'n:stop'.
    if (typeof e.data === 'string' && e.data.startsWith('n:')) deliver('n', { t: e.data.slice(2) });
  });
  const channel = (ch, post) => Object.freeze({
    postMessage(s) { let m; try { m = JSON.parse(s); } catch (_) { return; } if (m && typeof m.t === 'string') post(m); },
    addEventListener(type, f) { if (type === 'message' && typeof f === 'function') listeners[ch].push(f); },
    removeEventListener(type, f) { const i = listeners[ch].indexOf(f); if (i >= 0) listeners[ch].splice(i, 1); },
  });
  const native = channel('n', m => {
    if (m.t === 'begin') wv.postMessage(['n', 'begin', +m.x || 0, +m.y || 0, +m.w || 0, +m.h || 0].join('\t'));
    else if (m.t === 'request' || m.t === 'end') wv.postMessage('n\t' + m.t);
  });
  Object.defineProperty(window, 'MN1Native', { value: native, configurable: false, writable: false });
  if (location.origin !== APP || window !== window.top) return;
  // The bookmarks live in the app origin's storage, shared with the browser's bar.
  const home = channel('h', m => {
    if (m.t === 'bookmarks') {
      let items = [];
      try { items = JSON.parse(localStorage.getItem('mn1.bookmarks') || '[]'); } catch (_) {}
      setTimeout(() => deliver('h', { t: 'bookmarks', items }), 0);
    } else if (m.t === 'open' && typeof m.url === 'string') wv.postMessage('h\topen\t' + m.url);
    else if (m.t === 'scan') wv.postMessage('h\tscan');
  });
  Object.defineProperty(window, 'MN1Home', { value: home, configurable: false, writable: false });
})();
