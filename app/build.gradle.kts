import java.util.Properties

plugins {
    alias(libs.plugins.agp.app)
}

val releaseKeystoreProps = Properties().apply {
    val propsFile = rootProject.file("local.properties")
    if (propsFile.exists()) {
        propsFile.inputStream().use { load(it) }
    }
}

val uiPreview = providers.gradleProperty("uiPreview").orNull == "true"
val hasReleaseKeystore = !releaseKeystoreProps.getProperty("RELEASE_STORE_FILE").isNullOrBlank()

android {
    namespace = "io.github.yjrqz777.browserpicker"
    compileSdk = 37
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "io.github.yjrqz777.browserpicker"
        minSdk = 26
        targetSdk = 37
        versionCode = 2
        versionName = "1.1.0"
        manifestPlaceholders["appLabel"] = "@string/app_name"
    }

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = rootProject.file(
                    releaseKeystoreProps.getProperty("RELEASE_STORE_FILE")
                )
                storePassword = releaseKeystoreProps.getProperty("RELEASE_STORE_PASSWORD")
                keyAlias = releaseKeystoreProps.getProperty("RELEASE_KEY_ALIAS")
                keyPassword = releaseKeystoreProps.getProperty("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        // 用独立包名调试界面，保留手机上已授权的正式模块和配置。
        debug {
            if (uiPreview) {
                applicationIdSuffix = ".preview"
                manifestPlaceholders["appLabel"] = "BrowserPicker 预览"
            }
        }

        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles("proguard-rules.pro")
            // 在 local.properties 配置了正式签名时使用自己的 keystore；
            // 未配置时回退调试签名，保证本地仍可直接出包
            signingConfig = if (hasReleaseKeystore) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    buildFeatures {
        viewBinding = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    packaging {
        resources {
            merges += "META-INF/xposed/*"
            excludes += "**"
        }
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = false
    }
}

androidComponents.onVariants(androidComponents.selector().withBuildType("release")) { variant ->
    variant.outputs.forEach { output ->
        output.outputFileName.set(output.versionName.map { "BrowserPicker-v$it.apk" })
    }
}

if (uiPreview) {
    androidComponents.onVariants(androidComponents.selector().withBuildType("debug")) {
        it.packaging.resources.merges.set(emptySet())
    }
}

dependencies {
    compileOnly(libs.libxposed.api)
    implementation(libs.libxposed.service)
    testImplementation(libs.junit)
}
