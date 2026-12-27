import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Módulo de composição (SPEC §3.1). Sem permissões aqui além das de app/src/main/AndroidManifest.xml.
// Flavors (SPEC §9): `standard` permite download de modelo (INTERNET só em src/standard);
// `offline` não tem INTERNET e não baixa modelo.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.pausa.android"
    compileSdk =
        libs.versions.compileSdk
            .get()
            .toInt()

    defaultConfig {
        applicationId = "com.pausa.android"
        minSdk =
            libs.versions.minSdk
                .get()
                .toInt()
        targetSdk =
            libs.versions.targetSdk
                .get()
                .toInt()
        versionCode = 3
        versionName = "0.1.0-alpha.3"
    }

    signingConfigs {
        create("release") {
            val ksPath = System.getenv("PAUSA_KEYSTORE_PATH")
            if (!ksPath.isNullOrBlank()) {
                storeFile = file(ksPath)
                storePassword = System.getenv("PAUSA_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("PAUSA_KEY_ALIAS")
                keyPassword = System.getenv("PAUSA_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            val ksPath = System.getenv("PAUSA_KEYSTORE_PATH")
            if (!ksPath.isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    flavorDimensions += "distribution"

    productFlavors {
        create("offline") {
            dimension = "distribution"
            applicationIdSuffix = ".offline"
            buildConfigField("boolean", "ALLOW_MODEL_DOWNLOAD", "false")
        }
        create("standard") {
            dimension = "distribution"
            buildConfigField("boolean", "ALLOW_MODEL_DOWNLOAD", "true")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        // Aborta o build em caso de erro de lint e analisa todos os módulos dependentes do projeto,
        // gerando relatórios HTML e XML para inspeção local e no CI.
        abortOnError = true
        checkDependencies = true
        htmlReport = true
        xmlReport = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // Módulos do projeto (SPEC §3.1).
    implementation(project(":core:domain"))
    implementation(project(":core:metrics"))
    implementation(project(":core:audio"))
    implementation(project(":core:asr"))
    implementation(project(":core:storage"))
    implementation(project(":core:design"))
    implementation(project(":feature:onboarding"))
    implementation(project(":feature:session"))
    implementation(project(":feature:report"))
    implementation(project(":feature:history"))
    implementation(project(":feature:settings"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.navigation.compose)
    implementation(libs.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)

    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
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
