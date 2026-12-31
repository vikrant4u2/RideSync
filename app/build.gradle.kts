import groovy.json.JsonSlurper
import java.util.Base64
import java.util.Properties
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.cyclonedx.bom")
    id("app.cash.licensee")
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

val mapsApiKey = localProperties.getProperty("MAPS_API_KEY")
    ?: System.getenv("MAPS_API_KEY")
    ?: "YOUR_GOOGLE_MAPS_AND_PLACES_API_KEY"

// Mobile apps use Google AdMob (which serves Google AdSense/AdMob demand).
// Defaults to Google's official test IDs when production IDs are not set in local.properties.
val admobAppId = localProperties.getProperty("ADMOB_APP_ID")
    ?: System.getenv("ADMOB_APP_ID")
    ?: "ca-app-pub-3940256099942544~3347511713"

val admobBannerAdUnitId = localProperties.getProperty("ADMOB_BANNER_AD_UNIT_ID")
    ?: System.getenv("ADMOB_BANNER_AD_UNIT_ID")
    ?: "ca-app-pub-3940256099942544/9214589741"

val admobInterstitialAdUnitId = localProperties.getProperty("ADMOB_INTERSTITIAL_AD_UNIT_ID")
    ?: System.getenv("ADMOB_INTERSTITIAL_AD_UNIT_ID")
    ?: "ca-app-pub-3940256099942544/1033173712"

val firebaseDebugOptIn = (localProperties.getProperty("FIREBASE_DEBUG_OPT_IN")
    ?: project.findProperty("ridesync.firebaseDebugView")?.toString()
    ?: System.getenv("FIREBASE_DEBUG_OPT_IN"))
    ?.equals("true", ignoreCase = true) == true

val hasGoogleServicesConfig = listOf(
    file("google-services.json"),
    file("src/debug/google-services.json"),
    file("src/release/google-services.json")
).any { it.exists() }

