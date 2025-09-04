plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.key1993.new_ptz_app_viewr"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.key1993.new_ptz_app_viewr"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    defaultConfig {
        externalNativeBuild {
            cmake {
                cppFlags += listOf(
                    "-std=c++17",
                    "-frtti",
                    "-fexceptions",
                    "-Wno-unused-parameter"
                )
                arguments += listOf(
                    "-DCMAKE_VERBOSE_MAKEFILE=ON",
                    "-DCMAKE_BUILD_TYPE=Debug"
                )
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    // Include prebuilt GStreamer .so libraries copied into jniLibs
    sourceSets {
        getByName("main") {
            jniLibs.srcDirs("src/main/jniLibs")
        }
    }
}

dependencies {

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.constraintlayout)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
    implementation("androidx.media3:media3-exoplayer-rtsp:1.4.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.4.1")
    implementation("androidx.media3:media3-datasource:1.4.1")
    // LibVLC for RTSP and RTP streams
    implementation("org.videolan.android:libvlc-all:3.6.0")
}

// Copy GStreamer native libs from user-provided SDK path into jniLibs
val gstRoot = "C:/gstreamer/Android/1.24.13/universal"

tasks.register<Copy>("copyGstLibs") {
    val targets = listOf("arm64-v8a")
    targets.forEach { abi ->
        // Core libs
        from("$gstRoot/lib/$abi") { include("*.so") }
        into("src/main/jniLibs/$abi")

        // Plugins directory expected by gst_android_init or GST_PLUGIN_PATH
        from("$gstRoot/lib/$abi/gstreamer-1.0") { include("*.so") }
        into("src/main/jniLibs/$abi/gstreamer-1.0")
    }
}

tasks.named("preBuild") { dependsOn("copyGstLibs") }