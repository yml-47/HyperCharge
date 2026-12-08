plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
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

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
            // YukiHookAPI 1.5.1 编译时使用了较新 Kotlin 版本 (metadata 2.4.0)
            // 跳过元数据版本检查以兼容 Kotlin 2.1.0
            freeCompilerArgs.add("-Xskip-metadata-version-check")
        }
    }

    buildFeatures {
        viewBinding = true
        compose = true
        buildConfig = true  // YukiHook KSP 需要此标记获取模块 applicationId
    }
}

dependencies {
    // ── YukiHookAPI LSPosed 核心 (1.5.1) ──
    // compileOnly: Hook API 仅在目标进程生效，不打包进APK
    compileOnly("com.highcapable.yukihookapi:yukihook-core:1.5.1")
    compileOnly("com.highcapable.yukihookapi:yukihook-runtime-xposed82:1.5.1")
    // yukihook-extension-kavaref: KavaRef Hook DSL (Method.hook().before/after)
    compileOnly("com.highcapable.yukihookapi:yukihook-extension-kavaref:1.5.1")
    // yukihook-compiler: 注解处理器，生成入口类和 xposed_init
    ksp("com.highcapable.yukihookapi:yukihook-compiler:1.5.1")

    // ── AndroidX 基础 ──
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("com.google.android.material:material:1.11.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")

    // ── MPAndroidChart 实时充电曲线 ──
    implementation("com.github.PhilJay:MPAndroidChart:v3.1.0")

    // ── Kotlin 协程 ──
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // ── Gson (配置持久化) ──
    implementation("com.google.code.gson:gson:2.10.1")

    // ── Xposed API ──
    // compileOnly: 系统框架在运行时提供 de.robv.android.xposed
    compileOnly("de.robv.android.xposed:api:82")
    // KavaRef 独立库 (compileOnly: 系统框架后续一并加载)
    compileOnly("com.highcapable.kavaref:kavaref-core:1.1.1")
    compileOnly("com.highcapable.kavaref:kavaref-android:1.1.1")
}

