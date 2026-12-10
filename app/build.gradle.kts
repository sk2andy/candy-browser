import java.util.Properties
import org.gradle.api.DefaultTask
import org.gradle.api.file.DuplicatesStrategy
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.TaskAction
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

abstract class GenerateLauncherShortcutResources : DefaultTask() {
    @get:Input
    abstract val applicationId: Property<String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        val xmlDirectory = outputDirectory.dir("xml").get().asFile
        xmlDirectory.mkdirs()
        xmlDirectory.resolve("shortcuts.xml").writeText(
            """<?xml version="1.0" encoding="utf-8"?>
<shortcuts xmlns:android="http://schemas.android.com/apk/res/android">
    <shortcut
        android:shortcutId="launcher_new_tab"
        android:enabled="true"
        android:icon="@mipmap/ic_shortcut_new_tab"
        android:shortcutShortLabel="@string/new_tab_title"
        android:shortcutLongLabel="@string/command_new_regular_tab_name">
        <intent
            android:action="dev.sk2andy.materialbrowser.action.NEW_TAB"
            android:targetPackage="${applicationId.get()}"
            android:targetClass="dev.sk2andy.materialbrowser.LauncherShortcutActivity" />
    </shortcut>
    <shortcut
        android:shortcutId="launcher_new_private_tab"
        android:enabled="true"
        android:icon="@mipmap/ic_shortcut_private_tab"
        android:shortcutShortLabel="@string/incognito"
        android:shortcutLongLabel="@string/command_new_incognito_tab_name">
        <intent
            android:action="dev.sk2andy.materialbrowser.action.NEW_PRIVATE_TAB"
            android:targetPackage="${applicationId.get()}"
            android:targetClass="dev.sk2andy.materialbrowser.LauncherShortcutActivity" />
    </shortcut>
</shortcuts>
""".trimIndent(),
            Charsets.UTF_8,
        )
    }
}

abstract class GenerateGeckoContentTopInsetScript : DefaultTask() {
    @get:InputFile
    abstract val sourceFile: RegularFileProperty

    @get:OutputFile
    abstract val outputFile: RegularFileProperty

    @TaskAction
    fun generate() {
        val source = sourceFile.get().asFile.readText(Charsets.UTF_8)
        val template = source
            .substringAfter("        \"\"\"\n", missingDelimiterValue = "")
            .substringBefore("\n        \"\"\".trimIndent()", missingDelimiterValue = "")
        check(template.isNotEmpty()) { "WebContentTopInsetScript template was not found." }
        val escapedDollar = "${'$'}" + "{'${'$'}'}"
        val script = template
            .trimIndent()
            .replace(escapedDollar, "${'$'}")
            .replace("${'$'}bridgeName", "CandyContentTopInset")
        check(escapedDollar !in script) {
            "WebContentTopInsetScript contains unresolved Kotlin dollar escapes."
        }
        val destination = outputFile.get().asFile
        destination.parentFile.mkdirs()
        destination.writeText(script + "\n", Charsets.UTF_8)
    }
}

abstract class GenerateSystemWebViewThirdPartyNotices : DefaultTask() {
    @get:InputFile
    abstract val sourceFile: RegularFileProperty

    @get:OutputFile
    abstract val outputFile: RegularFileProperty

    @TaskAction
    fun generate() {
        val source = sourceFile.get().asFile.readText(Charsets.UTF_8)
        val geckoSectionStart = "\nGecko default extensions\n------------------------\n"
        val apacheLicenseStart = "\n\n                                 Apache License"
        val startIndex = source.indexOf(geckoSectionStart)
        val endIndex = source.indexOf(apacheLicenseStart, startIndex + geckoSectionStart.length)
        check(startIndex >= 0 && endIndex > startIndex) {
            "Gecko extension notice section boundaries were not found."
        }
        val generated = source
            .removeRange(startIndex, endIndex)
            .replace(
                "This inventory reflects the full release runtime classpath for Candy Browser.",
                "This inventory reflects the System WebView release runtime classpath for Candy Browser.",
            )
        check("Gecko default extensions" !in generated && ".xpi" !in generated.lowercase()) {
            "System WebView notices still describe Gecko extension packages."
        }
        val destination = outputFile.get().asFile
        destination.parentFile.mkdirs()
        destination.writeText(generated, Charsets.UTF_8)
    }
}

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val releaseKeystorePropertiesFile = rootProject.file("keystore.properties")
val releaseKeystoreProperties = Properties().apply {
    if (releaseKeystorePropertiesFile.isFile) {
        releaseKeystorePropertiesFile.inputStream().use(::load)
    }
}

