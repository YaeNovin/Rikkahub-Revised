import com.android.build.api.dsl.Packaging
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import java.io.FileInputStream
import java.security.MessageDigest
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Properties
import groovy.json.JsonSlurper

// Test builds remain identifiable across installs without changing the release version.
val buildTimestamp = ZonedDateTime.now(ZoneId.of("Asia/Shanghai"))
    .format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
val releaseVersionName = "3.0.0"
val testVersionName = "$releaseVersionName-dev-$buildTimestamp"
// Opt-in isolated target for device rendering benchmarks; never replaces an
// existing user's debug/QA app or changes the normal release package IDs.
val performanceProbe = providers.gradleProperty("rikkahub.performanceProbe")
    .map { it.equals("true", ignoreCase = true) }.getOrElse(false)
val sourceRepositoryUrl = providers.gradleProperty("rikkahub.sourceRepositoryUrl")
    .getOrElse("https://github.com/YaeNovin/Rikkahub-Revised")
    .trimEnd('/')
val sourceLicenseUrl = providers.gradleProperty("rikkahub.sourceLicenseUrl")
    .getOrElse("$sourceRepositoryUrl/blob/main/LICENSE")
val enableFirebase = providers.gradleProperty("rikkahub.enableFirebase")
    .map { it.equals("true", ignoreCase = true) }
    .getOrElse(false)
val bundledHugeIcons = rootProject.file("third_party/hugeicons-compose/hugeicons-compose-1.3.aar")
check(bundledHugeIcons.isFile) {
    "Missing bundled HugeIcons artifact: ${bundledHugeIcons.path}. " +
        "Restore the repository file before building."
}
val bundledHugeIconsSha256 = "19EC2878F4B36C8D5570F45B96C8A6A162FD7B4E41B94CA28FD93B37175F02BE"
val actualHugeIconsSha256 = MessageDigest.getInstance("SHA-256")
    .digest(bundledHugeIcons.readBytes())
    .joinToString("") { "%02X".format(it.toInt() and 0xFF) }
check(actualHugeIconsSha256 == bundledHugeIconsSha256) {
    "HugeIcons artifact checksum mismatch: expected $bundledHugeIconsSha256, " +
        "got $actualHugeIconsSha256"
}
fun String.asBuildConfigString() = "\"${replace("\\", "\\\\").replace("\"", "\\\"")}\""

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.google.services) apply false
    alias(libs.plugins.firebase.crashlytics) apply false
    alias(libs.plugins.baselineprofile)
    id("rikkahub.workspace-termux")
}

if (enableFirebase) {
    apply(plugin = "com.google.gms.google-services")
    apply(plugin = "com.google.firebase.crashlytics")
}

