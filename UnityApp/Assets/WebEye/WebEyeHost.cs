using System;
using System.IO;
using System.Runtime.InteropServices;
using System.Text;
using SRD.Core;
using UnityEngine;

// MN1 Browser: a web browser that shows on the ELF-MN1. Only Sony's public Unity plugin and public
// platform APIs are used.
//  - On Android the phone's screen is an ordinary browser (Plugins/Android/WebEye.androidlib, Java).
//    On Windows the browser is a window of its own on the PC's screen (Plugins/x86_64/WebEyeWin.dll,
//    WebView2; source in Native/WebEyeWin) and this Unity window is on the ELF-MN1.
//  - Every page gets mn1xr.js, a WebXR API for sites made for the ELF-MN1: an immersive session
//    draws both eyes side by side into its canvas, laid over the page.
//  - Every frame this script takes the newest picture of the page (Android: PixelCopy of the
//    browser's window; Windows: Windows.Graphics.Capture of it, straight into a GPU texture) and
//    lays it on quads exactly over the panel, seen only by one eye's camera each (layers 30 / 31):
//    in a session the left half for the left eye and the right half for the right eye; otherwise
//    the page as it is on the screen, flat, the same for both eyes.
//  - In a session (which the user allowed for that site) it sends the page, every frame, where
//    Sony's plugin tracks the eyes and where the panel's corners are; outside one, only the panel.
// In a session the page writes, in its canvas's top pixel row, the number of the eye places it
// drew from; the lag is read back from there (frames from sending the places to having the picture).
//
// MN1 Relay (built with the MN1_RELAY define, or started with -relay) is the same app without a
// browser of its own, for pages opened in an ordinary browser on the PC: they reach it over a
// WebSocket (WebEyeWin.dll), and in a session the browser's window is captured. The ELF-MN1 shows
// nothing outside a session.
public class WebEyeHost : MonoBehaviour
{
    const int LeftLayer = 30, RightLayer = 31;
    const int FlatWidth = 720;            // Android: the page's picture outside a session, in pixels across

    SRDManagerBase _manager;
    AndroidJavaObject _web;
    bool _win;                            // the Windows browser (or MN1 Relay) runs
    bool _relay;                          // MN1 Relay
    bool _hasPicture;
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
    // Steadiness: the longest frame and the frames that ran long (over 1.5 frames at 60 fps).
    float _frameMax, _frameMaxShown;
    int _longFrames, _longFramesShown;
    int _arrivedLast, _copiedLast;                // Windows: window frames captured, pictures handed on
    float _capFps, _copyFps;

    bool Running => _web != null || _win;
    static readonly bool _keepPreview = HasArg("-mn1-preview");   // for development: Sony's preview window stays

    void Start()
    {
        Application.targetFrameRate = 60;
        QualitySettings.vSyncCount = 0;
        FramePacing.Apply();   // Windows: its own 60 fps pacing (Unity's cap overshoots there)
        Screen.sleepTimeout = SleepTimeout.NeverSleep;
        _manager = Mn1Host.Manager;
        Mn1Host.Upright();
        _home = StartUrl() ?? _home;
        var shots = CommandLine("-webeye-shots");
        if (shots != null) StartCoroutine(Shots(shots));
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
#elif UNITY_STANDALONE_WIN || UNITY_EDITOR_WIN
        var profile = Path.Combine(Application.persistentDataPath, "WebView2");
#if MN1_RELAY
        _relay = true;
#else
        _relay = HasArg("-relay");
#endif
        if (_relay)
        {
            _win = Win.WebEye_StartRelay(Application.streamingAssetsPath.Replace('/', '\\'), profile.Replace('/', '\\'), Debug.isDebugBuild);
            if (!_win) Debug.LogError("[WebEye] MN1 Relay did not start (StreamingAssets/web/win/relay.html missing?)");
        }
        else
        {
            _win = Win.WebEye_Start(_home, Application.streamingAssetsPath.Replace('/', '\\'), profile.Replace('/', '\\'), Debug.isDebugBuild);
            if (!_win) Debug.LogError("[WebEye] the Windows browser did not start (StreamingAssets/mn1 missing?)");
        }
#endif
    }

