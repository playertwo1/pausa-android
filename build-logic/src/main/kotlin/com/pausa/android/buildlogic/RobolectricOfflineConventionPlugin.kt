package com.pausa.android.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.file.FileCollection
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.withType
import org.gradle.process.CommandLineArgumentProvider

/**
 * Configura o Robolectric para resolver `android-all` via cache do Gradle e rodar offline,
 * sem downloads de rede durante a execução de testes unitários.
 */
class RobolectricOfflineConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            val robolectricAndroidAll =
                configurations.create("robolectricAndroidAll") {
                    isCanBeConsumed = false
                    isTransitive = false
                }

            val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")
            dependencies {
                add(robolectricAndroidAll.name, libs.findLibrary("robolectric-android-all").get())
            }

            tasks.withType<Test>().configureEach {
                jvmArgumentProviders.add(RobolectricOfflineArgs(robolectricAndroidAll))
            }
        }
    }
}

internal class RobolectricOfflineArgs(
    @get:Classpath val androidAll: FileCollection,
) : CommandLineArgumentProvider {
    override fun asArguments(): List<String> =
        listOf(
            "-Drobolectric.offline=true",
            "-Drobolectric.dependency.dir=${androidAll.singleFile.parent}",
        )
}
