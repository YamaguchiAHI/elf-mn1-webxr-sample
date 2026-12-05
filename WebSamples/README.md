# ELF-MN1 向けのサイトのサンプル

ELF-MN1 に立体表示する Web ページのサンプルです。MN1 Browser で開くか、Windows PC で MN1 Relay を起動して Chrome などのブラウザで開くと、ELF-MN1 に立体表示できます。作り方は[ELF-MN1 向けのサイトを作る](../docs/site-guide.md)で説明しています。

| フォルダ・ファイル | 内容 |
|---|---|
| [`three/`](three/index.html) | three.js（r170）の `renderer.xr` で作った例です。パネルの 3 cm 手前に浮かぶトーラス結び目の周りを 6 つの球が回り、パネルの奥には 2 つの立方体があります。 |
| [`cube/`](cube/index.html) | ライブラリを使わず、WebXR API と WebGL2 だけで書いた最小の例です。一辺 2 cm の立方体がパネルから 2 cm 浮かび、パネルの縁と格子も表示されます。 |
| [`mn1xr.js`](mn1xr.js) | 普通のブラウザで ELF-MN1 の WebXR を使うためのスクリプトで、どちらのサンプルも `../mn1xr.js` を読み込みます。アプリをビルドするたびに `UnityApp/Assets/StreamingAssets/mn1/mn1xr.js` からコピーされるため、このファイルは編集しないでください。 |

どちらのサンプルも 1 つの HTML ファイルで完結していて、three.js は jsDelivr から読み込みます。ブラウザに VR ヘッドセットがつながっているときは「VR ヘッドセットで表示」のボタンも表示され、同じ場面を 3 倍の大きさで目の前に表示します。

## アプリで開く

このフォルダはアプリのビルド時に `UnityApp/Assets/StreamingAssets/samples` にコピーされ、アプリに同梱されます。サンプルはアプリのホームの「ELF-MN1 向けサンプル」から開けます。

自分のサーバーに置いて試す場合は、`mn1xr.js` も一緒に置いて https で公開し、MN1 Browser でそのアドレスを開きます。アドレスを QR コードにしておけば、MN1 Browser の QR コードの読み取り機能で開けます。

## MN1 Relay と Chrome で開く

1. ELF-MN1 を接続した Windows PC で、MN1 Relay を起動します。
2. このフォルダで次のコマンドを実行します。

    ```
    python -m http.server 8000
    ```

3. Chrome で `http://localhost:8000/three/` を開き、ページの「ELF-MN1 で立体表示」を押します。
4. MN1 Relay のウィンドウが前に出て、立体表示を許可するかを確認します。許可すると、ページの画像が ELF-MN1 に表示されます。

MN1 Relay が起動していないときは、ボタンに「MN1 Relay を起動してください」と表示されます。MN1 Relay を起動すると、数秒でボタンを押せるようになります。

MN1 Relay がなくても、three.js のサンプルではパネルを斜め上から見たプレビューを確認できます。
