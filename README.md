# システムバイブ切替 (Shizuku Vibe Toggle)

Shizuku 経由で Galaxy Z Fold 7 などの Android 端末の「システムバイブ」内部設定キーを差分スキャンで特定し、アプリ・クイック設定タイル・単発アラームから ON/OFF 切替できる個人利用向けの最小オフライン Android アプリです。

## 基本方針
- **言語 / UI**: Kotlin + Jetpack Compose (Material 3)
- **完全オフライン**: `android.permission.INTERNET` 権限を持たない設計
- **権限連携**: Shizuku API (`dev.rikka.shizuku:api` / `dev.rikka.shizuku:provider` v13.1.5) + オンデマンド `UserService` (`daemon(false)`)
- **非・常駐**: 24時間常駐のバックグラウンドサービス（ForegroundService 等）は不使用

## 主な機能 (MVP)
1. **Shizuku 接続ステータス表示**:
   - トップ画面に「実行中 / 未起動」「権限あり / なし」を常時表示
   - Shizuku が起動中であればアプリ起動時に自動で権限リクエスト（未許可時はワンタップ再リクエスト可能）
2. **キー差分スキャン (内部キーの特定)**:
   - Shizuku 経由で `settings list system` / `secure` / `global` を一括取得し、スナップショット1回目・2回目を端末内に永続保存
   - 端末の「音とバイブ」設定画面でシステムバイブを切り替えた前後の差分（追加・変更・削除）だけを表示
   - `vib` / `haptic` / `touch` / `intensity` / `feedback` 等の検索フィルタと領域フィルタに対応
   - 変更前の元の値を自動バックアップ表示し、ワンタップで元に戻せる安全導線を搭載
3. **手動テスト切替 & クイック設定タイル (`TileService`)**:
   - 特定したキー名・領域 (`system` / `secure` / `global`)・ON時の値・OFF時の値を保存
   - アプリ内ボタンおよび通知パネルのクイック設定タイル「システムバイブ」から1タップで ON/OFF 切替
4. **夜間などの自動切替 (簡易版・単発予約)**:
   - `AlarmManager` の単発予約で指定時刻に「OFF値を書き込む / ON値を戻す」を実行

## ビルド・テスト
```bash
gradle testDebugUnitTest
gradle assembleDebug
```

GitHub Actions (`.github/workflows/build.yml`) により push 時にユニットテストと `assembleDebug` が実行され、GitHub Releases (`latest-debug`) および Actions Artifact から `app-debug.apk` を取得できます。
