# ELF-MN1 向けのサイトのサンプル

MN1 Browser で ELF-MN1 に立体表示する Web ページのサンプルです。
作り方は [ELF-MN1 向けのサイトを作る](../docs/site-guide.md) で説明しています。

| フォルダ | 内容 |
|---|---|
| [`three/`](three/index.html) | three.js（r170）の `renderer.xr` で作った例です。パネルの 3 cm 手前にトーラス結び目が浮かび、その周りを 6 つの球が回ります。パネルの奥には 2 つの立方体があります。 |
| [`cube/`](cube/index.html) | ライブラリを使わず、WebXR API と WebGL2 だけで書いた最小の例です。一辺 2 cm の立方体がパネルから 2 cm 浮かび、パネルの縁と格子を表示します。 |

どちらも 1 つの HTML ファイルで完結しています。three.js は jsDelivr から読み込みます。

## アプリでの開き方

サンプルはアプリに同梱されていて、ホームの「ELF-MN1 向けサンプル」から開けます。
アプリのビルド時に、このフォルダが `UnityApp/Assets/StreamingAssets/samples` にコピーされます。

自分のサーバーに置いて試す場合は、https で公開し、MN1 Browser でそのアドレスを開きます。
アドレスを QR コードにしておくと、MN1 Browser の QR コードの読み取り機能で開けます。

## PC のブラウザで確認する

`window.MN1` がないブラウザでは、立体表示のボタンは押せませんが、シーンの確認はできます。
three.js のサンプルは、パネルを斜め上から見たプレビューを表示します。

```
python -m http.server 8000
```

このフォルダで上記のコマンドを実行し、`http://localhost:8000/three/` を開きます。
