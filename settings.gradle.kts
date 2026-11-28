// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 zivke
pluginManagement {
    repositories {
        google()
        // No Gradle Plugin Portal: AGP is on Google's repository, and the Kotlin plugins and their markers are on
        // Maven Central (board I9).
        mavenCentral()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "SeedTag"
include(":core", ":app")
