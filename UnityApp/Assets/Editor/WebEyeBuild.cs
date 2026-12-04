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
}

// Copies ../WebSamples into Assets/StreamingAssets/samples before each build.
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
