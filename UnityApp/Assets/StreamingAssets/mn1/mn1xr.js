// mn1xr.js: WebXR (immersive-vr) for web sites made for the ELF-MN1, opened in the MN1 Browser
// app (Android + ELF-MN1). The app injects this script before every page's own scripts.
//
// How it works: the app sends, every frame of a stereo session,
//   __mn1(seq, leftEye, rightEye, leftBottom, rightBottom, leftUp)
// the two eyes and three corners of the ELF-MN1's panel (right-handed, metres, y up, the viewer
// on +z), and, outside a session, only the panel: __mn1panel(leftBottom, rightBottom, leftUp).
// An immersive session draws, as any WebXR page does, both views into its WebGL canvas; this
// script lays that canvas over the page (left eye in the left half) and tells the app where it
// is, and the app lays each half onto the panel for that eye.
//
// The app's side is reached through MN1Native (a WebMessageListener: it knows which site and
// frame each message comes from). A session needs the user's consent for the site, because it
// sends the site where the viewer's eyes are; only the top frame can have one.
//
// What a site made for the ELF-MN1 can rely on:
//  - window.MN1 is there (only in the app): MN1.version, MN1.panel ({ width, height, tilt } in
//    metres and degrees, null until the display is connected), MN1.inSession;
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
  const send = m => { if (native) native.postMessage(JSON.stringify(m)); };

  let C = null;   // the panel's corners { lb, rb, lu }
  let E = null;   // the eyes { seq, l, r }, only while a session runs
  let active = null, asking = null;
  const hook = (name, fn) => Object.defineProperty(window, name, { value: fn, writable: false, configurable: false });
  hook('__mn1panel', (lb, rb, lu) => { C = { lb, rb, lu }; });
  hook('__mn1', (seq, l, r, lb, rb, lu) => {
    C = { lb, rb, lu };
    if (active) E = { seq, l, r };
  });
  if (native) {
    native.addEventListener('message', e => {
      let m;
      try { m = JSON.parse(e.data); } catch (_) { return; }
      if (m.t === 'granted' && asking) { const a = asking; asking = null; a.resolve(); }
      else if (m.t === 'denied' && asking) { const a = asking; asking = null; a.reject(new DOMException('The user did not allow the stereo display', 'NotAllowedError')); }
      else if (m.t === 'stop' && active) active.end();
    });
  }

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
    getOffsetReferenceSpace(t) { return new Space(this._type, this._offset.then(t)); }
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
      const aspect = C ? len(sub(C.lu, C.lb)) / len(sub(C.rb, C.lb)) : 2;   // one eye: height / width
      // As large as fits above the end button: one eye's picture has the panel's shape.
      const side = `min(${50 * aspect}vw, calc(100vh - 80px))`;   // the canvas's height
      const back = document.createElement('div');
      back.setAttribute('style', 'position:fixed;left:0;top:0;width:100vw;height:100vh;background:#000;z-index:2147483646;');
      const end = document.createElement('button');
      end.textContent = 'ELF-MN1 の立体表示を終わる';
      end.setAttribute('style', `position:fixed;left:5vw;width:90vw;top:calc(${side} + 12px);height:52px;font:bold 16px system-ui,sans-serif;z-index:2147483647;border-radius:26px;border:0;background:#8ab4f8;color:#202124;`);
      end.addEventListener('click', () => { if (active) active.end(); });
      this._extras = [back, end];
      document.body.appendChild(back);
      document.body.appendChild(c);
      document.body.appendChild(end);
      c.setAttribute('style', `position:fixed;left:calc((100vw - ${side} * ${2 / aspect}) / 2);top:0;width:calc(${side} * ${2 / aspect});height:${side};z-index:2147483647;margin:0;padding:0;border:0;transform:none;display:block;`);
      const r = c.getBoundingClientRect(), vv = window.visualViewport, k = (vv ? vv.scale : 1) * devicePixelRatio;
      const ox = vv ? vv.offsetLeft : 0, oy = vv ? vv.offsetTop : 0;
      const px = { x: (r.left - ox) * k, y: (r.top - oy) * k, w: Math.round(r.width * k), h: Math.round(r.height * k) };
      c.width = px.w;
      c.height = px.h;
      this._size = { w: px.w, h: px.h };
      send({ t: 'begin', x: px.x, y: px.y, w: px.w, h: px.h });
    }
    _detach() {
      const s = this._saved;
      if (!s) return;
      const c = this._canvas;
      for (const e of this._extras) e.remove();
      if (s.style === null) c.removeAttribute('style'); else c.setAttribute('style', s.style);
      if (s.parent) s.parent.insertBefore(c, s.next && s.next.parentNode === s.parent ? s.next : null);
      this._size = null;
      c.width = s.width;
      c.height = s.height;
      this._saved = null;
      window.dispatchEvent(new Event('resize'));
    }
    // seq in the top pixel row (24 cells of 4x4, white = 1, lowest bit first): the app reads it
    // back to measure the lag. The page's own GL state is put back as it was.
    _mark(seq) {
      const gl = this.context, H = this._canvas.height;
      const fb = gl.getParameter(gl.FRAMEBUFFER_BINDING), sc = gl.isEnabled(gl.SCISSOR_TEST);
      const box = gl.getParameter(gl.SCISSOR_BOX), cc = gl.getParameter(gl.COLOR_CLEAR_VALUE), cm = gl.getParameter(gl.COLOR_WRITEMASK);
      gl.bindFramebuffer(gl.FRAMEBUFFER, null);
      gl.colorMask(true, true, true, true);
      gl.enable(gl.SCISSOR_TEST);
      for (let i = 0; i < 24; i++) {
        const on = (seq >> i) & 1;
        gl.scissor(i * 4, H - 4, 4, 4);
        gl.clearColor(on, on, on, 1);
        gl.clear(gl.COLOR_BUFFER_BIT);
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
    isSessionSupported(mode) { return Promise.resolve(mode === 'immersive-vr' && !!native && top); }
    requestSession(mode, init) {
      if (mode !== 'immersive-vr' || !native || !top) return Promise.reject(new DOMException('Only immersive-vr in the top page is supported', 'NotSupportedError'));
      if (active || asking) return Promise.reject(new DOMException('A session is already running', 'InvalidStateError'));
      if (!C) return Promise.reject(new DOMException('The ELF-MN1 is not connected', 'InvalidStateError'));
      init = init || {};
      const known = ['viewer', 'local', 'local-floor', 'bounded-floor', 'unbounded'];
      const missing = (init.requiredFeatures || []).filter(f => !known.includes(f));
      if (missing.length) return Promise.reject(new DOMException('Not supported: ' + missing.join(', '), 'NotSupportedError'));
      const features = ['viewer', 'local'].concat(init.requiredFeatures || [], init.optionalFeatures || []).filter(f => known.includes(f));
      // The app asks the user (once per site, unless remembered) before the session starts.
      return new Promise((resolve, reject) => {
        asking = { resolve: () => { active = new Session(mode, Array.from(new Set(features))); resolve(active); }, reject };
        send({ t: 'request' });
      });
    }
  }

  const proto = [window.WebGLRenderingContext, window.WebGL2RenderingContext];
  // (always ours too: a browser's own one may refuse when it has no XR device of its own)
  for (const c of proto) if (c) Object.defineProperty(c.prototype, 'makeXRCompatible', { value: function () { return Promise.resolve(); }, configurable: true, writable: true });
  const globals = { XRRigidTransform: RigidTransform, XRWebGLLayer: WebGLLayer, XRSession: Session, XRSpace: Space, XRReferenceSpace: Space, XRSystem: XRSystem };
  // (always ours: a browser's own XRWebGLLayer would refuse this script's sessions)
  for (const k in globals) Object.defineProperty(window, k, { value: globals[k], configurable: true, writable: true });
  // No WebXR Layers here: libraries (three.js) then take the XRWebGLLayer path.
  for (const k of ['XRWebGLBinding', 'XRProjectionLayer', 'XRMediaBinding']) Object.defineProperty(window, k, { value: undefined, configurable: true, writable: true });
  Object.defineProperty(navigator, 'xr', { value: new XRSystem(), configurable: true });
  if (native && top) {
    const MN1 = {
      version: 1,
      get panel() {
        if (!C) return null;
        const across = sub(C.rb, C.lb), up = sub(C.lu, C.lb);
        return { width: len(across), height: len(up), tilt: Math.atan2(-up[2], up[1]) * 180 / Math.PI };
      },
      get inSession() { return !!active; },
      setWorld(o) {
        o = o || {};
        if (o.unitsAcross !== undefined) settings.unitsAcross = +o.unitsAcross || 0;
        if (o.centre) settings.centre = [+o.centre[0] || 0, +o.centre[1] || 0, +o.centre[2] || 0];
      },
    };
    Object.defineProperty(window, 'MN1', { value: Object.freeze(MN1), configurable: false, writable: false });
    console.log('mn1xr: WebXR for the ELF-MN1 ready');
  }
})();
