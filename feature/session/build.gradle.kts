import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Sessão imersiva: contagem, captura, pulso e feedback ao vivo (SPEC §3.3, §5). Compose + Material 3.
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.pausa.android.feature.session"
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

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core:domain"))
    implementation(project(":core:design"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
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
