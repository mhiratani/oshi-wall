package com.hilamalu.oshiwall

import android.app.Application
import com.hilamalu.oshiwall.data.LegacyOriginalMigration
import com.hilamalu.oshiwall.data.WallpaperFileGc
import com.hilamalu.oshiwall.data.db.AppDatabase
import com.hilamalu.oshiwall.data.focal.FocalPointBackfill

import com.hilamalu.oshiwall.data.repository.ScheduleRepository
import com.hilamalu.oshiwall.data.repository.WallpaperRepository
import android.util.Log
import io.sentry.Sentry
import io.sentry.SentryLevel
import io.sentry.SentryOptions
import io.sentry.android.core.SentryAndroid
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch


/**
 * SetWallpaperApp
 * Application クラス
 *
 * 責務:
 *   - アプリ全体で共有するシングルトン（DB / Repository）の遅延初期化
 *   - Sentry の初期化（クラッシュ・エラー検知）
 */
class SetWallpaperApp : Application() {
    val database by lazy { AppDatabase.getDatabase(this) }
    val wallpaperRepository by lazy { WallpaperRepository(database.wallpaperDao()) }
    val scheduleRepository by lazy {
        ScheduleRepository(database.scheduleDao(), database.scheduleWallpaperDao())
    }

    /**
     * プロセス寿命のバックグラウンド作業用スコープ。
     *
     * QS タイルやウィジェットのように「コンポーネント自体はすぐ破棄されるが、
     * 開始した壁紙適用は最後まで走り切ってほしい」処理はここで launch する
     * （TileService は通知シェードを閉じた直後に unbind → destroy されうるため、
     * サービス自身のスコープだと適用が途中でキャンセルされる）。
     *
     * バックグラウンドのメンテナンス作業がアプリを道連れにしないよう、
     * 漏れた例外はクラッシュさせず Sentry へ非致命エラーとして送る
     * （Sentry 未初期化時は captureException が no-op なので安全）。
     */
    val applicationScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, e ->
            Log.e("SetWallpaperApp", "Uncaught exception in applicationScope", e)
            Sentry.captureException(e)
        }
    )

    override fun onCreate() {
        super.onCreate()
        initSentry()
        runStartupMaintenance()
    }

    /**
     * 起動時のデータメンテナンス（バックグラウンド実行）。
     *  1. レガシー壁紙の元画像一括生成（[LegacyOriginalMigration]・製品版で削除可能）
     *  2. 孤児画像ファイルの回収（[WallpaperFileGc]）
     * 1→2 の順序が重要: 先に original を確定させてから GC することで、
     * まだ参照が付く前のファイルを誤って消さない。
     *
     * その後、サムネイルのスマートクロップ用の注目点バックフィル
     * （[FocalPointBackfill]）を開始する。DB を購読し続けて focal 未計算の壁紙を
     * 順次埋めるため、この呼び出しは戻らない（プロセス寿命で常駐）。
     */
    private fun runStartupMaintenance() {
        applicationScope.launch {
            val dao = database.wallpaperDao()
            LegacyOriginalMigration.runIfNeeded(this@SetWallpaperApp, dao)
            WallpaperFileGc.run(this@SetWallpaperApp, dao)
            FocalPointBackfill.run(this@SetWallpaperApp, dao)
        }
    }



    /**
     * Sentry 初期化
     *
     * - BuildConfig.SENTRY_DSN が空欄の場合はスキップ（DSN 未設定の開発端末でも起動可）
     * - DSN は local.properties に SENTRY_DSN= で設定する（git 管理外）
     *
     * 設定方針（PII 最小・PoC 想定）:
     *   - クラッシュ・未捕捉例外: SDK が自動検知（設定不要）
     *   - ANR: SDK が自動検知（設定不要）
     *   - PII（IPアドレス・端末名・ユーザー氏名 等）: 送信しない（isSendDefaultPii=false）
     *   - スクリーンショット / ViewHierarchy: クラッシュ時に自動添付（UI 不具合解析の費用対効果が高い）
     *   - セッションリプレイ: エラー時のみ録画（onError=1.0, session=0.0）
     *   - プロファイリング: 無効（クラッシュ検知が主目的のため）
     *   - パフォーマンストレース: debug=100% / release=10%
     *   - ログ送信: 有効（Sentry SDK が Logcat を WARN/ERROR で自動 Breadcrumb 化）
     *   - beforeSend: DEBUG レベルイベントはドロップ（ノイズ削減）
     */
    private fun initSentry() {
        if (BuildConfig.SENTRY_DSN.isBlank()) {
            // DSN 未設定: Sentry を無効化（ローカル開発・DSN 取得前の状態）
            return
        }

        SentryAndroid.init(this) { options ->
            // ── 基本設定 ──────────────────────────────────────────────
            options.dsn = BuildConfig.SENTRY_DSN

            // バージョン情報（Sentry の issue をバージョン別に絞り込める）
            options.release =
                "${BuildConfig.APPLICATION_ID}@${BuildConfig.VERSION_NAME}+${BuildConfig.VERSION_CODE}"

            // 環境タグ（debug / release ビルドを Sentry 側で分けて確認できる）
            options.environment = if (BuildConfig.DEBUG) "debug" else "release"

            // ── データ収集（PII 最小化） ──────────────────────────────
            // PII（IPアドレス・端末名 等）を送信しない。
            // 端末識別は Sentry が自動付与する device.id（インストール毎に再生成）で十分。
            options.isSendDefaultPii = false

            // クラッシュ時にスクリーンショットを添付（何が表示されていたか確認できる）
            options.isAttachScreenshot = true

            // クラッシュ時に ViewHierarchy を添付（UI 状態のデバッグに有効）
            options.isAttachViewHierarchy = true

            // ── パフォーマンス ────────────────────────────────────────
            // debug: 100% / release: 10% でトレースを収集
            // Breadcrumb と紐付いてクラッシュ・ANR 直前の文脈を把握しやすくなる
            options.tracesSampleRate = if (BuildConfig.DEBUG) 1.0 else 0.1

            // ユーザー操作（タップ・スクロール等）のトレースを自動記録
            options.isEnableUserInteractionTracing = true

            // ── プロファイリング（無効） ───────────────────────────────
            // クラッシュ・エラー検知が主目的のため無効化
            options.profileSessionSampleRate = 0.0

            // ── セッションリプレイ ────────────────────────────────────
            // エラー発生時のみ録画（エラー直前の操作を動画で確認できる）
            // ※ 常時録画はネットワーク負荷が高いため session は 0.0（無効）
            options.sessionReplay.onErrorSampleRate = 1.0
            options.sessionReplay.sessionSampleRate = 0.0

            // ── ログ ────────────────────────────────────────────────
            // Sentry SDK は Logcat の WARN/ERROR を自動で Breadcrumb 化する。
            // 明示的に Sentry へイベントを上げたい場合は Sentry.captureException 等を直接呼ぶ。
            options.logs.isEnabled = true

            // ── フィルタ ──────────────────────────────────────────────
            // DEBUG レベルのイベントはノイズになるためドロップ
            options.beforeSend = SentryOptions.BeforeSendCallback { event, _ ->
                if (event.level == SentryLevel.DEBUG) null else event
            }
        }
    }
}
