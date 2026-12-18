plugins {
    id("com.android.application")
    id("com.google.devtools.ksp")
}

android {
    namespace = "tw.orstudio.cleverline"
    compileSdk = 37
    defaultConfig {
        applicationId = "tw.orstudio.cleverline"
        minSdk = 28
        targetSdk = 36
        versionCode = 50
        versionName = "0.8.21-alpha"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildTypes.configureEach {
        isMinifyEnabled = true
        isShrinkResources = true
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
    buildFeatures { buildConfig = true }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    compileOnly("io.github.libxposed:api:102.0.0")
    implementation("com.highcapable.yukihookapi:yukihook-core:1.5.1")
    implementation("com.highcapable.yukihookapi:yukihook-runtime-libxposed:1.5.1")
    ksp("com.highcapable.yukihookapi:yukihook-compiler:1.5.1")
    implementation("org.luckypray:dexkit:2.3.0")
    implementation(project(":resolver"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.vaadin.external.google:android-json:0.0.20131108.vaadin1")
}