fun releaseSigningValue(propertyName: String, environmentVariable: String): String? =
    releaseKeystoreProperties.getProperty(propertyName)
        ?.takeIf(String::isNotBlank)
        ?: providers.environmentVariable(environmentVariable).orNull?.takeIf(String::isNotBlank)

fun validatedApplicationIdSuffix(value: String): String {
    require(value.matches(Regex("""\.[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)*"""))) {
        "candy.localReleaseApplicationIdSuffix must start with '.' and contain valid ID segments."
    }
    return value
}

fun validatedAppLabel(value: String): String {
    require(value.isNotBlank() && value.none(Char::isISOControl)) {
        "candy.localReleaseAppLabel must contain visible text without control characters."
    }
    return value
}

val releaseSigningValues = mapOf(
    "storeFile" to releaseSigningValue("storeFile", "CANDY_RELEASE_KEYSTORE_PATH"),
    "storePassword" to releaseSigningValue("storePassword", "CANDY_RELEASE_STORE_PASSWORD"),
    "keyAlias" to releaseSigningValue("keyAlias", "CANDY_RELEASE_KEY_ALIAS"),
    "keyPassword" to releaseSigningValue("keyPassword", "CANDY_RELEASE_KEY_PASSWORD"),
)
val missingReleaseSigningValues = releaseSigningValues.filterValues { it == null }.keys
val hasReleaseSigning = missingReleaseSigningValues.isEmpty()
val playUploadSigningValues = mapOf(
    "storeFile" to releaseSigningValue(
        "playStoreFile",
        "CANDY_PLAY_UPLOAD_KEYSTORE_PATH",
    ),
    "storePassword" to releaseSigningValue(
        "playStorePassword",
        "CANDY_PLAY_UPLOAD_STORE_PASSWORD",
    ),
    "keyAlias" to releaseSigningValue("playKeyAlias", "CANDY_PLAY_UPLOAD_KEY_ALIAS"),
    "keyPassword" to releaseSigningValue(
        "playKeyPassword",
        "CANDY_PLAY_UPLOAD_KEY_PASSWORD",
    ),
)
val missingPlayUploadSigningValues = playUploadSigningValues.filterValues { it == null }.keys
val hasPlayUploadSigning = missingPlayUploadSigningValues.isEmpty()
val candyVersionCode = providers.gradleProperty("candy.versionCode").orElse("1")
val candyVersionName = providers.gradleProperty("candy.versionName").orElse("0.1")
val playNightly = providers.gradleProperty("candy.playNightly")
    .map(String::toBooleanStrict)
    .orElse(false)
val candyReleaseNotesFile = providers.gradleProperty("candy.releaseNotesFile")
    .orElse(candyVersionName.map { version -> "release-notes/$version.md" })
val releaseNotesImageSyntax = Regex("""!\[([^]]+)]\(([^)]+)\)""")
val releaseNotesImageFiles = providers.provider {
    val notes = rootProject.file(candyReleaseNotesFile.get())
    if (!notes.isFile) {
        emptyList()
    } else {
        val prefix = "https://raw.githubusercontent.com/sk2andy/candy-browser/" +
            "v${candyVersionName.get()}/docs/screenshots/"
        releaseNotesImageSyntax.findAll(notes.readText(Charsets.UTF_8))
            .mapNotNull { match ->
                match.groupValues[2]
                    .takeIf { target -> target.startsWith(prefix) }
                    ?.removePrefix(prefix)
                    ?.let { fileName -> rootProject.file("docs/screenshots/$fileName") }
            }
            .toList()
    }
}
val debugApplicationIdSuffix =
    providers.gradleProperty("candy.debugApplicationIdSuffix").orElse(".linkpeek")
