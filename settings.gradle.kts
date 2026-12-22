pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        mavenCentral()
        exclusiveContent {
            forRepository { maven("https://api.xposed.info/") }
            filter { includeGroup("de.robv.android.xposed") }
        }
    }
}

rootProject.name = "ThemeFix"
include(":app")