    void OnApplicationQuit()
    {
#if UNITY_STANDALONE_WIN || UNITY_EDITOR_WIN
        if (_win) Win.WebEye_Stop();
        _win = false;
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
        var dt = Time.unscaledDeltaTime;
        if (dt > _frameMax) _frameMax = dt;
        if (dt > 1.5f / 60f) _longFrames++;
        PollWindows();
        Measure();
        if (_win) TakePictureWindows();
        if (!Running || !Corners(out var lb, out var rb, out var ru, out var lu)) return;
        FindEyeCameras();
        if (_leftCam != null && _rightCam != null)
        {
            _leftCam.cullingMask = (_leftCam.cullingMask | (1 << LeftLayer)) & ~(1 << RightLayer);
            _rightCam.cullingMask = (_rightCam.cullingMask | (1 << RightLayer)) & ~(1 << LeftLayer);
            // The eyes only in a session; outside one, now and then, the panel (for MN1.panel).
            if (_xr) SendPose(lb, rb, lu);
            else if (_frames % 15 == 0)
            {
                if (_relay) Relay($"{{\"t\":\"panel\",\"lb\":{V(lb)},\"rb\":{V(rb)},\"lu\":{V(lu)}}}", true);
                else Js($"window.__mn1panel&&__mn1panel({V(lb)},{V(rb)},{V(lu)})");
            }
        }
        if (!_win)
        {
            // A new picture every frame in a session, every other frame for the flat page.
            if (_xr || (_frames & 1) == 0) _web.Call("request", FlatWidth);
            TakePicture();
        }
        PlaceQuads(lb, rb, ru, lu);
    }

    void Js(string script)
    {
        if (_web != null) _web.Call("js", script);
#if UNITY_STANDALONE_WIN || UNITY_EDITOR_WIN
        else if (_win) Win.WebEye_Js(script);
#endif
    }

    // MN1 Relay: a JSON message for the page in the session, or (all) for every page.
    void Relay(string json, bool all)
    {
#if UNITY_STANDALONE_WIN || UNITY_EDITOR_WIN
        if (_win) Win.WebEye_Send(json, all);
#endif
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
        _frameMaxShown = _frameMax;
        _longFramesShown = _longFrames;
        _frameMax = 0;
        _longFrames = 0;
#if UNITY_STANDALONE_WIN || UNITY_EDITOR_WIN
        if (_win)
        {
            Win.WebEye_Stats(out var arrived, out var copied);
            _capFps = (arrived - _arrivedLast) / dt;
            _copyFps = (copied - _copiedLast) / dt;
            _arrivedLast = arrived;
            _copiedLast = copied;
        }
#endif
        var mode = _xr ? $"立体 {_picW}x{_picH}" : _relay ? "待機中" : "平面";
        var state = Mn1Connect.Busy ? 1 : Mn1Connect.Connected ? 2 : 0;
        var title = state == 1 ? "ELF-MN1 に接続しています…" : state == 2 ? "ELF-MN1 に接続しています" : "ELF-MN1 は接続されていません";
        var note = state == 2 ? "" : Mn1Connect.Note;
        var stats = $"{mode}　ページ {_pageFps:0} fps　Unity {_unityFps:0} fps（最長 {_frameMaxShown * 1000:0} ms）" + (_xr ? $"　遅れ {_lag:0.0} フレーム" : "");
        if (_web != null) _web.Call("mn1Status", state, title, note, Mn1Connect.ButtonLabel, stats);
#if UNITY_STANDALONE_WIN || UNITY_EDITOR_WIN
        // (no connect button on Windows: the SDK connects as the app starts)
        else if (_win)
        {
            // The bar's short line (MN1 Browser; MN1 Relay's window shows the stats line itself).
            var fps = _xr ? $"Unity {_unityFps:0} fps · ページ {_pageFps:0} fps" : $"Unity {_unityFps:0} fps";
            Win.WebEye_Status($"{{\"t\":\"mn1\",\"state\":{state},\"title\":{J(title)},\"note\":{J(_winNote ?? note)},\"button\":\"\",\"stats\":{J(stats)},\"fps\":{J(fps)}}}");
        }
#endif
        Debug.Log($"[WebEye] unity {_unityFps:0.0} fps (longest {_frameMaxShown * 1000:0} ms, {_longFramesShown} long), pictures {_pageFps:0.0} fps" +
                  (_win ? $" (captured {_capFps:0.0}, handed on {_copyFps:0.0})" : "") + $", {mode}, lag {_lag:0.0} frames, connected {Mn1Connect.Connected}");
    }

