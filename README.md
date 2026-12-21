# システムバイブ切替 (Shizuku Vibe Toggle)

Galaxy Z Fold 7 などの Android 端末の「システムバイブ」内部設定キー（例: `system / VIB_FEEDBACK_MAGNITUDE`）を特定・切替・自動化するための、完全オフライン・非・常駐の個人利用向け Android アプリです。

## 基本方針
- **言語 / UI**: Kotlin + Jetpack Compose (Material 3)
- **完全オフライン**: `android.permission.INTERNET` 権限を持たない設計
- **非・常駐**: 24時間常駐のバックグラウンドサービス（ForegroundService 等）は不使用
- **ハイブリッド権限構成**:
  - `WRITE_SECURE_SETTINGS` 許可済みなら **Shizuku 未起動でも** 直接 `Settings.System.putInt` 等で切替可能
  - 未許可・失敗時やキー差分スキャン時は Shizuku API v13.1.5 (`UserService` / `daemon(false)`) 経由で実行

## 主な機能
1. **接続ステータス & Shizuku 経由の自己権限付与**:
   - トップ画面に `Shizuku` / `Shizuku権限` / `WRITE_SECURE_SETTINGS` の状態を常時表示
   - Shizuku 接続中であればアプリ内の **「Shizukuで WRITE_SECURE_SETTINGS を自分に付与」** ボタンから 1 回だけ `pm grant` を実行し、そのまま直接書込テストまで確認可能
2. **書込方式の選択 & 詳細ログ**:
   - `自動 (直接優先→Shizuku)` / `WRITE_SECURE_SETTINGS のみ` / `Shizuku のみ` を切替可能
   - 手動切替・クイック設定タイル・自動切替の実行結果（使用バックエンド・スキップ理由・エラー詳細）をアプリ内ログに永続記録
3. **キー差分スキャン & 元値バックアップ安全導線**:
   - Shizuku 経由で `settings list system / secure / global` の 1回目・2回目スナップショットを保存し差分を抽出
   - 変更前の元の値を自動バックアップし、ワンタップで元値へ復元可能
4. **クイック設定パネル (`TileService`)**:
   - 通知パネルの「システムバイブ」タイルから 1タップで ON/OFF 切替（`WRITE_SECURE_SETTINGS` 許可時は Shizuku 不要）
5. **複数ルール自動切替 & 実行ガード条件**:
   - `OFF値を適用` / `ON値を適用` / `元値へ復元` の複数ルールを登録・編集・削除・ON/OFF 可能
   - **繰り返し**: 単発 / 毎日 / 平日 / 週末 / 任意の曜日複数選択（`BOOT_COMPLETED` 後の自動再予約対応）
   - **実行ガード条件**: 充電状態（問わない / 充電中のみ / 非充電時のみ）、Wi-Fi接続（問わない / 接続中のみ / 非接続時のみ）、指定SSID（任意）、画面状態（問わない / 画面消灯中のみ）、静止判定（約1.8秒の単発センサー計測）

## PC (ADB) から 1 回だけ `WRITE_SECURE_SETTINGS` を付与する場合
```bash
adb shell pm grant com.personal.shizukuvibetoggle android.permission.WRITE_SECURE_SETTINGS
```

## GitHub Actions 固定署名キー設定（上書き更新対応）
GitHub Actions のデフォルトデバッグ署名は毎回変わるため、以下の 4 つの Repository Secrets を設定すると **固定署名** でビルドされ、アプリをアンインストールせず上書き更新（権限・設定・ルールを維持）できます。Secrets 未設定でも通常のデバッグ署名へフォールバックしビルドは失敗しません。

### 1. 初回 keystore 生成コマンド

**Windows (PowerShell)** ※ JDK の `keytool` にパスが通っている環境（Android Studio 同梱 JDK 等）:
```powershell
keytool -genkeypair -v `
  -keystore vibe-toggle-fixed.jks `
  -storetype PKCS12 `
  -alias vibetoggle `
  -keyalg RSA -keysize 2048 -validity 10000 `
  -storepass "任意のパスワード" `
  -keypass "任意のパスワード" `
  -dname "CN=Personal, OU=Dev, O=Personal, L=Tokyo, ST=Tokyo, C=JP"

# Base64 文字列をクリップボードへコピー (GitHub Secret の ANDROID_KEYSTORE_BASE64 にそのまま貼付)
[Convert]::ToBase64String([IO.File]::ReadAllBytes("vibe-toggle-fixed.jks")) | Set-Clipboard
```

**macOS / Linux**:
```bash
keytool -genkeypair -v \
  -keystore vibe-toggle-fixed.jks \
  -storetype PKCS12 \
  -alias vibetoggle \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -storepass "任意のパスワード" \
  -keypass "任意のパスワード" \
  -dname "CN=Personal, OU=Dev, O=Personal, L=Tokyo, ST=Tokyo, C=JP"

base64 -w 0 vibe-toggle-fixed.jks
```

### 2. GitHub Repository Secrets 設定
リポジトリの **Settings > Secrets and variables > Actions > New repository secret** で以下を登録します。

| Secret 名 | 設定する値 |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | 上記で生成した `.jks` ファイルの Base64 文字列 |
| `ANDROID_KEYSTORE_PASSWORD` | keystore のパスワード (`-storepass`) |
| `ANDROID_KEY_ALIAS` | エイリアス名（例: `vibetoggle`） |
| `ANDROID_KEY_PASSWORD` | 鍵パスワード (`-keypass`、省略時は `ANDROID_KEYSTORE_PASSWORD` を使用) |

- `versionCode` は GitHub Actions のビルドごとに `100 + github.run_number` で自動インクリメントされます。
- 初回のみ、固定署名を有効にしたビルドを入れる際に旧（ランダム署名）APK を一度アンインストールして入れ直してください。それ以降は上書き更新できます。

## ビルド・テスト
```bash
./gradlew testDebugUnitTest assembleDebug
```
