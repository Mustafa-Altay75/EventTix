plugins {
    alias(libs.plugins.android.application)
    id("com.google.gms.google-services")
}

android {
    namespace = "com.eventtix.app"
    compileSdk {
        version = release(37)
        buildFeatures {
            viewBinding = true
        }
    }

    defaultConfig {
        applicationId = "com.eventtix.app"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    dependencies {

        // Firebase
        implementation(platform("com.google.firebase:firebase-bom:35.2.0"))
        implementation("com.google.firebase:firebase-auth")
        implementation("com.google.firebase:firebase-firestore")

        // Web API Çağrıları İçin (Retrofit + Gson)
        implementation("com.squareup.retrofit2:retrofit:3.0.0")
        implementation("com.squareup.retrofit2:converter-gson:3.0.0")

        // İnternetten Afiş ve QR Kod Görseli Yüklemek İçin (Coil)
        implementation("io.coil-kt:coil:2.7.0")

        // GPS Sensörü
        implementation("com.google.android.gms:play-services-location:21.4.0")

        // Admin Analitik Grafikleri (MPAndroidChart)
        implementation("com.github.PhilJay:MPAndroidChart:v3.1.0")

        // Ücretsiz OpenStreetMap Harita (OSMDroid)
        implementation("org.osmdroid:osmdroid-android:6.1.20")
    }
}