val debugAppLabel = providers.gradleProperty("candy.debugAppLabel").orElse("Candy Link Peek")
val localReleaseApplicationIdSuffix =
    providers.gradleProperty("candy.localReleaseApplicationIdSuffix")
        .orElse(".local")
        .map(::validatedApplicationIdSuffix)
val localReleaseAppLabel =
    providers.gradleProperty("candy.localReleaseAppLabel")
        .orElse("Candy Browser Local")
        .map(::validatedAppLabel)
val releaseAbi = providers.gradleProperty("candy.releaseAbi").map { value ->
    require(value == "arm64-v8a") {
        "candy.releaseAbi must be arm64-v8a."
    }
    value
}
val compressNativeLibs = providers.gradleProperty("candy.compressNativeLibs")
    .map(String::toBooleanStrict)
    .orElse(false)
val performanceDiagnostics = providers.gradleProperty("candy.performanceDiagnostics")
    .map(String::toBooleanStrict)
    .orElse(false)

android {
    namespace = "dev.sk2andy.materialbrowser"
    ndkVersion = "27.2.12479018"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "dev.sk2andy.materialbrowser"
        minSdk = 31
        targetSdk = 36
        versionCode = candyVersionCode.get().toInt()
        versionName = candyVersionName.get()
        manifestPlaceholders["appLabel"] = "@string/app_name"
        manifestPlaceholders["networkSecurityConfig"] = "@xml/network_security_config"
        buildConfigField("boolean", "ENABLE_GITHUB_UPDATES", "false")
        buildConfigField("boolean", "NIGHTLY_BUILD", "false")
        buildConfigField("boolean", "FOSS_DISTRIBUTION", "false")
        buildConfigField("boolean", "SYSTEM_WEBVIEW_ONLY", "false")
        buildConfigField("boolean", "TRUST_USER_CERTIFICATES", "false")
        // Firefox Android's public client registration requires its native WebChannel return path.
        buildConfigField("String", "MOZILLA_CLIENT_ID", "\"a2270f727f45f648\"")
        buildConfigField("String", "MOZILLA_REDIRECT_URI", "\"urn:ietf:wg:oauth:2.0:oob:oauth-redirect-webchannel\"")
        buildConfigField(
            "boolean",
            "ENABLE_PERFORMANCE_DIAGNOSTICS",
            performanceDiagnostics.get().toString(),
        )
        manifestPlaceholders["performanceDiagnosticsEnabled"] =
            performanceDiagnostics.get().toString()
        buildConfigField("String", "RELEASE_NOTES_VERSION", "\"${candyVersionName.get()}\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        releaseAbi.orNull?.let { abi ->
            ndk {
                abiFilters += abi
            }
        }
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("full") {
            dimension = "distribution"
        }

        create("foss") {
            dimension = "distribution"
            applicationIdSuffix = ".foss"
            manifestPlaceholders["appLabel"] = "Candy FOSS"
            buildConfigField("boolean", "FOSS_DISTRIBUTION", "true")
            proguardFile("proguard-foss-rules.pro")
        }

        create("systemwebview") {
            dimension = "distribution"
            applicationIdSuffix = ".systemwebview"
            manifestPlaceholders["appLabel"] = "Candy System WebView"
            manifestPlaceholders["performanceDiagnosticsEnabled"] = "false"
            buildConfigField("boolean", "SYSTEM_WEBVIEW_ONLY", "true")
        }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(requireNotNull(releaseSigningValues["storeFile"]))
                storePassword = requireNotNull(releaseSigningValues["storePassword"])
                keyAlias = requireNotNull(releaseSigningValues["keyAlias"])
                keyPassword = requireNotNull(releaseSigningValues["keyPassword"])
            }
        }
        if (hasPlayUploadSigning) {
            create("playUpload") {
                storeFile = rootProject.file(requireNotNull(playUploadSigningValues["storeFile"]))
                storePassword = requireNotNull(playUploadSigningValues["storePassword"])
                keyAlias = requireNotNull(playUploadSigningValues["keyAlias"])
                keyPassword = requireNotNull(playUploadSigningValues["keyPassword"])
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = debugApplicationIdSuffix.get()
            versionNameSuffix = "-debug"
            manifestPlaceholders["appLabel"] = debugAppLabel.get()
        }

        release {
            isMinifyEnabled = true
            buildConfigField("boolean", "ENABLE_GITHUB_UPDATES", "true")
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }

        create("localRelease") {
            initWith(getByName("release"))
            applicationIdSuffix = localReleaseApplicationIdSuffix.get()
            versionNameSuffix = "-local"
            manifestPlaceholders["appLabel"] = localReleaseAppLabel.get()
            buildConfigField("boolean", "ENABLE_GITHUB_UPDATES", "false")
            matchingFallbacks += listOf("release")
        }

        create("playRelease") {
            initWith(getByName("release"))
            buildConfigField("boolean", "ENABLE_GITHUB_UPDATES", "false")
            buildConfigField("boolean", "NIGHTLY_BUILD", playNightly.get().toString())
            signingConfig = signingConfigs.findByName("playUpload")
            matchingFallbacks += listOf("release")
        }

        create("userCaDebug") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".ca.debug"
            manifestPlaceholders["appLabel"] = "Candy CA Debug"
            manifestPlaceholders["networkSecurityConfig"] =
                "@xml/network_security_config_user_ca"
            buildConfigField("boolean", "TRUST_USER_CERTIFICATES", "true")
            matchingFallbacks += listOf("debug")
        }

        create("userCaRelease") {
            initWith(getByName("release"))
            applicationIdSuffix = ".ca"
            manifestPlaceholders["appLabel"] = "Candy CA"
            manifestPlaceholders["networkSecurityConfig"] =
                "@xml/network_security_config_user_ca"
            buildConfigField("boolean", "TRUST_USER_CERTIFICATES", "true")
            matchingFallbacks += listOf("release")
        }

        create("nightly") {
            initWith(getByName("release"))
            applicationIdSuffix = ".nightly"
            buildConfigField("boolean", "NIGHTLY_BUILD", "true")
            matchingFallbacks += listOf("release")
        }

        create("userCaNightly") {
            initWith(getByName("userCaRelease"))
            applicationIdSuffix = ".ca.nightly"
            manifestPlaceholders["appLabel"] = "Candy CA Nightly"
            buildConfigField("boolean", "NIGHTLY_BUILD", "true")
            matchingFallbacks += listOf("release")
        }
    }

    sourceSets {
        getByName("main").assets.srcDir(
            layout.buildDirectory.dir("generated/candySyncIcons/assets").get().asFile,
        )
        getByName("main").assets.srcDir(
            layout.buildDirectory.dir("generated/releaseNotes/assets").get().asFile,
        )
        getByName("full").assets.srcDir(
            layout.buildDirectory.dir("generated/geckoPrivacy/assets").get().asFile,
        )
        getByName("foss").assets.srcDir(
            layout.buildDirectory.dir("generated/geckoPrivacy/assets").get().asFile,
        )
        getByName("full").assets.srcDir("src/gecko/assets")
        getByName("foss").assets.srcDir("src/gecko/assets")
        getByName("systemwebview").java.srcDir("src/full/java")
        getByName("systemwebview").assets.srcDir(
            layout.buildDirectory.dir("generated/systemWebViewNotices/assets").get().asFile,
        )
        getByName("userCaDebug").res.srcDir("src/userCa/res")
        getByName("userCaRelease").res.srcDir("src/userCa/res")
        getByName("userCaNightly").res.srcDir("src/userCa/res")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        jniLibs.useLegacyPackaging = compressNativeLibs.get()
    }
}

