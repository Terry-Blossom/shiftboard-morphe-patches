# シフトボード CSV エクスポート Morphe パッチ 仕様書

- リポジトリ: `Terry-Blossom/shiftboard-morphe-patches`
- 対象アプリ: シフトボード（`jp.co.recruit.shiftboard` / Recruit Co., Ltd.）
- 検証済み対象バージョン: **5.96.0**（versionCode `59600`、minSdk 28、targetSdk 35）
- 作成日: 2026-12-29

---

## 1. 背景と目的

シフトボードに保存されている「これまでのシフト」を CSV として書き出し、
Excel や Google スプレッドシートで集計・給与計算・確定申告などに使えるようにする。

Morphe（旧 ReVanced 系のパッチ適用基盤）のパッチとして、APK 本体を再配布せず
ユーザー端末上のアプリに機能を追加する。

## 2. スコープ

| 区分 | 内容 |
|---|---|
| In | 設定画面に CSV エクスポート行を追加。端末内 DB（`TS_SHIFT_DATA`）のシフトを CSV 出力。 |
| Out | ログイン・アカウント・API・通知・給与計算などの既存機能の変更。CSV のインポート。任意フォルダ選択（SAF）。 |
| 制約 | **既存ログインはそのまま使えること**（認証関連コード・画面・API には一切触れない）。APK 本体・秘密情報はリポジトリに含めない。 |

## 3. APK 取得状況

最新版の確認とダウンロード可否（2026-12-29 時点）:

| 取得元 | 結果 |
|---|---|
| Google Play | ページ閲覧可（最終更新 2026/11/30）。APK の直接ダウンロードは不可。Web ページからはバージョン名を取得できず。 |
| Uptodown | ページ閲覧可。最新は **5.99.0**（2026-12-17、**XAPK**）。ダウンロードボタンは **Cloudflare Turnstile** 認証のため取得不可（突破せず中断）。 |
| APKPure / APKPure Lite | Cloudflare「Security Verification / Just a moment...」で 403。 |
| APKCombo | Cloudflare 403。 |
| Aptoide | ページは Cloudflare 403。API は `APP-1 not found`。 |
| APKMirror | 検索結果 0 件（掲載なし）。 |
| Softonic | ボットチェックでブロック。 |
| apk.gold（ミラー） | 取得可。**5.96.0 の単体 APK** を取得（最新の掲載は 5.96.0）。 |

### 取得した APK

| 項目 | 値 |
|---|---|
| ファイル名 | `jp.co.recruit.shiftboard-5.96.0.apk` |
| サイズ | 42,373,951 bytes |
| SHA-256 | `B32A09C183C3DDCD35F9148B373A931483647E9900741188924D09E0CA352987` |
| パッケージ / バージョン | `jp.co.recruit.shiftboard` / versionName `5.96.0` / versionCode `59600` |
| 署名 | APK Signature Scheme v3 検証 OK。Signer: `CN=Recruit Holdings, OU=Recruit Jobs, O=Recruit Holdings, L=Chiyoda-ku, ST=Tokyo, C=JP` |
| 署名証明書 SHA-256 | `8a3ccf6956cea14c788a4878c5c6e335755fe912ab4397df59f2299dcc680262` |

> 最新の 5.99.0 は bot 対策ゲート（Turnstile / Cloudflare）により取得できなかったため、
> 取得できた最新版 5.96.0 で解析・実装・検証を行った。5.99.0 は未検証扱い。

## 4. アプリ解析結果

### 4.1 画面構成

- `SplashActivity` → ログイン（`BeforeLoginTopActivity` / `LoginByEmailActivity` 等）→ メインタブ
- メインタブ（`TabDto`）: シフト（`TabShift*`）/ 給与（`TabSalary*`）/ メッセージ（`TabMessage*`）/ お知らせ（`TabNotification*`）/ **設定（`TabSetting*`）**
- 設定タブ実体: `jp.co.recruit.shiftboard.activity.setting.PrivateSettingActivity`
  - レイアウト: `res/layout/activity_private_setting.xml`（`FrameLayout#activity_private_setting_main` → `ScrollView` → 縦 `LinearLayout`）
  - 行: アカウント / 通知 / グループ / カレンダー / シフト通知 / RID 連携 / チュートリアル / お問い合わせ / Google Play / **ライセンス (`activity_private_setting_license_layout`)** / ログアウト
  - 各設定値は SharedPreferences 等ではなく、リポジトリ/API 側で管理

