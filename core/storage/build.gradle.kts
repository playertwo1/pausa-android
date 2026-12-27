import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Room, arquivos privados, criptografia e migração (SPEC §6, ADR-004).
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.pausa.android.core.storage"
    compileSdk =
        libs.versions.compileSdk
            .get()
            .toInt()

    defaultConfig {
        minSdk =
            libs.versions.minSdk
                .get()
                .toInt()
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

ksp {
    // Schemas Room versionados para testes de migração (SPEC §6.1).
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(project(":core:domain"))

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    implementation(libs.datastore.preferences)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.room.testing)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.robolectric)
}

// O Robolectric baixaria o android-all durante o teste, sem nova tentativa nem cache do Gradle.
// Aqui o Gradle resolve o arquivo e o teste roda sem rede.
val robolectricAndroidAll: Configuration by configurations.creating {
    isCanBeConsumed = false
    isTransitive = false
}

dependencies {
    robolectricAndroidAll(libs.robolectric.android.all)
}

class RobolectricOfflineArgs(
    @get:Classpath val androidAll: FileCollection,
) : CommandLineArgumentProvider {
    override fun asArguments() =
        listOf(
            "-Drobolectric.offline=true",
            "-Drobolectric.dependency.dir=${androidAll.singleFile.parent}",
        )
}

tasks.withType<Test>().configureEach {
    jvmArgumentProviders.add(RobolectricOfflineArgs(robolectricAndroidAll))
}
