import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.gms.google-services")
}

android {
    namespace = "com.example.flixora20"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.flixora20"
        minSdk = 23
        targetSdk = 35
        // GitHub Actions run numbers keep Android versionCode increasing on every CI build.
        // For each app update, bump versionName manually (2.0.0 -> 2.0.1 -> 2.0.2, etc.).
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 2
        versionName = "2.0.6"

        externalNativeBuild {
            cmake {
                cppFlags += "-std=c++17"
            }
        }
    }

    signingConfigs {
        create("release") {
            // Keep signing credentials optional during configuration so Debug builds do
            // not require production keystore secrets. Release CI supplies these values.
            val releaseStorePassword = providers.environmentVariable("ANDROID_KEYSTORE_PASSWORD").orNull
            val releaseStorePath = providers.environmentVariable("ANDROID_KEYSTORE_PATH").orNull
            val releaseKeyAlias = providers.environmentVariable("ANDROID_KEY_ALIAS").orNull
            val releaseKeyPassword = providers.environmentVariable("ANDROID_KEY_PASSWORD").orNull

            if (!releaseStorePath.isNullOrBlank()) {
                storeFile = file(releaseStorePath)
            }
            storePassword = releaseStorePassword.orEmpty()
            keyAlias = releaseKeyAlias.orEmpty()
            keyPassword = releaseKeyPassword?.takeIf { it.isNotEmpty() }
                ?: releaseStorePassword.orEmpty()
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            buildConfigField("boolean", "PLAYER_DIAGNOSTICS", "true")
        }
        release {
            buildConfigField("boolean", "PLAYER_DIAGNOSTICS", "false")
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/DEPENDENCIES",
                "/META-INF/LICENSE*",
                "/META-INF/NOTICE*"
            )
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.02.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.media3:media3-exoplayer:1.6.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.6.1")
    implementation("androidx.media3:media3-exoplayer-dash:1.6.1")
    implementation("androidx.media3:media3-exoplayer-smoothstreaming:1.6.1")
    implementation("androidx.media3:media3-exoplayer-rtsp:1.6.1")
    implementation("androidx.media3:media3-ui:1.6.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")

    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    implementation("com.google.firebase:firebase-messaging:25.1.3")
    implementation("com.google.firebase:firebase-auth:24.0.1")
    implementation("com.google.firebase:firebase-firestore:26.0.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
}

val decodeRobotoSlabFont by tasks.registering {
    val encodedFont = rootProject.layout.projectDirectory.file("font-assets/RobotoSlab-wght.ttf.base64")
    val outputFont = layout.projectDirectory.file("src/main/res/font/roboto_slab_variable.ttf")
    inputs.file(encodedFont)
    outputs.file(outputFont)
    doLast {
        outputFont.asFile.parentFile.mkdirs()
        outputFont.asFile.writeBytes(
            Base64.getMimeDecoder().decode(encodedFont.asFile.readText())
        )
    }
}

tasks.configureEach {
    if (name == "preBuild") {
        dependsOn(decodeRobotoSlabFont)
    }
}