### 4.2 データ保存（DB）

アプリは 3 系統の SQLite + ContentProvider を持つ（`ds.BaseContentProvider` 配下、いずれも非 export）。

| DB | version | 主なテーブル | 役割 |
|---|---|---|---|
| `transactions.db` | 14 | `TS_SHIFT_DATA`, `TS_SHIFT_DATA_TEMP`, `TS_PINNED_SHIFT_DATA` | シフト本体（ユーザーが登録したシフト・確定・希望など） |
| `shop.db` | 3 | `WorkPlace`, `ShiftPattern` | 勤務先・シフトパターン |
| `master.db` | 7 | assets の SQL から生成 | マスタ |

ContentProvider authority: `jp.co.recruit.shiftboard.ds.transaction` / `...ds.shop` / `...ds.master`。

`TS_SHIFT_DATA` の主な列（CREATE TABLE より）:

```
_id, CALENDAR_ID, SFT_ID, SFT_NAME, GROUP_ID, GROUP_NAME,
START_TIME, END_TIME, MEMO, SHOP_NAME, SFT_USER_ID,
CHANGE_REQ_ID, CHANGE_REQ_F, CHANGE_COMP_F, SRC_SFT_USER_ID, SRC_ACCOUNT_ID,
SRC_LAST_NAME, SRC_FIRST_NAME, COLUMN_SHFT_ADD_KIND,
SYNC_FLG, ENT_FLAG, UPDATE_TIME, SFT_BREAK_TIME, SFT_NIGHT_BREAK_TIME,
SFT_SALARY, SFT_HISTORY_NOT_OUTPUT, SFT_CREATE_DT_LONG, RECALC_F,
EDIT_BY_OUT_OF_RANGE, DAILY_SALARY, SALCTGRY, NIGHTSALARY,
NIGHTWORKSTART, NIGHTWORKEND, PAYDAY, COLUMN_PAYDAY_INDEX,
TRANSP, TRANSP_CALC_TYPE, PRESWORKTIME, ALLOWANCEKIND, ALLOWANCE,
SB_STORE_ID, SSP_STORE_ID, STATUS, INDIVIDUAL_SALARY,
START_TIME_AFTER_CHANGE, END_TIME_AFTER_CHANGE, CHANGE_NAME, CHANGE_NICK_NAME,
CHECKED_SHIFT_RECORD, LINK_CANCELLED_FLG, COPIED_FLAG, SB_DEL_FLG,
AIR_SHIFT_GROUP_NAME, EXPENSE_LIST, SHIFT_INSTRUCTION
```

- 日時は TEXT（`yyyy-MM-dd HH:mm:ss`、JST）。
- `START_TIME_AFTER_CHANGE` / `END_TIME_AFTER_CHANGE` がある場合は変更後の時刻として扱う（`CalendarDto` と同じ規則）。

### 4.3 STATUS コード

`p094l3.q` enum より:

| code | enum | 意味（画面表記に合わせた CSV ラベル） |
|---|---|---|
| 00 | NOTSET | （未設定・エクスポート対象外） |
| 01 | NORMAL | 通常 |
| 02 | ONESHOT | 単発 |
| 03 | CALENDAR | カレンダー |
| 04–06 | HOPE_BEFORE_* | 未提出（希望シフト・対象外） |
| 07–09 | HOPE_AFTER_* | 提出済み（希望シフト・対象外） |
| 10 | CONFIRMED | 確定 |
| 11 | TIME_CHANGE | 時間変更の申請中 |
| 12 | STAFF_CHANGE | 交代の申請中 |
| 13 | ABSENCE | 欠勤の申請中 |
| 14 | TIME_CHANGE_REQUEST | 時間変更依頼 |
| 15 | WORK_REQUEST | 出勤依頼 |
| 16 | UNLINK | 連携解除 |
| 17 | CONFIRMED_DAY_OFF | 確定休日 |