androidComponents {
    beforeVariants(selector().withBuildType("playRelease")) { variant ->
        variant.enable = variant.productFlavors.toMap()["distribution"] == "full"
    }

    beforeVariants(selector().withBuildType("userCaNightly")) { variant ->
        variant.enable = variant.productFlavors.toMap()["distribution"] == "full"
    }

    onVariants { variant ->
        if (variant.buildType == "nightly") {
            val appLabel = when (variant.productFlavors.toMap()["distribution"]) {
                "full" -> "Candy Browser Nightly"
                "foss" -> "Candy FOSS Nightly"
                "systemwebview" -> "Candy System WebView Nightly"
                else -> error("Unknown nightly distribution: ${variant.name}")
            }
            variant.manifestPlaceholders.put("appLabel", appLabel)
        }
        val capitalizedVariantName = variant.name.replaceFirstChar(Char::uppercaseChar)
        val generateLauncherShortcuts = tasks.register<GenerateLauncherShortcutResources>(
            "generate${capitalizedVariantName}LauncherShortcutResources",
        ) {
            applicationId.set(variant.applicationId)
        }
        variant.sources.res?.addGeneratedSourceDirectory(
            generateLauncherShortcuts,
            GenerateLauncherShortcutResources::outputDirectory,
        )
    }
}

