using System;
using System.Runtime.InteropServices;
using SRD.Core;
using UnityEngine;

// MN1 Browser: a web browser on an Android phone that shows on the ELF-MN1. Only Sony's public
// Unity plugin and public Android APIs are used.
//  - The phone's screen is an ordinary browser (Plugins/Android/WebEye.androidlib, Java).
//  - Every page gets mn1xr.js, a WebXR API for sites made for the ELF-MN1: an immersive session
//    draws both eyes side by side into its canvas, laid over the page.
//  - Every frame this script takes the newest picture of the page (PixelCopy of the browser's
//    window) and lays it on quads exactly over the panel, seen only by one eye's camera each
//    (layers 30 / 31): in a session the left half for the left eye and the right half for the
//    right eye; otherwise the page as it is on the phone, flat, the same for both eyes.
//  - In a session (which the user allowed for that site) it sends the page, every frame, where
//    Sony's plugin tracks the eyes and where the panel's corners are; outside one, only the panel.
// In a session the page writes, in its canvas's top pixel row, the number of the eye places it
// drew from; the lag is read back from there (frames from sending the places to having the picture).
public class WebEyeHost : MonoBehaviour
{
    const int LeftLayer = 30, RightLayer = 31;
    const int FlatWidth = 720;            // the page's picture outside a session, in pixels across

    SRDManagerBase _manager;
    AndroidJavaObject _web;
    Texture2D _tex;
    Material _mat;
    MeshFilter _left, _right;
    Camera _leftCam, _rightCam;
    int _seq, _frames;
    readonly int[] _sentFrame = new int[4096];
    bool _xr;
    int _picW, _picH;
    string _home = "";   // empty: the browser's own home page

    int _pictures, _picturesLastSecond, _framesLastSecond, _lagCount;
    float _secondStart, _pageFps, _unityFps, _lag, _lagSum;

    void Start()
    {
        Application.targetFrameRate = 60;
        QualitySettings.vSyncCount = 0;
        Screen.sleepTimeout = SleepTimeout.NeverSleep;
        _manager = Mn1Host.Manager;
        Mn1Host.Upright();
        _home = IntentUrl() ?? _home;
        _mat = new Material(Shader.Find("WebEye/Quad"));
        _left = MakeQuad("WebEyeLeft", LeftLayer);
        _right = MakeQuad("WebEyeRight", RightLayer);
#if UNITY_ANDROID && !UNITY_EDITOR
        using (var player = new AndroidJavaClass("com.unity3d.player.UnityPlayer"))
        using (var activity = player.GetStatic<AndroidJavaObject>("currentActivity"))
        {
            // DevTools may inspect the pages only in development builds.
            _web = new AndroidJavaObject("com.ahi.webeye.WebBrowser", activity, _home, Debug.isDebugBuild);
        }
#endif
    }

    // From WebBrowser.java (UnitySendMessage on the object named "WebEye").
    public void OnConnect(string _) => Mn1Connect.Connect();
    public void OnSession(string on)
    {
        _xr = on == "1";
        Debug.Log("[WebEye] session " + (_xr ? "started" : "ended"));
    }

    MeshFilter MakeQuad(string name, int layer)
    {
        var go = new GameObject(name);
        go.layer = layer;
        var mf = go.AddComponent<MeshFilter>();
        var mesh = new Mesh();
        mesh.MarkDynamic();
        mesh.vertices = new Vector3[4];
        mesh.uv = new Vector2[4];
        mesh.triangles = new[] { 0, 1, 2, 0, 2, 3 };
        mf.sharedMesh = mesh;
        var mr = go.AddComponent<MeshRenderer>();
        mr.sharedMaterial = _mat;
        mr.shadowCastingMode = UnityEngine.Rendering.ShadowCastingMode.Off;
        mr.receiveShadows = false;
        return mf;
    }

    bool Corners(out Vector3 lb, out Vector3 rb, out Vector3 ru, out Vector3 lu)
    {
        lb = rb = ru = lu = Vector3.zero;
        var e = _manager != null ? _manager.DisplayEdges : null;
        if (e == null || e.LeftBottom == null) return false;
        lb = e.LeftBottom.position;
        rb = e.RightBottom.position;
        ru = e.RightUp.position;
        lu = e.LeftUp.position;
        return (rb - lb).sqrMagnitude > 0;
    }

    void FindEyeCameras()
    {
        if (_leftCam != null && _rightCam != null) return;
        foreach (var cam in Camera.allCameras)
        {
            if (cam.name.StartsWith("LeftEyeCamera")) _leftCam = cam;
            else if (cam.name.StartsWith("RightEyeCamera")) _rightCam = cam;
        }
    }

