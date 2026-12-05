# ELF-MN1 向けのサイトを作る

MN1 Browser で開いたページや、[MN1 Relay](https://github.com/YamaguchiAHI/elf-mn1-relay) を起動した Windows PC の Chrome などで開いたページは、標準の WebXR API（`navigator.xr`）で ELF-MN1 に立体表示できます。この文書では、ELF-MN1 向けのサイトを作るときに知っておくべきことを解説します。Chrome などのブラウザ組み込みの WebXR では ELF-MN1 に表示できず、MN1 Browser か MN1 Relay が必要になる理由は、[README](../README.md#chrome-では立体表示できない理由) で説明しています。

- [最小構成](#最小構成)
- [座標系](#座標系)
- [window.MN1](#windowmn1)
- [対応している WebXR の機能](#対応している-webxr-の機能)
- [three.js で作る](#threejs-で作る)
- [立体表示の許可](#立体表示の許可)
- [描画される画像の大きさ](#描画される画像の大きさ)
- [ほかのブラウザで開かれた場合](#ほかのブラウザで開かれた場合)
- [VR ヘッドセットとの両立](#vr-ヘッドセットとの両立)
- [サイトを公開する](#サイトを公開する)
- [制限事項](#制限事項)

## 最小構成

ELF-MN1 向けのサイトでも、立体表示を始める手順は通常の WebXR のページと同じです。ただし、Chrome などのブラウザ組み込みの WebXR では ELF-MN1 に表示できないため、ページの先頭で `mn1xr.js`（[WebSamples/mn1xr.js](../WebSamples/mn1xr.js)）を読み込み、MN1 Relay と通信する WebXR API をページに追加します。MN1 Browser で開いた場合はアプリが同じスクリプトを先に読み込むため、サイト側の `mn1xr.js` は何もしません。

```html
<script src="mn1xr.js"></script>
```

```js
if (window.MN1 && MN1.available && await navigator.xr.isSessionSupported('immersive-vr')) {
  button.disabled = false;
}

button.onclick = async () => {
  const session = await navigator.xr.requestSession('immersive-vr');
  const gl = canvas.getContext('webgl2', { xrCompatible: true });
  session.updateRenderState({ baseLayer: new XRWebGLLayer(session, gl) });
  const space = await session.requestReferenceSpace('local');

  session.requestAnimationFrame(function draw(time, frame) {
    session.requestAnimationFrame(draw);
    const pose = frame.getViewerPose(space);
    if (!pose) return;
    const layer = session.renderState.baseLayer;
    gl.bindFramebuffer(gl.FRAMEBUFFER, layer.framebuffer);
    for (const view of pose.views) {
      const vp = layer.getViewport(view);
      gl.viewport(vp.x, vp.y, vp.width, vp.height);
      // view.projectionMatrix と view.transform.inverse.matrix で描画する
    }
  });
};
```

完全なコードは [WebSamples/cube](../WebSamples/cube/index.html)（WebGL2 だけで書いた例）と [WebSamples/three](../WebSamples/three/index.html)（three.js の例）にあります。

立体表示はボタンのクリックなどユーザーの操作をきっかけに開始してください。立体表示中はページの上に描画用のキャンバスと「ELF-MN1 の立体表示を終わる」ボタンが重ねて表示され、次のいずれかの操作で立体表示が終了してセッションの `end` イベントが発生します。

- 「ELF-MN1 の立体表示を終わる」ボタンを押す
- Android で戻る操作をする、または Windows で Esc キーを押す
- 別のページに移動する
- MN1 Relay の場合は、ブラウザのタブを切り替えるか、MN1 Relay のウィンドウの「立体表示を終わる」ボタンを押す

## 座標系

ワールド座標は実寸で、原点はパネルの中央、1 単位は 1 m です。y 軸が上、z 軸が視聴者の方向を向く右手系で、パネルはスタンドに立てたときの角度で奥に傾いています。

![座標系](images/fig_coordinates.svg)

| 項目 | 値 |
|---|---|
| 原点 | パネルの中央 |
| 単位 | 1 単位 = 1 m |
| 軸 | x が右、y が上、z が視聴者の方向 |
| パネルの大きさ | 約 6.8 × 13.6 cm（`MN1.panel` で取得できます） |
| パネルの傾き | 約 25°（`MN1.panel.tilt` で取得できます） |

オブジェクトはパネルの手前にも奥にも配置できますが、パネルから大きく離れると見づらくなるため、パネルの前後数 cm 以内に収めるのがおすすめです。

視聴者の目の位置は ELF-MN1 のカメラで顔を追跡して求めています。`frame.getViewerPose()` が返す左右の `view` には、目の位置とパネルの四隅の位置から求めた非対称な投影行列が入っているため、通常の WebXR と同じようにこの行列で描画するだけで立体表示になります。

### ワールドの大きさを変える

実寸より大きなワールドを表示したい場合は、`MN1.setWorld()` で表示倍率を指定します。

```js
// パネルの幅にワールドの 2 単位が収まるように表示し、パネルの中央をワールドの (0, 1, 0) に合わせる
MN1.setWorld({ unitsAcross: 2, centre: [0, 1, 0] });
```

| 引数 | 意味 |
|---|---|
| `unitsAcross` | パネルの幅に収めるワールドの単位数。`0` を指定すると実寸に戻ります。 |
| `centre` | パネルの中央に合わせるワールド座標 `[x, y, z]`。 |

`MN1.setWorld()` で変わるのは倍率と位置だけで、向きは変わりません。パネルは常に、ワールド内で奥に傾いた状態で配置されます。

## window.MN1

`window.MN1` は、MN1 Browser で開いたトップレベルのページと、`mn1xr.js` を読み込んで一般的なブラウザで開いた https または http のトップレベルのページで定義されます。`mn1xr.js` を読み込んでいないページや iframe 内では定義されないため、ELF-MN1 向けの表示に切り替えるかどうかの判定に使えます。

| プロパティ | 内容 |
|---|---|
| `MN1.version` | API のバージョン（現在は `1`）。 |
| `MN1.via` | MN1 Browser で開いた場合は `'app'`、一般的なブラウザで MN1 Relay を使う場合は `'relay'`。 |
| `MN1.panel` | `{ width, height, tilt }`。パネルの幅と高さ（m）、傾き（度）。ELF-MN1 の接続前と、MN1 Relay が起動していない間は `null` です。 |
| `MN1.inSession` | 立体表示中なら `true`。 |
| `MN1.available` | ELF-MN1 への立体表示を要求できる状態なら `true`。MN1 Browser では常に `true` で、MN1 Relay の場合は MN1 Relay の起動中だけ `true` になります。 |
| `MN1.browserXR` | ブラウザ組み込みの `navigator.xr`。MN1 Browser と、WebXR に対応していないブラウザでは `null` です（[VR ヘッドセットとの両立](#vr-ヘッドセットとの両立)を参照）。 |
| `MN1.setWorld(options)` | ワールドの表示倍率と位置を指定します（[ワールドの大きさを変える](#ワールドの大きさを変える)を参照）。 |

`MN1.panel` の値は ELF-MN1 の接続後に設定されるため、接続を待つ場合は一定間隔で確認してください。

```js
setInterval(() => {
  const p = MN1.panel;
  if (p) status.textContent = `${(p.width * 100).toFixed(1)} × ${(p.height * 100).toFixed(1)} cm`;
}, 500);
```

`MN1.via` が `'relay'` の場合は、`window.MN1` が定義されていても、MN1 Relay が起動していなければ立体表示できません（このとき `MN1.available` は `false` です）。ページは読み込み時から MN1 Relay への接続を試み、つながらなければ数秒ごとに再試行するため、MN1 Relay を後から起動しても自動的に接続されます。接続時と切断時には `navigator.xr` で `devicechange` イベントが発生するので、ボタンの状態を更新してください。

```js
const check = () => { button.disabled = !MN1.available; };
check();
navigator.xr.addEventListener('devicechange', check);
```

## 対応している WebXR の機能

MN1 Browser と `mn1xr.js` は、WebXR Device API のうち立体表示に必要な機能だけを実装しています。

| 機能 | 対応状況 |
|---|---|
| セッションの種類 | `immersive-vr` のみ |
| 参照空間 | `viewer`、`local`、`local-floor`、`bounded-floor`、`unbounded`（いずれも同じワールドを表します） |
| レイヤー | `XRWebGLLayer`（WebGL 1 / WebGL 2） |
| WebXR Layers API | 非対応 |
| 入力（コントローラー、ハンドトラッキング） | 非対応（`inputSources` は空） |
| `requiredFeatures` | 上記の参照空間のみ。それ以外の機能を必須にすると、セッションは開始されません。 |

MN1 Browser では `XRWebGLBinding` と `XRProjectionLayer` が `undefined` になります。MN1 Relay の場合はブラウザ組み込みのものが残りますが、ELF-MN1 のセッションでは使えず、`renderState` に `layers` もありません。

`requiredFeatures` には参照空間以外を指定しないでください。ほかの機能を使いたい場合は `optionalFeatures` に指定し、使えなかった場合の処理を用意してください。

立体表示中はページへのタッチやクリックは受け付けず、操作できるのは画面に重ねて表示される終了ボタンだけです。

## three.js で作る

three.js の `renderer.xr` はそのまま使えます（r170 で動作を確認しています）。

```js
const renderer = new THREE.WebGLRenderer({ canvas, antialias: true });
renderer.xr.enabled = true;
renderer.xr.setReferenceSpaceType('local');

button.onclick = async () => {
  const session = await navigator.xr.requestSession('immersive-vr');
  await renderer.xr.setSession(session);
};
```

### 視錐台カリングを無効にする

three.js は、左右の目の視野を合わせた 1 つの視錐台を使って、描画するオブジェクトを選別します（`WebXRManager` の `setProjectionFromUnion`）。ELF-MN1 では視聴者がパネルを斜め上から見下ろすため、この視錐台が実際の視野とずれ、パネルの手前にあるオブジェクトが描画されないことがあります。

小規模なシーンでは、すべてのオブジェクトでカリングを無効にしてください。

```js
scene.traverse(o => { o.frustumCulled = false; });
```

大規模なシーンでカリングが必要な場合は、左右の目のカメラ（`renderer.xr.getCamera().cameras`）それぞれの視錐台で判定してください。

## 立体表示の許可

MN1 Browser と MN1 Relay は、立体表示中に視聴者の目の位置を毎フレームページに送ります。そのため、サイトが初めて立体表示を開始するときにはユーザーに許可を求めます。MN1 Relay の場合は MN1 Relay のウィンドウが前面に表示されて許可を求め、http のページでは通信が暗号化されていないことも警告します。

- 許可されると、`requestSession()` の Promise がセッションで解決されます。
- 拒否されると `NotAllowedError` で reject されるので、ボタンを押せる状態に戻して案内を表示してください。
- ユーザーが「このサイトでは次回から確認しない」を選ぶと、同じオリジンでは以降の確認を省略します。
- MN1 Browser に同梱されているサンプルでは確認しません。
- MN1 Relay では、確認を省略しているサイトを、MN1 Relay のウィンドウの「確認せずに許可するサイト」から削除できます。

```js
try {
  const session = await navigator.xr.requestSession('immersive-vr');
  // ...
} catch (e) {
  if (e.name === 'NotAllowedError') message.textContent = '立体表示が許可されませんでした';
}
```

目の位置が送られるのは立体表示中だけで、それ以外のときにページが受け取るのはパネルの大きさと傾きだけです。

### 立体表示を開始できない場合

`requestSession()` が reject される主なケースは次のとおりです。

| 状況 | 例外の `name` |
|---|---|
| ユーザーが立体表示を許可しなかった | `NotAllowedError` |
| ELF-MN1 が接続されていない（`MN1.panel` が `null`） | `InvalidStateError` |
| すでに立体表示中である | `InvalidStateError` |
| `immersive-vr` 以外のモード、iframe 内のページ、対応していない必須機能 | `NotSupportedError` |

`MN1.via` が `'relay'` で MN1 Relay が起動していない場合、要求はブラウザ組み込みの WebXR に渡されます。そのため、VR ヘッドセットが接続されていなければブラウザが返す例外（Chrome では `NotSupportedError`）になり、WebXR に対応していないブラウザでは `InvalidStateError` になります。

サンプルでは、例外の種類と `MN1.panel` の値から原因を判断して、ユーザーに表示しています。

## 描画される画像の大きさ

立体表示中のキャンバスは、左右の目の画像を横に並べた大きさで、ブラウザの画面上部に重ねて表示されます。左半分が左目用、右半分が右目用の画像で、それぞれパネルと同じ縦横比です。

キャンバスの解像度は画面上の表示サイズと同じで、MN1 Relay の場合はブラウザのウィンドウサイズに応じて変わります。立体表示中にページがキャンバスの大きさを変更しても、`mn1xr.js` が元の大きさに戻します。

MN1 Browser と MN1 Relay はこのキャンバスを毎フレームキャプチャし、ELF-MN1 のパネルに表示します。キャンバスの最上部の数ピクセルは ELF-MN1 に表示されないため、重要な内容は描かないでください。アプリを遅延の測定用の設定で起動したときと、MN1 Relay がキャンバスを探している立体表示の開始直後には、この部分の左端に `mn1xr.js` が白黒の印を描きます。

MN1 Relay はブラウザのウィンドウをキャプチャするため、立体表示を開始すると、ページはウィンドウを特定するための短い文字列を一時的にタイトルの先頭に付け、キャンバスの位置を検出するためのパターンをキャンバスの上端に描きます。キャンバスが見つかるとタイトルは元に戻ります。立体表示中は、ブラウザのウィンドウを最小化したり、ほかのウィンドウで隠したりしないでください。

## ほかのブラウザで開かれた場合

`mn1xr.js` を読み込んだページを Windows PC の一般的なブラウザで開くと、`window.MN1` が定義され、`MN1.via` は `'relay'` になります。MN1 Relay が起動していない間は `MN1.available` が `false` なので、MN1 Relay の起動を促す案内を表示してください。サンプルでは、ボタンの表示を「MN1 Relay を起動してください」に切り替えています。

`mn1xr.js` を読み込んでいないページ、iframe 内、`file:` のページでは `window.MN1` が定義されません。この場合は ELF-MN1 向けの表示を開始せず、MN1 Browser か MN1 Relay で開くよう案内してください。これらのページでは `mn1xr.js` は何もせず、ブラウザ組み込みの WebXR をそのまま残します。

ページは `ws://127.0.0.1:48761` で MN1 Relay に接続します。インターネット上の https のサイトから PC 内のアドレスに接続することになるため、ブラウザによってはローカル ネットワークへのアクセスを許可するかどうかを確認されます。確認された場合は許可してください。

## VR ヘッドセットとの両立

`mn1xr.js` を読み込んでも、ブラウザ組み込みの WebXR は引き続き使えます。`navigator.xr.requestSession('immersive-vr')` は、MN1 Relay の起動中は ELF-MN1 に、起動していないときはブラウザ組み込みの WebXR（PC に接続した VR ヘッドセットなど）に渡されます。

ELF-MN1 と VR ヘッドセットの両方に対応する場合は、ボタンを分けて、ヘッドセットには `MN1.browserXR` でセッションを要求してください。次のように書くと、MN1 Browser、MN1 Relay と組み合わせたブラウザ、`mn1xr.js` を読み込んでいないページのいずれでも同じコードで動作します。

```js
// ヘッドセットに使う WebXR（mn1xr.js がなければ navigator.xr そのもの）
const headsetXR = window.MN1 ? MN1.browserXR : navigator.xr;

mn1Button.hidden = !window.MN1;
mn1Button.disabled = !(window.MN1 && MN1.available);
headsetButton.hidden = !(headsetXR && await headsetXR.isSessionSupported('immersive-vr'));

mn1Button.onclick = () => start(navigator.xr, false);   // ELF-MN1
headsetButton.onclick = () => start(headsetXR, true);   // VR ヘッドセット
```

`XRWebGLLayer` と WebGL の `makeXRCompatible()` は ELF-MN1 のセッションとブラウザ組み込みのセッションを区別して動作するため、ページはどちらのセッションでも同じように描画できます。three.js の `renderer.xr` も、ELF-MN1 では `XRWebGLLayer` を、ヘッドセットでは WebXR Layers API を自動的に選択します。

ELF-MN1 のワールドは実寸でパネルの中央が原点ですが、ヘッドセットの `local` 参照空間の原点はセッション開始時の頭の位置です。そのため、パネルの前後数 cm に収めた ELF-MN1 向けのシーンをそのままヘッドセットで表示すると、頭の位置に重なってしまいます。サンプルでは、ヘッドセットの場合だけシーンを 3 倍に拡大し、50 cm 前方、25 cm 下に配置しています。

なお、`MN1.panel` と `MN1.setWorld()` は ELF-MN1 のセッションにだけ関係し、ヘッドセットのセッションには影響しません。

## サイトを公開する

- `mn1xr.js` はページと同じサイトに置き、バージョンをそろえてください。
- サイトは https で公開してください。http のページでは、MN1 Browser はページを開く前に、MN1 Relay は立体表示を許可するときに警告を表示します。
- 証明書に問題があるページは、MN1 Browser では開けません。
- ほかのサイトの iframe 内では立体表示できません。
- ライブラリを CDN から読み込む場合は、バージョンを固定してください。

MN1 Browser には QR コードの読み取り機能があるため、サイトのアドレスを QR コードにして掲示しておけば、ユーザーはアドレスを入力せずにサイトを開けます。

## 制限事項

- 同時に立体表示できるのは、1 つのページの 1 つのセッションだけです。
- 立体表示の映像は、ブラウザの画面に描画されたものをキャプチャして表示するため、描画から ELF-MN1 に表示されるまでに遅延があります。動作確認環境では、Android 版が約 3 フレーム、Windows 版が約 4 フレーム、MN1 Relay と Chrome の組み合わせが約 6 フレームでした。
- フレームレートは、Android 端末や PC の性能とページの描画負荷によって決まります。動作確認環境では、Android 版が 50 fps 前後、Windows 版が 55〜58 fps（表示に使われるページの画像は毎秒 41〜43 枚）、MN1 Relay と Chrome の組み合わせが 50〜61 fps（表示に使われるページの画像は毎秒 40〜48 枚）でした（詳しくは [UnityApp/README.md](../UnityApp/README.md#動作確認環境) と [MN1 Relay の README](https://github.com/YamaguchiAHI/elf-mn1-relay#動作確認環境) を参照）。
- ページの音声は、ELF-MN1 ではなく Android 端末や PC から再生されます。
- MN1 Relay で立体表示できるのは Windows PC のブラウザだけで、動作は Google Chrome で確認しています。
- AYANEO Pocket DMG など一部の端末の GPU は、`mediump` の計算を 16 ビット精度で行います。シェーダーで法線などの小さなベクトルを正規化する場合は、`highp` を使ってください。
