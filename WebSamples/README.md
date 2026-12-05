# ELF-MN1 向けのサイトのサンプル

MN1 Browser や、Windows PC で MN1 Relay と組み合わせた Chrome などのブラウザで ELF-MN1 に立体表示する Web ページのサンプルで、作り方は[ELF-MN1 向けのサイトを作る](../docs/site-guide.md)で説明しています。

| フォルダ・ファイル | 内容 |
|---|---|
| [`three/`](three/index.html) | three.js（r170）の `renderer.xr` で作った例です。パネルの 3 cm 手前に浮かぶトーラス結び目の周りを 6 つの球が回り、パネルの奥には 2 つの立方体があります。 |
| [`cube/`](cube/index.html) | ライブラリを使わず、WebXR API と WebGL2 だけで書いた最小の例です。一辺 2 cm の立方体がパネルから 2 cm 浮かび、パネルの縁と格子も表示されます。 |
| [`mn1xr.js`](mn1xr.js) | 普通のブラウザで ELF-MN1 の WebXR を使うためのスクリプトで、どちらのサンプルも `../mn1xr.js` を読み込みます。アプリのビルドのたびに `UnityApp/Assets/StreamingAssets/mn1/mn1xr.js` からコピーされるので、このファイルは編集しないでください。 |

どちらのサンプルも 1 つの HTML ファイルで完結していて、three.js は jsDelivr から読み込みます。ブラウザに VR ヘッドセットがつながっているときは「VR ヘッドセットで表示」のボタンも表示され、同じ場面を 3 倍の大きさで目の前に表示します。

## アプリでの開き方

このフォルダはアプリのビルド時に `UnityApp/Assets/StreamingAssets/samples` にコピーされ、アプリに同梱されます。サンプルはホームの「ELF-MN1 向けサンプル」から開けます。

自分のサーバーに置いて試す場合は、`mn1xr.js` も一緒に置いて https で公開し、MN1 Browser でそのアドレスを開きます。アドレスを QR コードにしておけば、MN1 Browser の QR コードの読み取り機能で開けます。

## MN1 Relay と Chrome で開く

ELF-MN1 を接続した Windows PC で MN1 Relay を起動しておき、このフォルダで次のコマンドを実行してから、Chrome で `http://localhost:8000/three/` を開きます。

```
python -m http.server 8000
```

ページの「ELF-MN1 で立体表示」を押すと、MN1 Relay のウィンドウが前に出て立体表示を許可するかを確認し、許可するとページの画像が ELF-MN1 に表示されます。MN1 Relay が起動していないときは、ボタンに「MN1 Relay を起動してください」と表示され、MN1 Relay を起動すると数秒で押せるようになります。

MN1 Relay がなくても、three.js のサンプルではパネルを斜め上から見たプレビューを確認できます。
