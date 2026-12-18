pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // nanojson (dependency of NewPipe Extractor), built from source
        maven(url = uri("${rootDir}/localrepo"))
    }
}
rootProject.name = "SongTV"
include(":app", ":benchmark")
// P2: modular architecture
include(":core:model", ":core:designsystem", ":core:storage", ":core:provider", ":core:data", ":provider:cinemeta", ":provider:youtube", ":provider:stremio", ":provider:jellyfin", ":provider:subsonic", ":provider:radio")
