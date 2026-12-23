import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
}

// Optional release signing. Put a `keystore.properties` file next to this
// project's settings.gradle.kts (it is git-ignored) with:
//   storeFile=/absolute/path/to/your.keystore
//   storePassword=...
//   keyAlias=...
//   keyPassword=...
// Without it, release builds are signed with the local debug key so they can
// still be installed by hand.
val keystoreProps =
  Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
  }

val proUnlocked = (project.findProperty("proUnlocked") as String?).toBoolean()

// What goes to Google Play must never have Pro open for everyone.
if (proUnlocked) {
  gradle.taskGraph.whenReady {
    val bundle = allTasks.firstOrNull { it.project == project && it.name.startsWith("bundle") && it.name.endsWith("Release") }
    if (bundle != null) throw GradleException("Don't build a bundle for Google Play with -PproUnlocked=true")
  }
}

android {
  namespace = "app.plainscan"
  compileSdk {
    version = release(37) { minorApiLevel = 2 }
  }
  defaultConfig {
    // The id on Google Play: permanent once published. The Kotlin code keeps the
    // working name's package (`namespace` above).
    applicationId = "com.escaneaya.app"
    minSdk = 24
    targetSdk = 37
    versionCode = 8
    versionName = "1.4.0"
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    // `-PproUnlocked=true` makes a copy with EscaneaYA Pro open, for trying it by hand before
    // the subscription exists in Play Console. Bundles for Google Play refuse it (see below).
    buildConfigField("boolean", "PRO_UNLOCKED", proUnlocked.toString())
  }

  signingConfigs {
    if (keystoreProps.getProperty("storeFile") != null) {
      create("release") {
        storeFile = file(keystoreProps.getProperty("storeFile"))
        storePassword = keystoreProps.getProperty("storePassword")
        keyAlias = keystoreProps.getProperty("keyAlias")
        keyPassword = keystoreProps.getProperty("keyPassword")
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
  buildFeatures {
    compose = true
    aidl = false
    buildConfig = true
    shaders = false
  }

  testOptions {
    // Robolectric tests start the real app, so they need its resources.
    unitTests.isIncludeAndroidResources = true
    // `-PscreenshotsDir=/some/folder` makes StoreScreenshots save Google Play screenshots there.
    unitTests.all { test ->
      test.maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 3)
      (project.findProperty("screenshotsDir") as String?)?.let { test.systemProperty("screenshots.dir", it) }
    }
  }

  bundle {
    // The language is chosen inside the app, so Google Play must deliver all of them.
    language { enableSplit = false }
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)

  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  debugImplementation(libs.androidx.compose.ui.tooling)

  implementation(libs.androidx.navigation3.ui)
  implementation(libs.androidx.navigation3.runtime)
  implementation(libs.androidx.lifecycle.viewmodel.navigation3)

  // Scanning (edge detection, crop, cleanup) runs inside Google Play services, on device.
  implementation(libs.mlkit.document.scanner)
  // Text recognition also runs in Google Play services, on device; its model is shared
  // between apps instead of adding ~11 MB per CPU type to this APK.
  implementation(libs.mlkit.text.recognition)
  implementation(libs.play.services.base)
  implementation(libs.kotlinx.coroutines.play.services)
  // EscaneaYA Pro, sold through Google Play. The Play Store app does the talking; this app
  // still has no internet permission.
  implementation(libs.play.billing)

  testImplementation(libs.junit)
  testImplementation(libs.robolectric)
  testImplementation(libs.androidx.test.core)
  testImplementation(libs.androidx.test.ext.junit)
  testImplementation(composeBom)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  // On a real phone or emulator: what Robolectric can't do, like drawing PDFs.
  androidTestImplementation(libs.junit)
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.ext.junit)
}
