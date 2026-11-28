import java.util.Properties

plugins {
    alias(libs.plugins.androidApplication)
}

// 发布签名信息放在 keystore.properties（随仓库提供，仅用于本模块）。
// 找不到时退回 debug 签名，方便别人直接编译调试。
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.isFile) f.inputStream().use { load(it) }
}
val hasReleaseKey = keystoreProps.getProperty("storeFile")?.let { rootProject.file(it).isFile } == true

android {
    namespace = "io.github.chqchshj.fuckcainiao"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.chqchshj.fuckcainiao"
        minSdk = 24
        targetSdk = 36
        // 独立包名从 1.0.0 起编号（旧包 io.github.duzhaokun123.fuckcainiao 的 0.3.x 不再沿用）
        versionCode = 1
        versionName = "1.0.0"
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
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
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (hasReleaseKey) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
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