    void LateUpdate()
    {
        _frames++;
        Measure();
        if (_web == null || !Corners(out var lb, out var rb, out var ru, out var lu)) return;
        FindEyeCameras();
        if (_leftCam != null && _rightCam != null)
        {
            _leftCam.cullingMask = (_leftCam.cullingMask | (1 << LeftLayer)) & ~(1 << RightLayer);
            _rightCam.cullingMask = (_rightCam.cullingMask | (1 << RightLayer)) & ~(1 << LeftLayer);
            // The eyes only in a session; outside one, now and then, the panel (for MN1.panel).
            if (_xr) SendPose(lb, rb, lu);
            else if (_frames % 15 == 0) _web.Call("js", $"window.__mn1panel&&__mn1panel({V(lb)},{V(rb)},{V(lu)})");
        }
        // A new picture every frame in a session, every other frame for the flat page.
        if (_xr || (_frames & 1) == 0) _web.Call("request", FlatWidth);
        TakePicture();
        PlaceQuads(lb, rb, ru, lu);
    }

    void Measure()
    {
        if (Time.unscaledTime - _secondStart < 1f) return;
        var dt = Time.unscaledTime - _secondStart;
        _pageFps = (_pictures - _picturesLastSecond) / dt;
        _unityFps = (_frames - _framesLastSecond) / dt;
        _picturesLastSecond = _pictures;
        _framesLastSecond = _frames;
        _secondStart = Time.unscaledTime;
        _lag = _lagCount > 0 ? _lagSum / _lagCount : 0;
        _lagSum = 0;
        _lagCount = 0;
        var mode = _xr ? $"立体 {_picW}x{_picH}" : "平面";
        var state = Mn1Connect.Busy ? 1 : Mn1Connect.Connected ? 2 : 0;
        var title = state == 1 ? "ELF-MN1 に接続しています…" : state == 2 ? "ELF-MN1 に接続しています" : "ELF-MN1 は接続されていません";
        var note = state == 2 ? "" : Mn1Connect.Note;
        var stats = $"{mode}　ページ {_pageFps:0} fps　Unity {_unityFps:0} fps" + (_xr ? $"　遅れ {_lag:0.0} フレーム" : "");
        _web?.Call("mn1Status", state, title, note, Mn1Connect.ButtonLabel, stats);
        Debug.Log($"[WebEye] unity {_unityFps:0.0} fps, pictures {_pageFps:0.0} fps, {mode}, lag {_lag:0.0} frames, connected {Mn1Connect.Connected}");
    }

    // Unity is left-handed (z forward); the page is right-handed (WebGL): z is turned around.
    static string V(Vector3 v) => FormattableString.Invariant($"[{v.x:0.######},{v.y:0.######},{-v.z:0.######}]");

    void SendPose(Vector3 lb, Vector3 rb, Vector3 lu)
    {
        _seq = (_seq + 1) & 0xFFFFFF;
        _sentFrame[_seq & 4095] = _frames;
        var l = _leftCam.transform.position;
        var r = _rightCam.transform.position;
        _web.Call("js", $"window.__mn1&&__mn1({_seq},{V(l)},{V(r)},{V(lb)},{V(rb)},{V(lu)})");
    }

    unsafe void TakePicture()
    {
        using (var frame = _web.Call<AndroidJavaObject>("latest"))
        {
            if (frame == null) return;
            var w = frame.Get<int>("width");
            var h = frame.Get<int>("height");
            var xr = frame.Get<bool>("xr");
            using (var buffer = frame.Get<AndroidJavaObject>("pixels"))
            {
                var addr = (IntPtr)AndroidJNI.GetDirectBufferAddress(buffer.GetRawObject());
                if (addr == IntPtr.Zero || w <= 0 || h <= 0) return;
                if (_tex == null || _tex.width != w || _tex.height != h)
                {
                    if (_tex != null) Destroy(_tex);
                    _tex = new Texture2D(w, h, TextureFormat.RGBA32, false, false) { wrapMode = TextureWrapMode.Clamp, filterMode = FilterMode.Bilinear };
                    _mat.mainTexture = _tex;
                    Debug.Log($"[WebEye] picture {w}x{h} ({(xr ? "session" : "page")})");
                }
                _tex.LoadRawTextureData(addr, w * h * 4);
                _tex.Apply(false);
                _picW = w;
                _picH = h;
                _pictures++;
                if (xr) ReadSeq(addr, w * 4);
            }
            _shownXr = xr;
        }
    }
    bool _shownXr;

