import java.util.Properties
import java.io.File
import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

val localPropsFile = rootDir.resolve("local.properties")
val localProperties = Properties().apply {
    if (localPropsFile.exists()) {
        localPropsFile.inputStream().use { load(it) }
    }
}

// -----------------------------------------------------------------------------
// Dynamic Versioning System (git describe --tags --always --dirty)
// -----------------------------------------------------------------------------
val fallbackVersionName = "${libs.versions.appVersionMajor.get()}.${libs.versions.appVersionMinor.get()}.${libs.versions.appVersionPatch.get()}"

val gitVersionName: String = try {
    providers.exec {
        commandLine("git", "describe", "--tags", "--always", "--dirty")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim().removePrefix("v").ifEmpty { fallbackVersionName }
} catch (e: Exception) {
    fallbackVersionName
}

val baseVersionCode: Int = try {
    providers.exec {
        commandLine("git", "rev-list", "--count", "HEAD")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim().toIntOrNull() ?: 1
} catch (e: Exception) {
    1
}

// -----------------------------------------------------------------------------
// Multi-Keystore Signing Resolution (Release & Beta)
// -----------------------------------------------------------------------------
val releaseKeystoreFilePath = System.getenv("RELEASE_KEYSTORE_FILE")
    ?: System.getenv("KEYSTORE_FILE")
    ?: (project.findProperty("RELEASE_KEYSTORE_FILE") as? String)
    ?: (project.findProperty("KEYSTORE_FILE") as? String)
    ?: localProperties.getProperty("release.keystore.path")
val releaseKeystoreFile = releaseKeystoreFilePath?.let { file(it) }
val releaseStorePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")
    ?: System.getenv("KEYSTORE_PASSWORD")
    ?: (project.findProperty("RELEASE_KEYSTORE_PASSWORD") as? String)
    ?: (project.findProperty("KEYSTORE_PASSWORD") as? String)
    ?: localProperties.getProperty("release.keystore.password")
val releaseKeyAlias = System.getenv("RELEASE_KEY_ALIAS")
    ?: System.getenv("KEY_ALIAS")
    ?: (project.findProperty("RELEASE_KEY_ALIAS") as? String)
    ?: (project.findProperty("KEY_ALIAS") as? String)
    ?: localProperties.getProperty("release.key.alias")
val releaseKeyPassword = System.getenv("RELEASE_KEY_PASSWORD")
    ?: System.getenv("KEY_PASSWORD")
    ?: (project.findProperty("RELEASE_KEY_PASSWORD") as? String)
    ?: (project.findProperty("KEY_PASSWORD") as? String)
    ?: localProperties.getProperty("release.key.password")
    ?: releaseStorePassword
val isReleaseSigningConfigured = releaseKeystoreFile != null && releaseKeystoreFile.exists() && !releaseStorePassword.isNullOrBlank() && !releaseKeyAlias.isNullOrBlank()

val betaKeystoreFilePath = System.getenv("BETA_KEYSTORE_FILE")
    ?: (project.findProperty("BETA_KEYSTORE_FILE") as? String)
    ?: localProperties.getProperty("beta.keystore.path")
val betaKeystoreFile = betaKeystoreFilePath?.let { file(it) }
val betaStorePassword = System.getenv("BETA_KEYSTORE_PASSWORD")
    ?: (project.findProperty("BETA_KEYSTORE_PASSWORD") as? String)
    ?: localProperties.getProperty("beta.keystore.password")
val betaKeyAlias = System.getenv("BETA_KEY_ALIAS")
    ?: (project.findProperty("BETA_KEY_ALIAS") as? String)
    ?: localProperties.getProperty("beta.key.alias")
val betaKeyPassword = System.getenv("BETA_KEY_PASSWORD")
    ?: (project.findProperty("BETA_KEY_PASSWORD") as? String)
    ?: localProperties.getProperty("beta.key.password")
    ?: betaStorePassword
val isBetaSigningConfigured = betaKeystoreFile != null && betaKeystoreFile.exists() && !betaStorePassword.isNullOrBlank() && !betaKeyAlias.isNullOrBlank()

// Optional self-hosted GlitchTip / Sentry DSN for opt-in crash reporting (default empty = local-only)
val diagnosticsSentryDsnRaw = System.getenv("DIAGNOSTICS_SENTRY_DSN")
    ?: (project.findProperty("DIAGNOSTICS_SENTRY_DSN") as? String)
    ?: localProperties.getProperty("diagnostics.sentry.dsn")
    ?: ""
val diagnosticsSentryDsnEscaped = diagnosticsSentryDsnRaw
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")

android {
    namespace = "dev.ilamparithi.aournalpp"
    compileSdk {
        version = release(libs.versions.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
        }
    }

    defaultConfig {
        applicationId = "dev.ilamparithi.aournalpp"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = baseVersionCode
        versionName = gitVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        create("release") {
            if (isReleaseSigningConfigured) {
                storeFile = releaseKeystoreFile
                storePassword = releaseStorePassword ?: ""
                keyAlias = releaseKeyAlias ?: ""
                keyPassword = releaseKeyPassword ?: ""
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
                enableV4Signing = true
            }
        }
        create("beta") {
            if (isBetaSigningConfigured) {
                storeFile = betaKeystoreFile
                storePassword = betaStorePassword ?: ""
                keyAlias = betaKeyAlias ?: ""
                keyPassword = betaKeyPassword ?: ""
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
                enableV4Signing = true
            }
        }
    }

    flavorDimensions += "abi"
    productFlavors {
        create("arm64") {
            dimension = "abi"
            versionCode = baseVersionCode * 10 + 2
            ndk {
                abiFilters.clear()
                abiFilters.add("arm64-v8a")
            }
        }
        create("x86_64") {
            dimension = "abi"
            versionCode = baseVersionCode * 10 + 4
            ndk {
                abiFilters.clear()
                abiFilters.add("x86_64")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            isPseudoLocalesEnabled = true
            buildConfigField("String", "DIAGNOSTICS_SENTRY_DSN", "\"$diagnosticsSentryDsnEscaped\"")
            buildConfigField("String", "DIAGNOSTICS_DEFAULT_ENVIRONMENT", "\"debug\"")
        }
        create("beta") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            applicationIdSuffix = ".beta"
            versionNameSuffix = "-beta"
            if (isBetaSigningConfigured) {
                signingConfig = signingConfigs.getByName("beta")
            }
            buildConfigField("String", "DIAGNOSTICS_SENTRY_DSN", "\"$diagnosticsSentryDsnEscaped\"")
            buildConfigField("String", "DIAGNOSTICS_DEFAULT_ENVIRONMENT", "\"beta\"")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (isReleaseSigningConfigured) {
                signingConfig = signingConfigs.getByName("release")
            }
            buildConfigField("String", "DIAGNOSTICS_SENTRY_DSN", "\"$diagnosticsSentryDsnEscaped\"")
            buildConfigField("String", "DIAGNOSTICS_DEFAULT_ENVIRONMENT", "\"production\"")
        }
    }

    compileOptions {
        val jv = JavaVersion.toVersion(libs.versions.javaVersion.get())
        sourceCompatibility = jv
        targetCompatibility = jv
    }
    lint {
        abortOnError = true
        checkReleaseBuilds = true
        disable += listOf("LocalContextGetResourceValueCall")
    }
    androidResources {
        generateLocaleConfig = true
        noCompress += listOf("xz", "tar.xz")
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += listOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE",
                "META-INF/LICENSE.txt",
                "META-INF/license.txt",
                "META-INF/NOTICE",
                "META-INF/NOTICE.txt",
                "META-INF/notice.txt",
                "META-INF/ASL2.0",
                "META-INF/*.kotlin_module"
            )
        }
    }

    sourceSets {
        getByName("arm64") {
            assets.directories += listOf("src/arm64/assets", "build/generated/bootstrap-assets/arm64/assets")
            jniLibs.directories += listOf("src/arm64/jniLibs", "build/generated/bootstrap-assets/arm64/jniLibs")
        }
        getByName("x86_64") {
            assets.directories += listOf("src/x86_64/assets", "build/generated/bootstrap-assets/x86_64/assets")
            jniLibs.directories += listOf("src/x86_64/jniLibs", "build/generated/bootstrap-assets/x86_64/jniLibs")
        }
    }

}

