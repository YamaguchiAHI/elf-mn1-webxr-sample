# ELF-MN1 向けのサイトを作る

標準の WebXR API（`navigator.xr`）で Web ページを ELF-MN1 に立体表示できます。対象は MN1 Browser で開いたページと、MN1 Relay を起動した Windows PC の Chrome などで開いたページです。この文書では ELF-MN1 向けのサイトを作るときに知っておく必要があることを説明します。

- [最小の構成](#最小の構成)
- [座標系](#座標系)
- [window.MN1](#windowmn1)
- [WebXR の対応範囲](#webxr-の対応範囲)
- [three.js で作る](#threejs-で作る)
- [立体表示の許可](#立体表示の許可)
- [描画される画像の大きさ](#描画される画像の大きさ)
- [ほかのブラウザで開かれたとき](#ほかのブラウザで開かれたとき)
- [VR ヘッドセットと共存させる](#vr-ヘッドセットと共存させる)
- [サイトを公開する](#サイトを公開する)
- [制限事項](#制限事項)

## 最小の構成

ELF-MN1 向けのサイトは通常の WebXR のページと同じ手順で立体表示を始めます。普通のブラウザと MN1 Relay の組み合わせでも立体表示できるように、ページの最初で `mn1xr.js`（[WebSamples/mn1xr.js](../WebSamples/mn1xr.js)）を読み込みます。MN1 Browser で開いたときはアプリが同じスクリプトを先に読み込むため、サイトの `mn1xr.js` は何もしません。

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

完全な例は [WebSamples/cube](../WebSamples/cube/index.html)（WebGL2 だけで書いた例）と [WebSamples/three](../WebSamples/three/index.html)（three.js の例）にあります。

立体表示はボタンを押すなどのユーザーの操作から始めてください。立体表示中は、ページの上に描画用のキャンバスと「ELF-MN1 の立体表示を終わる」ボタンが重なります。

立体表示は次の操作で終わり、セッションの `end` イベントが発生します。

- 「ELF-MN1 の立体表示を終わる」ボタンを押す
- Android の戻る操作、または Windows の Esc キー
- ページを移動する
- MN1 Relay の場合は、ブラウザのタブを切り替えるか、MN1 Relay のウィンドウの「立体表示を終わる」を押す

## 座標系

ワールドの座標は実寸で、原点はパネルの中央、1 単位が 1 m です。y 軸が上、z 軸が見る人の方向（右手系）で、パネルは机に置いたときの角度で奥に傾いています。

![座標系](images/fig_coordinates.svg)

| 項目 | 値 |
|---|---|
| 原点 | パネルの中央 |
| 単位 | 1 単位 = 1 m |
| 軸 | x が右、y が上、z が見る人の方向 |
| パネルの大きさ | 約 6.8 × 13.6 cm（`MN1.panel` で取得できます） |
| パネルの傾き | 約 25°（`MN1.panel.tilt` で取得できます） |

物はパネルの手前にも奥にも置けます。パネルから大きく離れた物は見えにくくなるため、パネルの前後数 cm に収めると見やすくなります。

目の位置は ELF-MN1 のカメラで見る人の顔を追跡して求めます。`frame.getViewerPose()` が返す左右の `view` は、目の位置とパネルの角の位置から求めた非対称な投影行列を持っています。そのため、ページは通常の WebXR と同じようにこの行列で描画するだけで、立体表示になります。

### ワールドの大きさを変える

実寸より大きいワールドを表示するときは、`MN1.setWorld()` で表示の倍率を指定します。

```js
// パネルの幅に、ワールドの 2 単位が並ぶように表示する。パネルの中央をワールドの (0, 1, 0) に置く
MN1.setWorld({ unitsAcross: 2, centre: [0, 1, 0] });
```

| 引数 | 意味 |
|---|---|
| `unitsAcross` | パネルの幅に並ぶワールドの単位数。`0` で実寸に戻ります。 |
| `centre` | パネルの中央に置くワールドの座標 `[x, y, z]`。 |

`MN1.setWorld()` が変えるのは倍率と位置だけで、向きは変えません。パネルは常に、ワールドの中で奥に傾いて置かれます。

## window.MN1

次のページには `window.MN1` が定義されます。

- MN1 Browser で開いたトップレベルのページ
- `mn1xr.js` を読み込み、普通のブラウザで開いた https または http のトップレベルのページ

`mn1xr.js` を読み込まないページや iframe の中では定義されないため、ELF-MN1 向けの表示に切り替えるかどうかの判定に使えます。

| プロパティ | 内容 |
|---|---|
| `MN1.version` | API のバージョン（現在は `1`）。 |
| `MN1.via` | MN1 Browser で開いたときは `'app'`、普通のブラウザで MN1 Relay を使うときは `'relay'`。 |
| `MN1.panel` | `{ width, height, tilt }`。パネルの幅と高さ（m）、傾き（度）。ELF-MN1 の接続前と、MN1 Relay が起動していないあいだは `null` です。 |
| `MN1.inSession` | 立体表示中なら `true`。 |
| `MN1.available` | ELF-MN1 に立体表示を要求できる状態なら `true`。MN1 Browser では常に `true` で、MN1 Relay の場合は MN1 Relay が起動しているあいだだけ `true` です。 |
| `MN1.browserXR` | ブラウザ本来の `navigator.xr`。MN1 Browser と、WebXR のないブラウザでは `null` です（[VR ヘッドセットと共存させる](#vr-ヘッドセットと共存させる)）。 |
| `MN1.setWorld(options)` | ワールドの表示倍率と位置を指定します（[ワールドの大きさを変える](#ワールドの大きさを変える)）。 |

`MN1.panel` には ELF-MN1 の接続後に値が入ります。接続を待つときは、一定の間隔で確認してください。

```js
setInterval(() => {
  const p = MN1.panel;
  if (p) status.textContent = `${(p.width * 100).toFixed(1)} × ${(p.height * 100).toFixed(1)} cm`;
}, 500);
```

`MN1.via` が `'relay'` のときは、`window.MN1` があっても、MN1 Relay が起動していなければ立体表示できません。このとき `MN1.available` は `false` です。

ページは読み込まれたときから MN1 Relay への接続を試み、つながらなければ数秒ごとに試し直します。そのため、MN1 Relay があとから起動しても自動でつながります。つながったときと切れたときには `navigator.xr` の `devicechange` イベントが発生するので、ボタンの状態を更新してください。

```js
const check = () => { button.disabled = !MN1.available; };
check();
navigator.xr.addEventListener('devicechange', check);
```

## WebXR の対応範囲

MN1 Browser と `mn1xr.js` は WebXR Device API のうち、立体表示に必要な部分を提供します。

| 機能 | 対応 |
|---|---|
| セッションの種類 | `immersive-vr` のみ |
| 参照空間 | `viewer`、`local`、`local-floor`、`bounded-floor`、`unbounded`（すべて同じワールドを表します） |
| レイヤー | `XRWebGLLayer`（WebGL 1 / WebGL 2） |
| WebXR Layers API | なし |
| 入力（コントローラー、ハンド） | なし（`inputSources` は空です） |
| `requiredFeatures` | 上記の参照空間のみ。ほかの機能を必須にすると、セッションは開始されません。 |

MN1 Browser では、`XRWebGLBinding` と `XRProjectionLayer` は `undefined` です。MN1 Relay の場合はブラウザ本来のものが残りますが、ELF-MN1 のセッションでは使えず、その `renderState` には `layers` がありません。

`requiredFeatures` には参照空間以外を指定しないでください。ほかの機能を使う場合は `optionalFeatures` に指定し、使えない場合の処理を用意してください。

立体表示中は、ページのタッチ操作やクリックは使えません。操作できるのは、ブラウザの画面に重なった終了ボタンだけです。

## three.js で作る

three.js の `renderer.xr` はそのまま使えます（r170 で確認しています）。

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

three.js は左右の目の視野をまとめた 1 つの視錐台で、表示する物を選別します（`WebXRManager` の `setProjectionFromUnion`）。ELF-MN1 では、見る人の目がパネルの上方からパネルを斜めに見下ろします。そのため、この視錐台が実際の視野からずれ、パネルの手前にある物が表示されないことがあります。

小さなシーンではすべての物のカリングを無効にしてください。

```js
scene.traverse(o => { o.frustumCulled = false; });
```

大きなシーンでカリングが必要な場合は、左右の目のカメラ（`renderer.xr.getCamera().cameras`）それぞれの視錐台で判定してください。

## 立体表示の許可

立体表示中、MN1 Browser と MN1 Relay は、見る人の目の位置をページに毎フレーム送ります。そのため、サイトが初めて立体表示を始めるときは、ユーザーに許可を求めます。MN1 Relay では、MN1 Relay のウィンドウが前に出て許可を求めます。http のページでは、通信が暗号化されていないことの警告も表示します。

- 許可されると、`requestSession()` の Promise がセッションで解決されます。
- 拒否されると、`NotAllowedError` で拒否されます。ボタンを押せる状態に戻し、案内を表示してください。
- ユーザーが「このサイトでは次回から確認しない」を選ぶと、同じオリジンでは次回から確認しません。
- MN1 Browser に同梱されているサンプルのページでは、確認しません。
- MN1 Relay では確認しないことにしたサイトを、MN1 Relay のウィンドウの「確認せずに許可するサイト」から削除できます。

```js
try {
  const session = await navigator.xr.requestSession('immersive-vr');
  // ...
} catch (e) {
  if (e.name === 'NotAllowedError') message.textContent = '立体表示が許可されませんでした';
}
```

目の位置が送られるのは、立体表示中だけです。立体表示していないときにページが受け取るのは、パネルの大きさと傾きだけです。

### 立体表示を始められないとき

`requestSession()` が拒否される主な場合は、次のとおりです。

| 状況 | 例外の `name` |
|---|---|
| ユーザーが立体表示を許可しなかった | `NotAllowedError` |
| ELF-MN1 が接続されていない（`MN1.panel` が `null`） | `InvalidStateError` |
| すでに立体表示している | `InvalidStateError` |
| `immersive-vr` 以外のモード、iframe の中のページ、対応していない必須機能 | `NotSupportedError` |

`MN1.via` が `'relay'` で MN1 Relay が起動していないときは、要求はブラウザ本来の WebXR に渡されます。そのため、VR ヘッドセットがなければ、ブラウザが返す例外（Chrome では `NotSupportedError`）で拒否されます。WebXR のないブラウザでは `InvalidStateError` です。

サンプルでは例外の種類と `MN1.panel` を見て、ユーザーに理由を表示しています。

## 描画される画像の大きさ

立体表示中、ページのキャンバスは左右の目の画像を並べた大きさでブラウザの画面の上部に重ねられます。左半分が左目、右半分が右目の画像で、それぞれパネルと同じ縦横比です。

キャンバスの解像度は画面に表示される大きさと同じです。MN1 Relay ではブラウザのウィンドウの大きさに合わせて変わります。ページがキャンバスの大きさを変えても、立体表示中は `mn1xr.js` が元の大きさに戻します。

MN1 Browser と MN1 Relay は、このキャンバスを毎フレーム取り込み、ELF-MN1 のパネルに貼り付けます。キャンバスの一番上の数ピクセルには、遅延の測定に使う印が描き込まれます。この部分は ELF-MN1 に表示されないため、大切な物を描かないでください。

MN1 Relay はブラウザのウィンドウの画像を取り込みます。そのため、立体表示を始めると、ページは次の 2 つを一時的に行います。

- ウィンドウを見つけるため、MN1 Relay から受け取った短い文字列を、ページのタイトルの先頭に付ける
- ウィンドウの中のキャンバスの位置を見つけるため、キャンバスの上の数行に決まった模様を描く

キャンバスが見つかると、タイトルは元に戻ります。立体表示のあいだはブラウザのウィンドウを最小化したり、ほかのウィンドウで覆ったりしないでください。

## ほかのブラウザで開かれたとき

`mn1xr.js` を読み込んだページを Windows PC の普通のブラウザで開くと、`window.MN1` が定義され、`MN1.via` が `'relay'` になります。MN1 Relay が起動していないあいだは `MN1.available` が `false` になるため、MN1 Relay を起動するよう案内してください。サンプルではボタンの表示を「MN1 Relay を起動してください」に変えています。

`window.MN1` がないときは、ELF-MN1 向けの表示を始めず、MN1 Browser か MN1 Relay で開くよう案内してください。`mn1xr.js` を読み込んでいないページ、iframe の中、`file:` のページがこれに当たります。これらのページでは、`mn1xr.js` は何もせず、ブラウザ本来の WebXR をそのまま残します。

ページは MN1 Relay に `ws://127.0.0.1:48761` で接続します。公開されている https のサイトから PC の中のアドレスに接続するため、ブラウザによっては、ローカル ネットワークへのアクセスを許可するか確認される場合があります。確認されたときは許可してください。

## VR ヘッドセットと共存させる

`mn1xr.js` を読み込んでも、ブラウザ本来の WebXR は使えます。`navigator.xr.requestSession('immersive-vr')` は、MN1 Relay が起動しているあいだは ELF-MN1 に、起動していないときはブラウザ本来の WebXR（PC に接続した VR ヘッドセットなど）に渡されます。

ELF-MN1 とヘッドセットの両方に対応するときは、ボタンを分け、ヘッドセットには `MN1.browserXR` でセッションを要求してください。次のように書くと、MN1 Browser、MN1 Relay と組み合わせたブラウザ、`mn1xr.js` を読み込まないページのどれでも、同じコードで動きます。

```js
// ヘッドセットに使う WebXR（mn1xr.js がなければ navigator.xr そのもの）
const headsetXR = window.MN1 ? MN1.browserXR : navigator.xr;

mn1Button.hidden = !window.MN1;
mn1Button.disabled = !(window.MN1 && MN1.available);
headsetButton.hidden = !(headsetXR && await headsetXR.isSessionSupported('immersive-vr'));

mn1Button.onclick = () => start(navigator.xr, false);   // ELF-MN1
headsetButton.onclick = () => start(headsetXR, true);   // VR ヘッドセット
```

`XRWebGLLayer` と WebGL の `makeXRCompatible()` は、ELF-MN1 のセッションとブラウザ本来のセッションを見分けて動きます。そのため、ページはどちらのセッションでも同じように描画できます。three.js の `renderer.xr` も、ELF-MN1 では `XRWebGLLayer` を、ヘッドセットでは WebXR Layers API を自動で選びます。

ELF-MN1 のワールドは実寸で、原点はパネルの中央です。一方、ヘッドセットの `local` 参照空間の原点は、セッションを始めたときの頭の位置です。そのため、パネルの前後数 cm に収まる ELF-MN1 向けの場面は、ヘッドセットではそのままだと頭の位置に重なってしまいます。サンプルでは、ヘッドセットのときだけ場面を 3 倍に拡大し、50 cm 前、25 cm 下に置いています。

`MN1.panel` と `MN1.setWorld()` は ELF-MN1 のセッションだけに関係します。ヘッドセットのセッションには影響しません。

## サイトを公開する

- `mn1xr.js` はページと同じサイトに置き、バージョンを合わせてください。
- サイトは https で公開してください。MN1 Browser は http のページを開く前に警告を表示し、MN1 Relay は http のページの立体表示を許可するときに警告を表示します。
- 証明書に問題があるページは、MN1 Browser では開けません。
- ほかのサイトの iframe の中では立体表示できません。
- ライブラリを CDN から読み込む場合は、バージョンを固定してください。

MN1 Browser には QR コードの読み取り機能があります。サイトのアドレスを QR コードにして掲示しておけば、ユーザーはアドレスを入力せずに開けます。

## 制限事項

- 立体表示できるのは、同時に 1 つのページの、1 つのセッションだけです。
- 立体表示の画像はブラウザの画面に描画したものを取り込んで表示します。そのため、画面に描画してから ELF-MN1 に表示されるまでに遅延があります。動作を確認した環境では、Android 版が約 3 フレーム、Windows 版が約 5 フレーム、MN1 Relay と Chrome の組み合わせが 5〜7 フレームでした。
- 表示のフレームレートは Android 端末や PC の性能とページの描画の重さで決まります。動作を確認した Android 端末では、毎秒 50 フレーム前後でした。動作を確認した Windows PC では、ブラウザの画像の取り込みが毎秒 30〜40 枚でした（詳しくは [UnityApp/README.md](../UnityApp/README.md#動作を確認した環境) で説明しています）。
- ページの音声は Android 端末や PC から再生されます。
- MN1 Relay で立体表示できるのは Windows PC のブラウザだけで、動作は Google Chrome で確認しています。
- AYANEO Pocket DMG など、端末の GPU によっては `mediump` の計算を 16 ビットの精度で行います。シェーダーで法線などの小さなベクトルを正規化するときは、`highp` を使ってください。
