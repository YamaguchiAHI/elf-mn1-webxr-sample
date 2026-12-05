# MN1 Browser（Unity プロジェクト）

MN1 Browser の Unity プロジェクトで、同じプロジェクトから Android 版と Windows 版をビルドします。仕組みは [MN1 Browser の仕組み](../docs/app.md) で説明しています。

## 必要なもの

| 必要なもの | 補足 |
|---|---|
| Unity 6000.3（Android 版には Android Build Support が必要） | 6000.3.27f1 で確認しています。 |
| Spatial Reality Display Plugin for Unity 3.0.0 | このリポジトリには含まれていないため、ソニーの[開発者サイト](https://xyn.sony.net/ja/developer/spatial-reality-display-mini)から入手します。 |
| Android 9 以降の端末（Android 版） | USB で ELF-MN1 に接続できる端末。 |
| Windows 11 の PC（Windows 版） | ELF-MN1 を接続でき、ソニーの Spatial Reality Display Settings をインストールした PC。 |
| Visual Studio の「C++ によるデスクトップ開発」 | Windows 版のプラグイン `WebEyeWin.dll` を作り直す場合だけ必要です。ビルド済みの DLL がリポジトリに入っています。 |

## プロジェクトを開く

1. ソニーの開発者サイトから Spatial Reality Display Plugin for Unity 3.0.0 の unitypackage を入手します。プラグインと ELF-MN1 のランタイムの利用条件も、開発者サイトで確認してください。
2. このフォルダを Unity Hub で開きます。プラグインがないので最初はコンパイルエラーになり、セーフモードで開くか確認された場合は「Ignore」を選びます。
3. 「Assets > Import Package > Custom Package...」で unitypackage をインポートすると、プラグインが `Assets/SRDisplayUnityPlugin` に入ります。
4. Android 版をビルドする場合は、「File > Build Profiles」で Android に切り替えます。

## Android 版をビルドする

メニューの「MN1 Browser > Build Android」で `Build/MN1Browser.apk` を作成します。シーン `Assets/Scenes/Main.unity` がない場合は、先に「MN1 Browser > Make scene」で作成します。

ビルドの前に `../WebSamples` のサンプルが `Assets/StreamingAssets/samples` にコピーされ、アプリに同梱されます。このフォルダはビルドのたびに作り直されるため、編集しないでください。

コマンドラインからビルドする場合は、次のコマンドを使います。

```
Unity.exe -batchmode -quit -projectPath . -buildTarget Android -executeMethod WebEyeBuild.BuildAndroid -logFile build.log
```

環境変数 `MN1_DEV_BUILD=1` を指定してコマンドラインからビルドすると開発ビルドになり、PC の Chrome の `chrome://inspect` からページをデバッグできます。

## Android 端末で動かす

1. ELF-MN1 を Android 端末に USB で接続します。AYANEO Pocket DMG では電源を切った状態で接続してから電源を入れます。
2. APK をインストールします。
3. ELF-MN1 の接続時に、ELF-MN1 を MN1 Browser で開くか確認された場合は許可します。この許可がないと、アプリは ELF-MN1 に接続できません。
4. アプリを起動します。ELF-MN1 に接続されていない場合は、メニューの「ELF-MN1」から接続し直します。

開発用に、adb で端末を操作する Windows PowerShell のスクリプト `Tools/Device.ps1` を用意しています。

```
.\Tools\Device.ps1 connect <IP アドレス:ポート>   # ワイヤレス デバッグで接続する
.\Tools\Device.ps1 install                       # Build/MN1Browser.apk をインストールする
.\Tools\Device.ps1 start https://example.com     # アプリを起動し、ページを開く
.\Tools\Device.ps1 log                           # アプリのログを表示する
.\Tools\Device.ps1 shot shot.png                 # Android 端末の画面を保存する
.\Tools\Device.ps1 stop                          # アプリを終了する
```

環境変数 `MN1_BRIGHTNESS` に数値を指定して `start` を実行すると、接続後に ELF-MN1 のバックライトの明るさをその値に設定するので、開発中に ELF-MN1 の画面の負担を減らせます。

## Windows 版をビルドする

メニューの「MN1 Browser > Build Windows」で `Build/Windows/MN1Browser.exe` を作成します。サイトのサンプルは Android 版と同じようにアプリに同梱されます。

コマンドラインからビルドする場合は、次のコマンドを使います。

```
Unity.exe -batchmode -quit -projectPath . -buildTarget Win64 -executeMethod WebEyeBuild.BuildWindows -logFile build.log
```

ブラウザの部分は C++ のネイティブプラグイン `Assets/Plugins/x86_64/WebEyeWin.dll` で、ソースは `Native/WebEyeWin/` にあります。ソースを変更したときは Unity エディターを閉じてから次のスクリプトで DLL を作り直し、スクリプトは最初の実行で WebView2 SDK（NuGet パッケージ Microsoft.Web.WebView2）を nuget.org から `Native/WebEyeWin/packages/` にダウンロードします。

```
powershell -ExecutionPolicy Bypass -File Native\WebEyeWin\build.ps1
```

## Windows で動かす

ELF-MN1 を PC に接続してから `MN1Browser.exe` を起動すると、ソニーのプラグインが Unity の画面を ELF-MN1 に表示し、PC のメインの画面にはブラウザのウィンドウが開きます。ブラウザのウィンドウを閉じると、アプリが終了します。

起動するときに、次のオプションを指定できます。

| オプション | 内容 |
|---|---|
| `-url <アドレス>` | 最初に開くページ（https または http のアドレス） |
| `-mn1-brightness <数値>` | 接続後に ELF-MN1 のバックライトの明るさをその値に設定します（開発用）。 |
| `-webeye-shots <フォルダ>` | 2 秒ごとに、左右の目の画像（`left.png`、`right.png`）と、取り込んだブラウザの画像（`picture.png`）をフォルダに保存します（開発用）。 |

開発ビルドではブラウザのウィンドウで DevTools を使えます。環境変数 `WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS` に `--remote-debugging-port=9222` を指定して起動すると、Chrome DevTools Protocol でページを操作できるので、テストの自動化に使えます。

## 動作を確認した環境

### Android 版

| 項目 | 内容 |
|---|---|
| 端末 | AYANEO Pocket DMG |
| Unity | 6000.3.27f1 |
| Spatial Reality Display Plugin for Unity | 3.0.0 |

この環境での測定値は次のとおりです。

| 項目 | 測定値 |
|---|---|
| Unity の描画 | 毎秒 60 フレーム |
| 立体表示（キャンバス 898 × 898 ピクセル） | 毎秒 51〜58 フレーム、遅延 約 3 フレーム |
| 立体表示していないページ | 毎秒 30 フレーム（幅 720 ピクセルで取り込み） |

AYANEO Pocket DMG にはカメラがないため QR コードは画像から読み取りますが、カメラがある端末ではカメラで読み取ります。

長時間動かすと端末が熱くなります。

### Windows 版

| 項目 | 内容 |
|---|---|
| PC | Windows 11 |
| Spatial Reality Display Settings | 3.0.0 |
| Unity | 6000.3.27f1 |
| Spatial Reality Display Plugin for Unity | 3.0.0 |

この環境での測定値は次のとおりです。

| 項目 | 測定値 |
|---|---|
| Unity の描画 | 毎秒 約 60 フレーム |
| 立体表示（キャンバス 894 × 894 ピクセル） | 遅延 約 2 フレーム |

## 開発時の注意

- Unity 6 の Android アプリは `enableOnBackInvokedCallback="true"` で作成されます。Android 13 以降では戻る操作がキーイベントとして届かないため、`OnBackInvokedCallback` で受け取っています。
- Unity のアクティビティはハードウェアアクセラレーションが無効なので、WebView はその上に重ねた、ハードウェアアクセラレーションが有効な全画面のダイアログに置いています。
- Windows では Unity の `targetFrameRate` による 60 フレームの上限が安定しないため、`FramePacing.cs` が 1/60 秒ごとの締め切りに合わせてフレームを待ちます。
- Windows 版はブラウザのウィンドウの画像を Windows.Graphics.Capture で取り込みます。PC の画面がロックされている間は Windows がウィンドウの画像をほとんど更新しないため、ELF-MN1 の画像もほとんど更新されません。
