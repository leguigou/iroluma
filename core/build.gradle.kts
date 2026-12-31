import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvm { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            api(libs.coroutines.core)
            api(libs.serialization.json)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.coroutines.test)
        }
    }
}

tasks.withType<Test>().configureEach {
    inputs.dir(rootDir.resolve("ui/src/commonMain/composeResources")).withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("iroluma.root", rootDir.absolutePath)
    providers.gradleProperty("writeSite").orNull?.let { systemProperty("iroluma.writeSite", it) }
    inputs.files(rootDir.resolve("site/assets/moteur.json"), rootDir.resolve("tools/films-exemple.json")).withPathSensitivity(PathSensitivity.RELATIVE)
    providers.gradleProperty("shaderLabOut").orNull?.let { systemProperty("iroluma.shaderLabOut", it) }
}

