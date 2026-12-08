# OshiWall

登録した画像を、時刻・画面OFF・ウィジェットのタップなどに合わせて壁紙に切り替える Android アプリ。Google Play で配っている。

## ビルド

`local.properties.example` をコピーして `local.properties` を作り、`sdk.dir` を書く。Sentry に送るときは `SENTRY_*` も書く。

```bash
./build_apk.sh          # 署名付きの APK（dist/oshi-wall-release-latest.apk）
./build_apk.sh --aab    # Play Console に上げる AAB
```

## ストアに出す

1. `app/build.gradle.kts` の `versionName` のマイナーを上げる（例: `1.0` → `1.1`）
2. 更新内容を `fastlane/metadata/android/<ロケール>/changelogs/<メジャー>.<マイナー>.txt` に書く。アプリの「更新履歴」もここから読む
3. `./build_apk.sh --aab` の AAB を Play Console に上げ、`v<versionName>` のタグを push する

## GitHub ActionsでのAPK自動ビルドと配布

| 合図 | ワークフロー | 配る先 |
|---|---|---|
| main 以外のブランチへの push | `android-ci.yml` | 配らない（デバッグビルドと単体テストだけ） |
| main への push | `android-apk.yml` | Release **android-latest**（毎回作り直す。スマホのブラウザ/GitHubアプリで開けばそのまま入れられる） |
| `release-YYYYMMDD` のタグの push（同じ日の2回目からは `-2`・`-3`） | `android-apk.yml` | Play の内部テストと Firebase App Distribution のテスター（Secret を登録した方だけ） |

`android-apk.yml` は、単体テストと署名付きAPKのビルドが通ったときだけ配る。`release-*` のタグでは、さらにエミュレータでの起動確認（`dev-tools/launch-check.sh`）が通ったときだけ配る。文書（`develop-docs/**`・`*.md`）だけのコミットでは走らない。runner は GitHub のもの（`ubuntu-latest`）だけを使う。

初回セットアップ（1回だけ）: 手元PCで `./build_apk.sh` を一度実行してkeystoreを作り、リポジトリのSecrets（Settings > Secrets and variables > Actions）へ登録する。**インストール済みAPKと同じ署名にするため必須**（別のkeystoreで署名すると上書きインストールできない）。

| 種類 | 名前 | 値 | 要るとき |
|---|---|---|---|
| Secret | `ANDROID_KEYSTORE_BASE64` | `base64 -w0 dist/oshi-wall-release.keystore` の出力 | 常に |
| Secret | `ANDROID_KEYSTORE_PASSWORD` | `dist/keystore.pass` の中身 | 常に |
| Secret | `SENTRY_AUTH_TOKEN` | Sentry の組織用トークン（難読化の対応表を上げる。全アプリで同じ） | 無くてもビルドできる |
| Secret | `PLAY_SERVICE_ACCOUNT_JSON` | Play に上げるサービスアカウントの JSON の鍵（開発と配布のルール 6章） | `release-*` で Play に配るとき |
| Secret | `FIREBASE_APP_ID` | Firebase に足した Android アプリ（`com.hilamalu.oshiwall`）の App ID | `release-*` で Firebase に配るとき |
| Secret | `FIREBASE_SERVICE_ACCOUNT` | App Distribution に配れるサービスアカウントの JSON | `release-*` で Firebase に配るとき |
| 変数 | `FIREBASE_GROUPS` | 配るテスターのグループ（カンマ区切り） | `release-*` で Firebase に配るとき |

開発・版の番号・配布の決まりは、android-app-template の「開発と配布のルール.md」に従う。

## ドキュメント

- `docs/privacy_policy.html` : プライバシーポリシー