val usePrebuiltX11 = (providers.gradleProperty("usePrebuiltX11").orNull?.toBoolean()
    ?: rootProject.file("libs/x11-core-release.aar").exists())

dependencies {
    if (usePrebuiltX11) {
        implementation(files(rootProject.file("libs/x11-core-release.aar")))
    } else {
        implementation(project(":x11-core"))
    }
    implementation(libs.androidx.preference)
    implementation(libs.androidx.preference.ktx)
    implementation(project(":runtime-manager"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.material3.adaptive.navigation.suite)
    implementation(libs.androidx.navigation.compose)

    // Security & WorkManager
    implementation(libs.androidx.security.crypto)
    implementation(libs.androidx.work.runtime.ktx)

    // Room Database
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Network & Storage Protocols
    implementation(libs.okhttp)
    implementation(libs.sshj)
    implementation(libs.smbj)
    implementation(libs.commons.net)
    implementation(libs.slf4j.android)
    implementation(libs.androidx.browser)

    // CameraX & QR Code Scanner
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.zxing.core)

    // File Type & Magic Detection
    implementation(libs.simplemagic)

    // Audio Preview Playback (Media3 ExoPlayer + MediaSession + Official UI, ADR 0023)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.ui)

    // Material 3 dynamic tonal palettes from folder seed colors
    implementation(libs.materialKolor.material3)

    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303")
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.mockk)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.androidx.work.testing)
    testImplementation(project(":runtime-manager"))
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}