    static string J(string s)
    {
        var b = new StringBuilder("\"");
        foreach (var c in s ?? "")
        {
            if (c == '"' || c == '\\') b.Append('\\').Append(c);
            else if (c < 0x20) b.Append($"\\u{(int)c:x4}");
            else b.Append(c);
        }
        return b.Append('"').ToString();
    }

    // Unity is left-handed (z forward); the page is right-handed (WebGL): z is turned around.
    static string V(Vector3 v) => FormattableString.Invariant($"[{v.x:0.######},{v.y:0.######},{-v.z:0.######}]");

    void SendPose(Vector3 lb, Vector3 rb, Vector3 lu)
    {
        _seq = (_seq + 1) & 0xFFFFFF;
        _sentFrame[_seq & 4095] = _frames;
        var l = _leftCam.transform.position;
        var r = _rightCam.transform.position;
        if (_relay) Relay($"{{\"t\":\"pose\",\"seq\":{_seq},\"l\":{V(l)},\"r\":{V(r)},\"lb\":{V(lb)},\"rb\":{V(rb)},\"lu\":{V(lu)}}}", false);
        else Js($"window.__mn1&&__mn1({_seq},{V(l)},{V(r)},{V(lb)},{V(rb)},{V(lu)})");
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
        CountLag(seq, _frames);
    }

    // shownFrame: the frame that took the picture carrying the mark seq.
    void CountLag(int seq, int shownFrame)
    {
        if (seq == 0 || seq > _seq) return;
        var lag = shownFrame - _sentFrame[seq & 4095];
        if (lag < 0 || lag > 120) return;
        _lagSum += lag;
        _lagCount++;
    }

    // ---- Windows --------------------------------------------------------------------------

    readonly byte[] _pollBuffer = new byte[1024];
    IntPtr _winView;
    int _winFrames = -1;
    int _winEvents;                                  // render events sent to the plugin
    readonly int[] _eventFrame = new int[4096];      // the frame that sent each
    string _winNote;

    void PollWindows()
    {
#if UNITY_STANDALONE_WIN || UNITY_EDITOR_WIN
        if (!_win) return;
        var buffer = _pollBuffer;
        for (var n = Win.WebEye_Poll(buffer, buffer.Length); n > 0; n = Win.WebEye_Poll(buffer, buffer.Length))
        {
            var e = Encoding.UTF8.GetString(buffer, 0, n).Split('\t');
            switch (e[0])
            {
                case "session":
                    OnSession(e.Length > 1 ? e[1] : "0");
                    break;
                case "connect":
                    Mn1Connect.Connect();
                    break;
                case "error":
                    _winNote = e.Length > 1 ? e[1] : null;
                    Debug.LogError("[WebEye] " + _winNote);
                    break;
                case "quit":
                    Debug.Log("[WebEye] the browser window was closed");
#if UNITY_EDITOR
                    UnityEditor.EditorApplication.isPlaying = false;
#else
                    Application.Quit();
#endif
                    break;
            }
        }
        // The page's picture is copied into the texture on the render thread, before this frame draws.
        _winEvents++;
        _eventFrame[_winEvents & 4095] = _frames;
        GL.IssuePluginEvent(Win.WebEye_RenderEvent(), 0);
#endif
    }

