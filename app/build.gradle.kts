import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  // alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    val ciVersionCode = (project.findProperty("APP_VERSION_CODE") as String?)?.toIntOrNull() ?: 1
    val ciVersionName = (project.findProperty("APP_VERSION_NAME") as String?)
      ?.takeIf { it.isNotBlank() }
      ?: "1.0"
    val ciGitCommitSha = (project.findProperty("GIT_COMMIT_SHA") as String?)
      ?.trim()
      ?.take(40)
      .orEmpty()
    val ciBuildTimestampMs = (project.findProperty("BUILD_TIMESTAMP_MS") as String?)?.toLongOrNull() ?: 0L

    val envProps = Properties().apply {
      val envFile = rootProject.file(".env")
      if (envFile.exists()) {
        envFile.inputStream().use { load(it) }
      }
    }
    fun resolveBuildSecret(vararg keys: String, fallback: String = ""): String {
      for (k in keys) {
        val fromProp = (project.findProperty(k) as String?)?.trim()?.removeSurrounding("\"")
        if (!fromProp.isNullOrBlank() && !fromProp.startsWith("MY_")) return fromProp
        val fromEnvFile = envProps.getProperty(k)?.trim()?.removeSurrounding("\"")
        if (!fromEnvFile.isNullOrBlank() && !fromEnvFile.startsWith("MY_")) return fromEnvFile
        val fromSysEnv = System.getenv(k)?.trim()?.removeSurrounding("\"")
        if (!fromSysEnv.isNullOrBlank() && !fromSysEnv.startsWith("MY_")) return fromSysEnv
      }
      return fallback
    }
    val resolvedGithubRepo = resolveBuildSecret("GITHUB_REPO", "GITHUB_REPOSITORY", fallback = "JSGamingggg/Tactician-s-Forge")

    applicationId = "com.aistudio.tftforge.kxmzpq"
    minSdk = 24
    targetSdk = 36
    versionCode = ciVersionCode
    versionName = ciVersionName

    buildConfigField("boolean", "ROLLING_DEBUG_ASSET", "false")
    buildConfigField("String", "GIT_COMMIT_SHA", "\"$ciGitCommitSha\"")
    buildConfigField("long", "BUILD_TIMESTAMP_MS", "${ciBuildTimestampMs}L")
    buildConfigField("String", "RESOLVED_GITHUB_REPO", "\"$resolvedGithubRepo\"")

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      // NOTE (audit #20/#107, 27 Dec 2026): despite the name, this is the
      // ESTABLISHED update key for the rolling latest-apk channel — its
      // SHA-1 is pinned in CI (build-apk.yml) and every installed copy
      // verifies updates against it. The "android" passwords are the
      // Android-standard debug-keystore passwords (public knowledge, not
      // a secret). Do NOT rotate or replace this key casually: changing
      // it breaks in-place updates for every installed copy. A proper
      // release-signing migration is planned work (#107), sequenced
      // deliberately, not improvised here.
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // The rolling latest-apk release ships this build type, so shrink it like a
      // release build (R8 tree-shaking + resource shrinking) to keep update
      // downloads small. Signing is unchanged (debugConfig), so in-place
      // updates keep working; only debugger attach is given up.
      isMinifyEnabled = true
      isShrinkResources = false
      buildConfigField("boolean", "ROLLING_DEBUG_ASSET", "true")
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      all {
        it.maxHeapSize = "2048m"
        it.testLogging {
          events("passed", "skipped", "failed")
        }
      }
    }
  }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
// Audit #20 (27 Dec 2026): GitHub credential keys are on the ignoreList
// so they can NEVER be generated into BuildConfig — anything in
// BuildConfig ships inside the APK, readable by anyone who decompiles
// it, and the CI build environment carries these secrets. The repo is
// public; the updater runs unauthenticated (see GitHubReleaseUpdater).
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
  ignoreList.add("GITHUB_TOKEN")
  ignoreList.add("GH_RELEASE_TOKEN")
  ignoreList.add("GITHUB_PAT")
  ignoreList.add("GH_TOKEN")
  ignoreList.add("GITHUB_SECRET")
}

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  // implementation(libs.androidx.room.ktx)
  // implementation(libs.androidx.room.runtime)
  implementation(libs.androidx.work.runtime.ktx)
  implementation(libs.coil.compose)
  implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)

  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.logging.interceptor)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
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
  // "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}
