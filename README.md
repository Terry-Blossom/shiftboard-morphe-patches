# 🧩 ShiftBoard CSV Export Patches (Terry-Blossom)

Morphe patches for the ShiftBoard app (`jp.co.recruit.shiftboard`).

## ❓ About

Adds a **「シフト履歴をCSVエクスポート」** row to the ShiftBoard Settings screen.
Tapping the row exports all locally stored shifts (`transactions.db` / `TS_SHIFT_DATA`)
to `Downloads/ShiftBoard/shiftboard_shifts_yyyyMMdd_HHmmss.csv` (UTF-8 with BOM).

- Existing login, account and API code is **not** modified.
- No new permissions are added.
- Verified target: ShiftBoard **5.96.0** (versionCode 59600). Newer versions are
  declared as experimental.
- Patch and CSV specification: [docs/spec.md](docs/spec.md)

### How to use these patches

Click the button below, or manually add this repo url to Morphe Manager: https://github.com/Terry-Blossom/shiftboard-morphe-patches

<a href="https://morphe.software/add-source?github=Terry-Blossom/shiftboard-morphe-patches">
  <img src=".github/assets/add-to-morphe.svg" alt="Add to Morphe" height="48">
</a>

## 🩹 Patches list

<!-- PATCHES_START -->

<!-- Do not modify this section by hand. The patch list is generated when release.yml creates a new release.
     
     This section shows one row for each app. The details of each patch are in PATCHES.md,
     which is generated at the same time.

     If you wish to manually keep this list updated then remove the PATCHES_START and PATCHES_END 
     comment blocks entirely. -->

| Patch | Target | Description |
|---|---|---|
| CSV export of shift history | シフトボード (`jp.co.recruit.shiftboard`) 5.96.0 | Adds a 「シフト履歴をCSVエクスポート」 row to Settings. Writes all stored shifts to `Downloads/ShiftBoard/*.csv`. |

&nbsp;

<!-- PATCHES_END -->

### 🛠️ Building locally

- Run `./gradlew buildAndroid` (JDK 21 and Android SDK required)
- The built patches `.mpp` file is found in `patches/build/libs/patches-*.mpp`
- Patch the mpp file using [Morphe-Desktop](https://github.com/MorpheApp/morphe-desktop)
  like any other patch bundle:
  `java -jar morphe-desktop-*-all.jar patch -p patches-*.mpp shiftboard.apk`

See the [Morphe documentation](https://github.com/MorpheApp/morphe-documentation) for more information.

## 📜 License

Terry-Blossom ShiftBoard Patches are licensed under the [GNU General Public License v3.0](LICENSE)
