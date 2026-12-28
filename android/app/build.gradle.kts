import java.security.KeyStore

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

/* Signing: the release key from GitHub Secrets if present, otherwise the TEST key in this repo (never released) */
val ksFile = System.getenv("PM_KEYSTORE")?.let { file(it) } ?: file("../test.keystore")
fun env(k: String, d: String) = System.getenv(k)?.takeIf { it.isNotEmpty() } ?: d

/* The screens are index.html in the repo root. The web font link becomes a local file, so the app works offline. */
val webOut = layout.buildDirectory.dir("web")
val web = tasks.register<Copy>("web") {
    filteringCharset = "UTF-8"
    from("../../index.html") { filter { line -> line.replace(Regex("https://fonts\\.googleapis\\.com/[^\"]+"), "font.css") } }
    from("../../web")
    into(webOut)
}

android {
    namespace = "com.promyday.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.promyday.app"
        minSdk = 26
        targetSdk = 34
        versionCode = env("PM_VERSION_CODE", "1").toInt()
        versionName = "0.1." + env("PM_VERSION_CODE", "1")
    }
    signingConfigs {
        create("pm") {
            storeFile = ksFile
            val pass = env("PM_KS_PASS", "promyday-test")
            storePassword = pass; keyPassword = pass
            keyAlias = KeyStore.getInstance(ksFile, pass.toCharArray()).let { k -> k.aliases().toList().first { k.isKeyEntry(it) } }
        }
    }
    buildTypes {
        release { isMinifyEnabled = false; signingConfig = signingConfigs.getByName("pm"); ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") } }
        debug { ndk { abiFilters += listOf("x86_64") } }   // only for the automatic test
    }
    sourceSets["main"].assets.srcDir(webOut)
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    packaging { jniLibs { useLegacyPackaging = true } }   // compressed inside the APK: the download is about 20 MB smaller
    lint { checkReleaseBuilds = false; abortOnError = false }
}
tasks.named("preBuild") { dependsOn(web) }

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-ktx:1.9.2")
    implementation("androidx.fragment:fragment-ktx:1.8.2")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.webkit:webkit:1.11.0")
    implementation("com.google.mlkit:image-labeling:17.0.9")     // names a photographed thing, on the phone itself
    implementation("com.google.mlkit:text-recognition:16.0.1")   // reads note photos on the phone itself
}
