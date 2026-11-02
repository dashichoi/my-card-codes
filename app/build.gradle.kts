import java.util.Properties
import java.security.KeyStore
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}

/**
 * 正式签名配置从 keystore/keystore.properties 读取；
 * 该文件与 .jks 都不进 Git（见 .gitignore），换电脑时两样一起拷贝即可。
 * 多电脑共用 CARD_MANAGER_SIGNING_DIR 指定的签名包，缺失时禁止正式构建。
 */
val sharedSigningDir = providers.environmentVariable("CARD_MANAGER_SIGNING_DIR").orNull
    ?.let { file(it) } ?: File(System.getProperty("user.home"), ".cardmanager/signing")
val keystorePropertiesFile = File(sharedSigningDir, "keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}
val hasReleaseSigning = keystorePropertiesFile.exists()
val verifyReleaseSigning = tasks.register("verifyReleaseSigning") {
    doLast {
        check(hasReleaseSigning) { "正式签名包缺失，请配置 CARD_MANAGER_SIGNING_DIR 或导入 ~/.cardmanager/signing" }
        val storeFile = File(sharedSigningDir, keystoreProperties.getProperty("storeFile"))
        val store = KeyStore.getInstance(storeFile, keystoreProperties.getProperty("storePassword").toCharArray())
        val cert = store.getCertificate(keystoreProperties.getProperty("keyAlias")) ?: error("签名别名不存在")
        val actual = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
            .joinToString("") { "%02x".format(it) }
        val expected = rootProject.file("keystore/release-cert.sha256").readText().trim()
        check(actual.equals(expected, ignoreCase = true)) { "签名证书不一致，停止发布" }
    }
}
tasks.configureEach {
    if (name == "preReleaseBuild" || name == "validateSigningRelease") dependsOn(verifyReleaseSigning)
}

android {
    namespace = "com.example.cardmanager"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.cardmanager"
        minSdk = 26
        targetSdk = 35
        // 每次发布必须递增，否则无法覆盖安装
        versionCode = 13
        versionName = "1.3.3"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = File(sharedSigningDir, keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    // 某些受限环境无法写入 ~/.android，可用项目内的调试密钥替代（该文件不进 Git）
    val localDebugKeystore = rootProject.file("keystore/debug.keystore")
    if (localDebugKeystore.exists()) {
        signingConfigs.getByName("debug").apply {
            storeFile = localDebugKeystore
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                null
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }
    sourceSets.getByName("androidTest").assets.srcDir("$projectDir/schemas")

    lint {
        // 本机 SDK 目录里存在 "android-37.0" 这类预览平台，AGP 8.6 的 lint 解析不了；
        // 发布前仍可在 Android Studio 里手动运行 lint。
        checkReleaseBuilds = false
        abortOnError = false
    }

    packaging {
        resources.excludes += setOf("META-INF/AL2.0", "META-INF/LGPL2.1")
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.activity:activity-ktx:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.google.code.gson:gson:2.10.1")
    implementation("io.coil-kt:coil:2.7.0")
    implementation("com.google.mlkit:text-recognition-chinese:16.0.1")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
