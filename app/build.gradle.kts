plugins {
    alias(libs.plugins.androidApplication)
}

android {
    namespace = "io.github.duzhaokun123.fuckcainiao"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.duzhaokun123.fuckcainiao"
        minSdk = 24
        targetSdk = 36
        versionCode = 14
        versionName = "0.3.4"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    buildFeatures {
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    packaging.resources.excludes.add("**")
}

kotlin {
    // 不强制 JDK 11 toolchain：用当前运行的 JDK 编译，产出 JVM 11 字节码。
    // 这样本地和 CI 都只要一个 JDK 21（AGP 9 的最低要求），不用另装 JDK 11。
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
    }
}

dependencies {
    compileOnly(libs.xposed.api)
    implementation(libs.ezXHelper)

}