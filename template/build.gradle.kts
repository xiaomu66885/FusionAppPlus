plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.android.aluaide.template"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.android.aluaide.core"
        minSdk = 23
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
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
            rootProject.file("template/stable-ids.txt").absolutePath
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
    // 裁剪后的运行时（仅 core + androlua + 其依赖，不含 IDE 页面/编辑器/图标库）
    implementation(files("libs/aluaide-template.jar"))
    implementation("androidx.core:core-ktx:1.13.1")
    // Compose：与 IDE 共用同一份图片查看器等运行时页面，保证编辑态与打包态一致
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.runtime:runtime")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.constraintlayout:constraintlayout:2.2.0")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.viewpager:viewpager:1.0.0")
    implementation("androidx.viewpager2:viewpager2:1.1.0")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.drawerlayout:drawerlayout:1.2.0")
    implementation("androidx.coordinatorlayout:coordinatorlayout:1.1.0")
    implementation("androidx.transition:transition:1.5.0")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation("androidx.cardview:cardview:1.0.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.localbroadcastmanager:localbroadcastmanager:1.1.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.8.1")
    implementation("androidx.collection:collection:1.4.4")
    implementation("androidx.collection:collection-ktx:1.4.4")
}
