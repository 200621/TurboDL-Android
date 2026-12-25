plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "dev.turbodl.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.turbodl.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 9
        versionName = "1.9"
    }

    buildTypes {
        release {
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

    packaging {
        resources {
            excludes += setOf("META-INF/*.kotlin_module", "META-INF/DEPENDENCIES")
        }
    }
}

// quickjs-kt-jvm 传递依赖了 Kotlin 2.4 / coroutines 1.11，与本工程的 KGP 2.0.21 元数据不兼容，
// 统一钉到 KGP 匹配的版本。
configurations.all {
    resolutionStrategy {
        force("org.jetbrains.kotlin:kotlin-stdlib:2.0.21")
        force("org.jetbrains.kotlin:kotlin-stdlib-jdk7:2.0.21")
        force("org.jetbrains.kotlin:kotlin-stdlib-jdk8:2.0.21")
        force("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
        force("org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm:1.9.0")
        force("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    }
}

dependencies {
    implementation(project(":turbodl-core"))
    implementation(project(":turbodl-native"))
    implementation(project(":turbo-plugin-runtime"))
    implementation(project(":turbo-plugin-hls"))
    implementation(project(":turbo-plugin-bootstrap"))
    implementation(project(":turbo-plugin-js"))
    implementation(project(":turbo-plugin-parser"))
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("com.google.android.material:material:1.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
}
