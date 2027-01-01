plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.android.aluaide"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.android.aluaide"
        minSdk = 23
        targetSdk = 34
        versionCode = 1073
        versionName = "10.5.47"
        multiDexEnabled = true
        ndk { abiFilters += "arm64-v8a" }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildFeatures {
        buildConfig = false
        compose = true
    }

    sourceSets {
        getByName("main") {
            java.srcDirs("src/main/java", "../shared/src/main/java")
        }
    }

    // 签名密钥不随仓库提交：本地存在 tools/fusion-debug.jks 时使用它，否则回退默认 debug 签名
    val fusionKeystore = rootProject.file("tools/fusion-debug.jks")
    signingConfigs {
        if (fusionKeystore.exists()) {
            create("fusion") {
                storeFile = fusionKeystore
                storePassword = (rootProject.findProperty("fusion.storePassword") as String?) ?: "fusionstudio"
                keyAlias = (rootProject.findProperty("fusion.keyAlias") as String?) ?: "fusion"
                keyPassword = (rootProject.findProperty("fusion.keyPassword") as String?) ?: "fusionstudio"
            }
        }
    }

    buildTypes {
        val signing = if (fusionKeystore.exists()) {
            signingConfigs.getByName("fusion")
        } else {
            signingConfigs.getByName("debug")
        }
        debug { signingConfig = signing }
        release { signingConfig = signing }
    }

    androidResources {
        noCompress += listOf("lua", "luac", "zip", "apk", "so", "html", "js", "json")
        additionalParameters += listOf(
            "--stable-ids",
            rootProject.file("tools/stable-ids.txt").absolutePath
        )
    }

    packaging {
        jniLibs { useLegacyPackaging = true }
        resources {
            excludes += listOf(
                "META-INF/*.kotlin_module", "META-INF/*.version", "kotlin/**",
                "META-INF/AL2.0", "META-INF/LGPL2.1", "META-INF/INDEX.LIST"
            )
        }
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    // 原版运行内核（已剥离旧 androidx / material / kotlin / coroutines）
    implementation(files("libs/aluaide-runtime.jar"))
    // 编译期签名桩（不进 APK，运行时使用 aluaide-runtime.jar 中的真实类）
    compileOnly(files("libs/aluaide-stubs.jar"))
    // 旧功能 Activity 需要的其余第三方库

    // 全新 AndroidX / Material / Compose
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.runtime:runtime")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.constraintlayout:constraintlayout:2.2.0")
    implementation("androidx.preference:preference:1.2.1")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.navigation:navigation-fragment:2.8.5")
    implementation("androidx.navigation:navigation-ui:2.8.5")
    implementation("androidx.browser:browser:1.8.0")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.media:media:1.7.0")
    implementation("androidx.transition:transition:1.5.0")
    implementation("androidx.drawerlayout:drawerlayout:1.2.0")
    implementation("androidx.viewpager:viewpager:1.0.0")
    implementation("androidx.viewpager2:viewpager2:1.1.0")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation("androidx.cardview:cardview:1.0.0")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("androidx.legacy:legacy-support-v4:1.0.0")
    implementation("androidx.localbroadcastmanager:localbroadcastmanager:1.1.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("org.jetbrains.kotlin:kotlin-reflect:2.0.21")
}

// javac 优先解析编译期桩签名，运行时仍由兜底 jar 提供真实字节码
tasks.withType<JavaCompile>().configureEach {
    doFirst {
        classpath = files("libs/aluaide-stubs.jar") + classpath
    }
}
