# ELF-MN1 WebXR サンプル（MN1 Browser）

WebXR で作った Web ページを、ソニーの空間再現ディスプレイ ELF-MN1 に立体表示するためのサンプルです。次の 3 つで構成されています。

- MN1 Browser：Android 端末と Windows PC で動く Web ブラウザのアプリ（Unity）。開いているページを USB で接続した ELF-MN1 に映し、ELF-MN1 向けに作られたサイトは標準の WebXR API で立体表示します。
- MN1 Relay：Windows PC で起動しておく中継アプリ。Chrome などの普通のブラウザで開いた ELF-MN1 向けのサイトを、ELF-MN1 に立体表示します。MN1 Browser と同じ Unity プロジェクトからビルドします。
- ELF-MN1 向けのサイトのサンプル：MN1 Browser や MN1 Relay で立体表示する Web ページ。three.js で作った例と、WebGL2 だけで書いた例があります。

> **非公式のサンプルです。** ソニーとは関係がなく、ソニーのサポートの対象外です。
> ELF-MN1 への表示には、ソニーが公開している Spatial Reality Display Plugin for Unity を使います。プラグインと ELF-MN1 のランタイムの利用条件（商用利用を含む）は、[ソニーの開発者サイト](https://xyn.sony.net/ja/developer/spatial-reality-display-mini)で確認してください。

<p>
<img src="docs/images/home.png" width="240" alt="ホーム">
<img src="docs/images/three.png" width="240" alt="three.js のサンプル">
<img src="docs/images/qr.png" width="240" alt="QR コードから読み取ったアドレス">
</p>

*Android 版の画面。左からホーム、three.js のサンプル（立体表示を始める前のプレビュー）、QR コードから読み取ったアドレスの確認です。Windows 版の画面は[仕組みの解説](docs/app.md#windows-版)で紹介しています。*

## 特長

- ELF-MN1 向けのサイトは標準の WebXR API（`navigator.xr.requestSession('immersive-vr')`）で立体表示します。three.js の `renderer.xr` もそのまま使えます。
- Windows では、MN1 Relay を起動しておけば、普段使っている Chrome などのブラウザで開いたサイトも立体表示できます。
- サイトはこのリポジトリの `mn1xr.js` を読み込むだけで MN1 Browser と MN1 Relay の両方に対応します。ブラウザ本来の WebXR も残るため、同じページを VR ヘッドセットでも表示できます。
- ワールドは実寸で、原点はパネルの中央、1 単位が 1 m です。ページは見る人の目の位置に合わせて左右の目の画像を描画します。
- ELF-MN1 向けではない普通のサイトも開けます。そのページは ELF-MN1 に平面で映ります。
- QR コードを読み取って、アドレスを入力せずにサイトを開けます。カメラがない端末では、保存されている画像から読み取ります。
- ブックマークに対応しています。Android 版ではほかのアプリから共有された URL も開けます。
- 安全のための対策として、https の確認、証明書の検証、危険なサイトのブロック（Android 版は Google セーフ ブラウジング、Windows 版は Microsoft Defender SmartScreen）、立体表示の許可（目の位置をサイトに送るため）などを備えています。詳しくは[仕組みの解説](docs/app.md#安全のための対策)で説明しています。

## フォルダの構成

| フォルダ | 内容 |
|---|---|
| [`UnityApp/`](UnityApp/README.md) | MN1 Browser（Android 版と Windows 版）と MN1 Relay の Unity プロジェクト。ビルドの手順は [UnityApp/README.md](UnityApp/README.md) で説明しています。 |
| [`WebSamples/`](WebSamples/README.md) | ELF-MN1 向けのサイトのサンプルと、サイトが読み込む `mn1xr.js`。アプリのビルド時に同梱されます。 |
| [`docs/`](docs/) | 解説 |

## 解説

- [ELF-MN1 向けのサイトを作る](docs/site-guide.md)：座標系、`window.MN1`、対応している WebXR の機能、three.js での注意点
- [MN1 Browser の仕組み](docs/app.md)：画像が ELF-MN1 に届くまでの流れ、WebXR の提供方法、安全のための対策、MN1 Relay の仕組み

印刷や配布に使える PDF 版もあります（[ELF-MN1 向けのサイトを作る](docs/site-guide.pdf)、[MN1 Browser の仕組み](docs/app.pdf)）。

## 必要なもの

- ELF-MN1
- Android 版を使う場合：Android 9 以降で、USB で ELF-MN1 に接続できる端末。AYANEO Pocket DMG で動作を確認しています。
- Windows 版と MN1 Relay を使う場合：ELF-MN1 を接続でき、ソニーの Spatial Reality Display Settings をインストールした Windows 11 の PC。MN1 Browser はページの表示に Microsoft Edge WebView2 ランタイムを使い、MN1 Relay は自分のウィンドウの表示にだけ使います。MN1 Relay と組み合わせるブラウザは、Google Chrome で動作を確認しています。
- アプリをビルドする場合：Unity 6000.3 と、Spatial Reality Display Plugin for Unity 3.0.0。プラグインはこのリポジトリに含まれていないため、ソニーの開発者サイトから入手します。

## サイトの最小の例

```html
<script src="mn1xr.js"></script>   <!-- 普通のブラウザと MN1 Relay のため -->
```

```js
const session = await navigator.xr.requestSession('immersive-vr');
renderer.xr.setReferenceSpaceType('local');
await renderer.xr.setSession(session);   // three.js の場合
```

ページに `window.MN1` があれば、ELF-MN1 に立体表示できる環境です。

- `MN1.via`：MN1 Browser で開いたときは `'app'`、MN1 Relay を使うときは `'relay'`
- `MN1.panel`：パネルの大きさと傾き
- `MN1.browserXR`：ブラウザ本来の WebXR。VR ヘッドセットに表示するときに使います。

詳しくは[ELF-MN1 向けのサイトを作る](docs/site-guide.md)で説明しています。

## ライセンス

このリポジトリのコードと文書は [MIT License](LICENSE) で公開しています。

アプリは次のソフトウェアを使用しています。

| ソフトウェア | ライセンス |
|---|---|
| Spatial Reality Display Plugin for Unity（Sony Corporation） | BSD 3-Clause License（uHomography（MIT License）を含みます）。このリポジトリには含まれていません。ELF-MN1 のランタイムには、ソニーの使用許諾契約が適用されます。 |
| AndroidX WebKit、CameraX（Android 版） | Apache License 2.0 |
| ZXing（Android 版） | Apache License 2.0 |
| WebView2 SDK（Microsoft、Windows 版） | BSD 3-Clause License と同じ条件の Microsoft のライセンス |
| jsQR（Windows 版） | Apache License 2.0 |
| Material Icons（Google） | Apache License 2.0 |
| three.js（サンプルが CDN から読み込みます） | MIT License |
