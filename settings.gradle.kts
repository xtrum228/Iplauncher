pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolution {
    repositories { google(); mavenCentral() }
}
rootProject.name = "MyLauncher"
include(":app")
