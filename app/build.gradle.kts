import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

/**
 * The OAuth web client id for Google sign-in. It is personal to whoever builds this, so it
 * lives in local.properties (untracked) rather than in the repo. With no id configured the
 * app still builds and runs: the sign-in screen falls back to typing your name.
 */
val googleWebClientId: String = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}.getProperty("googleWebClientId", "")

/**
 * The release signing key stays on the owner's laptop, never in this repository. Its location and
 * passwords come from Gradle properties, set in ~/.gradle/gradle.properties (outside the repo) or
 * passed with -P. See docs/RELEASE.md. Unless all four are set, a release build is left unsigned,
 * and setting only some of them is reported, since that is almost always a misspelt name.
 */
val releaseSigning: Map<String, String>? = listOf(
    "moneyReleaseStoreFile",
    "moneyReleaseStorePassword",
    "moneyReleaseKeyAlias",
    "moneyReleaseKeyPassword",
).associateWith { (findProperty(it) as String?)?.takeIf(String::isNotBlank) }
    .takeIf { props -> props.values.all { it != null } }
    ?.mapValues { it.value!! }

if (releaseSigning == null && listOf(
        "moneyReleaseStoreFile", "moneyReleaseStorePassword", "moneyReleaseKeyAlias", "moneyReleaseKeyPassword",
    ).any { findProperty(it) != null }
) {
    logger.warn("Release signing: only some of the four moneyRelease* properties are set, so the release APK will be unsigned.")
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

/**
 * The app's version, MAJOR.MINOR.PATCH, and the only place it is written. When to raise which
 * number is in docs/RELEASE.md.
 */
val appVersion = "1.0.0"

/**
 * The whole number Android compares, worked out from [appVersion] so the two can never disagree:
 * 1.2.3 is 10203. Two digits each for MINOR and PATCH, so neither can go past 99.
 */
val appVersionCode: Int = run {
    val parts = Regex("""(0|[1-9]\d*)\.(0|[1-9]\d?)\.(0|[1-9]\d?)""").matchEntire(appVersion)
        ?: error("appVersion must be MAJOR.MINOR.PATCH, with MINOR and PATCH up to 99, not \"$appVersion\"")
    val (major, minor, patch) = parts.destructured
    major.toInt() * 10_000 + minor.toInt() * 100 + patch.toInt()
}

android {
    namespace = "com.moneytracker"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.moneytracker"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersion

        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"$googleWebClientId\"")

        // The bundled recogniser ships native code for four architectures; three are dead weight,
        // since every phone this is sideloaded onto is arm64.
        ndk {
            abiFilters += listOf("arm64-v8a")
            // CI's emulator is x86_64, so the screen workflow builds with -PextraAbis=x86_64.
            // A normal build passes nothing and stays arm64-only.
            (project.findProperty("extraAbis") as String?)
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.let { abiFilters += it }
        }
    }

    signingConfigs {
        releaseSigning?.let { props ->
            create("release") {
                storeFile = file(props.getValue("moneyReleaseStoreFile"))
                storePassword = props.getValue("moneyReleaseStorePassword")
                keyAlias = props.getValue("moneyReleaseKeyAlias")
                keyPassword = props.getValue("moneyReleaseKeyPassword")
            }
        }
    }

    buildTypes {
        release {
            // Shrinking takes out unused code and resources; the keep rules in proguard-rules.pro
            // cover what is only reached by name (the database classes and backup format).
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        // Needed so debug-only tools (the OCR fixture dump) can be compiled out of release.
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

// Room's own plugin gives each variant its own schema directory, so the debug and release
// KSP tasks never write the same file at the same time.
room {
    schemaDirectory("${projectDir}/schemas")
}

ksp {
    arg("room.generateKotlin", "true")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services)
    implementation(libs.google.identity.googleid)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.documentfile)
    implementation(libs.mlkit.text.recognition)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
