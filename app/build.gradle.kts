// SPDX-License-Identifier: GPL-3.0-or-later
plugins {
    id("folio.android.application")
    id("folio.android.compose")
    id("folio.hilt")
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.aboutlibraries.android)
    alias(libs.plugins.baselineprofile)
}

android {
    namespace = "io.github.ukpratik.folio"

    defaultConfig {
        applicationId = "io.github.ukpratik.folio" // F-Droid; the Play flavour adds ".play" (ADR-0025)
        versionCode = 6
        versionName = "1.0.5"
        // Settings → Send feedback recipient. Set `folio.feedbackEmail` in gradle.properties; blank lets the user choose.
        buildConfigField("String", "FEEDBACK_EMAIL", "\"${providers.gradleProperty("folio.feedbackEmail").getOrElse("")}\"")
        // Phones are ARM. Dropping x86/x86_64 keeps OpenCV's native code out of the APK (NFR-08).
        // F-Droid builds one APK per ABI (`-Pfolio.targetAbi=…`), each with its own versionCode
        // (versionCode × 10 + ABI digit) so it can offer the right one. Play and local builds keep both ABIs.
        val abiDigits = mapOf("armeabi-v7a" to 1, "arm64-v8a" to 2)
        val targetAbi = providers.gradleProperty("folio.targetAbi").orNull
        if (targetAbi != null) {
            val digit = requireNotNull(abiDigits[targetAbi]) { "folio.targetAbi must be one of ${abiDigits.keys}" }
            versionCode = versionCode!! * 10 + digit
            ndk { abiFilters += targetAbi }
        } else {
            ndk { abiFilters += abiDigits.keys }
        }
    }

    // Upload key for Google Play (Play App Signing re-signs for users). Credentials live in
    // ~/.gradle/gradle.properties, never in the repo; without them release builds stay unsigned (CI, F-Droid).
    val uploadStore = providers.gradleProperty("folio.upload.storeFile").orNull
    signingConfigs {
        if (uploadStore != null) {
            create("upload") {
                storeFile = file(uploadStore)
                storePassword = providers.gradleProperty("folio.upload.storePassword").get()
                keyAlias = providers.gradleProperty("folio.upload.keyAlias").get()
                keyPassword = providers.gradleProperty("folio.upload.keyPassword").get()
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("upload")?.let { signingConfig = it }
        }
    }

    // ADR-0021: identical apps except the "Rate" link and store metadata.
    flavorDimensions += "store"
    productFlavors {
        create("play") {
            dimension = "store"
            // Play has its own package name so it never collides with F-Droid's io.github.ukpratik.folio
            // (Android developer verification only accepts F-Droid's key for that name). ADR-0025.
            applicationIdSuffix = ".play"
            buildConfigField("String", "RATE_URL", "\"market://details?id=io.github.ukpratik.folio.play\"")
            buildConfigField("boolean", "UPDATE_PROMPTS", "true")
            buildConfigField("boolean", "REVIEW_PROMPTS", "true")
            proguardFiles("proguard-play.pro")
        }
        create("fdroid") {
            dimension = "store"
            buildConfigField("String", "RATE_URL", "\"https://f-droid.org/packages/io.github.ukpratik.folio/\"")
            buildConfigField("boolean", "UPDATE_PROMPTS", "false")
            buildConfigField("boolean", "REVIEW_PROMPTS", "false")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    // 16 KB memory pages (required by Google Play): OpenCV 4.11's AAR bundles a 4 KB-aligned libc++_shared.so.
    // The Play build ships the NDK's own copy instead (16 KB-aligned and newer, which the NDK's C++ runtime rule
    // allows: ship the newest libc++ any component was built with). Copied at build time, never committed;
    // the fdroid flavour keeps OpenCV's copy (ADR-0026).
    sourceSets.getByName("play").jniLibs.directories.add(layout.buildDirectory.dir("generated/playLibcxx").get().asFile.path)
    packaging {
        jniLibs.pickFirsts += "**/libc++_shared.so"
    }

    // ADR-0021: keep builds reproducible for F-Droid.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

// One profile for both store flavours (they run identical code).
baselineProfile {
    mergeIntoMain = true
}

// FR-34 licence screen + CI licence gate (ADR-0024): generated at build time, fully offline.
aboutLibraries {
    offlineMode = true
    collect {
        // Licence texts are committed here (SPDX) because the plugin runs offline.
        configPath = file("aboutlibraries")
        fetchRemoteLicense = false
        fetchRemoteFunding = false
        filterVariants.addAll("playRelease", "fdroidRelease")
    }
    export {
        // No timestamps: keeps builds reproducible for F-Droid (ADR-0021).
        excludeFields.addAll("generated", "funding", "developers")
    }
    license {
        // Everything shipped must be GPL-3.0-compatible. A new licence fails the build until reviewed.
        strictMode = com.mikepenz.aboutlibraries.plugin.StrictMode.FAIL
        allowedLicenses.addAll("Apache-2.0", "MIT", "BSD-2-Clause", "BSD-3-Clause", "OFL-1.1")
        // D-48: Google's in-app update and in-app review libraries, Play build only. Allowed for these Google groups and nothing else.
        allowedLicensesMap = mapOf(
            "PCSDKToS" to listOf("com.google.android.play"),
            "ASDKL" to listOf("com.google.android.gms"),
        )
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:domain"))
    implementation(project(":core:data"))
    implementation(project(":core:processing"))
    implementation(project(":core:ui"))
    implementation(project(":feature:home"))
    implementation(project(":feature:capture"))
    implementation(project(":feature:editor"))
    implementation(project(":feature:export"))
    implementation(project(":feature:settings"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":baselineprofile"))
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.timber)
    implementation(libs.coil.core)

    // Play build only (D-48): update prompts via the Play Store app. Closed source, so never in the F-Droid build.
    "playImplementation"(libs.play.app.update.ktx)
    // Play build only: the in-app rating sheet after a finished export (ReviewPromptPolicy decides when).
    "playImplementation"(libs.play.review.ktx)

    // Debug only: finds leaked screens/ViewModels. Never in release (permission gate checks release APKs).
    debugImplementation(libs.leakcanary)
}

// ADR-0026: copy the NDK's 16 KB-aligned libc++_shared.so for the Play build (see the packaging block above).
val copyPlayLibcxx = tasks.register<Copy>("copyPlayLibcxx") {
    val ndk = androidComponents.sdkComponents.ndkDirectory
    val abis = mapOf("arm64-v8a" to "aarch64-linux-android", "armeabi-v7a" to "arm-linux-androideabi")
    abis.forEach { (abi, triple) ->
        from(ndk.map { d -> d.asFileTree.matching { include("toolchains/llvm/prebuilt/*/sysroot/usr/lib/$triple/libc++_shared.so") } }) {
            eachFile { path = "$abi/$name" }
            includeEmptyDirs = false
        }
    }
    into(layout.buildDirectory.dir("generated/playLibcxx"))
}
tasks.matching { it.name.contains("Play") && (it.name.contains("JniLib") || it.name.contains("NativeLib")) }
    .configureEach { dependsOn(copyPlayLibcxx) }