    void TakePictureWindows()
    {
#if UNITY_STANDALONE_WIN || UNITY_EDITOR_WIN
        var view = Win.WebEye_Picture(out var w, out var h, out var xr, out var frames);
        // (MN1 Relay: none outside a session)
        _hasPicture = view != IntPtr.Zero && w > 0 && h > 0;
        if (!_hasPicture) return;
        if (_tex == null || _tex.width != w || _tex.height != h)
        {
            if (_tex != null) Destroy(_tex);
            _tex = Texture2D.CreateExternalTexture(w, h, TextureFormat.BGRA32, true, false, view);
            _tex.wrapMode = TextureWrapMode.Clamp;
            _tex.filterMode = FilterMode.Trilinear;
            _tex.anisoLevel = 4;
            _mat.mainTexture = _tex;
            _winView = view;
            Debug.Log($"[WebEye] picture {w}x{h} ({(xr != 0 ? "session" : "page")})");
        }
        else if (view != _winView)
        {
            _tex.UpdateExternalTexture(view);
            _winView = view;
        }
        _picW = w;
        _picH = h;
        _shownXr = xr != 0;
        if (frames != _winFrames)
        {
            _winFrames = frames;
            _pictures++;
        }
        if (_shownXr)
        {
            var seq = Win.WebEye_Mark(out var ev);
            if (seq != 0 && _winEvents - ev < 4096) CountLag(seq, _eventFrame[ev & 4095]);
        }
#endif
    }

#if UNITY_STANDALONE_WIN || UNITY_EDITOR_WIN
    static class Win
    {
        const string Dll = "WebEyeWin";
        [DllImport(Dll)] [return: MarshalAs(UnmanagedType.I1)]
        public static extern bool WebEye_Start([MarshalAs(UnmanagedType.LPUTF8Str)] string home, [MarshalAs(UnmanagedType.LPUTF8Str)] string webRoot, [MarshalAs(UnmanagedType.LPUTF8Str)] string userData, [MarshalAs(UnmanagedType.I1)] bool devtools);
        [DllImport(Dll)] public static extern void WebEye_Stop();
        [DllImport(Dll)] public static extern void WebEye_Js([MarshalAs(UnmanagedType.LPUTF8Str)] string script);
        [DllImport(Dll)] public static extern void WebEye_Status([MarshalAs(UnmanagedType.LPUTF8Str)] string json);
        [DllImport(Dll)] public static extern int WebEye_Poll(byte[] buffer, int size);
        [DllImport(Dll)] public static extern IntPtr WebEye_RenderEvent();
        [DllImport(Dll)] public static extern IntPtr WebEye_Picture(out int w, out int h, out int xr, out int frames);
        [DllImport(Dll)] public static extern int WebEye_Mark(out int ev);
        [DllImport(Dll)] public static extern void WebEye_Stats(out int arrived, out int copied);
        [DllImport(Dll)] [return: MarshalAs(UnmanagedType.I1)]
        public static extern bool WebEye_StartRelay([MarshalAs(UnmanagedType.LPUTF8Str)] string webRoot, [MarshalAs(UnmanagedType.LPUTF8Str)] string userData, [MarshalAs(UnmanagedType.I1)] bool devtools);
        [DllImport(Dll)] public static extern void WebEye_Send([MarshalAs(UnmanagedType.LPUTF8Str)] string json, [MarshalAs(UnmanagedType.I1)] bool all);
    }
#endif

    void PlaceQuads(Vector3 lb, Vector3 rb, Vector3 ru, Vector3 lu)
    {
        PlaceQuadsOn(lb, rb, ru, lu);
        _lastLb = lb; _lastRb = rb; _lastLu = lu;
    }

