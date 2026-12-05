# MN1 Browser の仕組み

MN1 Browser は Android 端末と Windows PC で動作する Web ブラウザです。端末や PC の画面には一般的なブラウザと同じ画面を表示し、接続した ELF-MN1 には開いているページを表示します。ELF-MN1 向けに作られたサイトは、WebXR で立体表示できます。

Android 端末でも Windows PC でも、Chrome などのブラウザ組み込みの WebXR では ELF-MN1 に立体表示できません。MN1 Browser は、ソニーが提供している Unity 向けのプラグインを使ったアプリにブラウザを組み込むことで、Web ページを ELF-MN1 に表示します（理由は [README](../README.md#chrome-では立体表示できない理由) を参照）。

この文書では、Android 版を例にアプリの構成、画像が ELF-MN1 に表示されるまでの流れ、安全のための対策を解説し、続いて Windows 版の違いを解説します。Chrome などのブラウザと組み合わせて使う中継アプリ MN1 Relay の仕組みは、[elf-mn1-relay](https://github.com/YamaguchiAHI/elf-mn1-relay) の解説を参照してください。

- [構成](#構成)
- [画像が ELF-MN1 に表示されるまで](#画像が-elf-mn1-に表示されるまで)
- [WebXR の提供](#webxr-の提供)
- [ブラウザの機能](#ブラウザの機能)
- [安全のための対策](#安全のための対策)
- [Windows 版](#windows-版)
- [ファイル構成](#ファイル構成)

## 構成

Android 版のアプリは Unity プロジェクトと、その中に含まれる Android ライブラリ（Java）で構成されています。

| 部分 | 役割 |
|---|---|
| Android ライブラリ `WebEye.androidlib`（Java） | ブラウザの画面（Android の WebView）、アドレスバー、メニュー、ブックマーク、QR コードの読み取り、安全のための対策 |
| `mn1xr.js`（JavaScript） | すべてのページに読み込まれ、WebXR API を提供する |
| `WebEyeHost.cs`（Unity） | ページの画像を ELF-MN1 に表示し、目の位置をページに送る |
| Spatial Reality Display Plugin for Unity（ソニー） | ELF-MN1 との接続、視聴者の顔の追跡、パネルへの表示 |

ELF-MN1 への表示には、ソニーが公開している Unity 向けのプラグインと、Android の公開 API だけを使用しています。

## 画像が ELF-MN1 に表示されるまで

![画像が ELF-MN1 に表示されるまでの流れ](images/fig_flow.svg)

1. WebView はハードウェアアクセラレーションが有効なウィンドウで動かす必要があるため、ブラウザの画面は Unity のアクティビティとは別に、Unity の画面の上に重ねた全画面のダイアログに表示します。
2. Unity は毎フレーム、このウィンドウの画像を `PixelCopy` で取得してテクスチャに転送します。
3. テクスチャを ELF-MN1 のパネルにぴったり重なる平面に貼り、左右の目のカメラで描画します。
    - 立体表示していないとき：ページの画像をそのまま、左右の目に同じ画像として表示します。
    - 立体表示中：キャンバスの左半分を左目に、右半分を右目に表示します。
4. 立体表示中は、ソニーのプラグインが追跡した目の位置とパネルの四隅の位置を毎フレームページに送り、ページはその位置に合わせて左右の目の画像を描画します。

ページが目の位置を受け取ってから、その位置で描画した画像が ELF-MN1 に表示されるまでの遅延は約 3 フレームです。この遅延は、開発用の設定で起動したときだけ測定します。測定中は、ページがキャンバスの左上の隅に番号を表す白黒の印を描き、アプリがキャプチャした画像からそれを読み取ります（この部分は ELF-MN1 には表示しません）。通常は印を描かないため、端末や PC の画面にも表示されません。フレームレートと、測定中の遅延は、メニューの「ELF-MN1」で確認できます。

## WebXR の提供

Android の WebView は WebXR に対応していないため、アプリはすべてのページのスクリプトより前に `mn1xr.js` を読み込み、WebXR API の一部を JavaScript で提供します。

- `navigator.xr.requestSession('immersive-vr')` でセッションを開始すると、ページのキャンバスを画面上部に重ねて表示します。
- `XRFrame.getViewerPose()` は、目の位置とパネルの四隅の位置から求めた非対称な投影行列（Kooima の方法）を返します。
- アプリとの通信には、`WebViewCompat.addWebMessageListener` で登録した通信路 `MN1Native` を使います。アプリはメッセージを送ったページのオリジンとフレームを確認できるため、許可したサイトのトップレベルのページからのメッセージだけを受け付けます。
- `window.MN1` と、アプリが呼び出す関数は、ページのスクリプトから書き換えられないように定義しています。

サイトから見た API は、[ELF-MN1 向けのサイトを作る](site-guide.md)で解説しています。

## ブラウザの機能

<p>
<img src="images/menu.png" width="240" alt="メニュー">
<img src="images/security.png" width="240" alt="接続の情報">
</p>

*メニューと、アドレスバーの鍵アイコンから開く接続の情報です。*

- アドレスバー：アドレスまたは検索語を入力します。ページの表示中はドメイン名だけを表示し、タップすると完全なアドレスを表示します。
- QR コードの読み取り：カメラのある端末ではカメラで読み取り、カメラのない端末（AYANEO Pocket DMG など）や、画面の「画像から読み取る」を選んだ場合は、保存されている画像から読み取ります。
- ブックマーク：メニューの ☆ で追加し、ホームとメニューの「ブックマーク」から開きます。
- 共有：ほかのアプリの「共有」から URL を MN1 Browser で開けます。また、メニューの「ページを共有」で、開いているページを共有できます。
- ELF-MN1：メニューの「ELF-MN1」で、接続状態、フレームレート、遅延を確認し、再接続できます。
- 閲覧データの削除：Cookie、キャッシュ、履歴、サイトごとの許可を削除します。

## 安全のための対策

<p>
<img src="images/http_warning.png" width="240" alt="http のページの警告">
<img src="images/tls_error.png" width="240" alt="証明書に問題があるページ">
<img src="images/unsafe_site.png" width="240" alt="危険なサイトのブロック">
</p>

*左から、http のページを開く前の警告、証明書に問題があるページ、Google セーフ ブラウジングによるブロックです。*

### 通信

- アドレスを入力した場合は、https で接続します。
- http のページは、開く前に警告を表示します。ユーザーが「このまま開く」を選んだサイトだけを、アプリを閉じるまで開けるようにします。
- https のページ内で http の画像やスクリプトを読み込むこと（混在コンテンツ）は、すべて禁止しています。
- 証明書に問題があるページは開きません。ページ内で読み込む画像などの証明書に問題がある場合も、読み込みを中止します。
- アドレスバーの鍵アイコンをタップすると、証明書の発行先、発行者、有効期限を確認できます。

### フィッシング詐欺とマルウェア

- Google セーフ ブラウジングを有効にしており、危険と判定されたページは開かずに警告を表示します。
- 国際化ドメイン名（`xn--` で始まるドメイン名）は変換せずにそのまま表示し、似た文字を使ったなりすましに注意を促します。
- QR コードから読み取ったアドレスは、開く前に表示して確認を求め、http のアドレスや国際化ドメイン名には警告を表示します。

### ページに許可しないこと

- カメラ、マイク、位置情報は、ページに使わせません。
- 端末のファイルへのアクセス、サードパーティ Cookie、新しいウィンドウを開くことは許可していません。
- ファイルはダウンロードせず、必要な場合はほかのブラウザで開くよう案内します。
- `javascript:`、`file:`、`content:`、`data:`、`blob:` のアドレスへのページ移動は禁止しています。

### ほかのアプリを開くリンク

- `intent:` のリンクに `browser_fallback_url` として Web のアドレスが指定されている場合は、そのアドレスをブラウザで開きます。
- そのほかの `intent:` のリンクや、`tel:`、`mailto:` などのリンクは、ユーザーがタップしたときだけ、ほかのアプリで開くかどうかを確認します。ページのスクリプトが自動的に開こうとした場合は何もしません。
- 開くのは、ブラウザから開けるアプリ（`CATEGORY_BROWSABLE`）だけです。

### 立体表示

- 立体表示中は視聴者の目の位置がサイトに送られるため、サイトごとに許可を求めます。
- 目の位置を送るのは立体表示中だけで、それ以外のときに送るのはパネルの大きさと傾きだけです。
- 立体表示できるのはトップレベルのページだけで、iframe 内のページは立体表示できません。
- ELF-MN1 が接続されていない場合は、立体表示を開始しません。

### アプリ自身のページ

- ホームなどのアプリ自身のページは、`https://appassets.androidplatform.net` から配信しています（`WebViewAssetLoader`）。
- ブックマークの取得や QR コードの読み取りなど、アプリの機能を呼び出す通信路 `MN1Home` は、このオリジンのページだけが使えます。
- デバッグ用の WebView DevTools は、開発ビルドでだけ有効にしています。

## Windows 版

<p>
<img src="images/windows_home.png" width="270" alt="Windows 版のホーム">
<img src="images/windows_three.png" width="270" alt="Windows 版で開いた three.js のサンプル">
</p>

*Windows 版のブラウザのウィンドウ（タイトルバーを除く）です。左がホーム、右が three.js のサンプルです。*

Windows 版は、Android 版と同じ Unity プロジェクトを Windows 向けにビルドしたものです。Unity の画面はソニーのプラグインが ELF-MN1 に表示し、ブラウザは PC のメインディスプレイに別のウィンドウとして開きます。ページには Android 版と同じ `mn1xr.js` が WebXR API を提供するため、サイトは Android 版と同じように動作します。

### Windows 版の構成

| 部分 | 役割 |
|---|---|
| ネイティブプラグイン `WebEyeWin.dll`（C++） | ブラウザのウィンドウ、ページの表示（Microsoft Edge WebView2）、ページの画像のキャプチャ、安全のための対策 |
| `chrome.html`（HTML と JavaScript） | アドレスバー、メニュー、ブックマーク、QR コードの読み取り（jsQR）、警告画面 |
| `win-shim.js`（JavaScript） | `mn1xr.js` より先にすべてのページに読み込まれ、Android 版と同じ通信路 `MN1Native` を WebView2 の `chrome.webview` を使って提供する |
| `WebEyeHost.cs`（Unity） | Android 版と同じファイル。Windows では、キャプチャした画像を Direct3D 11 のテクスチャとして受け取る |

ブラウザのウィンドウには WebView2 を 2 つ配置し、上側にアドレスバーを、下側にページを表示します。メニューや警告を開くときは、アドレスバーの WebView2 をウィンドウ全体に広げ、ページの静止画を背景にしてその上に表示します。

### Windows 版で画像が ELF-MN1 に表示されるまで

1. Windows.Graphics.Capture で、ブラウザのウィンドウをキャプチャします。キャプチャには、Unity と同じ GPU 上にネイティブプラグインが作った専用の Direct3D 11 デバイスを使います。Windows は、ウィンドウの内容が変わったときに新しい画像を渡します。
2. 画像が届くたびに、ページの部分（立体表示中はキャンバスの部分）を切り出し、Unity の Direct3D 11 デバイスと共有している 3 枚のテクスチャのどれかにコピーします。キャプチャには Unity のデバイスを使わないため、Unity の描画を待たせません。
3. Unity の描画スレッドで、共有しているテクスチャのうち最も新しい画像を表示用のテクスチャにコピーし、ミップマップを生成します。画像は GPU 内でコピーするだけで、CPU では読み書きしません。
4. テクスチャをパネルに重なる平面に貼って左右の目のカメラで描画する処理と、目の位置をページに送る処理は、Android 版と同じです。

遅延は Android 版と同じ方法で測定しており、動作確認環境の PC では約 4 フレームでした。ページは 60 fps で描画され、キャプチャも毎秒 60 枚届きますが、Unity の描画が 60 fps に届かずフレームの間隔もそろわないため、表示に使われる画像は毎秒 41〜43 枚です。測定値は [UnityApp/README.md](../UnityApp/README.md#動作確認環境) にまとめています。

ELF-MN1 に接続しているあいだは、アドレスバーの右に Unity のフレームレートが表示され、立体表示中はページの画像のフレームレートも並びます。遅延などの詳しい値は、その右にある ELF-MN1 のボタンで確認できます。ELF-MN1 への接続はアプリの起動時にソニーのプラグインが行うため、Windows 版には再接続のボタンはありません。

### Windows 版のページとの通信

- `win-shim.js` は、`chrome.webview.postMessage` で送受信するメッセージを、Android 版の `MN1Native` と同じ形で `mn1xr.js` に提供します。
- アプリはトップレベルのページから届いたメッセージだけを受け取り、送信元のページのオリジンが立体表示を許可したサイトのものかを確認します。
- アプリ自身のページは、`https://appassets.mn1browser.example` から配信しています（WebView2 の `SetVirtualHostNameToFolderMapping`）。`.example` は例示用に予約されたドメインのため、インターネット上のサイトと重なることはありません。通信路 `MN1Home` は、このオリジンのトップレベルのページだけが使えます。

### Windows 版の操作

| キー | 操作 |
|---|---|
| Esc | 立体表示を終わる |
| Ctrl+L | アドレスバーに移動する |
| Alt+← / Alt+→ | 戻る / 進む |
| F5 | 再読み込み |

### Windows 版の安全のための対策

Windows 版も Android 版と同様に、https の確認、http のページの警告、証明書に問題があるページのブロック、立体表示の許可、QR コードのアドレスの確認を備えています。そのほかの点は、次のように動作します。

- 危険なサイトのブロックには、Google セーフ ブラウジングの代わりに Microsoft Defender SmartScreen を使用します。
- WebView2 の追跡防止を「厳格」に設定し、既知のトラッカーの読み込みを防ぎます。サードパーティ Cookie は、追跡防止でブロックされるもの以外は使用できます。
- カメラ、マイク、位置情報、通知などのページからの要求は、すべて拒否します。
- ダウンロードは取り消し、必要な場合はほかのブラウザで開くよう案内します。
- `window.open` や `target="_blank"` のリンクは、ユーザーの操作で開かれた場合だけ、同じウィンドウで開きます。
- ほかのアプリで開くのは、ユーザーが確認したうえで選んだ `http`、`https`、`mailto`、`tel` のアドレスだけです。
- 自動入力とパスワードの保存は無効にしています。
- QR コードをカメラで読み取るときは、カメラの名前で判別して、ELF-MN1 のカメラ（顔の追跡に使われます）と赤外線カメラを使わないようにしています。
- DevTools は、開発ビルドでだけ有効にしています。

## ファイル構成

```
UnityApp/
  Assets/
    Plugins/Android/
      WebEye.androidlib/           ブラウザ（Java）
        src/com/ahi/webeye/
          WebBrowser.java          Unity から呼び出すクラス。ページの画像の取得
          BrowserUi.java           画面、ページの読み込み、安全のための対策
          Mn1Bridge.java           ページとの通信路（MN1Native、MN1Home）
          UrlPolicy.java           アドレスの判定
          SitePermissions.java     サイトごとの許可
          Bookmarks.java           ブックマーク
          QrScanner.java           カメラでの QR コードの読み取り
          QrPictureActivity.java   画像からの QR コードの読み取り
          QrDecoder.java           QR コードのデコード（ZXing）
          ShareActivity.java       ほかのアプリから共有された URL を開く
        res/                       画面のレイアウト、アイコン、色
      Mn1Usb.androidlib/           ELF-MN1 の接続時にアプリを開くよう Android に登録する
    Plugins/x86_64/WebEyeWin.dll   Windows 版のブラウザ（Native/WebEyeWin からビルドしたもの）
    StreamingAssets/
      mn1/mn1xr.js                 すべてのページに読み込む WebXR の実装
      mn1/win-shim.js              Windows 版で、ページとの通信路を提供する
      web/                         アプリ自身のページ（ホーム、このアプリについて）
      web/win/                     Windows 版のアドレスバーとメニュー（chrome.html）、QR コードのデコード（jsQR）
    WebEye/WebEyeHost.cs           ページの画像を ELF-MN1 に表示する
    WebEye/FramePacing.cs          Windows 版で、Unity の描画を 60 fps に合わせる
    WebEye/OneWindow.cs            Windows 版で、ソニーのプラグインのプレビューのウィンドウを画面の外に移す
    WebEye/SrdWatchOffMain.cs      Windows 版で、ELF-MN1 の台数を調べるプラグインの処理をメインスレッドの外で動かす
    Shared/Scripts/                ELF-MN1 との接続
    Editor/WebEyeBuild.cs          シーンの作成とビルド
  Native/WebEyeWin/                Windows 版のブラウザ（C++）
    WebEyeWin.cpp                  ウィンドウ、WebView2、画像のキャプチャ、安全のための対策
    build.ps1                      WebEyeWin.dll をビルドする
  Tools/Device.ps1                 adb で端末にインストールし、起動する（開発用）
WebSamples/                        ELF-MN1 向けのサイトのサンプル（ビルド時にアプリに同梱されます）
  mn1xr.js                         サイトが読み込む mn1xr.js（ビルド時にアプリのものからコピーされます）
```
