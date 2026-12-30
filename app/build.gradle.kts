plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// Sign-in needs the Firebase project's config file. Without it the app builds and runs as before,
// with no sign-in screen.
if (file("google-services.json").exists()) apply(plugin = "com.google.gms.google-services")

android {
    namespace = "com.spendpulse"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.spendpulse"
        minSdk = 26
        targetSdk = 34
        // The GitHub build number, so the admin page can tell which build a phone runs.
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "0.1.0"
        // 64-bit ARM only: every phone sold in the last several years. Add "armeabi-v7a" back
        // here if a friend has an old 32-bit phone that will not install the app.
        ndk { abiFilters += listOf("arm64-v8a") }
    }
    // Every build must be signed with the same key, or a phone refuses to update the app. The key
    // is kept in GitHub secrets, never in the repository; without it the throwaway debug key is used.
    signingConfigs {
        getByName("debug") {
            val keystore = System.getenv("SIGNING_KEYSTORE")
            if (!keystore.isNullOrBlank()) {
                storeFile = file(keystore)
                storePassword = System.getenv("SIGNING_PASSWORD")
                keyAlias = "spendpulse"
                keyPassword = System.getenv("SIGNING_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            // Strips every class and resource nothing uses. material-icons-extended ships
            // thousands of icons and the app uses a handful.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Installed straight from GitHub rather than the Play Store, so it is signed with
            // the debug key, exactly as the debug build was.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    packaging {
        // From Android 6 an APK may store native libraries uncompressed, which is what AGP does
        // by default, and that makes the file much bigger (the text reader's libraries are large).
        // Compressed, the file is smaller; the phone unpacks them at install.
        jniLibs { useLegacyPackaging = true }
        resources.excludes += listOf("/META-INF/{AL2.0,LGPL2.1}", "DebugProbesKt.bin",
            // Post-quantum tables that come along with the PDF reader and are never used.
            "org/bouncycastle/pqc/**")
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

// Room writes each schema version here so the next migration can be written against it.
ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    val bom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(bom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    // No-typing capture: on-device bill OCR and a no-permission UPI QR scanner.
    // The Play Services copy: the model is downloaded once by Google Play Services (see the
    // manifest meta-data) instead of being bundled in the APK, which is the biggest single saving.
    // To bundle it again for fully offline use: com.google.mlkit:text-recognition:16.0.1
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.1")
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    // Asks Play Services to download the bill reader: that is only automatic for Play Store installs.
    implementation("com.google.android.gms:play-services-base:18.5.0")
    implementation("androidx.compose.material:material-icons-extended")
    // Reads the text of bank statement PDFs on the phone, including password-protected ones.
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation(platform("com.google.firebase:firebase-bom:33.5.1"))
    implementation("com.google.firebase:firebase-auth")
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    testImplementation("junit:junit:4.13.2")
    // The real JSON library: the one in android.jar is an empty stub on a PC.
    testImplementation("org.json:json:20240303")
}
