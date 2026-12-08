plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.hypercharge"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.hypercharge"
        minSdk = 30
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
        // 仅适配 arm64-v8a（天玑9400+ 为纯64位平台）
        ndk { abiFilters += "arm64-v8a" }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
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
    }
}

dependencies {
    // ── YukiHookAPI LSPosed 核心 (1.5.1) ──
    // compileOnly: Hook API 仅在目标进程生效，不打包进APK
    compileOnly("com.highcapable.yukihookapi:yukihook-core:1.5.1")
    compileOnly("com.highcapable.yukihookapi:yukihook-runtime-xposed82:1.5.1")
    // yukihook-extension-kavaref: KavaRef Hook DSL (Method.hook().before/after)
    compileOnly("com.highcapable.yukihookapi:yukihook-extension-kavaref:1.5.1")
    // KavaRef: 现代反射API (resolve/firstMethod/firstField)
    implementation("com.highcapable:kavaref:2.0.3")

    // ── AndroidX 基础 ──
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("com.google.android.material:material:1.11.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")

    // ── MPAndroidChart 实时充电曲线 ──
    implementation("com.github.PhilJay:MPAndroidChart:v3.1.0")

    // ── Kotlin 协程 ──
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")

    // ── Gson (配置持久化) ──
    implementation("com.google.code.gson:gson:2.10.1")
}