# ELF-MN1 向けのサイトのサンプル

MN1 Browser で ELF-MN1 に立体表示する Web ページのサンプルで、作り方は[ELF-MN1 向けのサイトを作る](../docs/site-guide.md)で説明しています。

| フォルダ | 内容 |
|---|---|
| [`three/`](three/index.html) | three.js（r170）の `renderer.xr` で作った例です。パネルの 3 cm 手前に浮かぶトーラス結び目の周りを 6 つの球が回り、パネルの奥には 2 つの立方体があります。 |
| [`cube/`](cube/index.html) | ライブラリを使わず、WebXR API と WebGL2 だけで書いた最小の例です。一辺 2 cm の立方体がパネルから 2 cm 浮かび、パネルの縁と格子も表示されます。 |

どちらも 1 つの HTML ファイルで完結していて、three.js は jsDelivr から読み込みます。

## アプリでの開き方

このフォルダはアプリのビルド時に `UnityApp/Assets/StreamingAssets/samples` にコピーされ、アプリに同梱されます。サンプルはホームの「ELF-MN1 向けサンプル」から開けます。

自分のサーバーに置いて試す場合は、https で公開して MN1 Browser でそのアドレスを開きます。アドレスを QR コードにしておけば、MN1 Browser の QR コードの読み取り機能で開けます。

## PC のブラウザで確認する

`window.MN1` がないブラウザでは立体表示のボタンは押せませんが、シーンは確認できます。three.js のサンプルでは、パネルを斜め上から見たプレビューが表示されます。

このフォルダで次のコマンドを実行し、`http://localhost:8000/three/` を開きます。

```
python -m http.server 8000
```
