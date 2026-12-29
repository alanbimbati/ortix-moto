// App di prova, mai da pubblicare: si finge Ortix Mappe (stesso pacchetto e stessa authority del ponte)
// e serve una mappa inventata. Serve a provare Ortix Moto senza Ortix Mappe vera (docs/ponte-mappe.md).
plugins { alias(libs.plugins.android) }

android {
    namespace = "it.ortix.ponte.finto"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "it.ortix.mappe"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "finta"
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
