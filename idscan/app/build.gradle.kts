import java.util.Properties
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) keystorePropsFile.inputStream().use { load(it) }
}
android {
    namespace = "com.saeed.idscan"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.saeed.idscan"
        minSdk = 26
        targetSdk = 35
        versionCode = 24
        versionName = "1.0.23"
        ndk { abiFilters += listOf("arm64-v8a") }
    }
    signingConfigs {
        if (keystorePropsFile.exists()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            if (keystorePropsFile.exists()) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { viewBinding = false; buildConfig = true }
    lint { abortOnError = false; checkReleaseBuilds = false }
    packaging {
        jniLibs {
            useLegacyPackaging = true
            pickFirsts += listOf("**/libjpeg.so", "**/libpng.so", "**/liblept.so")
        }
    }
}
dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("org.opencv:opencv:4.12.0")
    implementation("androidx.camera:camera-core:1.3.4")
    implementation("androidx.camera:camera-camera2:1.3.4")
    implementation("androidx.camera:camera-lifecycle:1.3.4")
    implementation("androidx.camera:camera-view:1.3.4")
    // Arabic on-device OCR: Tesseract (ML Kit has no Arabic model at all)
    implementation("com.github.adaptech-cz.Tesseract4Android:tesseract4android:4.8.0")
    // Latin/digits on-device OCR: ML Kit bundled model, no Play Services download
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.1")
    implementation("androidx.print:print:1.0.0")
}
