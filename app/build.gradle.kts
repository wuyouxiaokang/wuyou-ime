import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// 正式签名配置：keystore.properties 不入库（见 .gitignore）。
// 没有这个文件时，release 会自动退回 debug 签名，保证 clone 下来就能构建。
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) {
        keystorePropsFile.inputStream().use { load(it) }
    }
}
val hasReleaseKey = keystorePropsFile.exists() &&
    keystoreProps.getProperty("storeFile")?.isNotBlank() == true

android {
    namespace = "com.wuyouai.ime"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.wuyouai.ime"
        minSdk = 26          // Android 8.0
        targetSdk = 34
        versionCode = 32
        versionName = "2.10.2"
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                // 相对仓库根目录的路径
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (hasReleaseKey) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            applicationIdSuffix = ""
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    defaultConfig {
        // 只保留手机真实 ABI（arm64 覆盖现代 64 位机，armeabi-v7a 覆盖老 32 位机），
        // 去掉模拟器用的 x86/x86_64，避免 ONNX/TFLite 原生库把 APK 撑到 130MB。
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    packaging {
        resources.excludes += setOf("META-INF/*.kotlin_module")
    }

    androidResources {
        // 模型是已经压缩过的 safetensors，再压一次只会让首次加载变慢；
        // 不压缩还能用 openFd 拿到准确长度，按需分配一次内存。
        noCompress += listOf("safetensors")
    }
}


dependencies {
    // 全部为 AndroidX 本地库，无任何联网/统计/广告 SDK
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    // DataStore（本地键值存储，替代 SharedPreferences）
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    // 纠错模型：BERT 层用 ONNX Runtime 跑（本地推理，无网络）
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.19.2")
    // 第一层：TFLite 拼音 Seq2Seq（常驻，<10ms）
    implementation("org.tensorflow:tensorflow-lite:2.14.0")
    // 注意：刻意不引入任何含 INTERNET 行为的三方库
}