android {
    namespace = "me.rerere.rikkahub"
    compileSdk = 37

    defaultConfig {
        applicationId = "me.rerere.rikkahub"
        minSdk = 26
        targetSdk = 37
        versionCode = 197
        versionName = releaseVersionName
        buildConfigField("String", "SOURCE_REPOSITORY_URL", sourceRepositoryUrl.asBuildConfigString())
        buildConfigField("String", "SOURCE_LICENSE_URL", sourceLicenseUrl.asBuildConfigString())
        buildConfigField("boolean", "ENABLE_FIREBASE", enableFirebase.toString())

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    splits {
        abi {
            // AppBundle tasks usually contain "bundle" in their name
            //noinspection WrongGradleMethod
            val isBuildingBundle = gradle.startParameter.taskNames.any { it.lowercase().contains("bundle") }
            isEnable = !isBuildingBundle
            reset()
            include("arm64-v8a", "x86_64")
            isUniversalApk = true
        }
    }

    signingConfigs {
        create("release") {
            val localProperties = Properties()
            val localPropertiesFile = rootProject.file("local.properties")

            if (localPropertiesFile.exists()) {
                localProperties.load(FileInputStream(localPropertiesFile))

                val storeFilePath = localProperties.getProperty("storeFile")
                val storePasswordValue = localProperties.getProperty("storePassword")
                val keyAliasValue = localProperties.getProperty("keyAlias")
                val keyPasswordValue = localProperties.getProperty("keyPassword")

                if (storeFilePath != null && storePasswordValue != null &&
                    keyAliasValue != null && keyPasswordValue != null
                ) {
                    storeFile = file(storeFilePath)
                    storePassword = storePasswordValue
                    keyAlias = keyAliasValue
                    keyPassword = keyPasswordValue
                }
            }
        }
        create("qa") {
            initWith(signingConfigs.getByName("debug"))
            val qaKeystore = rootProject.file("../android-user-home/debug.keystore")
            if (qaKeystore.exists()) {
                storeFile = qaKeystore
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        release {
            applicationIdSuffix = ".revised"
            signingConfig = signingConfigs.getByName("release")
            optimization {
                enable = true
            }
            buildConfigField("String", "VERSION_NAME", "\"${android.defaultConfig.versionName}\"")
            buildConfigField("String", "VERSION_CODE", "\"${android.defaultConfig.versionCode}\"")
        }
        debug {
            applicationIdSuffix = if (performanceProbe) ".revised.renderperf" else ".revised.debug"
            versionNameSuffix = "-$buildTimestamp-debug"
            buildConfigField("String", "VERSION_NAME", "\"$testVersionName-debug\"")
            buildConfigField("String", "VERSION_CODE", "\"${android.defaultConfig.versionCode}\"")
        }
        create("qa") {
            isDebuggable = true
            signingConfig = signingConfigs.getByName("qa")
            versionNameSuffix = "-$buildTimestamp"
            matchingFallbacks += listOf("debug")
            buildConfigField("String", "VERSION_NAME", "\"$testVersionName\"")
            buildConfigField("String", "VERSION_CODE", "\"${android.defaultConfig.versionCode}\"")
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
    sourceSets {
        getByName("androidTest").assets.srcDirs("$projectDir/schemas")
    }
    androidResources {
        generateLocaleConfig = true
    }
    packaging {
        jniLibs {
            useLegacyPackaging = true
            // Upstream Termux JNI is removed by rikkahub.workspace-termux.
            // Duplicate libtermux.so inputs must fail instead of relying on resolution order.
        }
    }
    tasks.withType<KotlinCompile>().configureEach {
        compilerOptions.optIn.add("androidx.compose.material3.ExperimentalMaterial3Api")
        compilerOptions.optIn.add("androidx.compose.material3.ExperimentalMaterial3ExpressiveApi")
        compilerOptions.optIn.add("androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi")
        compilerOptions.optIn.add("androidx.compose.animation.ExperimentalAnimationApi")
        compilerOptions.optIn.add("androidx.compose.animation.ExperimentalSharedTransitionApi")
        compilerOptions.optIn.add("androidx.compose.foundation.ExperimentalFoundationApi")
        compilerOptions.optIn.add("androidx.compose.foundation.layout.ExperimentalLayoutApi")
        compilerOptions.optIn.add("kotlin.uuid.ExperimentalUuidApi")
        compilerOptions.optIn.add("kotlin.time.ExperimentalTime")
        compilerOptions.optIn.add("kotlinx.coroutines.ExperimentalCoroutinesApi")
        compilerOptions.optIn.add("androidx.navigation3.runtime.ExperimentalNavigation3Api")
    }
}

composeCompiler {
    stabilityConfigurationFiles.add(
        project.layout.projectDirectory.file("compose_compiler_config.conf")
    )
}

tasks.register("buildAll") {
    dependsOn("assembleRelease", "bundleRelease")
    description = "Build both APK and AAB"
}

// Fail before compiling a package that advertises a missing or corrupt bundled
// local font. Planned candidates are metadata only and never cause downloads.
val verifyLocalFontAssets = tasks.register("verifyLocalFontAssets") {
    val manifest = layout.projectDirectory.file("src/main/assets/html/renderers/local-fonts-manifest.json")
    inputs.file(manifest)
    doLast {
        val stamp = MessageDigest.getInstance("SHA-256").digest(manifest.asFile.readBytes())
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        listOf("src/main/java/me/rerere/rikkahub/data/render/LocalFontCatalog.kt", "src/main/java/me/rerere/rikkahub/data/render/LocalFontCoverageData.kt", "src/main/assets/html/renderers/local-fonts-v1.css", "src/main/assets/html/renderers/local-font-catalog-v1.js").forEach {
            check(layout.projectDirectory.file(it).asFile.readText().contains("Catalog SHA-256: $stamp")) {
                "Local font catalog drift: run python scripts/generate_local_font_catalog.py"
            }
        }
        val catalog = JsonSlurper().parseText(manifest.asFile.readText()) as Map<*, *>
        check(catalog["schemaVersion"] == 1)
        val fonts = catalog["fonts"] as List<*>
        fonts.map { it as Map<*, *> }.filter { it["delivery"] == "bundled" }.forEach { font ->
            val asset = font["asset"] as String
            check(asset.matches(Regex("html/renderers/fonts/[A-Za-z0-9_.-]+\\.ttf")))
            val file = layout.projectDirectory.file("src/main/assets/$asset").asFile
            check(file.isFile && file.length() == (font["bytes"] as Number).toLong()) { "Local font missing or wrong size: $asset" }
            val hash = file.inputStream().use { input ->
                val digest = MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(16 * 1024)
                while (true) { val count = input.read(buffer); if (count < 0) break; digest.update(buffer, 0, count) }
                digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
            }
            check(hash == font["sha256"]) { "Local font checksum mismatch: $asset" }
            (font["licenseAsset"] as? String)?.let { license ->
                check(license.matches(Regex("html/renderers/fonts/[A-Za-z0-9_.-]+\\.txt")))
                val source = layout.projectDirectory.file("src/main/assets/$license").asFile
                check(source.isFile && MessageDigest.getInstance("SHA-256").digest(source.readBytes())
                    .joinToString("") { "%02x".format(it.toInt() and 255) } == font["licenseSha256"]) { "Local font license missing or changed: $license" }
            }
        }
    }
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(verifyLocalFontAssets) }

// QA artifacts include the current build timestamp in versionName. The manifest
// task must therefore run for every QA build instead of reusing its old output.
tasks.matching { it.name == "processQaManifest" }.configureEach {
    notCompatibleWithConfigurationCache(
        "QA versionName is derived from the current build timestamp."
    )
    outputs.upToDateWhen { false }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.emoji2)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.termux.terminal.view)
    implementation(libs.guava.listenablefuture)

    // Compose
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material3.adaptive)
    implementation(libs.androidx.material3.adaptive.layout)

    // Navigation 3
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.material3.adaptive.navigation3)

    // Firebase
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.analytics)
    implementation(libs.firebase.crashlytics)

    // DataStore
    implementation(libs.androidx.datastore.preferences)

    // Image metadata extractor
    // https://github.com/drewnoakes/metadata-extractor
    implementation(libs.metadata.extractor)

    // Haze (background blur)
    implementation(libs.haze)
    implementation(libs.haze.blur)
    implementation(libs.haze.blur.material3)

    // koin
    implementation(platform(libs.koin.bom))
    implementation(libs.koin.android)
    implementation(libs.koin.compose)
    implementation(libs.koin.androidx.workmanager)

    // jetbrains markdown parser
    implementation(libs.jetbrains.markdown)

    // okhttp
    implementation(libs.okhttp)
    implementation(libs.okhttp.sse)
    implementation(libs.retrofit)
    implementation(libs.retrofit.serialization.json)

    // ktor client
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)

    // ucrop
    implementation(libs.ucrop)

    // pebble (template engine)
    implementation(libs.pebble)

    // java-diff-utils (unified diff)
    implementation(libs.diffutils)

    // coil
    implementation(libs.coil.compose)
    implementation(libs.coil.gif)
    implementation(libs.coil.okhttp)
    implementation(libs.coil.svg)
    // Same renderer already supplied by Coil; expose viewport control to the SVG adapter.
    implementation(libs.androidsvg)
    implementation(libs.coil.cache.control)

    // serialization
    implementation(libs.kotlinx.serialization.json)

    // zxing
    implementation(libs.zxing.core)

    // quickie (qrcode scanner)
    implementation(libs.quickie.bundled)
    implementation(libs.barcode.scanning)
    implementation(libs.androidx.camera.core)

    // Room
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.room.paging)
    baselineProfile(project(":app:baselineprofile"))
    ksp(libs.androidx.room.compiler)

    // Paging3
    implementation(libs.androidx.paging.runtime)
    implementation(libs.androidx.paging.compose)

    // Background image accent extraction
    implementation(libs.androidx.palette)

    // Apache Commons Text
    implementation(libs.commons.text)

    // Toast (Sonner)
    implementation(libs.sonner)

    // Reorderable (https://github.com/Calvin-LL/Reorderable/)
    implementation(libs.reorderable)

    // lucide icons
    implementation(libs.lucide.icons)
    // Bundled to avoid a non-reproducible JitPack build during QA/offline builds.
    implementation(files(bundledHugeIcons))
    implementation(files(rootProject.file("third_party/tyme4kt/tyme4kt-jvm-1.5.2.jar").also {
        check(MessageDigest.getInstance("SHA-256").digest(it.readBytes()).joinToString("") { b -> "%02x".format(b) } ==
            "ed920ecf112009aec7e46116062115ce80ec6324fafaad257f64a36cbd91063b") { "Tyme checksum mismatch" }
    }))

    // image viewer
    implementation(libs.image.viewer)

    // JLatexMath
    // https://github.com/rikkahub/jlatexmath-android
    implementation(libs.jlatexmath)
    implementation(libs.jlatexmath.font.greek)
    implementation(libs.jlatexmath.font.cyrillic)

    // mcp
    implementation(libs.modelcontextprotocol.kotlin.sdk)

    // jmDNS (mDNS/Bonjour for .local hostname)
    implementation(libs.jmdns)

    // SLF4J Android binding — routes Ktor/SLF4J logs to logcat
    implementation(libs.slf4j.api)
    implementation(libs.slf4j.android)

    // sqlite-android (requery SQLite for Android)
    implementation(libs.sqlite.android)

    // modules
    implementation(project(":ai"))
    implementation(project(":web"))
    implementation(project(":document"))
    implementation(project(":highlight"))
    implementation(project(":search"))
    implementation(project(":speech"))
    implementation(project(":common"))
    implementation(project(":oauth"))
    implementation(project(":material3"))
    implementation(project(":workspace"))
    implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.jar", "*.aar"))))
    implementation(kotlin("reflect"))

    // Leak Canary
    // debugImplementation(libs.leakcanary.android)

    // tests
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    androidTestImplementation(libs.androidx.room.testing)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
    "qaImplementation"(libs.androidx.ui.test.manifest)
}
