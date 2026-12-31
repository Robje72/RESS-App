import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Het buildnummer; GitHub Actions leest het uit README.md, zodat de nummering niet van de repository afhangt.
val buildNumber = System.getenv("BUILD_NUMBER") ?: "1"

// De sleutel staat nooit in de repository. GitHub Actions zet hem klaar uit de afgeschermde secrets; zonder sleutel is een release niet ondertekend.
val keystorePath: String? = System.getenv("RELEASE_KEYSTORE_FILE")

android {
    namespace = "com.victronapp"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.victronapp"
        minSdk = 26
        targetSdk = 35
        versionCode = buildNumber.toInt()
        // De versienaam staat alleen in tools/versie.txt; het buildnummer (versionCode) telt door
        versionName = rootProject.file("tools/versie.txt").readText().trim()
        val today = LocalDate.now(ZoneId.of("Europe/Amsterdam"))
            .format(DateTimeFormatter.ofPattern("dd-MM-yyyy"))
        buildConfigField("String", "RELEASE_DATE", "\"$today\"")
    }

    signingConfigs {
        if (keystorePath != null) create("release") {
            storeFile = file(keystorePath)
            storePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")
            keyAlias = "ress"
            keyPassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += setOf(
                "META-INF/INDEX.LIST",
                "META-INF/io.netty.versions.properties",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
            )
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.glance:glance-appwidget:1.1.1")
    implementation("androidx.glance:glance-material3:1.1.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    implementation("com.hivemq:hivemq-mqtt-client:1.3.3")
}
