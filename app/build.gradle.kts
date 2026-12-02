plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.jetbrains.kotlin.android)
}

android {
    namespace = "com.example.llama"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.llama.aichat"

        minSdk = 33
        targetSdk = 36

        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android.txt"),
                "proguard-rules.pro"
            )
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

configurations.all {
    // Markwon 4.6.2 family is compiled against com.atlassian.commonmark:commonmark:0.13.0.
    // Both atlassian and org.commonmark jars use package org.commonmark — shipping both
    // causes NoSuchMethodError (ParserState.getLine) at runtime. Keep ONLY atlassian 0.13.
    exclude(group = "org.commonmark")
}

dependencies {
    implementation(libs.bundles.androidx)
    implementation(libs.material)
    implementation(libs.nanohttpd)
    implementation(libs.markwon.core)
    implementation(libs.markwon.syntax) {
        exclude(group = "org.jetbrains", module = "annotations-java5")
    }
    implementation(libs.markwon.latex)
    implementation(libs.markwon.tables)
    // atlassian GFM strikethrough (needed by markwon-html StrikeHandler); 0.13 matches core
    implementation("com.atlassian.commonmark:commonmark-ext-gfm-strikethrough:0.13.0")

    implementation(project(":lib"))

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
