plugins {
    alias(libs.plugins.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    // Lo spazio dei nomi e il pacchetto restano quelli di VelociTrack 0.1.0: così l'app si aggiorna
    // sopra la vecchia e le sessioni restano.
    namespace = "com.velocitrack.app"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "com.velocitrack.app"
        minSdk = 25
        targetSdk = 36
        versionCode = 5
        versionName = "0.3.0"
        // MapLibre ha codice nativo: telefoni ARM a 64 e 32 bit, più x86_64 per l'emulatore.
        ndk { abiFilters += setOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }

    buildTypes {
        // La release esce non firmata: la firma la mette strumenti/compila-release.sh con la chiave
        // che sta fuori dal repository.
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    buildFeatures { compose = true; buildConfig = true }
    // Blocco di metadati cifrato per Google Play: qui non serve.
    dependenciesInfo { includeInApk = false; includeInBundle = false }
    packaging { resources.excludes += setOf("META-INF/*.version", "META-INF/LICENSE*", "META-INF/AL2.0", "META-INF/LGPL2.1", "DebugProbesKt.bin") }
    lint { disable += setOf("HardcodedText", "SetTextI18n") }

    sourceSets["main"].kotlin.srcDirs("src/main/kotlin")
    sourceSets["test"].kotlin.srcDirs("src/test/kotlin")
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.activity.compose)
    implementation(libs.androidx.core)
    implementation(libs.lifecycle.runtime)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.coroutines.android)
    implementation(libs.datastore.preferences)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.serialization.json)
    implementation(libs.maplibre)
    implementation(libs.okhttp)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
}
