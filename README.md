# ELF-MN1 WebXR サンプル（MN1 Browser）

WebXR で作った Web ページを、ソニーの空間再現ディスプレイ ELF-MN1 に立体表示するためのサンプルです。次の 2 つで構成されています。

- MN1 Browser：Android 端末と Windows PC で動作する Web ブラウザアプリ（Unity 製）です。表示中のページを USB 接続した ELF-MN1 に映し、ELF-MN1 向けのサイトは標準の WebXR API で立体表示します。
- サイト側のサンプル：ELF-MN1 向けのサイトが読み込む `mn1xr.js` と、three.js を使った例、WebGL2 だけで書いた例です。

Windows PC の Chrome などのブラウザから立体表示する中継アプリ MN1 Relay は、別のリポジトリ [elf-mn1-relay](https://github.com/YamaguchiAHI/elf-mn1-relay) で公開しています。サイト側の `mn1xr.js` とサンプルは MN1 Browser と MN1 Relay の両方に対応しており、このリポジトリのものを使います。

> **非公式のサンプルです。** ソニーとは関係がなく、ソニーのサポート対象外です。
> ELF-MN1 への表示には、ソニーが公開している Spatial Reality Display Plugin for Unity を使用します。プラグインと ELF-MN1 のランタイムの利用条件（商用利用を含む）は、[ソニーの開発者サイト](https://xyn.sony.net/ja/developer/spatial-reality-display-mini)で確認してください。

<p>
<img src="docs/images/home.png" width="240" alt="ホーム">
<img src="docs/images/three.png" width="240" alt="three.js のサンプル">
<img src="docs/images/qr.png" width="240" alt="QR コードから読み取ったアドレス">
</p>

*Android 版の画面。左から、ホーム、three.js のサンプル（立体表示前のプレビュー）、QR コードから読み取ったアドレスの確認画面です。Windows 版の画面は[仕組みの解説](docs/app.md#windows-版)に掲載しています。*

## Chrome では立体表示できない理由

WebXR のページは、ブラウザが端末の XR ランタイム（VR ヘッドセットなどへの表示を受け持つソフトウェア）を通して描画します。ELF-MN1 の場合は、Android でも Windows でも、Chrome などのブラウザ組み込みの WebXR からは立体表示できません。

- Android：ソニーが Android 向けに提供しているのは Unity 向けのプラグインだけで、ELF-MN1 用の XR ランタイムはありません。そのため、Android 端末の Chrome で WebXR のページを開いても、ELF-MN1 には表示されません。アプリに組み込むブラウザ（Android の WebView）も WebXR に対応していません。
- Windows：ソニーの Spatial Reality Display Settings には OpenXR ランタイムが含まれていますが、Windows 版の Chrome と Edge は、ブラウザのサンドボックス（AppContainer）の中から使えることを示す拡張機能 `XR_EXT_win32_appcontainer_compatible` に対応した OpenXR ランタイムしか使いません。ソニーのランタイムはこの拡張機能に対応していないため、`navigator.xr.isSessionSupported('immersive-vr')` は `false` になり、立体表示を開始できません（Chrome 158 と Edge 158 で確認）。

そこで MN1 Browser は、ソニーのプラグインを使った Unity アプリにブラウザを組み込み、ブラウザの WebXR の代わりにアプリが WebXR API をページに提供します。アプリは視聴者の目の位置をページに送り、ページが描画した左右の目の画像をキャプチャして、ソニーのプラグインで ELF-MN1 に表示します。これにより、サイトは標準の WebXR API のまま ELF-MN1 に対応できます。Windows で使い慣れた Chrome から表示したい場合は、同じ方法でブラウザのウィンドウをキャプチャする [MN1 Relay](https://github.com/YamaguchiAHI/elf-mn1-relay) を使います。

ELF-MN1 への表示には、ソニーが公開しているプラグインと、Android と Windows の公開 API だけを使用しており、SDK やランタイムの解析はしていません。

## 特長

- ELF-MN1 向けのサイトは、標準の WebXR API（`navigator.xr.requestSession('immersive-vr')`）で立体表示できます。three.js の `renderer.xr` もそのまま使えます。
- サイト側は `mn1xr.js` を読み込むだけで、MN1 Browser と MN1 Relay の両方に対応できます。ブラウザ組み込みの WebXR はそのまま使えるため、同じページを VR ヘッドセットでも表示できます。
- ワールドは実寸で、原点はパネルの中央、1 単位は 1 m です。ページは視聴者の目の位置に合わせて、左右の目の画像を描画します。
- ELF-MN1 向けでない一般のサイトも閲覧できます。その場合、ページは ELF-MN1 に平面で表示されます。
- QR コードを読み取って、アドレスを入力せずにサイトを開けます。カメラのない端末では、保存済みの画像から読み取れます。
- ブックマークに対応しています。Android 版では、ほかのアプリから共有された URL も開けます。
- https の確認、証明書の検証、危険なサイトのブロック（Android 版は Google セーフ ブラウジング、Windows 版は Microsoft Defender SmartScreen）、立体表示の許可（目の位置をサイトに送るため）など、安全のための対策を備えています。詳しくは[仕組みの解説](docs/app.md#安全のための対策)を参照してください。

## フォルダ構成

| フォルダ | 内容 |
|---|---|
| [`UnityApp/`](UnityApp/README.md) | MN1 Browser（Android 版・Windows 版）の Unity プロジェクト。ビルド手順は [UnityApp/README.md](UnityApp/README.md) を参照してください。 |
| [`WebSamples/`](WebSamples/README.md) | サンプルサイトと、サイトが読み込む `mn1xr.js`。アプリのビルド時に同梱されます。 |
| [`docs/`](docs/) | 解説 |

## 解説

- [ELF-MN1 向けのサイトを作る](docs/site-guide.md)：座標系、`window.MN1`、対応している WebXR の機能、three.js での注意点
- [MN1 Browser の仕組み](docs/app.md)：画像が ELF-MN1 に表示されるまでの流れ、WebXR の実装方法、安全のための対策

印刷や配布用の PDF 版もあります（[ELF-MN1 向けのサイトを作る](docs/site-guide.pdf)、[MN1 Browser の仕組み](docs/app.pdf)）。

## 必要なもの

- ELF-MN1
- Android 版：Android 9 以降で、ELF-MN1 を USB 接続できる端末。
- Windows 版：ELF-MN1 を接続でき、ソニーの Spatial Reality Display Settings をインストールした Windows 11 PC。ページの表示には Microsoft Edge WebView2 ランタイムを使用します。
- アプリをビルドする場合：Unity 6000.3 と Spatial Reality Display Plugin for Unity 3.0.0。プラグインはこのリポジトリに含まれていないため、ソニーの開発者サイトから入手してください。

## 最小のコード例

```html
<script src="mn1xr.js"></script>   <!-- 一般的なブラウザと MN1 Relay の組み合わせに必要 -->
```

```js
const session = await navigator.xr.requestSession('immersive-vr');
renderer.xr.setReferenceSpaceType('local');
await renderer.xr.setSession(session);   // three.js の場合
```

`window.MN1` が定義されていれば、ELF-MN1 に立体表示できる環境です。

- `MN1.via`：MN1 Browser で開いた場合は `'app'`、MN1 Relay を使う場合は `'relay'`
- `MN1.panel`：パネルの大きさと傾き
- `MN1.browserXR`：ブラウザ組み込みの WebXR。VR ヘッドセットに表示するときに使います。

詳しくは[ELF-MN1 向けのサイトを作る](docs/site-guide.md)を参照してください。

## ライセンス

このリポジトリのコードと文書は [MIT License](LICENSE) で公開しています。

アプリは次のソフトウェアを使用しています。

| ソフトウェア | ライセンス |
|---|---|
| Spatial Reality Display Plugin for Unity（Sony Corporation） | BSD 3-Clause License（uHomography（MIT License）を含む）。このリポジトリには含まれていません。ELF-MN1 のランタイムには、ソニーの使用許諾契約が適用されます。 |
| AndroidX（WebKit、CameraX ほか。Android 版） | Apache License 2.0 |
| ZXing（Android 版） | Apache License 2.0 |
| usb-serial-for-android（Android 版） | MIT License |
| WebView2 SDK（Microsoft、Windows 版） | BSD 3-Clause License と同等の Microsoft のライセンス |
| jsQR（Windows 版） | Apache License 2.0 |
| Material Icons（Google） | Apache License 2.0 |
| three.js（サンプルが CDN から読み込み） | MIT License |
