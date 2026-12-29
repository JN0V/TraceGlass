// Tests that need Android itself, its screens or its classes, run on the JVM by Robolectric.
// A module takes them with:
//   apply(from = rootProject.file("gradle/robolectric.gradle.kts"))
//   android { testOptions { unitTests.isIncludeAndroidResources = true } }
// They are JUnit 4 classes, run beside the JUnit 5 ones, in the debug and the release tests alike.

// The Android 15 (SDK 35) that Robolectric 4.16 runs the tests on, fetched by Gradle with its
// retries and its cache. Robolectric would fetch it itself while the tests run, with no retry.
// It changes with Robolectric's version.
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
    systemProperty("robolectric.offline", "true")
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        listOf("-Drobolectric.dependency.dir=${dir.get().absolutePath}")
    })
}

dependencies {
    "robolectricRuntime"("org.robolectric:android-all-instrumented:15-robolectric-13954326-i7")

    "testImplementation"("org.robolectric:robolectric:4.16")
    "testImplementation"("junit:junit:4.13.2")
    "testRuntimeOnly"("org.junit.vintage:junit-vintage-engine:5.11.4")
    // Their versions come from the module's Compose BOM. The manifest declares the empty activity
    // createComposeRule() starts; a test dependency, it never reaches the app.
    "testImplementation"("androidx.compose.ui:ui-test-junit4")
    "testImplementation"("androidx.compose.ui:ui-test-manifest")
}
