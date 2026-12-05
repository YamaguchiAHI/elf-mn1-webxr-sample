# ELF-MN1 向けのサイトを作る

MN1 Browser で開いたページは、標準の WebXR API（`navigator.xr`）で ELF-MN1 に立体表示できます。この文書では、ELF-MN1 向けのサイトを作るときに知っておく必要があることを説明します。

- [最小の構成](#最小の構成)
- [座標系](#座標系)
- [window.MN1](#windowmn1)
- [WebXR の対応範囲](#webxr-の対応範囲)
- [three.js で作る](#threejs-で作る)
- [立体表示の許可](#立体表示の許可)
- [描画される画像の大きさ](#描画される画像の大きさ)
- [ほかのブラウザで開かれたとき](#ほかのブラウザで開かれたとき)
- [サイトを公開する](#サイトを公開する)
- [制限事項](#制限事項)

## 最小の構成

ELF-MN1 向けのサイトは通常の WebXR のページと同じ手順で立体表示を始めます。

```js
if (window.MN1 && navigator.xr && await navigator.xr.isSessionSupported('immersive-vr')) {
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

立体表示はボタンを押すなどのユーザーの操作から始めてください。立体表示中は、ページの上に描画用のキャンバスと「ELF-MN1 の立体表示を終わる」ボタンが重なります。このボタンを押すか、Android の戻る操作か Windows の Esc キーを使うか、ページを移動すると立体表示が終わり、セッションの `end` イベントが発生します。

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

物はパネルの前にも奥にも置けますが、パネルから大きく離れた物は見えにくくなるため、パネルの前後数 cm に収めると見やすくなります。

目の位置は ELF-MN1 のカメラで見る人の顔を追跡して求めます。`frame.getViewerPose()` が返す左右の `view` は、目の位置とパネルの角の位置から求めた非対称な投影行列を持っているので、ページは通常の WebXR と同じようにこの行列で描画するだけで立体表示になります。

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

`MN1.setWorld()` が変えるのは倍率と位置だけで、向きは変えません。パネルは常にワールドの中で奥に傾いて置かれます。

## window.MN1

MN1 Browser で開いたトップレベルのページには `window.MN1` が定義されます。ほかのブラウザや iframe の中では定義されないため、ELF-MN1 向けの表示に切り替える判定に使えます。

| プロパティ | 内容 |
|---|---|
| `MN1.version` | API のバージョン（現在は `1`）。 |
| `MN1.panel` | `{ width, height, tilt }`。パネルの幅と高さ（m）、傾き（度）。ELF-MN1 の接続前は `null` です。 |
| `MN1.inSession` | 立体表示中なら `true`。 |
| `MN1.setWorld(options)` | ワールドの表示倍率と位置を指定します（[ワールドの大きさを変える](#ワールドの大きさを変える)）。 |

`MN1.panel` には ELF-MN1 の接続後に値が入るので、接続を待つときは一定の間隔で確認してください。

```js
setInterval(() => {
  const p = MN1.panel;
  if (p) status.textContent = `${(p.width * 100).toFixed(1)} × ${(p.height * 100).toFixed(1)} cm`;
}, 500);
```

## WebXR の対応範囲

MN1 Browser は WebXR Device API のうち、立体表示に必要な部分を提供します。

| 機能 | 対応 |
|---|---|
| セッションの種類 | `immersive-vr` のみ |
| 参照空間 | `viewer`、`local`、`local-floor`、`bounded-floor`、`unbounded`（すべて同じワールドを表します） |
| レイヤー | `XRWebGLLayer`（WebGL 1 / WebGL 2） |
| WebXR Layers API | なし（`XRWebGLBinding` と `XRProjectionLayer` は `undefined` です） |
| 入力（コントローラー、ハンド） | なし（`inputSources` は空です） |
| `requiredFeatures` | 上記の参照空間のみ。ほかの機能を必須にすると、セッションは開始されません。 |

`requiredFeatures` には参照空間以外を指定しないでください。ほかの機能を使う場合は `optionalFeatures` に指定し、使えない場合の処理を用意してください。

立体表示中の操作はページの通常のタッチ操作やクリックではなく、ブラウザの画面に重なった終了ボタンだけです。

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

three.js は左右の目の視野をまとめた 1 つの視錐台で、表示する物を選別します（`WebXRManager` の `setProjectionFromUnion`）。ELF-MN1 では見る人の目がパネルの上方からパネルを斜めに見下ろすため、この視錐台が実際の視野からずれ、パネルの前にある物が表示されないことがあります。

小さなシーンではすべての物のカリングを無効にしてください。

```js
scene.traverse(o => { o.frustumCulled = false; });
```

大きなシーンでカリングが必要な場合は、左右の目のカメラ（`renderer.xr.getCamera().cameras`）それぞれの視錐台で判定してください。

## 立体表示の許可

立体表示中、MN1 Browser はページに見る人の目の位置を毎フレーム送るため、サイトが初めて立体表示を始めるときにユーザーに許可を求めます。

- 許可されると、`requestSession()` の Promise がセッションで解決されます。
- 拒否されると `NotAllowedError` で拒否されるので、ボタンを押せる状態に戻し、案内を表示してください。
- ユーザーが「このサイトでは次回から確認しない」を選ぶと、同じオリジンでは次回から確認しません。
- MN1 Browser に同梱されているサンプルのページは、確認しません。

```js
try {
  const session = await navigator.xr.requestSession('immersive-vr');
  // ...
} catch (e) {
  if (e.name === 'NotAllowedError') message.textContent = '立体表示が許可されませんでした';
}
```

目の位置が送られるのは立体表示中だけで、立体表示していないときにページが受け取るのはパネルの大きさと傾きだけです。

### 立体表示を始められないとき

`requestSession()` が拒否される主な場合は次のとおりです。

| 状況 | 例外の `name` |
|---|---|
| ユーザーが立体表示を許可しなかった | `NotAllowedError` |
| ELF-MN1 が接続されていない（`MN1.panel` が `null`） | `InvalidStateError` |
| すでに立体表示している | `InvalidStateError` |
| `immersive-vr` 以外のモード、iframe の中のページ、対応していない必須機能 | `NotSupportedError` |

サンプルでは例外の種類と `MN1.panel` を見て、ユーザーに理由を表示しています。

## 描画される画像の大きさ

立体表示中、ページのキャンバスは左右の目の画像を並べた大きさでブラウザの画面の上部に重ねられます。左半分が左目、右半分が右目の画像で、それぞれパネルと同じ縦横比です。キャンバスの解像度は画面に表示される大きさと同じです。ページがキャンバスの大きさを変えても、立体表示中は MN1 Browser が元の大きさに戻します。

MN1 Browser はこのキャンバスを毎フレーム取り込み、ELF-MN1 のパネルに貼り付けます。キャンバスの一番上の数ピクセルには遅延の測定に使う印が描き込まれ、この部分は ELF-MN1 に表示されないため、大切な物を描かないでください。

## ほかのブラウザで開かれたとき

`window.MN1` がないときは ELF-MN1 向けの表示を始めず、MN1 Browser で開くよう案内してください。サンプルでは、ボタンの表示を「MN1 Browser アプリで開いてください」に変えています。

通常のブラウザでは、WebXR に対応した VR ヘッドセットなどで `immersive-vr` が使える場合があります。ELF-MN1 向けのワールド（実寸、パネルの中央が原点）はヘッドセットでは意味が異なるため、`window.MN1` で判定することをお勧めします。

## サイトを公開する

- MN1 Browser は http のページを開く前に警告を表示するため、サイトは https で公開してください。
- 証明書に問題があるページは開けません。
- ほかのサイトの iframe の中では、立体表示できません。
- ライブラリを CDN から読み込む場合は、バージョンを固定してください。

MN1 Browser には QR コードの読み取り機能があるので、サイトのアドレスを QR コードにして掲示すれば、ユーザーはアドレスを入力せずに開けます。

## 制限事項

- 立体表示できるのは、同時に 1 つのページの、1 つのセッションだけです。
- 立体表示の画像はブラウザの画面に描画したものを取り込んで表示するため、画面に描画してから ELF-MN1 に表示されるまでに遅延があり、動作を確認した環境では Android 版が約 3 フレーム、Windows 版が約 2 フレームでした。
- 表示のフレームレートは Android 端末や PC の性能とページの描画の重さで決まり、動作を確認した Android 端末では毎秒 50 フレーム前後でした。
- ページの音声は Android 端末や PC から再生されます。
- AYANEO Pocket DMG など、端末の GPU によっては `mediump` の計算を 16 ビットの精度で行うため、シェーダーで法線などの小さなベクトルを正規化するときは `highp` を使ってください。
