plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
val keyFile = System.getenv("ANDROID_KEYSTORE_PATH")
val storePass = System.getenv("ANDROID_KEYSTORE_PASSWORD")
val alias = System.getenv("ANDROID_KEY_ALIAS")
val keyPass = System.getenv("ANDROID_KEY_PASSWORD")?.takeIf { it.isNotBlank() } ?: storePass
val signingReady = listOf(keyFile, storePass, alias, keyPass).all { !it.isNullOrBlank() }
android {
    namespace = "com.lydiaperspective.meals"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.lydiaperspective.meals"
        minSdk = 26
        targetSdk = 35
        versionCode = providers.gradleProperty("releaseVersionCode").orNull?.toInt() ?: 1000
        versionName = providers.gradleProperty("releaseVersionName").orNull ?: "0.1.0"
    }
    signingConfigs {
        if (signingReady) create("release") {
            storeFile = file(requireNotNull(keyFile))
            storePassword = storePass
            keyAlias = alias
            keyPassword = keyPass
        }
    }
    buildTypes {
        debug { applicationIdSuffix = ".debug"; versionNameSuffix = "-debug" }
        release { if (signingReady) signingConfig = signingConfigs.getByName("release") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}
kotlin { jvmToolchain(17) }
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.04.01"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