### 4.4 API

- ベース URL: `https://shiftboard.jp/`（`R.string.defines_sft_api_url`）
- 例: `ApiUtil.getUrl(context, "/api/sft/group/salary/detail/")` のような `/api/sft/...` パスへ `ApiTask`（OkHttp, POST）で通信。
- 認証・同期まわりは今回のパッチでは一切変更しない（既存ログイン維持）。

## 5. 機能仕様（CSV エクスポート）

### 5.1 エントリポイント

- 設定画面（`PrivateSettingActivity`）の **「ライセンス」行の直下** に
  「**シフト履歴をCSVエクスポート**」行を追加する。
- 行のスタイルは「ライセンス」行の TextView から文字サイズ・文字色・フォントを複製し、
  押下時はテーマの `selectableItemBackground` を適用。
- タップするとバックグラウンドスレッドで CSV を生成・保存し、Toast で結果を表示する。

### 5.2 データソースと抽出条件

- `content://jp.co.recruit.shiftboard.ds.transaction/TS_SHIFT_DATA` を `ContentResolver.query` で読み取る。
- 並び順: `START_TIME ASC, _id ASC`
- 除外条件:
  - `SB_DEL_FLG = '1'`（削除済み）
  - `STATUS` が `00`（NOTSET）、`04`〜`09`（希望シフト）
- 時刻は `START_TIME_AFTER_CHANGE` → 空でなければ優先（`END_TIME_AFTER_CHANGE` も同様）。

### 5.3 CSV 仕様

- ヘッダー行あり、改行 CRLF、**UTF-8（BOM 付き）**（Excel でそのまま開けるように）
- ファイル名: `shiftboard_shifts_yyyyMMdd_HHmmss.csv`
- 保存先:
  - Android 10 (API 29) 以上: MediaStore Downloads → `Downloads/ShiftBoard/`
  - Android 9 (API 28): 外部ストレージ書き込み権限があれば `Downloads/ShiftBoard/`、なければアプリ専用領域 `getExternalFilesDir(DIRECTORY_DOWNLOADS)/ShiftBoard/`
- 追加権限は不要（MediaStore Downloads は権限不要）。

| # | 列名 | 元データ | 備考 |
|---|---|---|---|
| 1 | 日付 | 開始日時 | `yyyy-MM-dd` |
| 2 | 開始 | 開始時刻 | `HH:mm` |
| 3 | 終了 | 終了時刻 | `HH:mm` |
| 4 | 休憩(分) | `SFT_BREAK_TIME` | |
| 5 | 深夜休憩(分) | `SFT_NIGHT_BREAK_TIME` | |
| 6 | 職場 | `SHOP_NAME` | |
| 7 | グループ | `GROUP_NAME` | |
| 8 | シフト名 | `SFT_NAME` | |
| 9 | ステータス | `STATUS` | 4.3 のラベルに変換 |
| 10 | 日給 | `DAILY_SALARY` | |
| 11 | 深夜手当 | `NIGHTSALARY` | |
| 12 | 交通費 | `TRANSP` | |
| 13 | 手当 | `ALLOWANCE` | |
| 14 | メモ | `MEMO` | |

- 値に `,` `"` 改行が含まれる場合は RFC 4180 に従い `"` で囲み、`"` は `""` にエスケープ。

### 5.4 メッセージ

- 実行中: `シフト履歴をCSVに書き出しています…`
- 成功: `CSVを保存しました: Downloads/ShiftBoard/<ファイル名>`
- 失敗: `CSVエクスポートに失敗しました: <理由>`
- レイアウト取得に失敗した場合（他バージョン）は行を追加せず、アプリを落とさない。

## 6. 実装

### 6.1 構成

```
patches/src/main/kotlin/app/terryblossom/shiftboard/patches/
  shared/Constants.kt        … Compatibility 定義（jp.co.recruit.shiftboard / 5.96.0 + 未検証 any）
  csvexport/Fingerprints.kt  … PrivateSettingOnCreateFingerprint
  csvexport/CsvExportPatch.kt… パッチ本体
extensions/extension/src/main/java/app/terryblossom/shiftboard/extension/
  ShiftboardCsvExportPatch.java … 実行時コード（設定行の追加・CSV 出力）
```

