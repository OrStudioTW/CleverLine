plugins {
    id("com.android.application")
    kotlin("android")
}

android {
    namespace = "tw.orstudio.cleverline"
    compileSdk = 36
    defaultConfig {
        applicationId = "tw.orstudio.cleverline"
        minSdk = 28
        targetSdk = 36
        versionCode = 15
        versionName = "0.5.1-alpha"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildTypes { getByName("release") { isMinifyEnabled = false } }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    compileOnly("io.github.libxposed:api:102.0.0")
    implementation("org.luckypray:dexkit:2.3.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("io.github.libxposed:api:102.0.0")
}
