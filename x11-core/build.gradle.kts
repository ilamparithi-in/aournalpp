import javax.xml.parsers.DocumentBuilderFactory

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.termux.x11"
    compileSdk {
        version = release(libs.versions.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
        }
    }
    ndkVersion = libs.versions.ndkVersion.get()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")
        
        ndk {
            abiFilters.addAll(listOf("arm64-v8a", "x86_64"))
        }

        buildConfigField("String", "VERSION_NAME", "\"1.03.01\"")
        buildConfigField("String", "COMMIT", "\"termux-x11\"")
        buildConfigField("String", "APPLICATION_ID", "\"dev.ilamparithi.aournalpp\"")

        val aidlHeaders = layout.buildDirectory.dir("generated/aidl_headers").get().asFile

        externalNativeBuild {
            cmake {
                cppFlags("-std=c++17 -fexceptions -frtti")
                arguments(
                    "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON",
                    "-DANDROID_STL=c++_shared",
                    "-DPython3_EXECUTABLE=/usr/bin/python3",
                    "-DLOADER=${rootDir}/submodules/termux-x11/shell-loader/src/main/c/loader.cpp",
                    "-DAIDL_HEADERS=${aidlHeaders.absolutePath}",
                    "-DAPPLICATION_ID=dev.ilamparithi.aournalpp"
                )
            }
        }
    }

    sourceSets {
        getByName("main") {
            java.directories += listOf(
                "src/main/java",
                "../submodules/termux-x11/lorie/src/main/java",
                "../submodules/termux-x11/shell-loader/stub/src/main/java",
                layout.buildDirectory.dir("generated/java").get().asFile.absolutePath
            )
            aidl.directories += listOf(
                "../submodules/termux-x11/lorie/src/main/aidl"
            )
            res.directories += listOf(
                "src/main/res",
                "../submodules/termux-x11/lorie/src/main/res",
                layout.buildDirectory.dir("generated/templateRes").get().asFile.absolutePath
            )
            jniLibs.directories += listOf(
                "src/main/jniLibs",
                "../submodules/termux-x11/lorie/src/main/jniLibs"
            )
        }
    }

    externalNativeBuild {
        cmake {
            path("../submodules/termux-x11/lorie/src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    buildFeatures {
        aidl = true
        buildConfig = true
        compose = true
    }

    compileOptions {
        val jv = JavaVersion.toVersion(libs.versions.javaVersion.get())
        sourceCompatibility = jv
        targetCompatibility = jv
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.appcompat)
    implementation(libs.material)
    api(libs.androidx.preference)
    api(libs.androidx.preference.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.material3)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

val generatePrefs = tasks.register("generatePrefs") {
    val prefsXmlFile = file("../submodules/termux-x11/lorie/src/main/res/xml/preferences.xml")
    val outputDir = layout.buildDirectory.dir("generated/java/com/termux/x11").get().asFile
    val outputFile = File(outputDir, "Prefs.java")
    inputs.file(prefsXmlFile)
    outputs.file(outputFile)

    doLast {
        outputDir.mkdirs()
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(prefsXmlFile)
        val nodeList = doc.getElementsByTagName("*")
        data class PrefItem(val type: String, val key: String, val defaultVal: String, val entries: String? = null, val values: String? = null)
        val preferences = mutableListOf<PrefItem>()

        for (i in 0 until nodeList.length) {
            val node = nodeList.item(i)
            val key = node.attributes?.getNamedItem("app:key")?.nodeValue ?: continue
            val rawDefault = node.attributes?.getNamedItem("app:defaultValue")?.nodeValue ?: ""
            val defaultVal = if (key == "touchMode") "3" else rawDefault
            when (node.nodeName) {
                "EditTextPreference" -> {
                    if (key != "extra_keys_config") {
                        preferences.add(PrefItem("String", key, defaultVal))
                    }
                }
                "SeekBarPreference" -> preferences.add(PrefItem("Int", key, defaultVal))
                "ListPreference" -> {
                    val entries = node.attributes?.getNamedItem("app:entries")?.nodeValue?.removePrefix("@array/") ?: ""
                    val values = node.attributes?.getNamedItem("app:entryValues")?.nodeValue?.removePrefix("@array/") ?: ""
                    preferences.add(PrefItem("List", key, defaultVal, entries, values))
                }
                "SwitchPreferenceCompat" -> preferences.add(PrefItem("Boolean", key, defaultVal))
            }
        }

        val sb = StringBuilder()
        sb.append("package com.termux.x11;\n")
        sb.append("import java.util.HashMap;\n")
        sb.append("import android.content.Context;\n")
        sb.append("import android.content.SharedPreferences;\n")
        sb.append("import com.termux.x11.utils.TermuxX11ExtraKeys;\n\n")
        sb.append("public class Prefs extends LoriePreferences.PrefsProto {\n")
        for (p in preferences) {
            when (p.type) {
                "Int", "Boolean" -> sb.append("  public final ${p.type}Preference ${p.key} = new ${p.type}Preference(\"${p.key}\", ${p.defaultVal});\n")
                "String" -> sb.append("  public final StringPreference ${p.key} = new StringPreference(\"${p.key}\", \"${p.defaultVal}\");\n")
                "List" -> sb.append("  public final ${p.type}Preference ${p.key} = new ${p.type}Preference(\"${p.key}\", \"${p.defaultVal}\", R.array.${p.entries}, R.array.${p.values});\n")
            }
        }
        sb.append("  public final StringPreference extra_keys_config = new StringPreference(\"extra_keys_config\", TermuxX11ExtraKeys.DEFAULT_IVALUE_EXTRA_KEYS);\n")
        sb.append("  public final HashMap<String, Preference> keys = new HashMap<>() {{\n")
        for (p in preferences) {
            sb.append("    put(\"${p.key}\", ${p.key});\n")
        }
        sb.append("    put(\"extra_keys_config\", extra_keys_config);\n")
        sb.append("  }};\n\n")
        sb.append("  public Prefs() {}\n")
        sb.append("  public Prefs(Context ctx) {\n")
        sb.append("    attach(ctx, android.preference.PreferenceManager.getDefaultSharedPreferences(ctx));\n")
        sb.append("  }\n\n")
        sb.append("  @Override\n")
        sb.append("  public void attach(Context ctx, SharedPreferences preferences) {\n")
        sb.append("    super.attach(ctx, preferences);\n")
        sb.append("    Object legacyKeepScreenOn = preferences.getAll().get(\"keepScreenOn\");\n")
        sb.append("    if (legacyKeepScreenOn instanceof Boolean && !preferences.contains(\"screenIdleTimeout\"))\n")
        sb.append("      preferences.edit().putString(\"screenIdleTimeout\", ((Boolean) legacyKeepScreenOn) ? \"never\" : \"system\").commit();\n")
        sb.append("  }\n")
        sb.append("}\n")

        outputFile.writeText(sb.toString())
    }
}

val generateShortcuts = tasks.register("generateShortcuts") {
    val templateFile = file("../submodules/termux-x11/lorie/src/main/templates/xml/shortcuts.xml")
    val outputDir = layout.buildDirectory.dir("generated/templateRes/xml").get().asFile
    val outputFile = File(outputDir, "lorie_shortcuts.xml")
    inputs.file(templateFile)
    outputs.file(outputFile)

    doLast {
        outputDir.mkdirs()
        val text = templateFile.readText().replace("@@APPLICATION_ID@@", "dev.ilamparithi.aournalpp")
        outputFile.writeText(text)
    }
}

val applySubmodulePatches = tasks.register("applySubmodulePatches") {
    description = "Pre-applies termux-x11 submodule patches sequentially before CMake runs"
    val lorieCppDir = file("../submodules/termux-x11/lorie/src/main/cpp")
    val patches = listOf(
        "libxtrans" to "patches/Xtrans.patch",
        "xkbcomp" to "patches/xkbcomp.patch",
        "libxkbfile" to "patches/xkbfile.patch",
        "libx11" to "patches/x11.patch",
        "xserver" to "patches/xserver.patch",
        "libepoxy" to "patches/libepoxy.patch",
        "pixman" to "patches/pixman.patch"
    )

    val stampFile = layout.buildDirectory.file("patches_applied.stamp")
    inputs.files(patches.map { File(lorieCppDir, it.second) })
    outputs.file(stampFile)

    doLast {
        patches.forEach { (dirName, patchName) ->
            val targetDir = File(lorieCppDir, dirName)
            val patchFile = File(lorieCppDir, patchName)
            if (targetDir.exists() && patchFile.exists()) {
                val checkCmd = ProcessBuilder("bash", "-c", "patch -p1 -d '${targetDir.absolutePath}' -i '${patchFile.absolutePath}' -R --dry-run > /dev/null 2>&1")
                    .start()
                if (checkCmd.waitFor() != 0) {
                    val applyCmd = ProcessBuilder("bash", "-c", "patch -p1 -N -d '${targetDir.absolutePath}' -i '${patchFile.absolutePath}' -r -")
                        .start()
                    applyCmd.waitFor()
                }
            }
        }
        stampFile.get().asFile.apply {
            parentFile?.mkdirs()
            writeText("applied")
        }
    }
}

val generateAidlHeaders = tasks.register("generateAidlHeaders") {
    val aidlSrcDir = tasks.named("compileDebugAidl", com.android.build.gradle.tasks.AidlCompile::class.java)
        .flatMap { it.sourceOutputDir }
    val aidlHeadersDir = layout.buildDirectory.dir("generated/aidl_headers").get().asFile
    inputs.dir(aidlSrcDir)
    outputs.dir(aidlHeadersDir)

    doLast {
        aidlHeadersDir.deleteRecursively()
        aidlHeadersDir.mkdirs()
        val srcDir = aidlSrcDir.get().asFile
        val descriptorRegex = Regex("""DESCRIPTOR = "([^"]+)"""")
        val txRegex = Regex("""TRANSACTION_(\w+) = \(android\.os\.IBinder\.FIRST_CALL_TRANSACTION \+ (\d+)\)""")
        srcDir.walkTopDown().filter { it.isFile && it.extension == "java" }.forEach { javaFile ->
            val name = javaFile.nameWithoutExtension
            val text = javaFile.readText()
            val descriptor = descriptorRegex.find(text)?.groupValues?.get(1)
            if (descriptor != null) {
                val codes = txRegex.findAll(text).joinToString("\n") { m ->
                    val method = m.groupValues[1]
                    val offset = m.groupValues[2].toInt()
                    "    ${name}_${method} = ${1 + offset},"
                }
                File(aidlHeadersDir, "${name}.h").writeText(
                    "#pragma once\n#define ${name}_DESCRIPTOR \"$descriptor\"\nenum {\n$codes\n};\n"
                )
            }
        }
    }
}

tasks.named("preBuild") {
    dependsOn(generatePrefs)
    dependsOn(generateShortcuts)
    dependsOn(applySubmodulePatches)
}

tasks.matching { it.name.startsWith("configureCMake") }.configureEach {
    dependsOn(applySubmodulePatches)
    dependsOn(generateAidlHeaders)
}
