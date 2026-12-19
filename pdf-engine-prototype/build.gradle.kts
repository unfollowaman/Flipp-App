plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.example.pdfprototype"
    compileSdk { version = release(36) { minorApiLevel = 1 } }

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

configurations.all {
    resolutionStrategy.eachDependency {
        // Override PdfBox-Android 2.0.27.0's stale transitive Bouncy Castle 1.72 inside the prototype ONLY.
        if (requested.group == "org.bouncycastle" && requested.name.endsWith("-jdk15to18")) {
            useVersion(libs.versions.bouncycastle.get())
            because("Evaluate PdfBox-Android with patched Bouncy Castle 1.87 in isolated prototype")
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.core)

    // Candidate 1 (production baseline for side-by-side comparison only)
    implementation(libs.itextg)
    implementation(libs.spongycastle.prov)
    implementation(libs.spongycastle.pkix)

    // Candidate 2 (isolated evaluation only; :app does NOT depend on this module)
    implementation(libs.pdfbox.android)
    implementation(libs.bcprov.jdk15to18)
    implementation(libs.bcpkix.jdk15to18)
    implementation(libs.bcutil.jdk15to18)

    testImplementation(libs.junit)
    testImplementation(libs.androidx.core)
    testImplementation(libs.androidx.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
}

tasks.withType(Test::class.java).configureEach {
    maxHeapSize = "1536m"
    testLogging {
        showStandardStreams = true
    }
    systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2/")
    systemProperty("robolectric.dependency.repo.id", "google-maven-central")
}
