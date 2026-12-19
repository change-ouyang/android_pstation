plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.pstation.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.pstation.app"
        minSdk = 24
        targetSdk = 34

        // CI 用 run_number 递增，本地构建没这个环境变量就停在 1。
        // versionCode 只许升不许降，否则系统拒绝覆盖安装。
        val ciRun = System.getenv("CI_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionCode = ciRun
        versionName = "1.0.$ciRun"

        // 镜像源：第一位可以换成自建反代，后面是公共镜像
        buildConfigField(
            "String",
            "MIRRORS",
            // 第一位是快但可能给旧缓存的公共镜像；第二位是自建 Worker（内容正确，慢）
            "\"https://pixiv.re,https://img.schoolday.cc.cd,https://pixiv.cat\""
        )
    }

    // 必须是先建好 signingConfigs，后面的 buildTypes 才拿得到
    signingConfigs {
        // 固定 debug 签名（keystore 已入库）。
        // CI 每次都是干净 runner，用 AGP 默认的 ~/.android/debug.keystore 会当场重新
        // 随机生成，签名一变系统就拒绝覆盖安装（报“应用未安装 / 签名不一致”）。
        maybeCreate("debug").apply {
            storeFile = rootProject.file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }

        create("release") {
            val ks = System.getenv("KEYSTORE_PATH")
            if (!ks.isNullOrBlank()) {
                storeFile = rootProject.file(ks)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (!System.getenv("KEYSTORE_PATH").isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        debug {
            applicationIdSuffix = ".debug"
            signingConfig = signingConfigs.getByName("debug")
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
        compose = true
        buildConfig = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}")
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.2")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-compose:2.6.0")

    // 纯 JVM 单测，CI 里跟着 assembleDebug 一起跑，防坑回归
    testImplementation("junit:junit:4.13.2")

    debugImplementation("androidx.compose.ui:ui-tooling")
}