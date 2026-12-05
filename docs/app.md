# MN1 Browser の仕組み

MN1 Browser は Android 端末と Windows PC で動く Web ブラウザで、端末や PC の画面には通常のブラウザを表示し、接続した ELF-MN1 には開いているページを映します。ELF-MN1 向けに作られたサイトは WebXR で立体表示できます。

この文書では、Android 版を例にアプリの構成、画像が ELF-MN1 に届くまでの流れ、安全のための対策を説明し、最後に Windows 版の違いを説明します。

- [構成](#構成)
- [画像が ELF-MN1 に届くまで](#画像が-elf-mn1-に届くまで)
- [WebXR の提供](#webxr-の提供)
- [ブラウザの機能](#ブラウザの機能)
- [安全のための対策](#安全のための対策)
- [Windows 版](#windows-版)
- [ファイルの構成](#ファイルの構成)

## 構成

Android 版のアプリは Unity のプロジェクトと、その中の Android ライブラリ（Java）で構成されています。

| 部分 | 役割 |
|---|---|
| Android ライブラリ `WebEye.androidlib`（Java） | ブラウザの画面（Android の WebView）、アドレスバー、メニュー、ブックマーク、QR コードの読み取り、安全のための対策 |
| `mn1xr.js`（JavaScript） | すべてのページに読み込まれ、WebXR API を提供する |
| `WebEyeHost.cs`（Unity） | ページの画像を ELF-MN1 に表示し、目の位置をページに送る |
| Spatial Reality Display Plugin for Unity（ソニー） | ELF-MN1 との接続、見る人の顔の追跡、パネルへの表示 |

ELF-MN1 への表示には、ソニーが公開している Unity 用のプラグインと、Android の公開 API だけを使っています。

## 画像が ELF-MN1 に届くまで

![画像が ELF-MN1 に届くまでの流れ](images/fig_flow.svg)

1. ブラウザの画面は Unity の画面の上に重ねた全画面のダイアログに表示します。WebView はハードウェアアクセラレーションが有効なウィンドウで動かす必要があるため、Unity のアクティビティとは別のウィンドウにしています。
2. Unity は毎フレーム、このウィンドウの画像を `PixelCopy` で取得し、テクスチャに転送します。
3. テクスチャを ELF-MN1 のパネルにぴったり重なる板に貼り、左右の目のカメラで描画します。
    - 立体表示していないとき：ページの画像をそのまま、左右の目に同じ画像として表示します。
    - 立体表示中：キャンバスの左半分を左目に、右半分を右目に表示します。
4. 立体表示中は、ソニーのプラグインが追跡した目の位置とパネルの角の位置を毎フレームページに送り、ページはその位置から左右の目の画像を描画します。

ページが目の位置を受け取ってから、その位置で描画した画像が ELF-MN1 に表示されるまでの遅延は約 3 フレームです。アプリはページがキャンバスの一番上の行に描き込んだ番号を読み取ってこの遅延を測っていて（この行は ELF-MN1 には表示しません）、メニューの「ELF-MN1」でフレームレートと遅延を確認できます。

## WebXR の提供

Android の WebView は WebXR に対応していないため、アプリはすべてのページのスクリプトより前に `mn1xr.js` を読み込み、WebXR API の一部を JavaScript で提供します。

- `navigator.xr.requestSession('immersive-vr')` でセッションを開始すると、ページのキャンバスを画面の上部に重ねます。
- `XRFrame.getViewerPose()` は、目の位置とパネルの角の位置から求めた非対称な投影行列（Kooima の方法）を返します。
- アプリとの通信には `WebViewCompat.addWebMessageListener` の通信路 `MN1Native` を使います。アプリはメッセージを送ったページのオリジンとフレームを確認できるため、許可したサイトのトップレベルのページだけを受け付けます。
- `window.MN1` と、アプリが呼び出す関数は、ページのスクリプトから書き換えられないように定義します。

サイトから見た API は[ELF-MN1 向けのサイトを作る](site-guide.md)で説明しています。

## ブラウザの機能

<p>
<img src="images/menu.png" width="240" alt="メニュー">
<img src="images/security.png" width="240" alt="接続の情報">
</p>

*メニューと、アドレスバーの鍵のアイコンから開く接続の情報。*

| 機能 | 内容 |
|---|---|
| アドレスバー | アドレスまたは検索語を入力します。表示中はドメイン名だけを表示し、タップすると完全なアドレスを表示します。 |
| QR コードの読み取り | カメラがある端末ではカメラで読み取ります。カメラがない端末（AYANEO Pocket DMG など）や、画面の「画像から読み取る」を選んだときは、保存されている画像から読み取ります。 |
| ブックマーク | メニューの ☆ で追加し、ホームとメニューの「ブックマーク」から開きます。 |
| 共有 | ほかのアプリの「共有」から、URL を MN1 Browser で開けます。メニューの「ページを共有」で、開いているページを共有できます。 |
| ELF-MN1 | メニューの「ELF-MN1」で、接続の状態、フレームレート、遅延を確認し、接続し直せます。 |
| 閲覧データの削除 | Cookie、キャッシュ、履歴、サイトごとの許可を削除します。 |

## 安全のための対策

<p>
<img src="images/http_warning.png" width="240" alt="http のページの警告">
<img src="images/tls_error.png" width="240" alt="証明書に問題があるページ">
<img src="images/unsafe_site.png" width="240" alt="危険なサイトのブロック">
</p>

*左から、http のページを開く前の警告、証明書に問題があるページ、Google セーフ ブラウジングによるブロック。*

### 通信

- アドレスを入力したときは https で接続します。
- http のページは開く前に警告を表示し、ユーザーが「このまま開く」を選んだサイトだけを、アプリを閉じるまで開きます。
- https のページの中で http の画像やスクリプトを読み込むこと（混在コンテンツ）は、すべて禁止しています。
- 証明書に問題があるページは開きません。ページの中で読み込む画像などの証明書に問題がある場合も、読み込みを中止します。
- アドレスバーの鍵のアイコンをタップすると、証明書の発行先、発行者、有効期限を確認できます。

### フィッシング詐欺とマルウェア

- Google セーフ ブラウジングを有効にしていて、危険と判定されたページは開かずに警告を表示します。
- 国際化ドメイン名（`xn--` で始まるドメイン名）は、そのままの形で表示し、似た文字を使ったなりすましに注意を促します。
- QR コードから読み取ったアドレスは、開く前に表示して確認します。http のアドレスや国際化ドメイン名には警告を表示します。

### ページに許可しないこと

- カメラ、マイク、位置情報は、ページに使わせません。
- 端末のファイルへのアクセス、サードパーティ Cookie、新しいウィンドウを開くことは、許可していません。
- ファイルはダウンロードせず、必要な場合はほかのブラウザで開くよう案内します。
- `javascript:`、`file:`、`content:`、`data:`、`blob:` のアドレスへのページ移動は禁止しています。

### ほかのアプリを開くリンク

- `intent:` のリンクは、`browser_fallback_url` に Web のアドレスが指定されていれば、そのアドレスをブラウザで開きます。
- そのほかの `intent:` のリンクや、`tel:`、`mailto:` などのリンクは、ユーザーがタップしたときだけ、ほかのアプリで開くか確認します。ページのスクリプトが自動で開こうとしたときは、何もしません。
- ほかのアプリはブラウザから開ける（`CATEGORY_BROWSABLE`）ものだけを開きます。

### 立体表示

- 立体表示中は見る人の目の位置がサイトに送られるため、サイトごとに許可を求めます。
- 目の位置は立体表示中だけ送り、立体表示していないときはパネルの大きさと傾きだけを送ります。
- 立体表示できるのはトップレベルのページだけで、iframe の中のページは立体表示できません。
- ELF-MN1 が接続されていないときは、立体表示を始めません。

### アプリ自身のページ

- ホームなどのアプリ自身のページは `https://appassets.androidplatform.net` から配信します（`WebViewAssetLoader`）。
- ブックマークの取得や QR コードの読み取りなど、アプリの機能を呼び出す通信路 `MN1Home` は、このオリジンのページだけが使えます。
- デバッグ用の WebView DevTools は、開発ビルドだけで有効にしています。

## Windows 版

<p>
<img src="images/windows_home.png" width="270" alt="Windows 版のホーム">
<img src="images/windows_three.png" width="270" alt="Windows 版で開いた three.js のサンプル">
</p>

*Windows 版のブラウザのウィンドウ（タイトルバーを除く）で、左がホーム、右が three.js のサンプル。*

Windows 版は Android 版と同じ Unity のプロジェクトを Windows 向けにビルドしたもので、Unity の画面はソニーのプラグインが ELF-MN1 に表示し、ブラウザは PC のメインの画面に別のウィンドウとして開きます。ページには Android 版と同じ `mn1xr.js` が WebXR API を提供するので、サイトは Android 版と同じように動きます。

### Windows 版の構成

| 部分 | 役割 |
|---|---|
| ネイティブプラグイン `WebEyeWin.dll`（C++） | ブラウザのウィンドウ、ページの表示（Microsoft Edge WebView2）、ページの画像の取り込み、安全のための対策 |
| `chrome.html`（HTML と JavaScript） | アドレスバー、メニュー、ブックマーク、QR コードの読み取り（jsQR）、警告の画面 |
| `win-shim.js`（JavaScript） | `mn1xr.js` より先にすべてのページに読み込まれ、Android 版と同じ通信路 `MN1Native` を WebView2 の `chrome.webview` で提供する |
| `WebEyeHost.cs`（Unity） | Android 版と同じファイルで、Windows では取り込んだ画像を Direct3D 11 のテクスチャとして受け取る |

ブラウザのウィンドウには WebView2 を 2 つ置き、上にアドレスバーを、下にページを表示します。メニューや警告を開くときはアドレスバーの WebView2 がウィンドウ全体に広がり、ページの静止画を背景にしてその上に表示します。

### Windows 版で画像が ELF-MN1 に届くまで

1. Windows.Graphics.Capture で、ブラウザのウィンドウの画像を Unity と同じ Direct3D 11 のデバイスに取り込みます。Windows はウィンドウの画像が変わったときに新しい画像を渡します。
2. Unity の描画スレッドで、取り込んだ画像からページの部分（立体表示中はキャンバスの部分）を切り出してテクスチャにコピーし、ミップマップを作ります。画像は GPU の中でコピーするだけで、CPU では読み書きしません。
3. テクスチャをパネルに重なる板に貼って左右の目のカメラで描画する処理と、目の位置をページに送る処理は、Android 版と同じです。

遅延は Android 版と同じ方法で測っていて、動作を確認した PC では約 2 フレームでした。フレームレートと遅延は、アドレスバーの右の ELF-MN1 のボタンで確認できます。ELF-MN1 への接続はアプリの起動時にソニーのプラグインが行うため、Windows 版には接続し直すボタンはありません。

### Windows 版のページとの通信

- `win-shim.js` は、`chrome.webview.postMessage` で送受信するメッセージを、Android 版の `MN1Native` と同じ形で `mn1xr.js` に提供します。
- アプリが受け取るのはトップレベルのページから届いたメッセージだけで、送ったページのオリジンが立体表示を許可したサイトのものかを確かめます。
- アプリ自身のページは `https://appassets.mn1browser.example` から配信します（WebView2 の `SetVirtualHostNameToFolderMapping`）。`.example` は例示用に予約されたドメインなので、インターネットのサイトと重なることはありません。通信路 `MN1Home` はこのオリジンのトップレベルのページだけで使えます。

### Windows 版の操作

| キー | 操作 |
|---|---|
| Esc | 立体表示を終わる |
| Ctrl+L | アドレスバーに移る |
| Alt+← / Alt+→ | 戻る / 進む |
| F5 | 再読み込み |

### Windows 版の安全のための対策

Android 版と同じく、https の確認、http のページの警告、証明書に問題があるページのブロック、立体表示の許可、QR コードのアドレスの確認を備えています。そのほかの点では、Windows 版は次のように動きます。

- 危険なサイトのブロックには Google セーフ ブラウジングの代わりに Microsoft Defender SmartScreen を使います。
- WebView2 の追跡防止を「厳格」にして、既知のトラッカーの読み込みを止めます。サードパーティ Cookie は、追跡防止で止めるもの以外は使えます。
- カメラ、マイク、位置情報、通知などのページからの要求は、すべて拒否します。
- ダウンロードは取り消し、必要な場合はほかのブラウザで開くよう案内します。
- `window.open` や `target="_blank"` のリンクは、ユーザーの操作で開かれたときだけ同じウィンドウで開きます。
- ほかのアプリで開くのは、ユーザーが確認したうえで選んだ `http`、`https`、`mailto`、`tel` のアドレスだけです。
- 自動入力とパスワードの保存は無効にしています。
- QR コードをカメラで読み取るときは、カメラの名前を見て、ELF-MN1 のカメラ（顔の追跡に使われます）と赤外線カメラを使いません。
- DevTools は開発ビルドだけで有効にしています。

## ファイルの構成

```
UnityApp/
  Assets/
    Plugins/Android/
      WebEye.androidlib/           ブラウザ（Java）
        src/com/ahi/webeye/
          WebBrowser.java          Unity から呼び出す窓口。ページの画像の取得
          BrowserUi.java           画面、ページの読み込み、安全のための対策
          Mn1Bridge.java           ページとの通信路（MN1Native、MN1Home）
          UrlPolicy.java           アドレスの判定
          SitePermissions.java     サイトごとの許可
          Bookmarks.java           ブックマーク
          QrScanner.java           カメラでの QR コードの読み取り
          QrPictureActivity.java   画像からの QR コードの読み取り
          QrDecoder.java           QR コードの解読（ZXing）
          ShareActivity.java       ほかのアプリから共有された URL を開く
        res/                       画面のレイアウト、アイコン、色
      Mn1Usb.androidlib/           ELF-MN1 を接続したときに、アプリを開くよう Android に登録する
    Plugins/x86_64/WebEyeWin.dll   Windows 版のブラウザ（Native/WebEyeWin からビルドしたもの）
    StreamingAssets/
      mn1/mn1xr.js                 すべてのページに読み込む WebXR の実装
      mn1/win-shim.js              Windows 版で、ページとの通信路を提供する
      web/                         アプリ自身のページ（ホーム、このアプリについて）
      web/win/                     Windows 版のアドレスバーとメニュー（chrome.html）、QR コードの解読（jsQR）
    WebEye/WebEyeHost.cs           ページの画像を ELF-MN1 に表示する
    WebEye/FramePacing.cs          Windows 版で、Unity の描画を毎秒 60 フレームに合わせる
    Shared/Scripts/                ELF-MN1 との接続
    Editor/WebEyeBuild.cs          シーンの作成とビルド
  Native/WebEyeWin/                Windows 版のブラウザ（C++）
    WebEyeWin.cpp                  ウィンドウ、WebView2、画像の取り込み、安全のための対策
    build.ps1                      WebEyeWin.dll をビルドする
  Tools/Device.ps1                 adb で端末にインストールし、起動する（開発用）
WebSamples/                        ELF-MN1 向けのサイトのサンプル（ビルド時にアプリに同梱されます）
```
