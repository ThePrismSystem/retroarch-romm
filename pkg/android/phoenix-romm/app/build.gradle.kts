import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val android = file("../..")
val retroarch = file("../../../..")

/** -Promm.abi=arm64-v8a builds for one ABI only. */
val abis = providers.gradleProperty("romm.abi").orNull?.split(",") ?: listOf("arm64-v8a", "x86_64")

fun git(vararg arguments: String): String =
    providers.exec { commandLine("git", *arguments); workingDir = retroarch }.standardOutput.asText.get().trim()

/** The RetroArch release this is built from, as its own project states it. */
val retroarchVersion = Regex("""android:versionName="([^"]+)"""")
    .find(file("$android/phoenix/AndroidManifest.xml").readText())!!.groupValues[1]

/** RetroArch's manifest without what newer build tools want to be told here. */
val retroarchManifest = layout.buildDirectory.file("retroarch/AndroidManifest.xml").get().asFile.also {
    it.parentFile.mkdirs()
    it.writeText(
        file("$android/phoenix/AndroidManifest.xml").readText()
            .replace(Regex("""\s(package|android:versionCode|android:versionName)="[^"]*""""), "")
    )
}

android {
    // The package of RetroArch's own Java sources, which use its R and BuildConfig.
    namespace = "com.retroarch"
    compileSdk = 36
    ndkVersion = "27.3.13750724"

    defaultConfig {
        applicationId = "io.github.theprismsystem.retroarchromm"
        minSdk = 26
        // From 29 on Android doesn't run code from an app's data, where downloaded cores are.
        targetSdk = 28
        versionCode = git("log", "-1", "--format=%ct").toInt()
        versionName = System.getenv("GIT_TAG_NAME")?.removePrefix("v")
            ?: "$retroarchVersion-${git("rev-parse", "--short", "HEAD")}"
        resValue("string", "app_name", "RetroArch RomM")
        buildConfigField("boolean", "PLAY_STORE_BUILD", "false")
        ndk { abiFilters += abis }
        externalNativeBuild {
            ndkBuild { arguments("HAVE_ROMM=1", "-j${Runtime.getRuntime().availableProcessors()}") }
        }
    }

    sourceSets {
        // RetroArch's own manifest, with RomM's parts merged in by each build type.
        for (type in listOf("debug", "release")) {
            getByName(type).manifest.srcFile("src/main/AndroidManifest.xml")
            getByName(type).res.srcDirs("$android/phoenix/res64")
        }
        getByName("main") {
            manifest.srcFile(retroarchManifest)
            java.srcDirs(
                "$android/phoenix/src",
                "$android/phoenix-common/src",
                "$retroarch/libretro-common/vfs/saf/src",
            )
            res.srcDirs("$android/phoenix/res", "$android/phoenix-common/res")
            assets.srcDirs("../assets") // from fetch-assets.sh
            jniLibs.srcDirs("../sdk/lib") // libromm.so from RomM-On-Demand's build-libromm.sh
        }
    }

    externalNativeBuild {
        ndkBuild { path("$android/phoenix-common/jni/Android.mk") }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    signingConfigs {
        System.getenv("ANDROID_KEYSTORE_FILE")?.let { keystore ->
            create("release") {
                storeFile = file(keystore)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASS")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEYSTORE_PASS")
            }
        }
    }

    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    packaging {
        jniLibs.useLegacyPackaging = true // RetroArch finds its library by path
    }

    lint {
        checkReleaseBuilds = false
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":romm-kit"))
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.fragment:fragment-ktx:1.8.6")
    implementation("com.google.android.material:material:1.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")
    testImplementation("junit:junit:4.13.2")
}
