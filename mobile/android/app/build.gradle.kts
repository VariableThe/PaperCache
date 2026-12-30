plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// Opt-in debug identities preserve the installed previews and their data.
val isolatedSideMenuPreview = providers.gradleProperty("papercacheSideMenuPreview").map { it == "true" }.orElse(false)
val isolatedInputPreview = providers.gradleProperty("papercacheInputPreview").map { it == "true" }.orElse(false)
check(!(isolatedSideMenuPreview.get() && isolatedInputPreview.get())) { "Select only one debug preview identity." }

android {
    namespace = "com.papercache.mobile"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.papercache.mobile"
        minSdk = 24
        targetSdk = 35
        versionCode = 2
        versionName = "0.2.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            if (isolatedInputPreview.get()) {
                applicationIdSuffix = ".sidemenu.inputpreview"
                versionNameSuffix = "-input-preview"
                manifestPlaceholders["appName"] = "PaperCache Input Preview"
            } else if (isolatedSideMenuPreview.get()) {
                applicationIdSuffix = ".sidemenu.preview"
                versionNameSuffix = "-side-menu-preview"
                manifestPlaceholders["appName"] = "PaperCache Side Menu Preview"
            } else {
                applicationIdSuffix = ".preview"
                versionNameSuffix = "-preview"
                manifestPlaceholders["appName"] = "PaperCache Preview"
            }
        }
        release {
            manifestPlaceholders["appName"] = "PaperCache"
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    // Reuse the repository's desktop-generated legacy launcher sizes.
    sourceSets.getByName("main").res.srcDir(rootProject.file("../../src-tauri/icons/android"))
    buildFeatures {
        compose = true
    }

    sourceSets.getByName("androidTest").assets.srcDir(rootProject.file("../../sync/fixtures"))
}

androidComponents {
    onVariants(selector().withBuildType("debug")) { variant ->
        if (isolatedInputPreview.get()) variant.outputs.forEach { it.versionCode.set(3) }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}