### 6.2 パッチの内容（Fingerprint と注入コード）

- Fingerprint: `PrivateSettingActivity.onCreate(Landroid/os/Bundle;)V`（protected, V）で、
  フィルタとして `BaseTabFragmentActivity->setContentView(I)V` の呼び出しに一致。
- `setContentView` 呼び出しの**直後**に 1 命令を注入:

```smali
invoke-static {p0}, Lapp/terryblossom/shiftboard/extension/ShiftboardCsvExportPatch;->install(Landroid/app/Activity;)V
```

- 既存の命令・メソッド・リソース・マニフェスト・権限は変更しない。
- 拡張（`.mpe`）は Morphe パッチャが APK の dex にマージする。
- 互換性: `Compatibility(name="シフトボード", packageName="jp.co.recruit.shiftboard", apkFileType=APK, targets=[5.96.0(検証済), null(experimental)])`

### 6.3 既存ログイン維持の考え方

- ログイン・アカウント・API・SharedPreferences・認証トークンには一切手を入れず、
  設定画面の `onCreate` に 1 行の UI 追加呼び出しを注入するだけ。
- したがってログイン状態・既存機能への影響はない。

## 7. 検証結果

| 検証 | 結果 |
|---|---|
| `./gradlew buildAndroid`（JDK 21 / Gradle 9.9.4 / Android SDK 有） | **成功**（`patches/build/libs/patches-1.0.0.mpp` 生成、`checkAndroidApi` も通過） |
| Morphe Desktop 2.9.0 CLI で 5.96.0 APK に適用 | **成功**: `Applied: CSV export of shift history` → `shiftboard-5.96.0-patched.apk` 生成 |
| パッチ後 APK の検証 | `PrivateSettingActivity.onCreate` に `invoke-static {p0}, ...ShiftboardCsvExportPatch;->install(Landroid/app/Activity;)V` が `setContentView` 直後に挿入されていること、`app.terryblossom.shiftboard.extension.ShiftboardCsvExportPatch` クラスが dex に存在することを確認 |
| 実機 / エミュレータでの UI 動作確認 | **未実施**（共有エミュレータが他タスク使用中のため。要確認） |

## 8. 既知の制約・TODO

- **5.99.0（Uptodown 最新）は未取得・未検証**。Uptodown のダウンロードは Cloudflare Turnstile で止まる。
  → 5.99.0 の APK を入手できたら `./gradlew buildAndroid` → Morphe CLI で適用し、
  Fingerprint が一致するか・設定行が表示されるかを確認する。
- 実機での UI スモークテスト（設定行表示 → タップ → CSV 保存 → 中身確認）が未実施。
- CSV は「全期間・確定系ステータス」を対象。期間指定や希望シフトの出力は対象外（必要なら拡張）。
- 保存先は `Downloads/ShiftBoard/` 固定（SAF による任意フォルダ選択は未対応）。
- APK は apk.gold ミラー由来（署名検証で Recruit Holdings の正規署名であることは確認済み）。

## 9. 再現手順

```powershell
# 1) ビルド
$env:JAVA_HOME = "<JDK 21>"
$env:ANDROID_HOME = "<Android SDK>"
./gradlew buildAndroid

# 2) パッチ適用（Morphe Desktop CLI）
java -jar morphe-desktop-2.9.0-all.jar patch `
  -p patches/build/libs/patches-1.0.0.mpp `
  -o shiftboard-5.96.0-patched.apk `
  jp.co.recruit.shiftboard-5.96.0.apk
```

## 10. 参考

- Morphe Patcher docs: https://github.com/MorpheApp/morphe-patcher/tree/main/docs
- Morphe patches template: https://github.com/MorpheApp/morphe-patches-template
- Morphe Desktop: https://github.com/MorpheApp/morphe-desktop
- アプリ公式: https://shiftboard.jp/
