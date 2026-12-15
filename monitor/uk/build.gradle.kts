plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "it.simulafranz.uk"
    compileSdk = 34
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    // ANDROID (target 34, 14/12): stessi falsi positivi già spenti nelle due app (audit 26/11): textAlignment UIKit, viste solo da codice
    lint { disable += setOf("WrongConstant", "ViewConstructor") }
}
// ANDROID (registro tecnico 13/12): SFRegistro (cuore, Kotlin puro) per il registro tecnico di monitor e controller
dependencies { implementation(project(":core-state")) }
