# サンプルサイト

ELF-MN1 に立体表示する Web ページのサンプルです。MN1 Browser で開くか、MN1 Relay を起動した Windows PC の Chrome などで開くと、ELF-MN1 に立体表示できます。作り方は[ELF-MN1 向けのサイトを作る](../docs/site-guide.md)で解説しています。

| フォルダ・ファイル | 内容 |
|---|---|
| [`three/`](three/index.html) | three.js（r170）の `renderer.xr` を使った例です。パネルの 3 cm 手前に浮かぶトーラス結び目の周りを 6 個の球が回り、パネルの奥には 2 個の立方体があります。 |
| [`cube/`](cube/index.html) | ライブラリを使わず、WebXR API と WebGL2 だけで書いた最小の例です。一辺 2 cm の立方体がパネルから 2 cm 浮いて見え、その上下に小さな立方体が 4 個あります。 |
| [`mn1xr.js`](mn1xr.js) | 一般的なブラウザで ELF-MN1 の WebXR を使うためのスクリプトです。どちらのサンプルも `../mn1xr.js` を読み込みます。アプリのビルド時に `UnityApp/Assets/StreamingAssets/mn1/mn1xr.js` からコピーされるため、このファイルは直接編集しないでください。 |

どちらのサンプルも HTML ファイル 1 つで完結しており、three.js は jsDelivr から読み込みます。ブラウザに VR ヘッドセットが接続されているときは「VR ヘッドセットで表示」ボタンも表示され、同じシーンを 3 倍の大きさで目の前に表示します。

## アプリで開く

このフォルダはアプリのビルド時に `UnityApp/Assets/StreamingAssets/samples` にコピーされ、アプリに同梱されます。サンプルはアプリのホーム画面の「ELF-MN1 向けサンプル」から開けます。

自分のサーバーで試す場合は、`mn1xr.js` も同じ場所に置いて https で公開し、そのアドレスを MN1 Browser で開きます。アドレスを QR コードにしておくと、MN1 Browser の QR コード読み取り機能で開けます。

## MN1 Relay と Chrome で開く

1. ELF-MN1 を接続した Windows PC で、MN1 Relay を起動します。MN1 Relay は別のリポジトリ [elf-mn1-relay](https://github.com/YamaguchiAHI/elf-mn1-relay) で公開しています。
2. このフォルダで次のコマンドを実行します。

    ```
    python -m http.server 8000
    ```

3. Chrome で `http://localhost:8000/three/` を開き、ページの「ELF-MN1 で立体表示」ボタンを押します。
4. MN1 Relay のウィンドウが前面に表示され、立体表示を許可するかどうかを確認されます。許可すると、ページの映像が ELF-MN1 に表示されます。

MN1 Relay が起動していない間は、ボタンに「MN1 Relay を起動してください」と表示されます。MN1 Relay を起動すると、数秒後にボタンが押せるようになります。

MN1 Relay がなくても、three.js のサンプルでは、パネルを斜め上から見たプレビューを確認できます。