configurations.all {
    resolutionStrategy {
        force("org.bouncycastle:bcprov-jdk18on:1.80")
        force("org.bouncycastle:bcpkix-jdk18on:1.80")
        force("org.bouncycastle:bcutil-jdk18on:1.80")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

val bootstrapTasksMap = mapOf(
    "arm64" to Pair("aarch64", "arm64-v8a"),
    "x86_64" to Pair("x86_64", "x86_64")
)

bootstrapTasksMap.forEach { (flavorName, target) ->
    val (archName, abiName) = target
    val capitalizedFlavor = flavorName.replaceFirstChar { it.uppercase() }
    val bootstrapTaskName = "generateBootstrap$capitalizedFlavor"
    val compileShimsTaskName = "compileShims$capitalizedFlavor"
    val flavorOutDir = file("build/generated/bootstrap-assets/$flavorName/assets")
    val flavorJniDir = file("build/generated/bootstrap-assets/$flavorName/jniLibs")
    val flavorOutputFile = File(flavorOutDir, "bootstrap.tar.xz")
    val flavorManifestFile = File(flavorOutDir, "bootstrap_manifest.json")
    val shimOutputFile = File(flavorJniDir, "$abiName/libxopp_shim.so")

    val audioHostOutputFile = File(flavorJniDir, "$abiName/libaournal_audio.so")

    // Dedicated task to compile native C shims directly from source code
    val compileShimsTask = tasks.register<Exec>(compileShimsTaskName) {
        description = "Compiles native shims (libxopp_shim.so, libaournal_audio.so) for $flavorName ($archName) from C source code"
        group = "build"
        workingDir = rootDir.resolve("scripts")
        inputs.files(
            fileTree(rootDir.resolve("scripts")) { include("*.c", "*.h") }
        )
        outputs.files(shimOutputFile, audioHostOutputFile)
        doFirst {
            shimOutputFile.parentFile.mkdirs()
        }
        commandLine(
            "python3",
            "build_bootstrap.py",
            "--arch", archName,
            "--compile-shims",
            "--jnilibs-dir", flavorJniDir.absolutePath
        )
    }

    tasks.register<Exec>(bootstrapTaskName) {
        description = "Downloads and builds bootstrap.tar.xz and jniLibs for $flavorName ($archName)"
        group = "build"
        workingDir = rootDir.resolve("scripts")
        dependsOn(compileShimsTask)
        inputs.files(
            rootDir.resolve("scripts/build_bootstrap.py"),
            rootDir.resolve("scripts/bootstrap.lock.json"),
            fileTree(rootDir.resolve("scripts")) { include("*.c", "*.h") }
        )
        outputs.file(flavorOutputFile)
        outputs.file(flavorManifestFile)
        outputs.dir(flavorJniDir)
        val explicitlyRequested = gradle.startParameter.taskNames.any {
            it == bootstrapTaskName || it.endsWith(":$bootstrapTaskName") || it == "generateBootstrap" || it.endsWith(":generateBootstrap")
        }
        outputs.upToDateWhen {
            !explicitlyRequested && flavorOutputFile.exists() && flavorManifestFile.exists()
        }
        doFirst {
            flavorOutDir.mkdirs()
            flavorJniDir.mkdirs()
        }
        commandLine(
            "python3",
            "build_bootstrap.py",
            "--arch", archName,
            "--output", flavorOutputFile.absolutePath,
            "--jnilibs-dir", flavorJniDir.absolutePath
        )
    }
}

val generateBootstrap = tasks.register("generateBootstrap") {
    description = "Downloads and builds bootstrap.tar.xz for all flavors"
    group = "build"
    dependsOn("generateBootstrapArm64", "generateBootstrapX86_64", "compileShimsArm64", "compileShimsX86_64")
}

androidComponents.onVariants { variant ->
    val flavorName = variant.flavorName ?: return@onVariants
    val capitalizedFlavor = flavorName.replaceFirstChar { it.uppercase() }
    val bootstrapTask = tasks.named("generateBootstrap$capitalizedFlavor")
    val compileShimsTask = tasks.named("compileShims$capitalizedFlavor")
    val buildTypeName = variant.buildType!!.replaceFirstChar { it.uppercase() }

    val prefixes = listOf(
        "merge${capitalizedFlavor}${buildTypeName}Assets",
        "merge${capitalizedFlavor}${buildTypeName}JniLibFolders",
        "merge${capitalizedFlavor}${buildTypeName}NativeLibs",
        "generate${capitalizedFlavor}${buildTypeName}LintReportModel",
        "generate${capitalizedFlavor}${buildTypeName}LintVitalReportModel",
        "generate${capitalizedFlavor}${buildTypeName}UnitTestLintModel",
        "generate${capitalizedFlavor}${buildTypeName}AndroidTestLintModel",
        "lintAnalyze${capitalizedFlavor}${buildTypeName}",
        "lintVitalAnalyze${capitalizedFlavor}${buildTypeName}"
    )
    tasks.configureEach {
        if (name in prefixes) {
            dependsOn(bootstrapTask)
            dependsOn(compileShimsTask)
        }
    }
}

// -----------------------------------------------------------------------------
// Dynamic Multi-Architecture Debug Installer (installDebug / :app:installDebug)
// -----------------------------------------------------------------------------
abstract class InstallDebugTask : DefaultTask() {
    @get:Inject
    abstract val execOperations: ExecOperations

    @get:Input
    abstract val adbExecutable: Property<String>

    @get:Input
    abstract val deviceFlavors: MapProperty<String, String>

    @get:Input
    abstract val apkPaths: MapProperty<String, String>

    @TaskAction
    fun install() {
        val targets = deviceFlavors.get()
        if (targets.isEmpty()) {
            throw GradleException(
                "No connected Android devices found via adb. Connect a device or start an emulator and try again."
            )
        }
        val adb = adbExecutable.get()
        val apks = apkPaths.get()
        val failures = mutableListOf<String>()

        for ((serial, flavor) in targets) {
            val apkPath = apks[flavor]
                ?: throw GradleException("No APK path configured for flavor '$flavor' (device $serial).")
            val apkFile = File(apkPath)
            if (!apkFile.exists()) {
                throw GradleException("Expected APK not found for flavor '$flavor': ${apkFile.absolutePath}")
            }
            logger.lifecycle("Installing $flavor debug APK on $serial (${apkFile.name})...")
            val result = execOperations.exec {
                commandLine(adb, "-s", serial, "install", "-r", "-t", apkFile.absolutePath)
                isIgnoreExitValue = true
            }
            if (result.exitValue != 0) {
                failures.add("$serial ($flavor)")
            }
        }

        if (failures.isNotEmpty()) {
            throw GradleException("Failed to install debug APK on: ${failures.joinToString(", ")}")
        }
    }
}

fun resolveAdbExecutable(): String {
    val sdkDirPath = localProperties.getProperty("sdk.dir")
        ?: System.getenv("ANDROID_HOME")
        ?: System.getenv("ANDROID_SDK_ROOT")
    if (!sdkDirPath.isNullOrBlank()) {
        val adbName = if (System.getProperty("os.name").lowercase().contains("win")) "adb.exe" else "adb"
        val candidate = File(sdkDirPath, "platform-tools/$adbName")
        if (candidate.exists() && candidate.canExecute()) {
            return candidate.absolutePath
        }
    }
    return "adb"
}

val installDebugRequested = gradle.startParameter.taskNames.any {
    it == "installDebug" || it == ":app:installDebug"
}

tasks.register<InstallDebugTask>("installDebug") {
    group = "install"
    description = "Detects connected device ABI(s) via adb, builds only needed flavor(s), and installs the matching debug APK on each device."
    notCompatibleWithConfigurationCache("Detects connected ADB devices and ABIs dynamically on each run.")

    val adb = resolveAdbExecutable()
    adbExecutable.set(adb)
    apkPaths.set(
        mapOf(
            "arm64" to layout.buildDirectory.file("outputs/apk/arm64/debug/app-arm64-debug.apk").get().asFile.absolutePath,
            "x86_64" to layout.buildDirectory.file("outputs/apk/x86_64/debug/app-x86_64-debug.apk").get().asFile.absolutePath
        )
    )

    val detected = linkedMapOf<String, String>()
    if (installDebugRequested) {
        val devicesExec = providers.exec {
            commandLine(adb, "devices")
            isIgnoreExitValue = true
        }
        val devicesExitCode = devicesExec.result.get().exitValue
        if (devicesExitCode != 0) {
            val err = devicesExec.standardError.asText.get().trim()
            throw GradleException("adb devices failed (exit $devicesExitCode): $err")
        }
        val devicesOutput = devicesExec.standardOutput.asText.get()

        val serials = devicesOutput.lineSequence()
            .dropWhile { !it.trim().startsWith("List of devices attached") }
            .drop(1)
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("*") }
            .mapNotNull { line ->
                val parts = line.split(Regex("\\s+"))
                when {
                    parts.size >= 2 && parts[1] == "device" -> parts[0]
                    parts.size >= 2 -> {
                        logger.warn("Skipping device ${parts[0]} in state '${parts[1]}'")
                        null
                    }
                    else -> null
                }
            }
            .toList()

        for (serial in serials) {
            // Match Android's Build.SUPPORTED_ABIS contract (ro.product.cpu.abilist is ordered most-preferred first),
            // falling back to ro.product.cpu.abi on older/minimal builds.
            val abiListExec = providers.exec {
                commandLine(adb, "-s", serial, "shell", "getprop", "ro.product.cpu.abilist")
                isIgnoreExitValue = true
            }
            val abiList = if (abiListExec.result.get().exitValue == 0) {
                abiListExec.standardOutput.asText.get().trim()
            } else {
                ""
            }

            val effectiveAbis = abiList.ifBlank {
                val primaryExec = providers.exec {
                    commandLine(adb, "-s", serial, "shell", "getprop", "ro.product.cpu.abi")
                    isIgnoreExitValue = true
                }
                if (primaryExec.result.get().exitValue != 0) {
                    val err = primaryExec.standardError.asText.get().trim()
                    throw GradleException("Failed to query ABI for device $serial via adb: $err")
                }
                primaryExec.standardOutput.asText.get().trim()
            }

            val abis = effectiveAbis.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            val flavor = abis.firstNotNullOfOrNull { abi ->
                when (abi) {
                    "arm64-v8a" -> "arm64"
                    "x86_64" -> "x86_64"
                    else -> null
                }
            } ?: throw GradleException(
                "Unsupported ABI(s) '$effectiveAbis' on device $serial. Supported ABIs: arm64-v8a, x86_64."
            )
            detected[serial] = flavor
        }

        val neededFlavors = detected.values.toSet()
        if ("arm64" in neededFlavors) dependsOn("assembleArm64Debug")
        if ("x86_64" in neededFlavors) dependsOn("assembleX86_64Debug")
    }

    deviceFlavors.set(detected)
}