    void PlaceQuadsOn(Vector3 lb, Vector3 rb, Vector3 ru, Vector3 lu)
    {
        var show = _tex != null && (!_win || _hasPicture);
        _left.GetComponent<MeshRenderer>().enabled = show;
        _right.GetComponent<MeshRenderer>().enabled = show;
        if (!show) return;
        if (_shownXr)
        {
            // Rows arrive from the top, so v = 0 is the picture's top edge. The top rows carry the
            // page's mark (for the lag): left out, with a pixel or two to spare, not to blink there.
            var skip = Mathf.Min(6f / Mathf.Max(_picH, 1), 0.1f);
            Set(_left.sharedMesh, lb, rb, ru, lu, 0f, 0.5f, skip);
            Set(_right.sharedMesh, lb, rb, ru, lu, 0.5f, 1f, skip);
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

    readonly Vector3[] _verts = new Vector3[4];
    readonly Vector2[] _uvs = new Vector2[4];
    readonly System.Collections.Generic.Dictionary<Mesh, Vector4> _quadKey = new System.Collections.Generic.Dictionary<Mesh, Vector4>();
    Vector3 _lastLb, _lastRb, _lastLu;

    // The quads change only when the panel or the picture's shape does: then they are set again
    // (no new arrays every frame).
    void Set(Mesh mesh, Vector3 lb, Vector3 rb, Vector3 ru, Vector3 lu, float u0, float u1, float vTop = 0, float vBottom = 1)
    {
        var key = new Vector4(u0, u1, vTop, vBottom);
        if (lb == _lastLb && rb == _lastRb && lu == _lastLu && _quadKey.TryGetValue(mesh, out var had) && had == key) return;
        _quadKey[mesh] = key;
        _verts[0] = lb; _verts[1] = lu; _verts[2] = ru; _verts[3] = rb;
        _uvs[0] = new Vector2(u0, vBottom); _uvs[1] = new Vector2(u0, vTop); _uvs[2] = new Vector2(u1, vTop); _uvs[3] = new Vector2(u1, vBottom);
        mesh.SetVertices(_verts);
        mesh.SetUVs(0, _uvs);
        mesh.RecalculateBounds();
    }

    // The first page: Android's intent extra "url"; Windows' command line (-url <address>).
    static string StartUrl()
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
        var arg = CommandLine("-url");
        return arg != null && (arg.StartsWith("https://") || arg.StartsWith("http://")) ? arg : null;
    }

    static bool HasArg(string name) => Array.IndexOf(Environment.GetCommandLineArgs(), name) >= 0;

    static string CommandLine(string name)
    {
        var args = Environment.GetCommandLineArgs();
        for (var i = 0; i + 1 < args.Length; i++) if (args[i] == name) return args[i + 1];
        return null;
    }

    // For development (-webeye-shots <folder>): every 2 s, what the eye cameras draw for the
    // ELF-MN1 (left.png, right.png) and the browser's picture as Unity has it (picture.png).
    System.Collections.IEnumerator Shots(string dir)
    {
        Directory.CreateDirectory(dir);
        while (true)
        {
            yield return new WaitForSecondsRealtime(2);
            yield return new WaitForEndOfFrame();
            if (_leftCam != null && _leftCam.targetTexture != null) Save(_leftCam.targetTexture, Path.Combine(dir, "left.png"));
            if (_rightCam != null && _rightCam.targetTexture != null) Save(_rightCam.targetTexture, Path.Combine(dir, "right.png"));
            if (_tex != null) Save(_tex, Path.Combine(dir, "picture.png"), true);
        }
    }

    // topFirst: the texture's rows start at the top (the browser's picture).
    static void Save(Texture tex, string path, bool topFirst = false)
    {
        var rt = RenderTexture.GetTemporary(tex.width, tex.height, 0, RenderTextureFormat.ARGB32, RenderTextureReadWrite.sRGB);
        if (topFirst) Graphics.Blit(tex, rt, new Vector2(1, -1), new Vector2(0, 1));
        else Graphics.Blit(tex, rt);
        var was = RenderTexture.active;
        RenderTexture.active = rt;
        var pic = new Texture2D(rt.width, rt.height, TextureFormat.RGBA32, false);
        pic.ReadPixels(new Rect(0, 0, rt.width, rt.height), 0, 0);
        pic.Apply(false);
        RenderTexture.active = was;
        RenderTexture.ReleaseTemporary(rt);
        File.WriteAllBytes(path, pic.EncodeToPNG());
        Destroy(pic);
    }

    void Update()
    {
        Mn1Connect.Watch(this);
        ApplyBrightness();
        if (_win && !_keepPreview) OneWindow.Keep();   // Windows: the browser's window is the only one on the PC
    }

    // For development: started with the intent extra mn1_brightness (adb shell am start ...
    // --ei mn1_brightness 0), or on Windows with -mn1-brightness 0, the ELF-MN1's backlight is set
    // to that level once it is connected (Sony's public PortraitSRDManager API). The level it had
    // is logged, to put it back.
    int _brightness = -2;
    void ApplyBrightness()
    {
        if (_brightness == -2) _brightness = IntentInt("mn1_brightness", int.TryParse(CommandLine("-mn1-brightness"), out var b) ? b : -1);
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
