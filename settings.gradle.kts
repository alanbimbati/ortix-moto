pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "OrtixMoto"
include(":app")
// App di prova con il ponte finto delle mappe: non entra nell'APK di Ortix Moto.
include(":ponte-finto")
project(":ponte-finto").projectDir = file("prove/ponte-finto")