val generateCandySyncDeviceIconAsset by tasks.registering(Copy::class) {
    val catalog = rootProject.file("sync/protocol/device-icons-v1.json")
    inputs.file(catalog)
    from(catalog)
    into(layout.buildDirectory.dir("generated/candySyncIcons/assets"))
    rename { "candy_sync_device_icons_v1.json" }
    duplicatesStrategy = DuplicatesStrategy.FAIL
}

val generateSystemWebViewThirdPartyNotices by tasks.registering(
    GenerateSystemWebViewThirdPartyNotices::class,
) {
    sourceFile.set(layout.projectDirectory.file("src/full/assets/third_party_notices.txt"))
    outputFile.set(
        layout.buildDirectory.file(
            "generated/systemWebViewNotices/assets/third_party_notices.txt",
        ),
    )
}

tasks.matching { task ->
    task.name.endsWith("Build") && task.name.startsWith("preSystemwebview")
}.configureEach {
    dependsOn(generateSystemWebViewThirdPartyNotices)
}

val generateGeckoFormDraftAsset by tasks.registering(Copy::class) {
    from(layout.projectDirectory.file("src/main/assets/web_text_operations.js"))
    from(layout.projectDirectory.file("src/main/assets/form_drafts.js"))
    into(layout.buildDirectory.dir("generated/geckoPrivacy/assets/candy_privacy"))
}

val generateGeckoPrivacyRuleAssets by tasks.registering(Sync::class) {
    val ruleAssets = listOf("candy_default_rules.txt")
    from(ruleAssets.map { fileName -> layout.projectDirectory.file("src/main/assets/$fileName") })
    into(layout.buildDirectory.dir("generated/geckoPrivacy/assets/candy_privacy/rules"))
    duplicatesStrategy = DuplicatesStrategy.FAIL
}

val generateGeckoContentTopInsetScript by tasks.registering(
    GenerateGeckoContentTopInsetScript::class,
) {
    sourceFile.set(
        layout.projectDirectory.file(
            "src/main/java/dev/sk2andy/materialbrowser/browser/WebContentTopInsetScript.kt",
        ),
    )
    outputFile.set(
        layout.buildDirectory.file(
            "generated/geckoPrivacy/assets/candy_privacy/content_top_inset.js",
        ),
    )
}

