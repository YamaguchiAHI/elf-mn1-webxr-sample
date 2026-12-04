# MN1 Browser（Unity プロジェクト）

MN1 Browser の Unity プロジェクトです。仕組みは [MN1 Browser の仕組み](../docs/app.md) で説明しています。

## 必要なもの

| 必要なもの | 補足 |
|---|---|
| Unity 6000.3（Android Build Support を含む） | 6000.3.27f1 で確認しています。 |
| Spatial Reality Display Plugin for Unity 3.0.0 | ソニーの[開発者サイト](https://xyn.sony.net/ja/developer/spatial-reality-display-mini)から入手します。このリポジトリには含まれていません。 |
| Android 9 以降の端末 | USB で ELF-MN1 に接続できる端末。 |

## プロジェクトを開く

1. ソニーの開発者サイトから Spatial Reality Display Plugin for Unity 3.0.0 の unitypackage を入手します。
   プラグインと ELF-MN1 のランタイムの利用条件は、開発者サイトで確認してください。
2. このフォルダを Unity Hub で開きます。プラグインがないため、最初はコンパイルエラーになります。
   セーフモードで開くか確認された場合は、「Ignore」を選びます。
3. 「Assets > Import Package > Custom Package...」で unitypackage をインポートします。
   プラグインは `Assets/SRDisplayUnityPlugin` に入ります。
4. 「File > Build Profiles」で Android に切り替えます。

## ビルドする

メニューの「MN1 Browser > Build Android」で、`Build/MN1Browser.apk` を作成します。
シーン `Assets/Scenes/Main.unity` がない場合は、先に「MN1 Browser > Make scene」で作成します。

ビルドの前に、`../WebSamples` のサンプルが `Assets/StreamingAssets/samples` にコピーされ、アプリに同梱されます。
このフォルダはビルドのたびに作り直されるため、編集しないでください。

コマンドラインからビルドする場合は、次のコマンドを使います。

```
Unity.exe -batchmode -quit -projectPath . -buildTarget Android -executeMethod WebEyeBuild.BuildAndroid -logFile build.log
```

環境変数 `MN1_DEV_BUILD=1` を指定してコマンドラインからビルドすると、開発ビルドになります。
開発ビルドでは、PC の Chrome の `chrome://inspect` から、ページをデバッグできます。

## 端末で動かす

1. ELF-MN1 を Android 端末に USB で接続します。
   AYANEO Pocket DMG では、端末の電源を切った状態で接続してから、電源を入れます。
2. APK をインストールします。
3. ELF-MN1 の接続時に、ELF-MN1 を MN1 Browser で開くか確認された場合は、許可します。
   この許可がないと、アプリは ELF-MN1 に接続できません。
4. アプリを起動します。ELF-MN1 に接続されていない場合は、メニューの「ELF-MN1」から接続し直します。

開発用に、adb で端末を操作するスクリプト `Tools/Device.ps1`（Windows PowerShell）を用意しています。

```
.\Tools\Device.ps1 connect <IP アドレス:ポート>   # ワイヤレス デバッグで接続する
.\Tools\Device.ps1 install                       # Build/MN1Browser.apk をインストールする
.\Tools\Device.ps1 start https://example.com     # アプリを起動し、ページを開く
.\Tools\Device.ps1 log                           # アプリのログを表示する
.\Tools\Device.ps1 shot shot.png                 # Android 端末の画面を保存する
.\Tools\Device.ps1 stop                          # アプリを終了する
```

環境変数 `MN1_BRIGHTNESS` に数値を指定して `start` を実行すると、接続後に ELF-MN1 のバックライトの明るさをその値に設定します。
開発中に、ELF-MN1 の画面の負担を減らすために使います。

## 動作を確認した環境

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

AYANEO Pocket DMG にはカメラがないため、QR コードは画像から読み取ります。
カメラがある端末では、カメラで読み取ります。

長時間動かすと、端末が熱くなります。

## 開発時の注意

- Unity 6 の Android アプリは `enableOnBackInvokedCallback="true"` で作成されます。Android 13 以降では、戻る操作がキーイベントとして届かないため、`OnBackInvokedCallback` で受け取っています。
- Unity のアクティビティはハードウェアアクセラレーションが無効です。WebView は、その上に重ねた全画面のダイアログ（ハードウェアアクセラレーションが有効）に置いています。