android {
    namespace = "com.thinkingparts.ridesync"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.thinkingparts.ridesync"
        minSdk = 26
        targetSdk = 36
        versionCode = 11
        versionName = "1.4.2"

        group = "com.thinkingparts.ridesync"
        version = versionName ?: "1.4.2"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        resourceConfigurations += listOf("en", "hi")
        manifestPlaceholders["MAPS_API_KEY"] = mapsApiKey
        manifestPlaceholders["ADMOB_APP_ID"] = admobAppId
        buildConfigField("String", "MAPS_API_KEY", "\"$mapsApiKey\"")
        buildConfigField("String", "ADMOB_APP_ID", "\"$admobAppId\"")
        buildConfigField("String", "ADMOB_BANNER_AD_UNIT_ID", "\"$admobBannerAdUnitId\"")
        buildConfigField("String", "ADMOB_INTERSTITIAL_AD_UNIT_ID", "\"$admobInterstitialAdUnitId\"")
        buildConfigField("Boolean", "FIREBASE_CONFIGURED", hasGoogleServicesConfig.toString())
        buildConfigField("Boolean", "FIREBASE_DEBUG_OPT_IN", firebaseDebugOptIn.toString())
    }

    signingConfigs {
        val storePath = keystoreProperties.getProperty("storeFile")
        if (!storePath.isNullOrBlank() && rootProject.file(storePath).exists()) {
            create("release") {
                storeFile = rootProject.file(storePath)
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    packaging {
        resources {
            excludes += setOf(
                "DebugProbesKt.bin",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "/META-INF/{AL2.0,LGPL2.1}"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
        lintConfig = file("lint.xml")
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.2.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Google Maps & Places SDK
    implementation("com.google.android.gms:play-services-maps:19.0.0")
    implementation("com.google.android.gms:play-services-location:21.3.0")
    implementation("com.google.android.libraries.places:places:4.4.1")

    // Google Mobile Ads (AdMob / AdSense for mobile apps)
    implementation("com.google.android.gms:play-services-ads:23.6.0")

    // Google Play In-App Review
    implementation("com.google.android.play:review-ktx:2.0.2")

    // Firebase Analytics & Crashlytics (BoM-managed, free Spark-tier services only)
    implementation(platform("com.google.firebase:firebase-bom:33.12.0"))
    implementation("com.google.firebase:firebase-analytics")
    implementation("com.google.firebase:firebase-crashlytics")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
}

licensee {
    allow("Apache-2.0")
    allow("MIT")
    allow("BSD-2-Clause")
    allow("BSD-3-Clause")
    allowUrl("https://developer.android.com/studio/terms.html") {
        because("Android Software Development Kit and Google Play Services License Agreement")
    }
    allowUrl("https://cloud.google.com/maps-platform/terms/") {
        because("Google Maps Platform Terms of Service for Places SDK")
    }
    allowUrl("https://developer.android.com/guide/playcore/license") {
        because("Google Play Core SDK Terms of Service for Play In-App Review")
    }
}

tasks.withType<org.cyclonedx.gradle.CyclonedxDirectTask>().configureEach {
    includeConfigs.set(listOf("releaseRuntimeClasspath"))
    projectType.set(org.cyclonedx.model.Component.Type.APPLICATION)
    schemaVersion.set(org.cyclonedx.Version.VERSION_16)
    includeBomSerialNumber.set(false)
    includeLicenseText.set(true)
    jsonOutput.set(layout.buildDirectory.file("reports/compliance/ridesync-release-sbom.json"))
    xmlOutput.set(layout.buildDirectory.file("reports/compliance/ridesync-release-sbom.xml"))
}

@CacheableTask
abstract class GenerateReleaseComplianceTask : DefaultTask() {

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val artifactsJsonFile: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val sbomJsonFile: RegularFileProperty

    @get:Input
    abstract val appVersionName: Property<String>

    @get:Input
    abstract val appVersionCode: Property<Int>

    @get:OutputDirectory
    abstract val generatedAssetsDir: DirectoryProperty

    @get:OutputFile
    abstract val noticesMarkdownFile: RegularFileProperty

    @get:OutputFile
    abstract val inventoryCsvFile: RegularFileProperty

    @TaskAction
    fun generate() {
        val slurper = JsonSlurper()
        @Suppress("UNCHECKED_CAST")
        val artifacts = (slurper.parse(artifactsJsonFile.get().asFile) as? List<Map<String, Any?>>).orEmpty()
        @Suppress("UNCHECKED_CAST")
        val sbomRoot = (slurper.parse(sbomJsonFile.get().asFile) as? Map<String, Any?>).orEmpty()
        @Suppress("UNCHECKED_CAST")
        val sbomComponents = (sbomRoot["components"] as? List<Map<String, Any?>>).orEmpty()

        data class SbomMeta(
            val publisher: String,
            val sha256: String,
            val licenseTexts: Map<String, String>
        )

        val sbomByGav = sbomComponents.associate { comp ->
            val group = comp["group"]?.toString().orEmpty()
            val name = comp["name"]?.toString().orEmpty()
            val version = comp["version"]?.toString().orEmpty()
            val publisher = comp["publisher"]?.toString().orEmpty()
            @Suppress("UNCHECKED_CAST")
            val hashes = (comp["hashes"] as? List<Map<String, Any?>>).orEmpty()
            val sha256 = hashes.firstOrNull { it["alg"]?.toString() == "SHA-256" }
                ?.get("content")?.toString().orEmpty()
            val texts = linkedMapOf<String, String>()
            @Suppress("UNCHECKED_CAST")
            val licenses = (comp["licenses"] as? List<Map<String, Any?>>).orEmpty()
            licenses.forEach { entry ->
                @Suppress("UNCHECKED_CAST")
                val lic = entry["license"] as? Map<String, Any?> ?: return@forEach
                val key = lic["id"]?.toString() ?: lic["name"]?.toString().orEmpty()
                @Suppress("UNCHECKED_CAST")
                val textObj = lic["text"] as? Map<String, Any?>
                val rawContent = textObj?.get("content")?.toString().orEmpty()
                val encoding = textObj?.get("encoding")?.toString().orEmpty()
                val decoded = if (encoding.equals("base64", ignoreCase = true) && rawContent.isNotBlank()) {
                    runCatching {
                        String(Base64.getMimeDecoder().decode(rawContent), Charsets.UTF_8)
                    }.getOrElse { rawContent }
                } else {
                    rawContent
                }.replace("\r\n", "\n").trim()
                if (key.isNotBlank() && decoded.isNotBlank()) {
                    texts[key] = decoded
                }
            }
            "$group:$name:$version" to SbomMeta(publisher, sha256, texts)
        }

        data class DepEntry(
            val groupId: String,
            val artifactId: String,
            val version: String,
            val name: String,
            val publisher: String,
            val licenseKey: String,
            val licenseName: String,
            val licenseUrl: String,
            val sourceUrl: String,
            val sha256: String
        )

        val collectedLicenseTexts = linkedMapOf<String, String>()
        val entries = artifacts.map { art ->
            val groupId = art["groupId"]?.toString().orEmpty()
            val artifactId = art["artifactId"]?.toString().orEmpty()
            val version = art["version"]?.toString().orEmpty()
            val name = art["name"]?.toString().takeUnless { it.isNullOrBlank() } ?: artifactId
            @Suppress("UNCHECKED_CAST")
            val spdxList = (art["spdxLicenses"] as? List<Map<String, Any?>>).orEmpty()
            @Suppress("UNCHECKED_CAST")
            val unknownList = (art["unknownLicenses"] as? List<Map<String, Any?>>).orEmpty()

            val licKeys = mutableListOf<String>()
            val licNames = mutableListOf<String>()
            val licUrls = mutableListOf<String>()
            spdxList.forEach { lic ->
                val id = lic["identifier"]?.toString().orEmpty()
                val lName = lic["name"]?.toString().orEmpty()
                val url = lic["url"]?.toString().orEmpty()
                if (id.isNotBlank()) licKeys.add(id)
                if (lName.isNotBlank()) licNames.add(lName) else if (id.isNotBlank()) licNames.add(id)
                if (url.isNotBlank()) licUrls.add(url)
            }
            unknownList.forEach { lic ->
                val lName = lic["name"]?.toString().orEmpty()
                val url = lic["url"]?.toString().orEmpty()
                val key = lName.ifBlank { url }
                if (key.isNotBlank()) licKeys.add(key)
                if (lName.isNotBlank()) licNames.add(lName) else if (url.isNotBlank()) licNames.add(url)
                if (url.isNotBlank()) licUrls.add(url)
            }

            @Suppress("UNCHECKED_CAST")
            val scmUrl = (art["scm"] as? Map<String, Any?>)?.get("url")?.toString().orEmpty()
            val sbomMeta = sbomByGav["$groupId:$artifactId:$version"]
            sbomMeta?.licenseTexts?.forEach { (k, v) ->
                collectedLicenseTexts.putIfAbsent(k, v)
            }

            DepEntry(
                groupId = groupId,
                artifactId = artifactId,
                version = version,
                name = name,
                publisher = sbomMeta?.publisher.orEmpty(),
                licenseKey = licKeys.joinToString(" OR ").ifBlank { "Unspecified" },
                licenseName = licNames.joinToString(" OR ").ifBlank { "Unspecified" },
                licenseUrl = licUrls.joinToString(", "),
                sourceUrl = scmUrl,
                sha256 = sbomMeta?.sha256.orEmpty()
            )
        }.sortedWith(compareBy({ it.groupId }, { it.artifactId }, { it.version }))

        val countsByLicense = entries.groupingBy { it.licenseKey }.eachCount()
            .toList().sortedByDescending { it.second }

        val versionLabel = "${appVersionName.get()} (versionCode ${appVersionCode.get()})"

        val md = buildString {
            appendLine("# RideSync Third-Party Dependency Inventory & Notices")
            appendLine()
            appendLine("Generated automatically by Gradle (`:app:generateReleaseCompliance`) for **RideSync $versionLabel** (`releaseRuntimeClasspath`).")
            appendLine("Contains **${entries.size}** validated release runtime dependencies.")
            appendLine()
            appendLine("## License Summary")
            appendLine()
            appendLine("| License | Count |")
            appendLine("| --- | ---: |")
            countsByLicense.forEach { (lic, count) ->
                appendLine("| ${lic.replace("|", "\\|")} | $count |")
            }
            appendLine()
            appendLine("## Release Dependency Inventory")
            appendLine()
            appendLine("| Dependency | Version | License | Source / Terms URL | SHA-256 |")
            appendLine("| --- | --- | --- | --- | --- |")
            entries.forEach { e ->
                val coord = "`${e.groupId}:${e.artifactId}`"
                val refUrl = e.sourceUrl.ifBlank { e.licenseUrl }
                val urlCell = if (refUrl.isNotBlank()) "[Link]($refUrl)" else "-"
                val hashCell = if (e.sha256.isNotBlank()) "`${e.sha256.take(16)}...`" else "-"
                val licCell = e.licenseKey.replace("|", "\\|")
                appendLine("| $coord | `${e.version}` | $licCell | $urlCell | $hashCell |")
            }
            appendLine()
            appendLine("## Relevant Licenses & Notices")
            appendLine()
            val byLicenseGroup = entries.groupBy { it.licenseKey to it.licenseUrl }
                .toList()
                .sortedBy { it.first.first }
            byLicenseGroup.forEach { (licPair, libs) ->
                val (licKey, licUrl) = licPair
                appendLine("### $licKey")
                if (licUrl.isNotBlank()) {
                    appendLine("Terms / License URL: $licUrl")
                }
                appendLine()
                appendLine("Applies to (${libs.size}):")
                libs.forEach { lib ->
                    appendLine("- `${lib.groupId}:${lib.artifactId}:${lib.version}` (${lib.name})")
                }
                val resolvedTexts = collectedLicenseTexts[licKey]
                    ?.let { listOf(licKey to it) }
                    ?: licKey.split(" OR ").mapNotNull { part ->
                        val trimmed = part.trim()
                        collectedLicenseTexts.entries.firstOrNull { (k, _) ->
                            k.equals(trimmed, ignoreCase = true)
                        }?.toPair()
                    }
                resolvedTexts.forEach { (_, text) ->
                    appendLine()
                    appendLine("```text")
                    appendLine(text)
                    appendLine("```")
                }
                appendLine()
            }
        }

        val mdFile = noticesMarkdownFile.get().asFile
        mdFile.parentFile.mkdirs()
        mdFile.writeText(md, Charsets.UTF_8)

        fun csvCell(value: String): String = "\"" + value.replace("\"", "\"\"") + "\""
        val csv = buildString {
            appendLine("GroupId,ArtifactId,Version,Name,Publisher,LicenseIdOrName,LicenseUrl,SourceUrl,SHA256")
            entries.forEach { e ->
                appendLine(
                    listOf(
                        e.groupId,
                        e.artifactId,
                        e.version,
                        e.name,
                        e.publisher,
                        e.licenseKey,
                        e.licenseUrl,
                        e.sourceUrl,
                        e.sha256
                    ).joinToString(",") { csvCell(it) }
                )
            }
        }
        val csvOut = inventoryCsvFile.get().asFile
        csvOut.parentFile.mkdirs()
        csvOut.writeText(csv, Charsets.UTF_8)

        val txtNotices = buildString {
            appendLine("RideSync $versionLabel - Third-Party Open Source & SDK Notices")
            appendLine("Dependencies: ${entries.size} (releaseRuntimeClasspath)")
            appendLine("========================================================================")
            appendLine()
            entries.forEach { e ->
                appendLine("${e.groupId}:${e.artifactId}:${e.version} (${e.name})")
                appendLine("  License: ${e.licenseName} [${e.licenseKey}]")
                if (e.licenseUrl.isNotBlank()) appendLine("  Terms:   ${e.licenseUrl}")
                if (e.sourceUrl.isNotBlank()) appendLine("  Source:  ${e.sourceUrl}")
                if (e.sha256.isNotBlank()) appendLine("  SHA-256: ${e.sha256}")
            }
            if (collectedLicenseTexts.isNotEmpty()) {
                appendLine()
                appendLine("========================================================================")
                appendLine("LICENSE TEXTS")
                appendLine("========================================================================")
                collectedLicenseTexts.entries.sortedBy { it.key }.forEach { (k, text) ->
                    appendLine()
                    appendLine("--- $k ---")
                    appendLine(text)
                }
            }
        }
        val assetsDir = generatedAssetsDir.get().asFile
        assetsDir.mkdirs()
        assetsDir.resolve("third_party_notices.txt").writeText(txtNotices, Charsets.UTF_8)
    }
}

val generateReleaseCompliance = tasks.register<GenerateReleaseComplianceTask>("generateReleaseCompliance") {
    group = "reporting"
    description = "Generates CycloneDX SBOM, Licensee audit, dependency inventory CSV, and third-party notices."
    dependsOn("licenseeAndroidRelease", "cyclonedxDirectBom")
    artifactsJsonFile.set(layout.buildDirectory.file("reports/licensee/androidRelease/artifacts.json"))
    sbomJsonFile.set(layout.buildDirectory.file("reports/compliance/ridesync-release-sbom.json"))
    appVersionName.set(android.defaultConfig.versionName ?: "unknown")
    appVersionCode.set(android.defaultConfig.versionCode ?: 0)
    noticesMarkdownFile.set(layout.buildDirectory.file("reports/compliance/THIRD_PARTY_NOTICES.md"))
    inventoryCsvFile.set(layout.buildDirectory.file("reports/compliance/ridesync-dependency-inventory.csv"))
}

abstract class SyncRootNoticesTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val sourceNoticesFile: RegularFileProperty

    @get:OutputFile
    abstract val targetNoticesFile: RegularFileProperty

    @TaskAction
    fun sync() {
        val src = sourceNoticesFile.get().asFile
        val dest = targetNoticesFile.get().asFile
        dest.parentFile.mkdirs()
        src.copyTo(dest, overwrite = true)
    }
}

val syncThirdPartyNotices = tasks.register<SyncRootNoticesTask>("syncThirdPartyNotices") {
    group = "reporting"
    description = "Syncs generated THIRD_PARTY_NOTICES.md to the repository root for release tracking."
    dependsOn(generateReleaseCompliance)
    sourceNoticesFile.set(generateReleaseCompliance.flatMap { it.noticesMarkdownFile })
    targetNoticesFile.set(rootProject.layout.projectDirectory.file("THIRD_PARTY_NOTICES.md"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(
            generateReleaseCompliance,
            GenerateReleaseComplianceTask::generatedAssetsDir
        )
    }
}

tasks.matching { it.name == "assembleRelease" || it.name == "bundleRelease" }.configureEach {
    finalizedBy(syncThirdPartyNotices)
}

if (hasGoogleServicesConfig) {
    apply(plugin = "com.google.gms.google-services")
    apply(plugin = "com.google.firebase.crashlytics")
    android.buildTypes.named("debug") {
        (this as org.gradle.api.plugins.ExtensionAware).extensions.configure(
            com.google.firebase.crashlytics.buildtools.gradle.CrashlyticsExtension::class.java
        ) {
            mappingFileUploadEnabled = false
        }
    }
    android.buildTypes.named("release") {
        (this as org.gradle.api.plugins.ExtensionAware).extensions.configure(
            com.google.firebase.crashlytics.buildtools.gradle.CrashlyticsExtension::class.java
        ) {
            mappingFileUploadEnabled = true
        }
    }
}
