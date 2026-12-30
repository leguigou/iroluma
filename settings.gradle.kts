pluginManagement {
    repositories {
        if (providers.gradleProperty("iroluma.coreOnly").orNull != "true") google()
        mavenCentral()
        gradlePluginPortal()
    }
}

// `-Piroluma.coreOnly=true` compile et teste le moteur sans SDK Android ni dépôt Google
// (utile hors ligne ou dans un environnement restreint).
val coreOnly = providers.gradleProperty("iroluma.coreOnly").orNull == "true"

dependencyResolutionManagement {
    repositories {
        if (!coreOnly) google()
        mavenCentral()
    }
}

rootProject.name = "iroluma"

include(":core")
if (!coreOnly) include(":ui", ":engine-android", ":app")
