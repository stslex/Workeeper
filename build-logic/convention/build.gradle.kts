import org.gradle.api.tasks.testing.logging.TestExceptionFormat

plugins {
    `kotlin-dsl`
}

group = "io.github.stslex.workeeper.buildlogic"

val testPluginClasspath by configurations.creating {
    isCanBeConsumed = false
    attributes.attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
}

dependencies {
    compileOnly(libs.android.gradlePlugin)
    compileOnly(libs.kotlin.gradlePlugin)
    compileOnly(libs.kotlin.serialization)
    implementation(libs.ksp.gradlePlugin)
    compileOnly(libs.room.gradlePlugin)
    compileOnly(libs.android.tools.common)
    compileOnly(libs.cmp.gradlePlugin)
    compileOnly(libs.fbCrashlytics.gradlePlugin)
    compileOnly(libs.detekt.gradle)

    testImplementation(gradleTestKit())
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.launcher)
    testPluginClasspath(libs.kotlin.gradlePlugin)
    testPluginClasspath(libs.android.gradlePlugin)
    testPluginClasspath(libs.detekt.gradle)
    testPluginClasspath(libs.cmp.gradlePlugin)
}

tasks {
    test {
        useJUnitPlatform()
        if (providers.gradleProperty("ciVerification").orNull == "true") {
            outputs.upToDateWhen { false }
            outputs.doNotCacheIf("CI test execution is never cached") { true }
        }
        testLogging {
            events("failed")
            exceptionFormat = TestExceptionFormat.FULL
            showExceptions = true
            showCauses = true
            showStackTraces = true
        }
        val testKitDir = layout.buildDirectory.dir("test-kit")
        systemProperty("org.gradle.testkit.dir", testKitDir.get().asFile.absolutePath)
        doFirst {
            val dir = testKitDir.get().asFile.apply { mkdirs() }
            dir.resolve("gradle.properties").writeText(
                "org.gradle.jvmargs=-Xmx1536m -XX:MaxMetaspaceSize=768m -Dfile.encoding=UTF-8\n",
            )
        }
        systemProperty("workeeper.repository", rootProject.projectDir.parentFile.absolutePath)
        systemProperty("workeeper.gradleInstallation", gradle.gradleHomeDir!!.absolutePath)
        systemProperty("workeeper.junitClasspath", configurations.testRuntimeClasspath.get().asPath)
    }
    pluginUnderTestMetadata {
        pluginClasspath.from(testPluginClasspath)
    }

    validatePlugins {
        enableStricterValidation = true
        failOnWarning = true
    }
}

gradlePlugin {
    plugins {
        register("androidApplicationComposeCommon") {
            id = libs.plugins.convention.application.common.get().pluginId
            implementationClass = "AndroidApplicationComposeConventionPlugin"
        }
        register("androidApplicationComposeRelease") {
            id = libs.plugins.convention.application.store.get().pluginId
            implementationClass = "AndroidApplicationComposeConventionPlugin"
        }
        register("androidDevApplicationCompose") {
            id = libs.plugins.convention.application.dev.get().pluginId
            implementationClass = "AndroidDevApplicationComposeConventionPlugin"
        }
        register("androidWearApplication") {
            id = libs.plugins.convention.application.wear.get().pluginId
            implementationClass = "WearApplicationConventionPlugin"
        }
        register("androidLibrary") {
            id = libs.plugins.convention.androidLibrary.get().pluginId
            implementationClass = "AndroidLibraryConventionPlugin"
        }
        register("kmpLibrary") {
            id = libs.plugins.convention.kmpLibrary.get().pluginId
            implementationClass = "KmpLibraryConventionPlugin"
        }
        register("kmpComposeLibrary") {
            id = libs.plugins.convention.kmpComposeLibrary.get().pluginId
            implementationClass = "KmpComposeLibraryConventionPlugin"
        }
        register("composeLibrary") {
            id = libs.plugins.convention.composeLibrary.get().pluginId
            implementationClass = "AndroidLibraryComposeConventionPlugin"
        }
        register("roomLibrary") {
            id = libs.plugins.convention.roomLibrary.get().pluginId
            implementationClass = "RoomLibraryConventionPlugin"
        }
        register("lintConvention") {
            id = libs.plugins.convention.lint.get().pluginId
            implementationClass = "LintConventionPlugin"
        }
        register("ciVerification") {
            id = libs.plugins.convention.ciVerification.get().pluginId
            implementationClass = "io.github.stslex.workeeper.CiVerificationConventionPlugin"
        }
    }
}
