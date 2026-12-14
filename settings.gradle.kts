rootProject.name = "WikWok"

pluginManagement {
    repositories {
        google {
            content { 
              	includeGroupByRegex("com\\.android.*")
              	includeGroupByRegex("com\\.google.*")
              	includeGroupByRegex("androidx.*")
              	includeGroupByRegex("android.*")
            }
        }
        gradlePluginPortal()
        mavenCentral()
        maven("https://packages.jetbrains.team/maven/p/cmp/dev")
    }
}

dependencyResolutionManagement {
    repositories {
        google {
            content { 
              	includeGroupByRegex("com\\.android.*")
              	includeGroupByRegex("com\\.google.*")
              	includeGroupByRegex("androidx.*")
              	includeGroupByRegex("android.*")
            }
        }
        // Restrict the Google Cloud Maven Central mirror to Haze artifacts.
        maven("https://maven-central.storage-download.googleapis.com/maven2/") {
            content { includeGroup("dev.chrisbanes.haze") }
        }
        mavenCentral()
        maven("https://packages.jetbrains.team/maven/p/cmp/dev")
    }
}
include(":sharedUI")
include(":androidApp")
include(":desktopApp")
include(":webApp")