val verifyGeckoDefaultExtensionAssets by tasks.registering(Exec::class) {
    group = "verification"
    description = "Verifies pinned Gecko default-extension identities and XPI integrity."
    workingDir(rootProject.projectDir)
    commandLine(
        "python3",
        rootProject.file("scripts/generate_gecko_default_extensions.py"),
        "verify",
    )
    inputs.file(
        layout.projectDirectory.file("src/gecko/assets/gecko_default_extensions/catalog.json"),
    )
    inputs.files(
        fileTree(layout.projectDirectory.dir("src/gecko/assets/gecko_default_extensions")) {
            include("*.xpi")
        },
    )
}

tasks.matching { task ->
    task.name.endsWith("Build") &&
        (task.name.startsWith("preFull") || task.name.startsWith("preFoss"))
}.configureEach {
    dependsOn(generateGeckoFormDraftAsset)
    dependsOn(generateGeckoPrivacyRuleAssets)
    dependsOn(generateGeckoContentTopInsetScript)
    dependsOn(verifyGeckoDefaultExtensionAssets)
}

val validateReleaseNotes by tasks.registering {
    group = "verification"
    description = "Validates the Markdown release notes packaged into the app."
    val releaseNotes = candyReleaseNotesFile.map(rootProject::file)
    inputs.property("releaseNotesVersion", candyVersionName)
    inputs.property("releaseNotesPath", candyReleaseNotesFile)
    inputs.file(releaseNotes)

    doLast {
        val version = candyVersionName.get()
        val expectedPath = "release-notes/$version.md"
        val configuredPath = candyReleaseNotesFile.get().replace('\\', '/')
        check(configuredPath == expectedPath) {
            "Release notes must use the version-matched path $expectedPath, got $configuredPath."
        }
        val file = releaseNotes.get()
        check(file.isFile) { "Release notes do not exist: ${file.absolutePath}" }
        val bytes = file.readBytes()
        check(bytes.isNotEmpty() && bytes.size <= 65_536) {
            "Release notes must contain 1..65536 UTF-8 bytes, got ${bytes.size}."
        }
        val content = bytes.toString(Charsets.UTF_8)
        check(!content.startsWith('\uFEFF') && content.lineSequence().firstOrNull()?.startsWith("# ") == true) {
            "Release notes must be UTF-8 without BOM and start with one '# ' heading."
        }
        val lines = content
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .lines()
        check(lines.all { line -> line.length <= 8_192 }) {
            "Release notes contain a line longer than 8192 characters."
        }
        check(lines.count(String::isNotBlank) <= 256) {
            "Release notes must contain at most 256 non-empty lines."
        }
        var codeBlockOpen = false
        lines.forEach { line ->
            if (!codeBlockOpen && line.startsWith("```")) {
                codeBlockOpen = true
            } else if (codeBlockOpen && line == "```") {
                codeBlockOpen = false
            }
        }
        check(!codeBlockOpen) { "Release notes contain an unclosed fenced code block." }
        check(content.none { character ->
            character.code in 0..31 && character != '\n' && character != '\r' && character != '\t'
        }) {
            "Release notes contain unsupported control characters."
        }
        val imageMatches = releaseNotesImageSyntax.findAll(content).toList()
        check(imageMatches.size <= 2) { "Release notes support at most two screenshots." }
        val expectedImagePrefix = "https://raw.githubusercontent.com/sk2andy/candy-browser/" +
            "v$version/docs/screenshots/"
        val imageFiles = imageMatches.map { match ->
            val altText = match.groupValues[1].trim()
            val target = match.groupValues[2]
            check(altText.isNotEmpty()) { "Every release-note screenshot needs useful alt text." }
            check(target.startsWith(expectedImagePrefix)) {
                "Release-note screenshots must use tag-pinned URLs below $expectedImagePrefix."
            }
            val fileName = target.removePrefix(expectedImagePrefix)
            check(fileName.matches(Regex("""[A-Za-z0-9][A-Za-z0-9._-]*\.(png|jpe?g|webp)"""))) {
                "Unsupported release-note screenshot path: $fileName."
            }
            rootProject.file("docs/screenshots/$fileName").also { image ->
                check(image.isFile) { "Release-note screenshot does not exist: ${image.absolutePath}" }
                check(image.length() in 1..2_097_152) {
                    "Release-note screenshot must contain 1..2097152 bytes: ${image.absolutePath}."
                }
            }
        }
        check(imageFiles.sumOf { image -> image.length() } <= 4_194_304) {
            "Release-note screenshots exceed the 4 MiB packaged limit."
        }
    }
}

