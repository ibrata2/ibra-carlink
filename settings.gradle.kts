pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "IBRA-CARLINK"
include(":app")
// iPhone receiver (AirPlay): based on jqssun/android-airplay-server + UxPlay (GPL-3.0)
include(":airplay")
