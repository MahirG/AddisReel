plugins { id("com.android.application") }
android {
    namespace = "et.addisreel.studio"
    compileSdk = 35
    defaultConfig {
        applicationId = "et.addisreel.studio"
        minSdk = 24
        targetSdk = 35
        versionCode = 7
        versionName = "2.3.0"
    }
    signingConfigs {
        create("production") {
            val path = System.getenv("ADDISREEL_KEYSTORE_PATH")
            if (!path.isNullOrBlank()) {
                storeFile = file(path)
                storePassword = System.getenv("ADDISREEL_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ADDISREEL_KEY_ALIAS")
                keyPassword = System.getenv("ADDISREEL_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("production")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}


dependencies {
    implementation("androidx.media3:media3-transformer:1.5.1")
    implementation("androidx.core:core:1.13.1")
    testImplementation("junit:junit:4.13.2")
}