val generateReleaseNotesAsset by tasks.registering(Sync::class) {
    dependsOn(validateReleaseNotes)
    inputs.files(releaseNotesImageFiles)
    from(candyReleaseNotesFile.map(rootProject::file)) {
        rename { "candy_release_notes.md" }
    }
    from(releaseNotesImageFiles) {
        into("release-notes-images")
    }
    into(layout.buildDirectory.dir("generated/releaseNotes/assets"))
    duplicatesStrategy = DuplicatesStrategy.FAIL
}

tasks.named("preBuild").configure {
    dependsOn(generateCandySyncDeviceIconAsset)
    dependsOn(generateReleaseNotesAsset)
}

val validateReleaseSigning by tasks.registering {
    group = "verification"
    description = "Checks that release signing credentials and the keystore are available."

    doLast {
        check(missingReleaseSigningValues.isEmpty()) {
            "Missing release signing values: ${missingReleaseSigningValues.sorted().joinToString()}. " +
                "Configure keystore.properties or the CANDY_RELEASE_* environment variables."
        }

        val keystoreFile = rootProject.file(requireNotNull(releaseSigningValues["storeFile"]))
        check(keystoreFile.isFile) {
            "Release keystore does not exist: ${keystoreFile.absolutePath}"
        }
    }
}

tasks.matching {
    it.name == "preFullReleaseBuild" ||
        it.name == "preFullLocalReleaseBuild" ||
        it.name == "preFullUserCaReleaseBuild" ||
        it.name == "preSystemwebviewReleaseBuild" ||
        it.name == "preFullNightlyBuild" ||
        it.name == "preFossNightlyBuild" ||
        it.name == "preSystemwebviewNightlyBuild" ||
        it.name == "preFullUserCaNightlyBuild"
}.configureEach {
    dependsOn(validateReleaseSigning)
}

listOf("release", "nightly").forEach { buildType ->
    val capitalizedBuildType = buildType.replaceFirstChar(Char::uppercaseChar)
    val verifySystemWebViewDependencies = tasks.register("verifySystemWebView${capitalizedBuildType}Dependencies") {
        group = "verification"
        description = "Rejects GeckoView from the System WebView-only release runtime."

        doLast {
            val violations = configurations.getByName("systemwebview${capitalizedBuildType}RuntimeClasspath")
                .incoming
                .resolutionResult
                .allComponents
                .mapNotNull { it.moduleVersion }
                .filter { module -> module.group == "org.mozilla.geckoview" }
                .map { it.toString() }
                .sorted()

            check(violations.isEmpty()) {
                "System WebView release contains GeckoView runtime dependencies: " +
                    violations.joinToString()
            }
        }
    }

    tasks.matching { it.name == "preSystemwebview${capitalizedBuildType}Build" }.configureEach {
        dependsOn(verifySystemWebViewDependencies)
    }

    val verifyFossDependencies = tasks.register("verifyFoss${capitalizedBuildType}Dependencies") {
        group = "verification"
        description = "Rejects proprietary Google runtime dependencies from the FOSS release."

        doLast {
            val forbiddenGroups = listOf(
                "com.google.android.datatransport",
                "com.google.android.gms",
                "com.google.android.odml",
                "com.google.firebase",
                "com.google.mlkit",
            )
            val violations = configurations.getByName("foss${capitalizedBuildType}RuntimeClasspath")
                .incoming
                .resolutionResult
                .allComponents
                .mapNotNull { it.moduleVersion }
                .filter { module ->
                    forbiddenGroups.any { group ->
                        module.group == group || module.group.startsWith("$group.")
                    }
                }
                .map { it.toString() }
                .sorted()

            check(violations.isEmpty()) {
                "FOSS release contains forbidden Google runtime dependencies: " +
                    violations.joinToString()
            }
        }
    }

    tasks.matching { it.name == "preFoss${capitalizedBuildType}Build" }.configureEach {
        dependsOn(verifyFossDependencies)
    }
}

