plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "be.canonhub"
    compileSdk = 35

    defaultConfig {
        applicationId = "be.canonhub"
        minSdk = 29
        targetSdk = 35
        versionCode = 87
        versionName = "3.6.0"
        ndk { abiFilters += "arm64-v8a" }
    }

    // Pilote Gutenprint (C) : prébuilt dans src/main/jniLibs (workflow native.yml, utilisé par CodePilot),
    // sinon compilé si la CI a préparé app/src/main/cpp/gp. Jamais les deux (doublon libcanonjni.so).
    val prebuiltJni = file("src/main/jniLibs/arm64-v8a/libcanonjni.so").exists()
    if (!prebuiltJni && file("src/main/cpp/gp/lib/libgutenprint.a").exists()) {
        externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt") } }
        // Même NDK que celui qui a compilé Gutenprint ; le nom du dossier est son numéro de version.
        System.getenv("ANDROID_NDK_LATEST_HOME")?.let { ndkPath = it; ndkVersion = file(it).name }
    }

    signingConfigs {
        getByName("debug") {
            // Clé fixe : sans elle, chaque build CI a une clé différente et la mise à jour échoue.
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        // Clé perso (anti-Play Protect) : fichier décodé par la CI depuis le secret KEYSTORE_B64.
        val ks = file(System.getenv("RELEASE_KEYSTORE") ?: "release.jks")
        if (ks.exists()) create("release") {
            storeFile = ks
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = System.getenv("KEY_ALIAS") ?: "imprimo"
            keyPassword = System.getenv("KEYSTORE_PASSWORD")
        }
    }

    buildTypes {
        release {
            // Sans secret (build local) : clé debug, pour que la compilation passe quand même.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            // R8 : code et ressources inutilisés retirés. Noms conservés (préférences, JNI, OpenCV).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    // OpenCV et Gutenprint peuvent embarquer chacun la bibliothèque C++ partagée.
    packaging {
        jniLibs { pickFirsts += "**/libc++_shared.so" }
    }
    // Tests unitaires JVM : les appels Android non simulés renvoient des valeurs par défaut.
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.print:print:1.0.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.google.zxing:core:3.5.3")
    // Détection des documents sur la vitre (natif, arm64 seulement via abiFilters).
    implementation("org.opencv:opencv:4.10.0")
    testImplementation("junit:junit:4.13.2")
}