    // The page's mark: 24 cells of 4x4 pixels along the top row, white = 1, lowest bit first.
    void ReadSeq(IntPtr addr, int stride)
    {
        var seq = 0;
        for (var i = 0; i < 24; i++)
        {
            if (Marshal.ReadByte(addr, stride * 1 + (i * 4 + 2) * 4) > 127) seq |= 1 << i;
        }
        if (seq == 0 || seq > _seq) return;
        var lag = _frames - _sentFrame[seq & 4095];
        if (lag < 0 || lag > 120) return;
        _lagSum += lag;
        _lagCount++;
    }

    void PlaceQuads(Vector3 lb, Vector3 rb, Vector3 ru, Vector3 lu)
    {
        if (_tex == null) return;
        if (_shownXr)
        {
            // Rows arrive from the top, so v = 0 is the picture's top edge.
            Set(_left.sharedMesh, lb, rb, ru, lu, 0f, 0.5f);
            Set(_right.sharedMesh, lb, rb, ru, lu, 0.5f, 1f);
            return;
        }
        // The page, flat on the panel, as large as fits with its own shape, centred.
        var across = rb - lb;
        var up = lu - lb;
        var panelAspect = up.magnitude / across.magnitude;      // height / width
        var picAspect = (float)_picH / _picW;
        float u0 = 0, u1 = 1, v0 = 0, v1 = 1;
        if (picAspect < panelAspect) { var k = picAspect / panelAspect; v0 = (1 - k) / 2; v1 = v0 + k; }
        else { var k = panelAspect / picAspect; u0 = (1 - k) / 2; u1 = u0 + k; }
        // The quad covers the whole panel; outside the page the texture coordinates leave 0..1
        // and the shader draws black there.
        float Tu(float p) => (p - u0) / (u1 - u0);
        float Tv(float p) => 1 - (p - v0) / (v1 - v0);   // v = 0 is the picture's top
        Set(_left.sharedMesh, lb, rb, ru, lu, Tu(0), Tu(1), Tv(1), Tv(0));
        Set(_right.sharedMesh, lb, rb, ru, lu, Tu(0), Tu(1), Tv(1), Tv(0));
    }

    static void Set(Mesh mesh, Vector3 lb, Vector3 rb, Vector3 ru, Vector3 lu, float u0, float u1, float vTop = 0, float vBottom = 1)
    {
        mesh.vertices = new[] { lb, lu, ru, rb };
        mesh.uv = new[] { new Vector2(u0, vBottom), new Vector2(u0, vTop), new Vector2(u1, vTop), new Vector2(u1, vBottom) };
        mesh.RecalculateBounds();
    }

    static string IntentUrl()
    {
#if UNITY_ANDROID && !UNITY_EDITOR
        try
        {
            using (var player = new AndroidJavaClass("com.unity3d.player.UnityPlayer"))
            using (var activity = player.GetStatic<AndroidJavaObject>("currentActivity"))
            using (var intent = activity.Call<AndroidJavaObject>("getIntent"))
            {
                var url = intent?.Call<string>("getStringExtra", "url");
                return string.IsNullOrEmpty(url) ? null : url;
            }
        }
        catch (Exception) { }
#endif
        return null;
    }

    void Update()
    {
        Mn1Connect.Watch(this);
        ApplyBrightness();
    }

    // For development: started with the intent extra mn1_brightness (adb shell am start ...
    // --ei mn1_brightness 0), the ELF-MN1's backlight is set to that level once it is connected
    // (Sony's public PortraitSRDManager API). The level it had is logged, to put it back.
    int _brightness = -2;
    void ApplyBrightness()
    {
        if (_brightness == -2) _brightness = IntentInt("mn1_brightness", -1);
        if (_brightness < 0 || !Mn1Connect.Connected) return;
        if (_manager is PortraitSRDManager m)
        {
            var had = m.GetDisplayBrightness(out var before);
            var set = m.SetDisplayBrightness((uint)_brightness);
            var now = m.GetDisplayBrightness(out var after);
            Debug.Log($"[WebEye] ELF-MN1 brightness: was {(had ? before.ToString() : "?")}, set {_brightness} {(set ? "ok" : "failed")}, now {(now ? after.ToString() : "?")}");
        }
        _brightness = -1;
    }

    static int IntentInt(string name, int otherwise)
    {
#if UNITY_ANDROID && !UNITY_EDITOR
        try
        {
            using (var player = new AndroidJavaClass("com.unity3d.player.UnityPlayer"))
            using (var activity = player.GetStatic<AndroidJavaObject>("currentActivity"))
            using (var intent = activity.Call<AndroidJavaObject>("getIntent"))
            {
                return intent != null ? intent.Call<int>("getIntExtra", name, otherwise) : otherwise;
            }
        }
        catch (Exception) { }
#endif
        return otherwise;
    }
}