val geckoViewDependency = "org.mozilla.geckoview:geckoview-omni:161.0.20261118180411"

configurations.named("fossImplementation") {
    exclude(group = "com.google.android.gms", module = "play-services-fido")
}

// GeckoView Omni supplies Glean's native library inside libxul; package it only once.
configurations.configureEach {
    resolutionStrategy.capabilitiesResolution.withCapability("org.mozilla.telemetry:glean-native") {
        select(geckoViewDependency)
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(project(":pocket-runtime"))
    implementation("com.optimaize.languagedetector:language-detector:0.6") {
        exclude(group = "com.intellij", module = "annotations")
    }
    // Optimaize requires an SLF4J 1.x binding in minified builds. Keep detector logging silent.
    runtimeOnly("org.slf4j:slf4j-nop:1.7.36")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.core:core-ktx:1.18.0")
    // Gecko uses Android's framework Credential Manager for WebAuthn on API 34+. AndroidX keeps
    // password save/select available across system and Full-build Google providers.
    implementation("androidx.credentials:credentials:1.5.0")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")
    // GeckoView resolves Media3 core at 1.11.1; keep the system-session API on that same version.
    implementation("androidx.media3:media3-session:1.11.1")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.2.0")
    implementation("androidx.webkit:webkit:1.16.0")
    implementation("androidx.work:work-runtime-ktx:2.11.2")
    implementation("com.google.guava:guava:33.2.1-android")
    implementation("com.github.Dimezis:BlurView:version-3.2.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jsoup:jsoup:1.23.2")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.24.3")
    implementation("com.lambdapioneer.argon2kt:argon2kt:1.6.0")
    implementation("org.mozilla.components:service-firefox-accounts:160.0")
    implementation("org.mozilla.components:browser-storage-sync:160.0")
    implementation("org.mozilla.components:support-appservices:160.0")
    implementation("org.mozilla.appservices:syncmanager:160.0")
    implementation("org.mozilla.components:lib-fetch-httpurlconnection:160.0")
    implementation("org.mozilla.telemetry:glean:70.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
    "fullImplementation"(geckoViewDependency)
    "fossImplementation"(geckoViewDependency)
    "systemwebviewCompileOnly"(geckoViewDependency)
    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.material3:material3:1.4.0-alpha08")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    "fullImplementation"("com.google.android.gms:play-services-code-scanner:16.1.0")
    "fullImplementation"("com.google.mlkit:genai-prompt:1.0.0-beta4")
    "fullImplementation"("androidx.credentials:credentials-play-services-auth:1.5.0")
    "fullImplementation"("com.google.android.gms:play-services-cast-framework:21.4.0") {
        exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib")
    }
    "systemwebviewImplementation"("com.google.android.gms:play-services-code-scanner:16.1.0")
    "systemwebviewImplementation"("com.google.mlkit:genai-prompt:1.0.0-beta4")
    "systemwebviewImplementation"("androidx.credentials:credentials-play-services-auth:1.5.0")
    "systemwebviewImplementation"("com.google.android.gms:play-services-cast-framework:21.4.0") {
        exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib")
    }

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation(geckoViewDependency)

    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    androidTestImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    androidTestImplementation(geckoViewDependency)
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.05.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    add("userCaDebugImplementation", "androidx.compose.ui:ui-tooling")
    add("userCaDebugImplementation", "androidx.compose.ui:ui-test-manifest")
}
