import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    `kotlin-dsl`
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

gradlePlugin {
    plugins {
        register("robolectricOffline") {
            id = "pausa.robolectric.offline"
            implementationClass = "com.pausa.android.buildlogic.RobolectricOfflineConventionPlugin"
        }
    }
}
