using System.IO;
using UnityEditor;
using UnityEditor.Build;
using UnityEditor.Build.Reporting;
using UnityEditor.SceneManagement;
using UnityEngine;

// Builds MN1 Browser for Android (arm64). From the editor: menu MN1 Browser > Build Android.
// From a terminal:
//   Unity -batchmode -projectPath UnityApp -buildTarget Android -executeMethod WebEyeBuild.BuildAndroid
// Before every build (also File > Build) the site samples in ../WebSamples are copied into
// StreamingAssets/samples, so the app carries them (https://appassets.androidplatform.net/samples/).
public static class WebEyeBuild
{
    const string ScenePath = "Assets/Scenes/Main.unity";
    const string ApkPath = "Build/MN1Browser.apk";

    [MenuItem("MN1 Browser/Make scene")]
    public static void MakeScene()
    {
        var scene = EditorSceneManager.NewScene(NewSceneSetup.EmptyScene, NewSceneMode.Single);
        new GameObject("WebEye").AddComponent<WebEyeHost>();   // (Java sends its messages to "WebEye")
        Directory.CreateDirectory(Path.GetDirectoryName(ScenePath));
        EditorSceneManager.SaveScene(scene, ScenePath);
        EditorBuildSettings.scenes = new[] { new EditorBuildSettingsScene(ScenePath, true) };
    }

    [MenuItem("MN1 Browser/Build Android")]
    public static void BuildAndroid()
    {
        // The SR Display plugin asks (in a dialog) to install EDM4U when the target is Android;
        // the gradle templates already carry what it would add.
        SessionState.SetBool("SRD_CHECK_FOR_EDM4U", false);
        if (!File.Exists(ScenePath)) MakeScene();
        var android = NamedBuildTarget.Android;
        PlayerSettings.productName = "MN1 Browser";
        PlayerSettings.companyName = "Akemori Soft";
        var icon = AssetDatabase.LoadAssetAtPath<Texture2D>("Assets/WebEye/AppIcon.png");
        if (icon != null) PlayerSettings.SetIcons(NamedBuildTarget.Unknown, new[] { icon }, IconKind.Any);
        PlayerSettings.SetApplicationIdentifier(android, "com.ahi.mn1browser");
        PlayerSettings.SetScriptingBackend(android, ScriptingImplementation.IL2CPP);
        PlayerSettings.Android.targetArchitectures = AndroidArchitecture.ARM64;
        PlayerSettings.Android.minSdkVersion = AndroidSdkVersions.AndroidApiLevel28;
        PlayerSettings.Android.forceInternetPermission = true;
        // Portrait: on the AYANEO Pocket DMG the external display takes the rotation the app has.
        PlayerSettings.defaultInterfaceOrientation = UIOrientation.Portrait;
        Directory.CreateDirectory(Path.GetDirectoryName(ApkPath));
        var report = BuildPipeline.BuildPlayer(new BuildPlayerOptions
        {
            scenes = new[] { ScenePath },
            locationPathName = ApkPath,
            target = BuildTarget.Android,
            targetGroup = BuildTargetGroup.Android,
            options = Application.isBatchMode && System.Environment.GetEnvironmentVariable("MN1_DEV_BUILD") == "1" ? BuildOptions.Development : BuildOptions.None,
        });
        Debug.Log($"[WebEyeBuild] Android build {report.summary.result}: {report.summary.totalErrors} errors -> {Path.GetFullPath(ApkPath)}");
        if (Application.isBatchMode) EditorApplication.Exit(report.summary.result == BuildResult.Succeeded ? 0 : 1);
    }

    // Windows: this window goes on the ELF-MN1 (Sony's plugin places it), the browser is a window of
    // its own on the PC's screen (Plugins/x86_64/WebEyeWin.dll, built from Native/WebEyeWin).
    const string ExePath = "Build/Windows/MN1Browser.exe";

    [MenuItem("MN1 Browser/Build Windows")]
    public static void BuildWindows()
    {
        if (!File.Exists(ScenePath)) MakeScene();
        var standalone = NamedBuildTarget.Standalone;
        PlayerSettings.productName = "MN1 Browser";
        PlayerSettings.companyName = "Akemori Soft";
        var icon = AssetDatabase.LoadAssetAtPath<Texture2D>("Assets/WebEye/AppIcon.png");
        if (icon != null) PlayerSettings.SetIcons(NamedBuildTarget.Unknown, new[] { icon }, IconKind.Any);
        PlayerSettings.SetApplicationIdentifier(standalone, "com.ahi.mn1browser");
        PlayerSettings.SetScriptingBackend(standalone, ScriptingImplementation.Mono2x);
        // The browser's picture reaches Unity as a Direct3D 11 texture.
        PlayerSettings.SetUseDefaultGraphicsAPIs(BuildTarget.StandaloneWindows64, false);
        PlayerSettings.SetGraphicsAPIs(BuildTarget.StandaloneWindows64, new[] { UnityEngine.Rendering.GraphicsDeviceType.Direct3D11 });
        // It keeps drawing while the browser window has the focus.
        PlayerSettings.runInBackground = true;
        PlayerSettings.visibleInBackground = true;
        PlayerSettings.forceSingleInstance = true;
        Directory.CreateDirectory(Path.GetDirectoryName(ExePath));
        var report = BuildPipeline.BuildPlayer(new BuildPlayerOptions
        {
            scenes = new[] { ScenePath },
            locationPathName = ExePath,
            target = BuildTarget.StandaloneWindows64,
            targetGroup = BuildTargetGroup.Standalone,
            options = Application.isBatchMode && System.Environment.GetEnvironmentVariable("MN1_DEV_BUILD") == "1" ? BuildOptions.Development : BuildOptions.None,
        });
        Debug.Log($"[WebEyeBuild] Windows build {report.summary.result}: {report.summary.totalErrors} errors -> {Path.GetFullPath(ExePath)}");
        if (Application.isBatchMode) EditorApplication.Exit(report.summary.result == BuildResult.Succeeded ? 0 : 1);
    }

