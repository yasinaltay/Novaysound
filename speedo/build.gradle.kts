plugins {
    id("com.android.application") version "8.9.1"
    id("org.jetbrains.kotlin.android") version "2.1.20"
}

// Novay Hız: Android Auto hız göstergesi. Auto, bir uygulamadan hem müzik hem navigasyon
// simgesi göstermediği için Novay Sound'dan ayrı bir uygulama. Play Console dahili test
// kanalından kurulur (Auto, elle kurulan şablonlu uygulamaları göstermiyor).
android {
    namespace = "com.novay.speed"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.novay.speed"
        minSdk = 26
        targetSdk = 36
        versionCode = 10
        versionName = "2.8.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Arkadaki Google haritası: anahtar GitHub'da MAPS_API_KEY olarak durur, yoksa harita seçeneği kapalı kalır
        val mapsKey = System.getenv("MAPS_API_KEY").orEmpty()
        manifestPlaceholders["mapsKey"] = mapsKey
        buildConfigField("boolean", "HAS_MAPS", mapsKey.isNotBlank().toString())
    }

    // Play'e yükleme anahtarı: Novay Sound ile aynı (CI'da app/release.jks)
    val releaseKeystore = file("../app/release.jks")
    signingConfigs {
        if (releaseKeystore.exists()) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = "novaysound"
                keyPassword = System.getenv("KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { buildConfig = true }
    testOptions { unitTests.isIncludeAndroidResources = true }
}

dependencies {
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.car.app:app:1.7.0")
    implementation("androidx.car.app:app-projected:1.7.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.media3:media3-session:1.11.1")
    implementation("com.google.android.gms:play-services-maps:20.0.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core-ktx:1.6.1")
    testImplementation("androidx.car.app:app-testing:1.7.0")

    // Sanal telefonda araba ekranı testi: src/androidTest
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    // Robolectric gerçek (sanal) telefonda çalışmaz, sadece Auto taklidi lazım
    androidTestImplementation("androidx.car.app:app-testing:1.7.0") { exclude(group = "org.robolectric") }
}
