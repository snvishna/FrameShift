plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
}

// --- Versioning ----------------------------------------------------------------------------------
// The single source of truth is `frameshift.versionName` in gradle.properties (overridable with
// -Pframeshift.versionName=x.y.z). versionCode is derived from it so it can never drift:
//   major * 10_000 + minor * 100 + patch   (e.g. 2.1.0 -> 20100)
val appVersionName: String = providers.gradleProperty("frameshift.versionName").get()

val appVersionCode: Int = run {
  val match = Regex("""^(\d+)\.(\d+)\.(\d+)$""").matchEntire(appVersionName)
    ?: error("frameshift.versionName must be MAJOR.MINOR.PATCH, was '$appVersionName'")
  val (major, minor, patch) = match.destructured.toList().map(String::toInt)
  require(minor < 100 && patch < 100) { "minor and patch must each be < 100" }
  major * 10_000 + minor * 100 + patch
}

// --- Release signing -----------------------------------------------------------------------------
// Supplied by CI (see docs/RELEASE_PROCESS.md). When absent, `assembleRelease` still works and
// produces an unsigned APK, so contributors never need the production key.
val releaseKeystorePath: String? = System.getenv("KEYSTORE_PATH")
val hasReleaseSigning: Boolean =
  releaseKeystorePath != null &&
    file(releaseKeystorePath).exists() &&
    !System.getenv("STORE_PASSWORD").isNullOrEmpty() &&
    !System.getenv("KEY_PASSWORD").isNullOrEmpty()

android {
  namespace = "io.github.snvishna.frameshift"
  compileSdk { version = release(37) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "io.github.snvishna.frameshift"
    minSdk = 24
    targetSdk = 36
    versionCode = appVersionCode
    versionName = appVersionName

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  signingConfigs {
    if (hasReleaseSigning) {
      create("release") {
        storeFile = file(releaseKeystorePath!!)
        storePassword = System.getenv("STORE_PASSWORD")
        keyAlias = System.getenv("KEY_ALIAS") ?: "upload"
        keyPassword = System.getenv("KEY_PASSWORD")
      }
    }
    // A project-local debug keystore keeps debug builds installable over each other across
    // machines (and is what some cloud IDEs expect). Falls back to the SDK default otherwise.
    val projectDebugKeystore = rootProject.file("debug.keystore")
    if (projectDebugKeystore.exists()) {
      getByName("debug") {
        storeFile = projectDebugKeystore
        storePassword = "android"
        keyAlias = "androiddebugkey"
        keyPassword = "android"
      }
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      if (hasReleaseSigning) {
        signingConfig = signingConfigs.getByName("release")
      }
    }
    debug {
      applicationIdSuffix = ".debug"
      versionNameSuffix = "-debug"
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  buildFeatures {
    compose = true
    buildConfig = true
  }

  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      all { test ->
        test.maxHeapSize = "2g"
        // Opt-in rendering of README screenshots, see ReadmeScreenshots.kt.
        providers.gradleProperty("screenshotDir").orNull?.let {
          test.systemProperty("frameshift.screenshotDir", it)
        }
      }
    }
  }

  lint {
    abortOnError = true
    checkReleaseBuilds = true
    // Lint findings that pre-date the lint gate are tracked here; new ones fail the build.
    baseline = file("lint-baseline.xml")
  }

  sourceSets {
    // Exported Room schemas, so MigrationTestHelper can verify each migration. Robolectric unit
    // tests read the debug variant's assets, so they are packaged into debug builds only (a few KB).
    getByName("debug").assets.directories.add("$projectDir/schemas")
  }

  dependenciesInfo {
    // Dependency metadata is encrypted for Google Play only; F-Droid and direct installs reject it.
    includeInApk = false
    includeInBundle = true
  }
}

ksp {
  arg("room.schemaLocation", "$projectDir/schemas")
  arg("room.generateKotlin", "true")
}

dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.browser)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.exifinterface)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.androidx.work.runtime.ktx)
  implementation(libs.coil.compose)
  implementation(libs.converter.moshi)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.moshi)
  implementation(libs.okhttp)
  implementation(libs.play.services.auth)
  implementation(libs.play.services.mlkit.face.detection)
  implementation(libs.retrofit)
  ksp(libs.androidx.room.compiler)
  ksp(libs.moshi.kotlin.codegen)

  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.androidx.room.testing)
  testImplementation(libs.androidx.work.testing)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)

  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)

  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
}
