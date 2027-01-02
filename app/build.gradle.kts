plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
}

// Mises à jour intégrées pour l'APK du site, achats Google pour la version Google Play (-Piroluma.store=play).
val channel = if (providers.gradleProperty("iroluma.store").orNull == "play") "play" else "site"

// Numéro de version croissant fourni par la CI (GITHUB_RUN_NUMBER) : les APK successifs s'installent par-dessus.
val buildNumber = providers.environmentVariable("GITHUB_RUN_NUMBER").map { it.toInt() }.getOrElse(1)

android {
    namespace = "com.iroluma.app"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.iroluma.camera"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = buildNumber
        versionName = "0.1.0"
        // L'adresse du site n'est écrite que dans Site.kt.
        manifestPlaceholders["siteHost"] = Regex("HOST = \"([^\"]+)\"").find(rootProject.file("core/src/commonMain/kotlin/com/iroluma/core/data/Site.kt").readText())!!.groupValues[1]
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    androidResources { localeFilters += listOf("en", "fr", "es", "it", "de", "ja") }

    signingConfigs {
        // Clé de développement publique et partagée : elle permet de mettre à jour un APK debug sans désinstaller.
        // Elle ne signe jamais une version destinée à une boutique.
        getByName("debug") {
            storeFile = file("debug.keystore"); storePassword = "android"; keyAlias = "androiddebugkey"; keyPassword = "android"
        }
        val store = providers.environmentVariable("IROLUMA_KEYSTORE").orNull
        if (store != null) create("release") {
            storeFile = file(store)
            storePassword = providers.environmentVariable("IROLUMA_KEYSTORE_PASSWORD").orNull
            keyAlias = providers.environmentVariable("IROLUMA_KEY_ALIAS").orNull
            keyPassword = providers.environmentVariable("IROLUMA_KEY_PASSWORD").orNull
        }
    }

    buildTypes {
        debug { applicationIdSuffix = ".debug"; signingConfig = signingConfigs.getByName("debug") }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    // `online` : les échanges avec le site, communs aux deux versions. `site` et `play` : ce qui les sépare.
    sourceSets["main"].kotlin.srcDirs("src/online/kotlin", "src/$channel/kotlin")
    sourceSets["test"].kotlin.srcDir("src/${channel}Test/kotlin")
    androidComponents.onVariants { it.sources.manifests.addStaticManifestFile("src/online/AndroidManifest.xml") }
    if (channel == "site") {
        sourceSets["main"].res.srcDir("src/site/res")
        androidComponents.onVariants { it.sources.manifests.addStaticManifestFile("src/site/AndroidManifest.xml") }
    }

    // Le modèle de visage pèse 13 Mo de plus pour les processeurs x86, disparus des téléphones : sans lui, seul l'objectif Idol 85 y perd son maquillage.
    androidComponents.onVariants(androidComponents.selector().withBuildType("release")) { it.packaging.jniLibs.excludes.add("lib/x86*/libtensorflowlite_jni.so") }

    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions { unitTests { isIncludeAndroidResources = true; all { it.maxHeapSize = "3g"; it.systemProperty("robolectric.pixelCopyRenderMode", "hardware") } } }
    lint { abortOnError = true; checkReleaseBuilds = false; disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "OldTargetApi") }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":ui"))
    implementation(project(":engine-android"))
    implementation(libs.androidx.core)
    implementation(libs.activity.compose)
    implementation(libs.coroutines.android)
    // Envoie d'elle-même des statistiques à Google : seulement là où l'on peut acheter.
    if (channel == "play") implementation(libs.billing)
    implementation(libs.zxing)

    // Google Play Billing tire une version de Fragment trop ancienne pour les demandes d'autorisation.
    constraints { implementation(libs.androidx.fragment) }
    testImplementation(kotlin("test-junit"))
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.androidx.test.junit)

    androidTestImplementation(kotlin("test-junit"))
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.media3.transformer)
    androidTestImplementation(libs.media3.common)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.test.junit)
}
