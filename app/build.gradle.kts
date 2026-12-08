import java.util.Properties
import java.io.FileInputStream

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.sentry.android)
    alias(libs.plugins.aboutlibraries.android)
}

// ──────────────────────────────────────────────────────────────
// 署名設定を app/local.properties から読み込む（git 管理外）
//   KEYSTORE_PATH      : keystoreファイルのパス（app/ からの相対パス or 絶対パス）
//   KEY_ALIAS          : キーのエイリアス
//   KEYSTORE_PASSWORD  : keystoreのパスワード
//   KEY_PASSWORD       : キーのパスワード
// ──────────────────────────────────────────────────────────────
val appLocalProps = Properties().also { props ->
    val f = file("local.properties")
    if (f.exists()) f.inputStream().use { props.load(it) }
}

// 版の番号は main のコミットの数にする（開発と配布のルール 3章）。手で上げない
val commitCount: Int = providers.exec {
    commandLine("git", "rev-list", "--count", "HEAD")
    isIgnoreExitValue = true
}.standardOutput.asText.get().trim().toIntOrNull() ?: 1

android {
    namespace = "com.hilamalu.oshiwall"
    // 37: AboutLibraries 15.x（と、それが引き込む androidx.core 1.19）の要求。
    // targetSdk は 36 のまま（compileSdk だけ上げてもランタイム挙動は変わらない）。
    compileSdk = 37

    signingConfigs {
        create("release") {
            val ksPath = appLocalProps.getProperty("KEYSTORE_PATH", "")
            storeFile = if (ksPath.isNotEmpty()) file(ksPath) else null
            keyAlias = appLocalProps.getProperty("KEY_ALIAS", "")
            storePassword = appLocalProps.getProperty("KEYSTORE_PASSWORD", "")
            keyPassword = appLocalProps.getProperty("KEY_PASSWORD", "")
        }
    }

    defaultConfig {
        applicationId = "com.hilamalu.oshiwall"
        minSdk = 26
        targetSdk = 36
        versionCode = commitCount
        // メジャー・マイナーは手で決める。最後の桁はコミットの数
        versionName = "1.0.$commitCount"


        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // ──────────────────────────────────────────────────────────────
        // Sentry 設定を local.properties から注入（git 管理外）
        //   SENTRY_DSN : Sentry プロジェクトの DSN
        //                空欄 / 未設定の場合は Sentry 初期化をスキップする（アプリは正常起動）
        //                セルフホスト例: http://<key>@<sentry-host>:<port>/<project_id>
        //
        // 設計判断:
        //   セルフホスト Sentry のホスト URL（= 社内 IP / 内部 FQDN）が公開リモート
        //   （バックアップ remote 等）に漏れないよう、gradle.properties ではなく
        //   git 管理外の local.properties から読み込む。
        //   フォールバックとして project.findProperty("SENTRY_DSN")（Gradle CLI / 環境変数）
        //   も許容する（CI ビルド向け）。
        // ──────────────────────────────────────────────────────────────
        var sentryDsn = ""
        val localPropertiesFile = rootProject.file("local.properties")
        if (localPropertiesFile.exists()) {
            val localProps = Properties()
            localPropertiesFile.inputStream().use { localProps.load(it) }
            sentryDsn = (localProps.getProperty("SENTRY_DSN") ?: "").trim()
        }
        // フォールバック: -PSENTRY_DSN=... / 環境変数 ORG_GRADLE_PROJECT_SENTRY_DSN
        if (sentryDsn.isEmpty()) {
            sentryDsn = (project.findProperty("SENTRY_DSN") as? String ?: "").trim()
        }
        buildConfigField("String", "SENTRY_DSN", "\"$sentryDsn\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // local.properties に鍵があるときだけ Gradle で署名する（Android Studio から AAB を作るとき）。
            // GitHub Actions には無いので、署名なしで作り build_apk.sh が署名する
            if (appLocalProps.getProperty("KEYSTORE_PATH", "").isNotEmpty()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        debug {
            isDebuggable = true
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Allow plain JVM unit tests to reference Android framework constants
    // (e.g. WallpaperManager.FLAG_*) without hitting "Stub!" exceptions.
    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    // Make the exported Room schemas available to migration tests.
    sourceSets {
        getByName("androidTest").assets.srcDir("$projectDir/schemas")
    }
}

// Export Room schema JSON to app/schemas so schema changes are tracked in Git
// and can be validated by Room migration tests.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

// ──────────────────────────────────────────────────────────────
// アプリ内「更新履歴」用に fastlane のローカライズ済みチェンジログを
// assets へ取り込む。生成先: assets/changelogs/<locale>/<版>.txt
// 版はストアに出したときの versionName の「メジャー.マイナー」（例: 1.1.txt）。versionCode はコミットの数なので使わない
// fastlane/metadata/android/<locale>/changelogs/ が唯一のソース（二重管理しない）。
// ──────────────────────────────────────────────────────────────
abstract class GenerateReleaseNotesAssets : DefaultTask() {
    @get:InputDirectory
    abstract val metadataDir: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val outRoot = outputDir.get().asFile.resolve("changelogs")
        outRoot.deleteRecursively()
        metadataDir.get().asFile.listFiles { f -> f.isDirectory }?.forEach { localeDir ->
            val changelogs = localeDir.resolve("changelogs")
            if (!changelogs.isDirectory) return@forEach
            val dest = outRoot.resolve(localeDir.name).apply { mkdirs() }
            changelogs.listFiles { f -> f.isFile && f.extension == "txt" }?.forEach { txt ->
                txt.copyTo(dest.resolve(txt.name), overwrite = true)
            }
        }
    }
}

val generateReleaseNotesAssets =
    tasks.register<GenerateReleaseNotesAssets>("generateReleaseNotesAssets") {
        metadataDir.set(rootProject.layout.projectDirectory.dir("fastlane/metadata/android"))
        outputDir.set(layout.buildDirectory.dir("generated/releaseNotesAssets"))
    }

androidComponents {
    onVariants(selector().all()) { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(
            generateReleaseNotesAssets,
            GenerateReleaseNotesAssets::outputDir
        )
    }
}

// Workaround for AGP 9.x: Android Studio invokes compile-only meta tasks
// (:app:testClasses / :app:unitTestClasses / :app:androidTestClasses) which no
// longer exist in AGP 9.x. Register no-op placeholders so syncs/builds from the
// IDE don't fail with "task 'xxx' not found in project ':app'".
listOf("testClasses", "unitTestClasses", "androidTestClasses").forEach { name ->
    if (tasks.findByName(name) == null) {
        tasks.register(name)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    // Room
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Navigation
    implementation(libs.androidx.navigation.compose)

    // Coil
    implementation(libs.coil.compose)

    // ML Kit（サムネイルのスマートクロップ用 注目点検出）
    implementation(libs.mlkit.face.detection)
    implementation(libs.mlkit.subject.segmentation)

    // AboutLibraries（ソフトウェア情報ダイアログの OSS ライセンス表示）
    implementation(libs.aboutlibraries.core)
    implementation(libs.aboutlibraries.compose.m3)

    // Sentry Android SDK
    implementation(libs.sentry.android)
    implementation(libs.sentry.android.core)
    implementation(libs.sentry.android.replay)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

// ──────────────────────────────────────────────────────────────
// Sentry Gradle Plugin 設定
//
// ProGuard マッピング & ソースコンテキストの自動アップロードには
// 以下を設定する（設定がなければ自動 UP はスキップ）:
//   SENTRY_AUTH_TOKEN : Sentry ユーザー設定 → Auth Tokens で発行
//   SENTRY_ORG        : Sentry 組織名（例: konekuto）
//   SENTRY_PROJECT    : Sentry プロジェクト名（例: dcm-android）
//   SENTRY_URL        : セルフホストの場合のサーバー URL
//                       例: http://192.168.1.10:9000/ （末尾 / 必須）
//
// 設定場所（優先順位順）:
//   1. local.properties（git 管理外。社内 URL を含むためここを推奨）
//   2. 環境変数 / Gradle CLI -P オプション
// ──────────────────────────────────────────────────────────────

// local.properties から Sentry 関連設定を読み込み、Sentry CLI が参照する
// 環境変数経由で渡す（Sentry Gradle Plugin の sentry-cli 呼び出しで利用される）。
val sentryAuthToken: String = run {
    var v = System.getenv("SENTRY_AUTH_TOKEN") ?: ""
    val lp = rootProject.file("local.properties")
    if (v.isEmpty() && lp.exists()) {
        val p = Properties()
        lp.inputStream().use { p.load(it) }
        v = (p.getProperty("SENTRY_AUTH_TOKEN") ?: "").trim()
    }
    v
}
val sentryOrgName: String = run {
    var v = System.getenv("SENTRY_ORG") ?: ""
    val lp = rootProject.file("local.properties")
    if (v.isEmpty() && lp.exists()) {
        val p = Properties()
        lp.inputStream().use { p.load(it) }
        v = (p.getProperty("SENTRY_ORG") ?: "").trim()
    }
    // GitHub Actions では gradle.properties の値を使う
    v.ifEmpty { providers.gradleProperty("SENTRY_ORG").orNull?.trim() ?: "" }
}
val sentryProjectName: String = run {
    var v = System.getenv("SENTRY_PROJECT") ?: ""
    val lp = rootProject.file("local.properties")
    if (v.isEmpty() && lp.exists()) {
        val p = Properties()
        lp.inputStream().use { p.load(it) }
        v = (p.getProperty("SENTRY_PROJECT") ?: "").trim()
    }
    // GitHub Actions では gradle.properties の値を使う
    v.ifEmpty { providers.gradleProperty("SENTRY_PROJECT").orNull?.trim() ?: "" }
}
val sentryServerUrl: String = run {
    var v = System.getenv("SENTRY_URL") ?: ""
    val lp = rootProject.file("local.properties")
    if (v.isEmpty() && lp.exists()) {
        val p = Properties()
        lp.inputStream().use { p.load(it) }
        v = (p.getProperty("SENTRY_URL") ?: "").trim()
    }
    v
}

// 必須情報が揃っているときのみアップロードを有効化
val sentryUploadEnabled: Boolean =
    sentryAuthToken.isNotEmpty() && sentryOrgName.isNotEmpty() && sentryProjectName.isNotEmpty()

sentry {
    // ProGuard マッピングをアップロードして難読化されたスタックトレースを復元する
    includeProguardMapping.set(true)
    // 必須情報が local.properties / 環境変数で揃っているときだけ自動アップロード
    autoUploadProguardMapping.set(sentryUploadEnabled)

    // ソースコンテキスト（issue にソースコード周辺を表示）
    // 認証情報が無い場合は sentryBundleSources タスクが組織情報必須でエラーになるため
    // 揃っているときだけ有効化する。
    includeSourceContext.set(sentryUploadEnabled)
    autoUploadSourceContext.set(sentryUploadEnabled)

    // local.properties に書かれた Auth/Org/Project/URL を Sentry Gradle Plugin に渡す
    if (sentryUploadEnabled) {
        authToken.set(sentryAuthToken)
        org.set(sentryOrgName)
        projectName.set(sentryProjectName)
        if (sentryServerUrl.isNotEmpty()) {
            url.set(sentryServerUrl)
        }
    }

    // Native NDK シンボルアップロードは使用しないため無効
    uploadNativeSymbols.set(false)
    includeNativeSources.set(false)

    // Activity / Fragment 等の自動計測を有効化（クラッシュ・ANR 解析のコンテキストに有用）
    tracingInstrumentation {
        enabled.set(true)
    }
}
