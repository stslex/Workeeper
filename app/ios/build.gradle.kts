import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest

plugins {
    alias(libs.plugins.convention.kmpComposeLibrary)
    alias(libs.plugins.metro)
}

compose.resources {
    packageOfResClass = "io.github.stslex.workeeper.app.ios.resources"
}

kotlin {
    targets.withType<KotlinNativeTarget>().configureEach {
        binaries.framework {
            baseName = "WorkeeperKit"
            isStatic = true
            binaryOption("bundleId", "io.github.stslex.workeeper.kit")
        }
    }

    sourceSets {
        val fixtureOwner = if (providers.gradleProperty("workeeper.iosReplacementFixture").orNull == "true") {
            check(providers.environmentVariable("CONFIGURATION").orNull == "Debug")
            check(providers.environmentVariable("PLATFORM_NAME").orNull == "iphonesimulator")
            "iosSimulatorArm64Main"
        } else {
            "iosSimulatorArm64Test"
        }
        getByName(fixtureOwner).kotlin.srcDir("src/iosReplacementFixture/kotlin")
        iosMain.dependencies {
            api(project(":app:common"))
            api(project(":core:core"))
            api(project(":core:data:database"))
            api(project(":core:data:backup:api"))
            implementation(project(":core:data:dataStore"))
            implementation(libs.androidx.sqlite.bundled)
            implementation(libs.androidx.room.runtime)
            implementation(project(":core:data:exercise"))
            implementation(project(":core:ui:kit"))
            implementation(project(":core:ui:mvi"))
        }
        iosTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.androidx.datastore.preferences.core)
            implementation(libs.cmp.ui.test)
            implementation(libs.coroutine.test)
        }
    }
}

tasks.withType<KotlinNativeSimulatorTest>().configureEach {
    mustRunAfter(":core:data:database:iosSimulatorArm64Test")
    val ownedDevice = providers.environmentVariable("WORKEEPER_DATABASE_TEST_SIMULATOR").orNull
    if (ownedDevice != null) {
        device.set(ownedDevice)
        standalone.set(false)
        environment("SIMCTL_CHILD_WORKEEPER_DATABASE_TEST_SIMULATOR", ownedDevice)
    }
}
