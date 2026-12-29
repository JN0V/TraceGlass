plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "io.github.jn0v.traceglass.feature.onboarding"

    buildFeatures {
        compose = true
    }

    // OnboardingLayoutTest renders the walkthrough on the JVM (Robolectric) with its strings.
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

// SetupGuideViewModelTest checks that the marker sheet the setup guide links to is in the
// repository. Declared as an input, renaming or removing it alone reruns the unit tests
// instead of leaving them UP-TO-DATE (or taken from the build cache) with the old result.
tasks.withType<Test>().configureEach {
    inputs.files(rootProject.file("docs/aruco-markers-a4.pdf"))
        .withPropertyName("markerSheetReadByTests")
        .withPathSensitivity(PathSensitivity.RELATIVE)
}

// The Android runtime of the Robolectric tests (OnboardingLayoutTest, SDK 35), fetched by Gradle
// with its retries and its cache, instead of by Robolectric itself from Maven Central while the
// tests run, with no retry: CI's build went red on Maven Central's 429 (Too Many Requests).
val robolectricRuntime: Configuration by configurations.creating {
    isTransitive = false
}

val robolectricRuntimeJars = tasks.register<Sync>("robolectricRuntimeJars") {
    from(robolectricRuntime)
    into(layout.buildDirectory.dir("robolectric-runtime"))
}

tasks.withType<Test>().configureEach {
    dependsOn(robolectricRuntimeJars)
    val dir = robolectricRuntimeJars.map { it.destinationDir }
    inputs.files(robolectricRuntime).withPropertyName("robolectricRuntime").withNormalizer(ClasspathNormalizer::class)
    // Offline: Robolectric takes its runtime from the folder, and never downloads it.
    systemProperty("robolectric.offline", "true")
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        listOf("-Drobolectric.dependency.dir=${dir.get().absolutePath}")
    })
}

dependencies {
    robolectricRuntime(libs.robolectric.android.all.sdk35)

    implementation(project(":core:session"))
    implementation(project(":core:camera"))
    implementation(project(":core:cv"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.view)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.koin.android)
    implementation(libs.koin.androidx.compose)
    implementation(libs.coil.compose)

    testImplementation(libs.junit5.api)
    testRuntimeOnly(libs.junit5.engine)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.junit4)
    testRuntimeOnly(libs.junit5.vintage.engine)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    // The ComponentActivity createComposeRule() starts, in the debug and the release unit tests
    // alike (`./gradlew test` runs both); a test dependency, it never reaches the app.
    testImplementation(libs.androidx.compose.ui.test.manifest)

    debugImplementation(libs.androidx.compose.ui.tooling)
}

