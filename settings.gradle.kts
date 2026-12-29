pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "GoldenSankalp8x"
include(":shared", ":androidApp", ":cursorFixture", ":rustApp")
