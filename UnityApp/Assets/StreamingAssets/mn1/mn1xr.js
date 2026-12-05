// mn1xr.js: WebXR (immersive-vr) for web sites made for the ELF-MN1, opened in the MN1 Browser
// app (Android or Windows + ELF-MN1), or in an ordinary browser on a Windows PC that runs the
// MN1 Relay app. The app injects this script before every page's own scripts; a site includes it
// too (<script src="mn1xr.js">) for ordinary browsers, and then the app's copy is the one that runs.
//
// How it works: the app sends, every frame of a stereo session,
//   __mn1(seq, leftEye, rightEye, leftBottom, rightBottom, leftUp, lag)
// the two eyes and three corners of the ELF-MN1's panel (right-handed, metres, y up, the viewer
// on +z), and, outside a session, only the panel: __mn1panel(leftBottom, rightBottom, leftUp).
// lag is 1 only while the app measures the lag (a development option): then seq is drawn in the
// canvas's top-left corner for the app to read back; otherwise the canvas carries no mark.
// An immersive session draws, as any WebXR page does, both views into its WebGL canvas; this
// script lays that canvas over the page (left eye in the left half) and tells the app where it
// is, and the app lays each half onto the panel for that eye.
//
// The app's side is reached through MN1Native (a WebMessageListener: it knows which site and
// frame each message comes from). A session needs the user's consent for the site, because it
// sends the site where the viewer's eyes are; only the top frame can have one.
//
// In an ordinary browser the same messages go over a WebSocket to MN1 Relay on this PC
// (ws://127.0.0.1:48761, which knows the site from the Origin header). MN1 Relay captures the
// browser's window: when a session begins it gives the page a word to put in its title, to find
// the window, and the page draws a known pattern in its canvas's top rows until MN1 Relay has
// found the canvas in that window.
//
// In an ordinary browser the browser's own WebXR stays: navigator.xr.requestSession('immersive-vr')
// goes to the ELF-MN1 while MN1 Relay is running and to the browser's own WebXR (a VR headset)
// otherwise, and MN1.browserXR is the browser's own navigator.xr (null if it has none),
// for a site that offers both. Pages in frames and file: pages are left as they are.
//
// What a site made for the ELF-MN1 can rely on:
//  - window.MN1 is there (in the app, or with this script in an ordinary browser): MN1.version,
//    MN1.via ('app' or 'relay'), MN1.panel ({ width, height, tilt } in metres and degrees, null
//    until the display is connected; with MN1 Relay, also while MN1 Relay is not running),
//    MN1.inSession, MN1.available (MN1 Relay running), MN1.browserXR; navigator.xr fires
//    'devicechange' when MN1 Relay comes or goes;
//  - the standard WebXR API: navigator.xr.requestSession('immersive-vr'), XRWebGLLayer,
//    reference spaces 'local', 'local-floor', 'viewer' (all the same world here);
//  - the world is real size by default: origin at the panel's centre, 1 unit = 1 metre, y up,
//    the viewer on +z, the panel leaning back as it stands on the desk;
//  - MN1.setWorld({ unitsAcross, centre }) shows the site's world at another scale: the panel's
//    width spans unitsAcross units of it and its centre sits at centre ([x, y, z]).
(function () {
  'use strict';
  if (window.__mn1xrInstalled) return;
  Object.defineProperty(window, '__mn1xrInstalled', { value: true });
  const native = window.MN1Native || null;
  const top = window === window.top;
  // An ordinary browser: MN1 Relay on this PC, for the top page of a web site.
  const relayed = !native && top && /^https?:$/.test(location.protocol);
  // Elsewhere (a frame or a file: page in an ordinary browser) the browser's own WebXR is left alone.
  if (!native && !relayed) return;
  const browserXR = relayed && navigator.xr ? navigator.xr : null;
  // Which kind of session was asked for last ('mn1' or 'browser'), for makeXRCompatible.
  let lastKind = null;
  if (browserXR) {
    const own = browserXR.requestSession.bind(browserXR);
    browserXR.requestSession = (mode, init) => { lastKind = 'browser'; return own(mode, init); };
  }
  const RELAY = 'ws://127.0.0.1:48761/';
  const LOCATE = 0x5AC3A5;   // the pattern drawn while MN1 Relay looks for the canvas

  let C = null;   // the panel's corners { lb, rb, lu }
  let E = null;   // the eyes { seq, l, r }, only while a session runs
  let lagMark = false;   // the app measures the lag: seq goes in the canvas's top pixel rows
  let active = null, asking = null;
  let ws = null, wsOpen = false, firstTry = null, retries = 0;
  const send = m => {
    if (native) native.postMessage(JSON.stringify(m));
    else if (wsOpen) ws.send(m.t === 'begin' ? ['begin', m.x, m.y, m.w, m.h].join('\t') : m.t);
  };
  const hook = (name, fn) => Object.defineProperty(window, name, { value: fn, writable: false, configurable: false });
  hook('__mn1panel', (lb, rb, lu) => { C = { lb, rb, lu }; });
  hook('__mn1', (seq, l, r, lb, rb, lu, lag) => {
    C = { lb, rb, lu };
    lagMark = !!lag;
    if (active) E = { seq, l, r };
  });
  function fromApp(m) {
    if (m.t === 'granted' && asking) { const a = asking; asking = null; a.resolve(); }
    else if (m.t === 'denied' && asking) { const a = asking; asking = null; a.reject(new DOMException('The user did not allow the stereo display', 'NotAllowedError')); }
    else if (m.t === 'stop' && active) active.end();
  }
  if (native) {
    native.addEventListener('message', e => {
      let m;
      try { m = JSON.parse(e.data); } catch (_) { return; }
      fromApp(m);
    });
  }

  // ---- MN1 Relay (an ordinary browser) ----------------------------------------------------
  function fromRelay(m) {
    const layer = active && active.renderState.baseLayer;
    if (m.t === 'panel' || m.t === 'pose') {
      C = { lb: m.lb, rb: m.rb, lu: m.lu };
      if (m.t === 'pose') lagMark = !!m.lag;
      if (m.t === 'pose' && active) E = { seq: m.seq, l: m.l, r: m.r };
    } else if (m.t === 'find') { if (layer) layer._find(String(m.word)); }
    else if (m.t === 'located') { if (layer) layer._found(); }
    else if (m.t === 'lost') {
      console.warn('mn1xr: MN1 Relay did not find this page\'s canvas in the browser\'s window (minimised, or covered?)');
      if (active) active.end();
    } else fromApp(m);
  }
  function connect() {
    if (ws) return;
    let done;
    const settled = new Promise(r => { done = r; });
    if (!firstTry) firstTry = settled;
    try { ws = new WebSocket(RELAY); } catch (_) { ws = null; done(); return; }
    ws.onopen = () => { wsOpen = true; retries = 0; done(); changed(); };
    ws.onmessage = e => { let m; try { m = JSON.parse(e.data); } catch (_) { return; } fromRelay(m); };
    ws.onclose = () => {
      ws = null;
      done();
      if (wsOpen) {
        wsOpen = false;
        C = null;
        if (asking) { const a = asking; asking = null; a.reject(new DOMException('MN1 Relay closed', 'InvalidStateError')); }
        if (active) active.end();
        changed();
      }
      // Tried again a while later, while the page is in view.
      setTimeout(() => { if (!document.hidden) connect(); }, ++retries < 10 ? 3000 : 10000);
    };
  }
  function changed() { if (xr) xr.dispatchEvent(new Event('devicechange')); }

  // ---- small vector, quaternion and matrix helpers ---------------------------------------
  const sub = (a, b) => [a[0] - b[0], a[1] - b[1], a[2] - b[2]];
  const add = (a, b) => [a[0] + b[0], a[1] + b[1], a[2] + b[2]];
  const mul = (a, s) => [a[0] * s, a[1] * s, a[2] * s];
  const dot = (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
  const cross = (a, b) => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]];
  const len = a => Math.hypot(a[0], a[1], a[2]);
  const norm = a => mul(a, 1 / len(a));
  function quatFromBasis(x, y, z) { // columns x, y, z of a rotation
    const m00 = x[0], m11 = y[1], m22 = z[2], t = m00 + m11 + m22;
    let q;
    if (t > 0) { const s = Math.sqrt(t + 1) * 2; q = [(y[2] - z[1]) / s, (z[0] - x[2]) / s, (x[1] - y[0]) / s, s / 4]; }
    else if (m00 > m11 && m00 > m22) { const s = Math.sqrt(1 + m00 - m11 - m22) * 2; q = [s / 4, (y[0] + x[1]) / s, (z[0] + x[2]) / s, (y[2] - z[1]) / s]; }
    else if (m11 > m22) { const s = Math.sqrt(1 + m11 - m00 - m22) * 2; q = [(y[0] + x[1]) / s, s / 4, (z[1] + y[2]) / s, (z[0] - x[2]) / s]; }
    else { const s = Math.sqrt(1 + m22 - m00 - m11) * 2; q = [(z[0] + x[2]) / s, (z[1] + y[2]) / s, s / 4, (x[1] - y[0]) / s]; }
    return q;
  }
  function rotate(q, v) {
    const [x, y, z, w] = q, u = [x, y, z];
    const t = mul(cross(u, v), 2);
    return add(add(v, mul(t, w)), cross(u, t));
  }
  const qmul = (a, b) => [
    a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1],
    a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0],
    a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3],
    a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2]];
  function matrixOf(p, q) {
    const [x, y, z, w] = q;
    return new Float32Array([
      1 - 2 * (y * y + z * z), 2 * (x * y + z * w), 2 * (x * z - y * w), 0,
      2 * (x * y - z * w), 1 - 2 * (x * x + z * z), 2 * (y * z + x * w), 0,
      2 * (x * z + y * w), 2 * (y * z - x * w), 1 - 2 * (x * x + y * y), 0,
      p[0], p[1], p[2], 1]);
  }

  // ---- XRRigidTransform ----------------------------------------------------------------
  class RigidTransform {
    constructor(position, orientation) {
      position = position || {}; orientation = orientation || {};
      let q = [orientation.x || 0, orientation.y || 0, orientation.z || 0, orientation.w === undefined ? 1 : orientation.w];
      const n = Math.hypot(q[0], q[1], q[2], q[3]) || 1;
      q = q.map(v => v / n);
      this._p = [position.x || 0, position.y || 0, position.z || 0];
      this._q = q;
      this.position = new DOMPointReadOnly(this._p[0], this._p[1], this._p[2], 1);
      this.orientation = new DOMPointReadOnly(q[0], q[1], q[2], q[3]);
    }
    static of(p, q) { return new RigidTransform({ x: p[0], y: p[1], z: p[2] }, { x: q[0], y: q[1], z: q[2], w: q[3] }); }
    get matrix() { return this._m || (this._m = matrixOf(this._p, this._q)); }
    get inverse() {
      if (!this._inv) {
        const qi = [-this._q[0], -this._q[1], -this._q[2], this._q[3]];
        this._inv = RigidTransform.of(mul(rotate(qi, this._p), -1), qi);
      }
      return this._inv;
    }
    // this * t (t applied first)
    then(t) { return RigidTransform.of(add(this._p, rotate(this._q, t._p)), qmul(this._q, t._q)); }
  }

  // ---- spaces ----------------------------------------------------------------------------
  class Space extends EventTarget {
    constructor(type, offset) { super(); this._type = type; this._offset = offset || new RigidTransform(); this.onreset = null; }
    getOffsetReferenceSpace(t) {
      // (t may be the browser's own XRRigidTransform)
      if (!(t instanceof RigidTransform)) t = new RigidTransform(t.position, t.orientation);
      return new Space(this._type, this._offset.then(t));
    }
  }

  const settings = { unitsAcross: 0, centre: [0, 0, 0] };

  // The panel and eyes in the page's world: a uniform scale and a shift, no turn.
  function world() {
    if (!C || !E) return null;
    const pc = add(C.lb, mul(add(sub(C.rb, C.lb), sub(C.lu, C.lb)), 0.5));
    const pw = len(sub(C.rb, C.lb));
    const s = settings.unitsAcross > 0 ? settings.unitsAcross / pw : 1;
    const map = v => add(mul(sub(v, pc), s), settings.centre);
    return { l: map(E.l), r: map(E.r), lb: map(C.lb), rb: map(C.rb), lu: map(C.lu), seq: E.seq };
  }

  // Kooima's off-axis projection through the panel, and the eye's place turned as the panel.
  function eyeView(eye, pe, pa, pb, pc, n, f) {
    const vr = norm(sub(pb, pa));
    const vn = norm(cross(vr, sub(pc, pa)));
    const vu = cross(vn, vr);
    const va = sub(pa, pe), vb = sub(pb, pe), vc = sub(pc, pe);
    const d = -dot(va, vn);
    const l = dot(vr, va) * n / d, r = dot(vr, vb) * n / d, b = dot(vu, va) * n / d, t = dot(vu, vc) * n / d;
    const proj = new Float32Array([2 * n / (r - l), 0, 0, 0, 0, 2 * n / (t - b), 0, 0,
      (r + l) / (r - l), (t + b) / (t - b), -(f + n) / (f - n), -1, 0, 0, -2 * f * n / (f - n), 0]);
    const q = quatFromBasis(vr, vu, vn);
    return { eye, projectionMatrix: proj, transform: RigidTransform.of(pe, q), recommendedViewportScale: null, requestViewportScale() {} };
  }

  // ---- the session -----------------------------------------------------------------------

  class Session extends EventTarget {
    constructor(mode, features) {
      super();
      this.mode = mode;
      this.renderState = { baseLayer: null, depthNear: 0.1, depthFar: 1000, inlineVerticalFieldOfView: null };
      this.inputSources = [];
      this.environmentBlendMode = 'opaque';
      this.interactionMode = 'world-space';
      this.visibilityState = 'visible';
      this.enabledFeatures = features;
      this._callbacks = [];
      this._id = 0;
      this._ended = false;
      this.onend = this.onselect = this.onselectstart = this.onselectend = this.oninputsourceschange = this.onvisibilitychange = null;
      if (relayed) {
        // In an ordinary browser: Esc ends the session, and so does leaving the tab (its picture stops).
        this._key = e => { if (e.key === 'Escape') this.end(); };
        this._hide = () => { if (document.hidden) this.end(); };
        window.addEventListener('keydown', this._key, true);
        document.addEventListener('visibilitychange', this._hide);
      }
      const tick = t => {
        if (this._ended) return;
        this._raf = requestAnimationFrame(tick);
        this._frame(t);
      };
      this._raf = requestAnimationFrame(tick);
    }
    dispatchEvent(e) { const h = this['on' + e.type]; if (typeof h === 'function') h.call(this, e); return super.dispatchEvent(e); }
    updateRenderState(s) {
      s = s || {};
      for (const k of ['depthNear', 'depthFar', 'inlineVerticalFieldOfView']) if (s[k] !== undefined) this.renderState[k] = s[k];
      if (s.baseLayer) { this.renderState.baseLayer = s.baseLayer; s.baseLayer._attach(this); }
    }
    requestReferenceSpace(type) {
      if (!['viewer', 'local', 'local-floor', 'bounded-floor', 'unbounded'].includes(type)) return Promise.reject(new DOMException('Unsupported reference space ' + type, 'NotSupportedError'));
      const s = new Space(type);
      if (type === 'bounded-floor') s.boundsGeometry = [];
      return Promise.resolve(s);
    }
    requestAnimationFrame(cb) { const id = ++this._id; this._callbacks.push([id, cb]); return id; }
    cancelAnimationFrame(id) { this._callbacks = this._callbacks.filter(c => c[0] !== id); }
    updateTargetFrameRate() { return Promise.resolve(); }
    end() {
      if (this._ended) return Promise.resolve();
      this._ended = true;
      cancelAnimationFrame(this._raf);
      if (this._key) window.removeEventListener('keydown', this._key, true);
      if (this._hide) document.removeEventListener('visibilitychange', this._hide);
      if (this.renderState.baseLayer) this.renderState.baseLayer._detach();
      send({ t: 'end' });
      active = null;
      E = null;
      const e = new Event('end'); e.session = this;
      this.dispatchEvent(e);
      return Promise.resolve();
    }
    _frame(t) {
      const w = world();
      const layer = this.renderState.baseLayer;
      if (!w || !layer) return;
      layer._keepSize();
      const n = this.renderState.depthNear, f = this.renderState.depthFar;
      const views = [eyeView('left', w.l, w.lb, w.rb, w.lu, n, f), eyeView('right', w.r, w.lb, w.rb, w.lu, n, f)];
      const head = RigidTransform.of(mul(add(w.l, w.r), 0.5), views[0].transform._q);
      const session = this;
      const frame = {
        session,
        predictedDisplayTime: t,
        getViewerPose(space) {
          const inv = space._offset.inverse;
          return {
            transform: inv.then(head), emulatedPosition: false,
            views: views.map(v => Object.assign({}, v, { transform: inv.then(v.transform) })),
          };
        },
        getPose(space, base) {
          if (space && space._type === 'viewer') return { transform: base._offset.inverse.then(head), emulatedPosition: false };
          if (space && base) return { transform: base._offset.inverse.then(space._offset), emulatedPosition: false };
          return null;
        },
      };
      const list = this._callbacks;
      this._callbacks = [];
      for (const [, cb] of list) {
        try { cb(t, frame); } catch (e) { console.error(e); }
      }
      layer._mark(w.seq);
    }
  }

  // ---- XRWebGLLayer ----------------------------------------------------------------------
  class WebGLLayer {
    constructor(session, gl, init) {
      this.context = gl;
      this.antialias = !(init && init.antialias === false);
      this.ignoreDepthValues = false;
      this.fixedFoveation = null;
      this.framebuffer = null;
      this._canvas = gl.canvas;
      this._attach(session);
    }
    static getNativeFramebufferScaleFactor() { return 1; }
    // The size the session gave the canvas: pages (three.js's setPixelRatio, a resize handler) may
    // change the canvas's own size meanwhile, and _frame puts it back.
    get framebufferWidth() { return this._size ? this._size.w : this._canvas.width; }
    get framebufferHeight() { return this._size ? this._size.h : this._canvas.height; }
    _keepSize() {
      const c = this._canvas, s = this._size;
      if (!s) return;
      if (c.width !== s.w) c.width = s.w;
      if (c.height !== s.h) c.height = s.h;
    }
    getViewport(view) {
      const w = this.framebufferWidth, h = this.framebufferHeight;
      return { x: view.eye === 'right' ? Math.floor(w / 2) : 0, y: 0, width: Math.floor(w / 2), height: h };
    }
    // The canvas laid at the top of the page: both eyes side by side, each with the panel's shape.
    _attach() {
      if (this._saved) return;
      const c = this._canvas;
      this._saved = { parent: c.parentNode, next: c.nextSibling, style: c.getAttribute('style'), width: c.width, height: c.height };
      this._aspect = C ? len(sub(C.lu, C.lb)) / len(sub(C.rb, C.lb)) : 2;   // one eye: height / width
      const back = document.createElement('div');
      back.setAttribute('style', 'position:fixed;left:0;top:0;width:100vw;height:100vh;background:#000;z-index:2147483646;');
      const end = document.createElement('button');
      end.textContent = 'ELF-MN1 の立体表示を終わる';
      end.addEventListener('click', () => { if (active) active.end(); });
      this._extras = [back, end];
      this._end = end;
      document.body.appendChild(back);
      document.body.appendChild(c);
      document.body.appendChild(end);
      this._place();
      // On Windows the browser's window can change its size: the canvas is laid out again.
      if (relayed || (window.chrome && window.chrome.webview)) {
        this._onResize = () => this._place();
        window.addEventListener('resize', this._onResize);
      }
    }
    _place() {
      const c = this._canvas, aspect = this._aspect;
      // As large as fits above the end button: one eye's picture has the panel's shape.
      const side = `min(${50 * aspect}vw, calc(100vh - 80px))`;   // the canvas's height
      this._end.setAttribute('style', `position:fixed;left:5vw;width:90vw;top:calc(${side} + 12px);height:52px;font:bold 16px system-ui,sans-serif;z-index:2147483647;border-radius:26px;border:0;background:#8ab4f8;color:#202124;`);
      c.setAttribute('style', `position:fixed;left:calc((100vw - ${side} * ${2 / aspect}) / 2);top:0;width:calc(${side} * ${2 / aspect});height:${side};z-index:2147483647;margin:0;padding:0;border:0;transform:none;display:block;`);
      let r = c.getBoundingClientRect();
      const vv = window.visualViewport, k = (vv ? vv.scale : 1) * devicePixelRatio;
      if (!vv || vv.scale === 1) {
        // On whole screen pixels, so that the browser shows the canvas without resampling it.
        const at = v => Math.round(v * k) / k + 'px';
        Object.assign(c.style, { left: at(r.left), top: at(r.top), width: at(r.width), height: at(r.height) });
        r = c.getBoundingClientRect();
      }
      const ox = vv ? vv.offsetLeft : 0, oy = vv ? vv.offsetTop : 0;
      const px = { x: (r.left - ox) * k, y: (r.top - oy) * k, w: Math.round(r.width * k), h: Math.round(r.height * k) };
      c.width = px.w;
      c.height = px.h;
      this._size = { w: px.w, h: px.h };
      if (relayed) this._locating = true;
      send({ t: 'begin', x: px.x, y: px.y, w: px.w, h: px.h });
    }
    // MN1 Relay: its word in the window's title, until it has found the window.
    _find(word) {
      if (this._title === undefined) this._title = document.title;
      this._prefix = '[' + word + '] ';
      document.title = this._prefix + this._title;
    }
    _found() {
      this._locating = false;
      this._restoreTitle();
    }
    _restoreTitle() {
      if (this._title === undefined) return;
      if (document.title.startsWith(this._prefix)) document.title = this._title;
      this._title = undefined;
    }
    _detach() {
      const s = this._saved;
      if (!s) return;
      const c = this._canvas;
      if (this._onResize) window.removeEventListener('resize', this._onResize);
      this._onResize = null;
      this._locating = false;
      this._restoreTitle();
      for (const e of this._extras) e.remove();
      if (s.style === null) c.removeAttribute('style'); else c.setAttribute('style', s.style);
      if (s.parent) s.parent.insertBefore(c, s.next && s.next.parentNode === s.parent ? s.next : null);
      this._size = null;
      c.width = s.width;
      c.height = s.height;
      this._saved = null;
      window.dispatchEvent(new Event('resize'));
    }
    // While the app measures the lag: seq in the top pixel rows (24 cells of 4x4, white = 1,
    // lowest bit first), for the app to read back. While MN1 Relay looks for the canvas: the
    // pattern LOCATE in those cells and its opposite in the 4 rows below. Otherwise nothing.
    // The page's own GL state is put back as it was.
    _mark(seq) {
      if (!this._locating && !lagMark) return;
      const gl = this.context, H = this._canvas.height;
      const fb = gl.getParameter(gl.FRAMEBUFFER_BINDING), sc = gl.isEnabled(gl.SCISSOR_TEST);
      const box = gl.getParameter(gl.SCISSOR_BOX), cc = gl.getParameter(gl.COLOR_CLEAR_VALUE), cm = gl.getParameter(gl.COLOR_WRITEMASK);
      gl.bindFramebuffer(gl.FRAMEBUFFER, null);
      gl.colorMask(true, true, true, true);
      gl.enable(gl.SCISSOR_TEST);
      const rows = this._locating ? [[H - 4, LOCATE], [H - 8, ~LOCATE]] : [[H - 4, seq]];
      for (const [y, bits] of rows) {
        for (let i = 0; i < 24; i++) {
          const on = (bits >> i) & 1;
          gl.scissor(i * 4, y, 4, 4);
          gl.clearColor(on, on, on, 1);
          gl.clear(gl.COLOR_BUFFER_BIT);
        }
      }
      gl.bindFramebuffer(gl.FRAMEBUFFER, fb);
      if (!sc) gl.disable(gl.SCISSOR_TEST);
      gl.scissor(box[0], box[1], box[2], box[3]);
      gl.clearColor(cc[0], cc[1], cc[2], cc[3]);
      gl.colorMask(cm[0], cm[1], cm[2], cm[3]);
    }
  }

  // ---- navigator.xr --------------------------------------------------------------------
  class XRSystem extends EventTarget {
    constructor() { super(); this.ondevicechange = null; }
    dispatchEvent(e) { const h = this['on' + e.type]; if (typeof h === 'function') h.call(this, e); return super.dispatchEvent(e); }
    isSessionSupported(mode) {
      if (native) return Promise.resolve(mode === 'immersive-vr' && top);
      // With MN1 Relay: whether it is running (a refused connection can take Windows 2 s), and if
      // it is not, what the browser's own WebXR says.
      return Promise.race([firstTry || Promise.resolve(), new Promise(r => setTimeout(r, 1500))]).then(() =>
        mode === 'immersive-vr' && wsOpen ? true : browserXR ? browserXR.isSessionSupported(mode) : false);
    }
    requestSession(mode, init) {
      // In an ordinary browser, the browser's own WebXR unless MN1 Relay is running.
      if (relayed && browserXR && !(mode === 'immersive-vr' && wsOpen)) return browserXR.requestSession(mode, init);
      if (mode !== 'immersive-vr' || !top) return Promise.reject(new DOMException('Only immersive-vr in the top page is supported', 'NotSupportedError'));
      if (active || asking) return Promise.reject(new DOMException('A session is already running', 'InvalidStateError'));
      if (relayed && !wsOpen) return Promise.reject(new DOMException('MN1 Relay is not running', 'InvalidStateError'));
      if (!C) return Promise.reject(new DOMException('The ELF-MN1 is not connected', 'InvalidStateError'));
      init = init || {};
      const known = ['viewer', 'local', 'local-floor', 'bounded-floor', 'unbounded'];
      const missing = (init.requiredFeatures || []).filter(f => !known.includes(f));
      if (missing.length) return Promise.reject(new DOMException('Not supported: ' + missing.join(', '), 'NotSupportedError'));
      const features = ['viewer', 'local'].concat(init.requiredFeatures || [], init.optionalFeatures || []).filter(f => known.includes(f));
      lastKind = 'mn1';
      // The app asks the user (once per site, unless remembered) before the session starts.
      return new Promise((resolve, reject) => {
        asking = { resolve: () => { active = new Session(mode, Array.from(new Set(features))); resolve(active); }, reject };
        send({ t: 'request' });
      });
    }
  }

  const proto = [window.WebGLRenderingContext, window.WebGL2RenderingContext];
  // makeXRCompatible: ours for the ELF-MN1 (a browser's own one may refuse when it has no XR device
  // of its own), the browser's own for its own sessions.
  for (const c of proto) {
    if (!c) continue;
    const own = relayed ? c.prototype.makeXRCompatible : null;
    Object.defineProperty(c.prototype, 'makeXRCompatible', {
      value: function () { return own && (lastKind ? lastKind === 'browser' : !wsOpen) ? own.call(this) : Promise.resolve(); },
      configurable: true, writable: true });
  }
  // XRWebGLLayer makes this script's layer for its own sessions and the browser's for the browser's.
  const OwnLayer = relayed ? window.XRWebGLLayer : null;
  function AnyLayer(session, gl, init) {
    return OwnLayer && !(session instanceof Session) ? new OwnLayer(session, gl, init) : new WebGLLayer(session, gl, init);
  }
  AnyLayer.getNativeFramebufferScaleFactor = s => OwnLayer && !(s instanceof Session) ? OwnLayer.getNativeFramebufferScaleFactor(s) : 1;
  const globals = { XRRigidTransform: RigidTransform, XRWebGLLayer: AnyLayer, XRSession: Session, XRSpace: Space, XRReferenceSpace: Space, XRSystem: XRSystem };
  for (const k in globals) {
    // (with MN1 Relay, the browser's own classes stay where it has them)
    if (relayed && k !== 'XRWebGLLayer' && window[k]) continue;
    Object.defineProperty(window, k, { value: globals[k], configurable: true, writable: true });
  }
  // No WebXR Layers for the ELF-MN1: libraries (three.js) take the XRWebGLLayer path for its
  // sessions (their renderState has no layers). The browser's own stay for its own sessions.
  if (!relayed) for (const k of ['XRWebGLBinding', 'XRProjectionLayer', 'XRMediaBinding']) Object.defineProperty(window, k, { value: undefined, configurable: true, writable: true });
  const xr = new XRSystem();
  Object.defineProperty(navigator, 'xr', { value: xr, configurable: true });
  if (browserXR) browserXR.addEventListener('devicechange', changed);
  if (top) {
    const MN1 = {
      version: 1,
      via: native ? 'app' : 'relay',
      browserXR,
      get panel() {
        if (!C) return null;
        const across = sub(C.rb, C.lb), up = sub(C.lu, C.lb);
        return { width: len(across), height: len(up), tilt: Math.atan2(-up[2], up[1]) * 180 / Math.PI };
      },
      // whether a session can go to the ELF-MN1 (with MN1 Relay: while it is running)
      get available() { return !!native || wsOpen; },
      get inSession() { return !!active; },
      setWorld(o) {
        o = o || {};
        if (o.unitsAcross !== undefined) settings.unitsAcross = +o.unitsAcross || 0;
        if (o.centre) settings.centre = [+o.centre[0] || 0, +o.centre[1] || 0, +o.centre[2] || 0];
      },
    };
    Object.defineProperty(window, 'MN1', { value: Object.freeze(MN1), configurable: false, writable: false });
    console.log('mn1xr: WebXR for the ELF-MN1 ready' + (relayed ? ' (through MN1 Relay)' : ''));
    if (relayed) {
      connect();
      document.addEventListener('visibilitychange', () => { if (!document.hidden && !ws) connect(); });
    }
  }
})();
