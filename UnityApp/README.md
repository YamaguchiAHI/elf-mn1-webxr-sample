# MN1 Browser（Unity プロジェクト）

MN1 Browser の Unity プロジェクトです。このプロジェクトから、Android 版と Windows 版の MN1 Browser、および Windows 用の中継アプリ MN1 Relay をビルドできます。仕組みは [MN1 Browser の仕組み](../docs/app.md) で解説しています。

## 必要なもの

- Unity 6000.3（6000.3.27f1 で動作を確認しています）。Android 版をビルドする場合は Android Build Support も必要です。
- Spatial Reality Display Plugin for Unity 3.0.0。このリポジトリには含まれていないため、ソニーの[開発者サイト](https://xyn.sony.net/ja/developer/spatial-reality-display-mini)から入手してください。
- Android 版の実行：Android 9 以降で、ELF-MN1 を USB 接続できる端末
- Windows 版の実行：ELF-MN1 を接続でき、ソニーの Spatial Reality Display Settings をインストールした Windows 11 PC
- MN1 Relay の実行：ELF-MN1 を接続でき、ソニーの Spatial Reality Display Settings をインストールした Windows 11 PC と、Chrome などのブラウザ
- ネイティブプラグイン `WebEyeWin.dll` を再ビルドする場合：Visual Studio の「C++ によるデスクトップ開発」ワークロード。ビルド済みの DLL はリポジトリに含まれています。

## プロジェクトを開く

1. ソニーの開発者サイトから、Spatial Reality Display Plugin for Unity 3.0.0 の unitypackage を入手します。プラグインと ELF-MN1 のランタイムの利用条件も、開発者サイトで確認してください。
2. このフォルダを Unity Hub で開きます。最初はプラグインがないためコンパイルエラーになります。セーフモードで開くかを確認されたら「Ignore」を選びます。
3. 「Assets > Import Package > Custom Package...」から unitypackage をインポートします。プラグインは `Assets/SRDisplayUnityPlugin` に配置されます。
4. Android 版をビルドする場合は、「File > Build Profiles」でプラットフォームを Android に切り替えます。

## Android 版をビルドする

メニューの「MN1 Browser > Build Android」を選ぶと、`Build/MN1Browser.apk` が作成されます。シーン `Assets/Scenes/Main.unity` がない場合は、先に「MN1 Browser > Make scene」でシーンを作成してください。

ビルド前に、`../WebSamples` のサンプルが `Assets/StreamingAssets/samples` にコピーされ、アプリに同梱されます。このフォルダはビルドのたびに作り直されるため、直接編集しないでください。

コマンドラインからビルドする場合は、次のコマンドを実行します。

```
Unity.exe -batchmode -quit -projectPath . -buildTarget Android -executeMethod WebEyeBuild.BuildAndroid -logFile build.log
```

環境変数 `MN1_DEV_BUILD=1` を設定してコマンドラインからビルドすると、開発ビルドになります。開発ビルドでは、PC の Chrome の `chrome://inspect` からページをデバッグできます。

## Android 端末で実行する

1. ELF-MN1 を Android 端末に USB で接続します。AYANEO Pocket DMG の場合は、電源を切った状態で接続してから電源を入れてください。
2. APK をインストールします。
3. ELF-MN1 を接続したときに「MN1 Browser で開くか」を確認されたら、許可します。許可しないと、アプリから ELF-MN1 に接続できません。
4. アプリを起動します。ELF-MN1 に接続されていない場合は、メニューの「ELF-MN1」から再接続します。

開発用に、adb で端末を操作する PowerShell スクリプト `Tools/Device.ps1` を用意しています。

```
.\Tools\Device.ps1 connect <IP アドレス:ポート>   # ワイヤレス デバッグで接続する
.\Tools\Device.ps1 install                       # Build/MN1Browser.apk をインストールする
.\Tools\Device.ps1 start https://example.com     # アプリを起動し、ページを開く
.\Tools\Device.ps1 log                           # アプリのログを表示する
.\Tools\Device.ps1 shot shot.png                 # Android 端末の画面を保存する
.\Tools\Device.ps1 stop                          # アプリを終了する
```

環境変数 `MN1_BRIGHTNESS` に数値を設定して `start` を実行すると、接続後に ELF-MN1 のバックライトの明るさがその値に設定されます。開発中に ELF-MN1 の画面への負担を減らしたいときに使います。

## Windows 版をビルドする

メニューの「MN1 Browser > Build Windows」を選ぶと、`Build/Windows/MN1Browser.exe` が作成されます。サンプルは Android 版と同様にアプリに同梱されます。

コマンドラインからビルドする場合は、次のコマンドを実行します。

```
Unity.exe -batchmode -quit -projectPath . -buildTarget Win64 -executeMethod WebEyeBuild.BuildWindows -logFile build.log
```

ブラウザ部分は C++ のネイティブプラグイン `Assets/Plugins/x86_64/WebEyeWin.dll` で実装しており、ソースコードは `Native/WebEyeWin/` にあります。ソースコードを変更した場合は、Unity エディターを閉じてから次のスクリプトで DLL を再ビルドします。初回実行時には、WebView2 SDK（NuGet パッケージ Microsoft.Web.WebView2）が nuget.org から `Native/WebEyeWin/packages/` にダウンロードされます。

```
powershell -ExecutionPolicy Bypass -File Native\WebEyeWin\build.ps1
```

## Windows で実行する

ELF-MN1 を PC に接続してから `MN1Browser.exe` を起動します。ELF-MN1 にはソニーのプラグインが Unity の画面を表示し、PC のメインディスプレイにはブラウザのウィンドウが開きます。ブラウザのウィンドウを閉じると、アプリも終了します。

起動時には、次のオプションを指定できます。

| オプション | 内容 |
|---|---|
| `-url <アドレス>` | 最初に開くページ（https または http のアドレス） |
| `-mn1-brightness <数値>` | 接続後、ELF-MN1 のバックライトの明るさをこの値に設定します（開発用）。 |
| `-webeye-shots <フォルダ>` | 左右の目の画像（`left.png`、`right.png`）と、キャプチャしたブラウザの画像（`picture.png`）を、2 秒ごとに指定したフォルダに保存します（開発用）。 |
| `-mn1-preview` | ソニーのプラグインが開くプレビューのウィンドウを、PC の画面に表示したままにします（開発用）。 |

開発ビルドでは、ブラウザのウィンドウで DevTools を使えます。また、環境変数 `WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS` に `--remote-debugging-port=9222` を設定して起動すると、Chrome DevTools Protocol でページを操作できるため、テストの自動化に利用できます。

## MN1 Relay をビルドする

メニューの「MN1 Browser > Build Windows (MN1 Relay)」を選ぶと、`Build/WindowsRelay/MN1Relay.exe` が作成されます。MN1 Relay は、MN1 Browser と同じシーンとプラグインに、スクリプトシンボル `MN1_RELAY` を付けてビルドしたものです。ビルド中だけ製品名とアプリ ID が MN1 Relay 用に切り替わり、ビルドが終わると MN1 Browser 用に戻ります。

コマンドラインからビルドする場合は、次のコマンドを実行します。

```
Unity.exe -batchmode -quit -projectPath . -buildTarget Win64 -executeMethod WebEyeBuild.BuildWindowsRelay -logFile build.log
```

開発中は、`MN1Browser.exe` やエディターで再生したアプリを `-relay` オプション付きで起動しても、MN1 Relay として動作します。

ビルドのたびに、アプリの `Assets/StreamingAssets/mn1/mn1xr.js` が `../WebSamples/mn1xr.js` にコピーされます。サンプルはこのコピーを読み込むため、`mn1xr.js` を変更する場合はアプリ側のファイルを編集してください。

## MN1 Relay を実行する

ELF-MN1 を PC に接続してから `MN1Relay.exe` を起動すると、メインディスプレイの右側に MN1 Relay のウィンドウが開きます。このウィンドウには、ELF-MN1 の接続状態、接続中のページ、立体表示中のサイトが表示されます。立体表示していない間、ELF-MN1 には何も表示されません。

Chrome などのブラウザで ELF-MN1 向けのサイトを開き、ページの立体表示ボタンを押すと、MN1 Relay のウィンドウが前面に表示され、そのサイトに目の位置を送ってよいかを確認されます。許可すると、ブラウザのウィンドウ内のキャンバスが ELF-MN1 に表示されます。立体表示中は、ブラウザのウィンドウを最小化したり、ほかのウィンドウで隠したりしないでください。

MN1 Relay は `127.0.0.1:48761` で接続を待ち受けます。ほかのアプリがこのポートを使用している場合は、起動時にエラーが表示されます。起動オプションは Windows 版と同じですが、`-url` は使用しません。

## 動作確認環境

### Android 版

| 項目 | 内容 |
|---|---|
| 端末 | AYANEO Pocket DMG |
| Unity | 6000.3.27f1 |
| Spatial Reality Display Plugin for Unity | 3.0.0 |

この環境での測定値は次のとおりです。

| 項目 | 測定値 |
|---|---|
| Unity の描画 | 60 fps |
| 立体表示（キャンバス 898 × 898 ピクセル） | 51〜58 fps、遅延 約 3 フレーム |
| 立体表示していないページ | 30 fps（幅 720 ピクセルでキャプチャ） |

AYANEO Pocket DMG にはカメラがないため、QR コードは画像から読み取ります。カメラのある端末では、カメラで読み取れます。

長時間使用すると、端末が熱くなります。

### Windows 版

| 項目 | 内容 |
|---|---|
| PC | Windows 11、GPU は AMD Radeon RX 6800S と内蔵 GPU（画面出力は内蔵 GPU）、表示スケール 200% |
| Spatial Reality Display Settings | 3.0.0 |
| Unity | 6000.3.27f1 |
| Spatial Reality Display Plugin for Unity | 3.0.0 |

この環境での測定値は、次のとおりです。

| 項目 | 測定値 |
|---|---|
| Unity の描画 | 55〜58 fps |
| キャンバスの大きさ | 894 × 894 ピクセル |
| キャプチャした画像 | 毎秒 60 枚（Unity の表示に使われたのは毎秒 41〜43 枚） |
| 遅延 | 約 4 フレーム |

この値は、キャプチャを Unity の描画から切り離し、ソニーのプラグインの台数確認をメインスレッドの外に移したあとに測定しました。測定には、Unity で作った自作のアプリ「Swarm」を Web に移植したページを使い、自動で遊ばせました。

ページは 60 fps で描画され、キャプチャも毎秒 60 枚届いています。Unity の描画は、ソニーのランタイムが合成を終えるのを待つ時間が 1 フレームおきに 16 ms を超えるため、60 fps に届かず、フレームの間隔もそろいません。そのため、2 枚の画像が 1 フレームの間に届いて 1 枚が使われないことがあり、表示に使われる画像は毎秒 41〜43 枚になります。

### MN1 Relay

| 項目 | 内容 |
|---|---|
| PC | Windows 11、GPU は AMD Radeon RX 6800S と内蔵 GPU（画面出力は内蔵 GPU）、表示スケール 200% |
| Spatial Reality Display Settings | 3.0.0 |
| Unity | 6000.3.27f1 |
| Spatial Reality Display Plugin for Unity | 3.0.0 |
| ブラウザ | Google Chrome 158 |

この環境で、Chrome で開いた three.js のサンプルを立体表示したときの測定値は、次のとおりです。キャプチャを Unity の描画から切り離し、台数確認をメインスレッドの外に移す前の版で測定しました。

| 項目 | 測定値 |
|---|---|
| Unity の描画 | 50〜60 fps |
| キャンバスの大きさ | 1014 × 1014 ピクセル（Chrome のウィンドウサイズによって変わる） |
| キャプチャした画像 | 毎秒 30〜40 枚 |
| 遅延 | 5〜7 フレーム |

ページ自体は Chrome 内で 60 fps で描画されていますが、キャプチャで届く画像は毎秒 30〜40 枚でした。この PC には GPU が 2 つあり、Chrome と Unity の描画に使われる GPU と画面出力に使われる GPU が異なるため、GPU 間のコピーが影響していると考えられます。

## 開発時の注意

- Unity 6 の Android アプリは `enableOnBackInvokedCallback="true"` で作成されます。Android 13 以降では戻る操作がキーイベントとして届かないため、`OnBackInvokedCallback` で受け取っています。
- Unity のアクティビティではハードウェアアクセラレーションが無効になっています。そのため WebView は、その上に重ねたハードウェアアクセラレーション有効の全画面ダイアログに配置しています。
- Windows では、Unity の `targetFrameRate` による 60 fps の制限が安定しません。そのため、`FramePacing.cs` で 1/60 秒ごとのタイミングに合わせてフレームを待機しています。
- Windows 版は、ブラウザのウィンドウを Windows.Graphics.Capture でキャプチャしています。PC の画面がロックされている間は Windows がウィンドウの画像をほとんど更新しないため、ELF-MN1 の表示もほとんど更新されません。
- MN1 Relay も、Chrome などのウィンドウを Windows.Graphics.Capture でキャプチャしているため、PC の画面がロックされている間は ELF-MN1 の表示がほとんど更新されません。
- PC にモニターが 2 台以上あると、ソニーのプラグインは ELF-MN1 のプレビューのウィンドウを PC のメインの画面に開き、非表示や最小化にしても開き直します。このアプリではプレビューに何も表示されないため、`OneWindow.cs` がこのウィンドウを小さくしてすべてのモニターの外に移動し、ELF-MN1 に表示する Unity のウィンドウとともにタスクバーと Alt+Tab から外しています。DWM の cloak でウィンドウを隠す方法では、立体表示中の Unity の描画が 43〜64 fps と安定しなかったため、使用していません。
- ソニーのプラグインは、接続されている ELF-MN1 の台数を 0.2 秒ごとに調べます。この処理はメインスレッドで動き、開発に使った PC では ELF-MN1 を接続していないときに 1 回 37〜148 ms かかり、1 秒に 4〜5 回フレームが長くなっていました。Windows 版と MN1 Relay では、`SrdWatchOffMain.cs` がランタイムのプラグインを先にメインスレッドで読み込み、この処理をスレッドプールのスレッドから開始させているので、処理はメインスレッドの外で動きます。ELF-MN1 で three.js のページを立体表示した測定では、Unity の描画が 53 fps から 55〜58 fps になり、1 秒間で最も長いフレームが 46〜48 ms から 41〜42 ms になりました。残る長いフレームは、ソニーのランタイムが合成を終えるのを待つ時間です。
- `-webeye-shots` を指定すると、2 秒ごとに PNG を保存するたびに Unity の描画が止まり、フレームレートが下がります。パフォーマンスを測定するときは指定しないでください。
