import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// The app's version, following Semantic Versioning (https://semver.org/). The release workflow
// checks that the pushed tag (v1.2.3) matches it.
val appVersion = "1.6.0"

/** 1.2.3 -> 10203: grows with every release, as Android needs, while minor and patch stay below 100. */
fun versionCodeOf(version: String): Int {
    val (major, minor, patch) = version.substringBefore('-').split('.').map(String::toInt)
    require(minor < 100 && patch < 100) { "versionCode needs minor and patch below 100: $version" }
    return major * 10_000 + minor * 100 + patch
}

// Release signing comes from keystore.properties at the project root (never committed) or, in CI,
// from environment variables of the same names. Without them, release builds use the debug key.
// A linked git worktree has no copy of the file and reads the main checkout's, so the passwords
// stay in one place.
fun keystorePropertiesFile(): File? {
    val here = rootProject.file("keystore.properties")
    if (here.isFile) return here
    // In a linked worktree .git is a file, "gitdir: <main>/.git/worktrees/<name>", and that
    // directory's commondir names the main .git.
    val dotGit = rootProject.file(".git").takeIf { it.isFile } ?: return null
    val gitDir = rootProject.file(dotGit.readText().trim().removePrefix("gitdir:").trim())
    val commonDir = File(gitDir, "commondir").takeIf { it.isFile }?.readText()?.trim() ?: return null
    val mainRoot = File(gitDir, commonDir).canonicalFile.parentFile ?: return null
    return File(mainRoot, "keystore.properties").takeIf { it.isFile }
}
val signingProperties = Properties().apply {
    keystorePropertiesFile()?.inputStream()?.use { load(it) }
}
fun signingValue(name: String): String? = signingProperties.getProperty(name) ?: System.getenv(name)
val releaseStoreFile = signingValue("SIGNING_STORE_FILE")

android {
    namespace = "io.github.linnnnnn42.tagtunesa"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "io.github.linnnnnn42.tagtunesa"
        minSdk = 26
        targetSdk = 36
        versionCode = versionCodeOf(appVersion)
        versionName = appVersion
    }

    signingConfigs {
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = file(releaseStoreFile)
                storePassword = signingValue("SIGNING_STORE_PASSWORD")
                keyAlias = signingValue("SIGNING_KEY_ALIAS")
                keyPassword = signingValue("SIGNING_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // The release key when it's set up (see above); otherwise the debug key, so that
            // `assembleRelease` still gives an installable APK. Published APKs must use the release key.
            signingConfig = if (releaseStoreFile != null) {
                signingConfigs.getByName("release")
            } else {
                logger.warn("No release signing set up: the release APK is signed with the debug key")
                signingConfigs.getByName("debug")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        // The interface between the app and the process the plugins run in (IScriptProcess.aidl).
        aidl = true
    }
    // The exported database schemas, for the migration tests (MigrationTest). Robolectric only sees
    // the debug build's assets (a test source set's assets aren't merged), so they go there, and in
    // the debug APK; release builds don't have them.
    sourceSets.getByName("debug").assets.directories.add("$projectDir/schemas")
    // The texts of the open source libraries' licenses, which the app shows (LibrariesPage.kt).
    sourceSets.getByName("main").assets.directories.add("$rootDir/licenses")
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
    lint {
        // CI runs lint on every push, and any warning fails it: fix it, or ignore it where it's
        // wrong with tools:ignore / @Suppress and a reason.
        warningsAsErrors = true
        // Newer dependencies come as Dependabot pull requests (.github/dependabot.yml), and the
        // target SDK is raised by hand after testing on it.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "OldTargetApi")
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

// Unit tests run on the computer, which can't load the Android build of QuickJS's native library, and
// where OkHttp is to be the one for the JVM as well.
configurations.matching { it.name.endsWith("UnitTestRuntimeClasspath") }.configureEach {
    resolutionStrategy.dependencySubstitution {
        substitute(module("io.github.dokar3:quickjs-kt-android"))
            .using(module("io.github.dokar3:quickjs-kt-jvm:${libs.versions.quickjs.get()}"))
        substitute(module("com.squareup.okhttp3:okhttp-android"))
            .using(module("com.squareup.okhttp3:okhttp-jvm:${libs.versions.okhttp.get()}"))
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.palette.ktx)
    implementation(libs.material.color.utilities)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.coil.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.guava)
    implementation(libs.jaudiotagger)
    // The plugins' engine and their network (plugins/)
    implementation(libs.quickjs.kt)
    implementation(libs.okhttp)

    testImplementation(libs.junit)
    testImplementation(libs.json)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.junit)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