    // MN1 Relay: the same app without a browser of its own (the MN1_RELAY define), for pages in an
    // ordinary browser on the PC. From a terminal: -executeMethod WebEyeBuild.BuildWindowsRelay
    const string RelayExePath = "Build/WindowsRelay/MN1Relay.exe";

    [MenuItem("MN1 Browser/Build Windows (MN1 Relay)")]
    public static void BuildWindowsRelay()
    {
        if (!File.Exists(ScenePath)) MakeScene();
        var standalone = NamedBuildTarget.Standalone;
        PlayerSettings.productName = "MN1 Relay";
        PlayerSettings.companyName = "Akemori Soft";
        var icon = AssetDatabase.LoadAssetAtPath<Texture2D>("Assets/WebEye/AppIcon.png");
        if (icon != null) PlayerSettings.SetIcons(NamedBuildTarget.Unknown, new[] { icon }, IconKind.Any);
        PlayerSettings.SetApplicationIdentifier(standalone, "com.ahi.mn1relay");
        PlayerSettings.SetScriptingBackend(standalone, ScriptingImplementation.Mono2x);
        PlayerSettings.SetUseDefaultGraphicsAPIs(BuildTarget.StandaloneWindows64, false);
        PlayerSettings.SetGraphicsAPIs(BuildTarget.StandaloneWindows64, new[] { UnityEngine.Rendering.GraphicsDeviceType.Direct3D11 });
        PlayerSettings.runInBackground = true;
        PlayerSettings.visibleInBackground = true;
        PlayerSettings.forceSingleInstance = true;
        Directory.CreateDirectory(Path.GetDirectoryName(RelayExePath));
        BuildReport report;
        try
        {
            report = BuildPipeline.BuildPlayer(new BuildPlayerOptions
            {
                scenes = new[] { ScenePath },
                locationPathName = RelayExePath,
                target = BuildTarget.StandaloneWindows64,
                targetGroup = BuildTargetGroup.Standalone,
                extraScriptingDefines = new[] { "MN1_RELAY" },
                options = Application.isBatchMode && System.Environment.GetEnvironmentVariable("MN1_DEV_BUILD") == "1" ? BuildOptions.Development : BuildOptions.None,
            });
        }
        finally
        {
            // The project stays MN1 Browser's.
            PlayerSettings.productName = "MN1 Browser";
            PlayerSettings.SetApplicationIdentifier(standalone, "com.ahi.mn1browser");
        }
        Debug.Log($"[WebEyeBuild] MN1 Relay build {report.summary.result}: {report.summary.totalErrors} errors -> {Path.GetFullPath(RelayExePath)}");
        if (Application.isBatchMode) EditorApplication.Exit(report.summary.result == BuildResult.Succeeded ? 0 : 1);
    }
}

// Copies ../WebSamples into Assets/StreamingAssets/samples before each build. The samples carry
// their own copy of mn1xr.js (for ordinary browsers with MN1 Relay): it is brought up to date with
// the app's (StreamingAssets/mn1/mn1xr.js) first.
class CopyWebSamples : IPreprocessBuildWithReport
{
    public int callbackOrder => 0;

    public void OnPreprocessBuild(BuildReport report)
    {
        var from = Path.GetFullPath(Path.Combine(Application.dataPath, "..", "..", "WebSamples"));
        var to = Path.Combine(Application.dataPath, "StreamingAssets", "samples");
        if (!Directory.Exists(from))
        {
            Debug.LogWarning("[WebEyeBuild] no WebSamples folder next to the Unity project: the app carries no samples");
            return;
        }
        var script = Path.Combine(Application.dataPath, "StreamingAssets", "mn1", "mn1xr.js");
        var copy = Path.Combine(from, "mn1xr.js");
        if (!File.Exists(copy) || File.ReadAllText(copy) != File.ReadAllText(script))
        {
            File.Copy(script, copy, true);
            Debug.Log("[WebEyeBuild] WebSamples/mn1xr.js brought up to date with the app's");
        }
        if (Directory.Exists(to)) Directory.Delete(to, true);
        foreach (var file in Directory.GetFiles(from, "*", SearchOption.AllDirectories))
        {
            var rel = Path.GetRelativePath(from, file);
            if (rel.EndsWith(".md")) continue;
            var dest = Path.Combine(to, rel);
            Directory.CreateDirectory(Path.GetDirectoryName(dest));
            File.Copy(file, dest, true);
        }
        AssetDatabase.Refresh();
        Debug.Log("[WebEyeBuild] copied the site samples into StreamingAssets/samples");
    }
}
