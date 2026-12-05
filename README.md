# ELF-MN1 WebXR サンプル（MN1 Browser）

ソニーの空間再現ディスプレイ ELF-MN1 に、Web ページを立体表示するためのサンプルです。
次の 2 つで構成されています。

- **MN1 Browser**：Android 端末で動く Web ブラウザのアプリ（Unity）。
  開いているページを、USB で接続した ELF-MN1 に映します。
  ELF-MN1 向けに作られたサイトは、標準の WebXR API で立体表示できます。
- **ELF-MN1 向けのサイトのサンプル**：MN1 Browser で立体表示する Web ページ（three.js の例と、WebGL2 だけで書いた例）。

> **非公式のサンプルです。** ソニーとは無関係で、ソニーのサポート対象外です。
> ELF-MN1 への表示には、ソニーが公開している Spatial Reality Display Plugin for Unity を使います。
> プラグインと ELF-MN1 のランタイムの利用条件（商用利用を含む）は、
> [ソニーの開発者サイト](https://xyn.sony.net/ja/developer/spatial-reality-display-mini) で確認してください。

<p>
<img src="docs/images/home.png" width="240" alt="ホーム">
<img src="docs/images/three.png" width="240" alt="three.js のサンプル">
<img src="docs/images/qr.png" width="240" alt="QR コードから読み取ったアドレス">
</p>

*左から、ホーム、three.js のサンプル（立体表示の前のプレビュー）、QR コードから読み取ったアドレスの確認。*

## 特長

- **ELF-MN1 向けのサイトを WebXR で立体表示**：サイトは標準の WebXR API（`navigator.xr.requestSession('immersive-vr')`）で作ります。three.js の `renderer.xr` もそのまま使えます。
- **実寸のワールド**：原点はパネルの中央、1 単位が 1 m です。ページは、見る人の目の位置に合わせた左右の画像を描画します。
- **普通のブラウザとして使える**：公開されているサイトを開け、開いているページは ELF-MN1 に平面で映ります。
- **QR コードの読み取り**：アドレスを入力せずにサイトを開けます。カメラがない端末では、画像から読み取ります。
- **ブックマーク**、ほかのアプリからの **URL の共有**。
- **安全のための対策**：https の確認、証明書の検証、Google セーフ ブラウジングによる危険なサイトのブロック、立体表示の許可（目の位置をサイトに送るため）など。詳しくは[仕組みの解説](docs/app.md#安全のための対策)で説明しています。

## フォルダの構成

| フォルダ | 内容 |
|---|---|
| [`UnityApp/`](UnityApp/README.md) | MN1 Browser の Unity プロジェクト。ビルドの手順は [UnityApp/README.md](UnityApp/README.md) を参照してください。 |
| [`WebSamples/`](WebSamples/README.md) | ELF-MN1 向けのサイトのサンプル。アプリのビルド時に同梱されます。 |
| [`docs/`](docs/) | 解説 |

## 解説

- [ELF-MN1 向けのサイトを作る](docs/site-guide.md)：座標系、`window.MN1`、対応している WebXR の機能、three.js での注意点
- [MN1 Browser の仕組み](docs/app.md)：画像が ELF-MN1 に届くまでの流れ、WebXR の提供方法、安全のための対策

印刷や配布に使える PDF 版もあります（[ELF-MN1 向けのサイトを作る](docs/site-guide.pdf)、[MN1 Browser の仕組み](docs/app.pdf)）。

## 必要なもの

| 必要なもの | 補足 |
|---|---|
| ELF-MN1 | |
| Android 9 以降の端末 | USB で ELF-MN1 に接続できる端末。AYANEO Pocket DMG で動作を確認しています。 |
| Unity 6000.3 | アプリをビルドする場合に必要です。 |
| Spatial Reality Display Plugin for Unity 3.0.0 | アプリをビルドする場合に必要です。ソニーの開発者サイトから入手します。このリポジトリには含まれていません。 |

## サイトの最小の例

```js
const session = await navigator.xr.requestSession('immersive-vr');
renderer.xr.setReferenceSpaceType('local');
await renderer.xr.setSession(session);   // three.js の場合
```

`window.MN1` があれば、MN1 Browser で開かれています。
`MN1.panel` でパネルの大きさと傾きを取得できます。
詳しくは [ELF-MN1 向けのサイトを作る](docs/site-guide.md) で説明しています。

## ライセンス

このリポジトリのコードと文書は [MIT License](LICENSE) で公開しています。

アプリは、次のソフトウェアを使用しています。

| ソフトウェア | ライセンス |
|---|---|
| Spatial Reality Display Plugin for Unity（Sony Corporation） | BSD 3-Clause License。uHomography（MIT License）を含みます。ELF-MN1 のランタイムには、ソニーの使用許諾契約が適用されます。このリポジトリには含まれていません。 |
| AndroidX WebKit、CameraX | Apache License 2.0 |
| ZXing | Apache License 2.0 |
| Material Icons（Google） | Apache License 2.0 |
| three.js（サンプルが CDN から読み込みます） | MIT License |

