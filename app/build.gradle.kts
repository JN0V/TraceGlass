plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
}

// The release version comes from release.yml (TRACEGLASS_VERSION_NAME, e.g. "1.2.3", one
// patch above the last release): versionCode = major * 10000 + minor * 100 + patch, so it only goes up.
val givenVersionName: String? = System.getenv("TRACEGLASS_VERSION_NAME")?.takeIf { it.isNotBlank() }
val releaseVersionName: String = givenVersionName ?: "0.1.0-dev"
val releaseVersionCode: Int = run {
    val parts = releaseVersionName.substringBefore('-').split('.').map { it.toIntOrNull() }
    if (parts.size == 3 && parts.all { it != null && it in 0..99 }) {
        parts[0]!! * 10000 + parts[1]!! * 100 + parts[2]!!
    } else if (givenVersionName != null) {
        throw GradleException(
            "TRACEGLASS_VERSION_NAME '$givenVersionName' is not major.minor.patch with each part 0..99; " +
                "refusing to build a release whose versionCode would not go up."
        )
    } else {
        1
    }
}

android {
    namespace = "io.github.jn0v.traceglass"
    // The NDK whose strip tool takes the debug symbols out of the native libraries.
    ndkVersion = libs.versions.ndk.get()

    defaultConfig {
        applicationId = "io.github.jn0v.traceglass"
        targetSdk = 36
        versionCode = releaseVersionCode
        versionName = releaseVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables.generatedDensities?.clear()
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Phones only: x86_64 serves the emulator, which runs the debug build.
            ndk {
                abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            }
            // No signingConfig: Gradle never holds the key. The APK comes out unsigned, and
            // release.yml signs it in a job of its own.
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

}

// MinSdkDocsTest and ReleaseSigningTest read these files of the repository at run time.
// Declared as inputs, a change to one of them alone reruns the unit tests instead of
// leaving them UP-TO-DATE (or taken from the build cache) with the old result.
tasks.withType<Test>().configureEach {
    inputs.files(
        rootProject.file("README.md"),
        rootProject.file("docs/index.md"),
        rootProject.file("docs/project-overview.md"),
        rootProject.file("build.gradle.kts"),
        rootProject.file(".github/workflows/release.yml"),
        file("build.gradle.kts")
    )
        .withPropertyName("repositoryFilesReadByTests")
        .withPathSensitivity(PathSensitivity.RELATIVE)
}

tasks.whenTaskAdded {
    if (name.contains("ArtProfile")) {
        enabled = false
    }
}

// The same for NetworkUseTest, which reads what the app may do on the network.
tasks.withType<Test>().configureEach {
    inputs.files(file("src/main/AndroidManifest.xml"), file("src/main/res/xml/network_security_config.xml"))
        .withPropertyName("networkFilesReadByTests")
        .withPathSensitivity(PathSensitivity.RELATIVE)
}

apply(from = rootProject.file("gradle/robolectric.gradle.kts"))

dependencies {
    implementation(project(":core:camera"))
    implementation(project(":core:cv"))
    implementation(project(":core:session"))
    implementation(project(":feature:tracing"))
    implementation(project(":feature:onboarding"))
    implementation(project(":feature:timelapse"))
    implementation(project(":feature:update"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.koin.android)
    implementation(libs.koin.androidx.compose)

    testImplementation(libs.junit5.api)
    testRuntimeOnly(libs.junit5.engine)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

