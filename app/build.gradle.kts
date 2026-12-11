import com.android.build.api.artifact.SingleArtifact
import java.util.Properties
import javax.inject.Inject

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.parcelize")
}

// Release signing: CI passes the keystore through USUGAMI_* environment variables; a local build reads
// the git-ignored keystore.properties. Without either, release APKs are left unsigned.
val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}
fun signingValue(env: String, key: String): String? =
    providers.environmentVariable(env).orNull?.takeIf { it.isNotBlank() } ?: keystoreProperties.getProperty(key)

android {
    namespace = "io.github.nath_goa.usugami"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.nath_goa.usugami"
        minSdk = 26
        targetSdk = 36
        // AndroidJUnitRunner, with Usugami's request to be rated off (see UsugamiTestRunner).
        testInstrumentationRunner = "io.github.nath_goa.usugami.UsugamiTestRunner"
        versionCode = 28
        versionName = "4.2.0"
    }

    signingConfigs {
        val storePath = signingValue("USUGAMI_KEYSTORE_PATH", "storeFile")
        if (storePath != null) {
            create("release") {
                storeFile = rootProject.file(storePath)
                storePassword = signingValue("USUGAMI_KEYSTORE_PASSWORD", "storePassword")
                keyAlias = signingValue("USUGAMI_KEY_ALIAS", "keyAlias")
                keyPassword = signingValue("USUGAMI_KEY_PASSWORD", "keyPassword")
                enableV1Signing = false // only needed below Android 7.0; minSdk is 8.0
                enableV2Signing = true
                enableV3Signing = true // allows rotating the key later
            }
        }
    }

    // Three editions, all signed with the same key.
    // standard ("Usugami", Usugami.apk): text recognition with Google ML Kit through Google Play
    //   services, which downloads the models. The only edition with Google code.
    // ocr ("Usugami OCR", Usugami-ocr.apk): open-source text recognition built in; no Google libraries.
    //   The same app ID as standard, so either one installs over the other.
    // lite ("Usugami Lite", Usugami-lite.apk): no text recognition and no Google libraries. Its own
    //   app ID (io.github.nath_goa.usugami.lite) and launcher name, so it is a separate app that
    //   installs next to the others (F-Droid lists it as an app of its own).
    flavorDimensions += "edition"
    productFlavors {
        create("standard") {
            dimension = "edition"
            isDefault = true
            buildConfigField("String", "EDITION", "\"standard\"")
            buildConfigField("boolean", "HAS_OCR", "true")
            // Translate PDF (Google ML Kit): the standard edition only.
            buildConfigField("boolean", "HAS_TRANSLATION", "true")
            proguardFile("proguard-standard.pro")
            // ML Kit pulls in AppCompat, whose own keep rule for SearchView would keep ~200 KB of
            // unused AppCompat code and resources. The app is pure Compose and never uses it.
            optimization { keepRules { ignoreFrom("androidx.appcompat:appcompat") } }
        }
        create("lite") {
            dimension = "edition"
            applicationIdSuffix = ".lite"
            buildConfigField("String", "EDITION", "\"lite\"")
            buildConfigField("boolean", "HAS_OCR", "false")
            buildConfigField("boolean", "HAS_TRANSLATION", "false")
        }
        create("ocr") {
            dimension = "edition"
            buildConfigField("String", "EDITION", "\"ocr\"")
            buildConfigField("boolean", "HAS_OCR", "true")
            buildConfigField("boolean", "HAS_TRANSLATION", "false")
            // Phones are ARM; x86_64 is only for emulators, and release builds leave it out (below).
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    androidResources {
        // Usugami comes in English, French, Spanish, Hindi, German, Portuguese, Indonesian, Italian and Arabic
        // (also listed in res/xml/locales_config.xml); this drops the libraries' 80+ other translations (~300 KB).
        // "in" is the resource system's code for Indonesian ("id" would drop it); "pt" keeps values-pt for every Portuguese.
        localeFilters += listOf("en", "fr", "es", "hi", "de", "pt", "in", "it", "ar")
    }
    // The language can be switched inside the app, so an app bundle must not split languages off.
    bundle {
        language { enableSplit = false }
    }
    // Don't embed the dependency list that only Google can decrypt (F-Droid/IzzyOnDroid flag it).
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
    packaging {
        resources.excludes += listOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/*.version",
            "/kotlin/**",
            "/kotlin-tooling-metadata.json",
            "/DebugProbesKt.bin",
        )
    }
}

dependencies {
    implementation(project(":core"))
    implementation("androidx.core:core-ktx:1.18.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.compose.ui:ui:1.10.6")
    implementation("androidx.compose.foundation:foundation:1.10.6")
    implementation("androidx.compose.material3:material3:1.4.0")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.exifinterface:exifinterface:1.4.2")
    implementation("sh.calvin.reorderable:reorderable:3.1.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("com.tom-roush:pdfbox-android:2.0.27.0") {
        // BouncyCastle is only used for certificate-encrypted PDFs, which Usugami doesn't open.
        // Leaving it out saves space and drops an outdated crypto library.
        exclude(group = "org.bouncycastle")
    }
    // Only the standard edition has Google libraries: ML Kit's text recognition, whose models
    // Google Play services downloads, and for Translate PDF ML Kit's translation, which downloads
    // each language's pack itself, and its language identification, which is built in.
    "standardImplementation"("com.google.android.gms:play-services-mlkit-text-recognition:19.0.2")
    "standardImplementation"("com.google.android.gms:play-services-mlkit-text-recognition-devanagari:16.0.2")
    // F-Droid's recipes delete Google's dependency lines with sed. Copies of the recipes made before
    // 4.0.0 only delete the lines that name Play services' Maven group, so each of these two names
    // that group in a comment too.
    // ML Kit's translation brings the HTTP library OkHttp only to register itself with Google's
    // Firebase, which Usugami's process never contacts: OkHttp is left out, and a stand-in that
    // makes no connections takes its place (app/src/standard/java/okhttp3/OkHttp.kt).
    "standardImplementation"("com.google.mlkit:translate:17.0.3") { exclude(group = "com.squareup.okhttp3") } // com.google.android.gms (see above)
    "standardImplementation"("com.google.mlkit:language-id:17.0.6") // com.google.android.gms (see above)
    // Usugami OCR's built-in engine: ncnn and its JNI bridge, built from source (see :ocr-native).
    "ocrImplementation"(project(":ocr-native"))
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("junit:junit:4.13.2")
    // Compose's test rule drives the screens a frame at a time, for the tests that tap faster than the
    // screen updates (MultiClickDeviceTest and the editors' multi-click tests). The same version as
    // the app's Compose, which the tests run against.
    //noinspection GradleDependency
    androidTestImplementation("androidx.compose.ui:ui-test-junit4:1.10.6")
    // The Espresso it brings can't inject input on recent Android versions.
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
}

/**
 * Drops asset files that a build never reads.
 * - PDFBox's Scripts.txt (167 KB), which only embedding a font with OpenType substitutions reads.
 *   BidiMirroring.txt (7 KB) stays: PDFTextStripper's static initializer crashes without it.
 *   PDFBox's CMaps all stay (1.2 MB packed): the tables of the encodings Chinese, Japanese and
 *   Korean fonts name (UniJIS-UTF16-H, GBK-EUC-H, 90ms-RKSJ-H, ETen-B5-H, KSCms-UHC-H...), of
 *   their character collections (Adobe-Japan1-6...) and from each collection to Unicode
 *   (Adobe-Japan1-UCS2...). PDFBox opens a font's named encoding whenever it reads text in that
 *   font and can't read the page without it; with the collection's table it reads the text of a
 *   font that has no ToUnicode map, which Redact PDF's Find text then searches. A PDF may name
 *   any of them, and the ones 1.5.2 tried leaving out (the UTF-16 ones, GBKp) are among those the
 *   built-in CJK fonts of TCPDF and FPDF name. PDFBox must not write text in these fonts: see
 *   CjkFormFonts.
 * - With [withoutOcrFont] (Usugami Lite, which has no text recognition), the OCR text layer's font.
 */
abstract class PruneAssets : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val input: DirectoryProperty

    @get:Input
    abstract val withoutOcrFont: Property<Boolean>

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @get:Inject
    abstract val fs: FileSystemOperations

    @TaskAction
    fun prune() {
        val dropOcrFont = withoutOcrFont.get()
        // A PDFBox that kept its CMaps elsewhere would leave Find text unable to read CJK PDFs
        // without anyone noticing: the build stops instead.
        val cmaps = input.get().asFile.resolve("com/tom_roush/fontbox/resources/cmap")
        for (name in listOf("Identity-H", "UniJIS-UTF16-H", "GBKp-EUC-H", "Adobe-GB1-UCS2", "Adobe-CNS1-UCS2", "Adobe-Japan1-UCS2", "Adobe-Korea1-UCS2")) {
            if (!cmaps.resolve(name).isFile) throw GradleException("PDFBox's CMap $name isn't among the assets in $cmaps")
        }
        fs.sync {
            from(input)
            into(output)
            exclude("com/tom_roush/fontbox/resources/unicode/Scripts.txt")
            // fonts/LICENSE is the OCR font's license (SIL OFL).
            if (dropOcrFont) exclude("fonts/UsugamiOcr-Regular.ttf", "fonts/LICENSE")
        }
    }
}

/** Copies the repo's license, privacy policy and notices into assets/legal/ for the About screen. */
abstract class CopyLegalAssets : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val sources: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @get:Inject
    abstract val fs: FileSystemOperations

    @TaskAction
    fun copy() {
        fs.sync {
            from(sources)
            into(output.dir("legal"))
        }
    }
}

val copyLegalAssets = tasks.register<CopyLegalAssets>("copyLegalAssets") {
    sources.from(rootProject.files("LICENSE", "LICENSE-EXCEPTION.md", "PRIVACY.md", "THIRD_PARTY_NOTICES.md"))
}
// The notices inside Google's libraries, which only the standard edition contains.
val copyGoogleNotices = tasks.register<CopyLegalAssets>("copyGoogleNotices") {
    sources.from(rootProject.files("third_party/google-notices.txt"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(copyLegalAssets, CopyLegalAssets::output)
        if (variant.productFlavors.contains("edition" to "standard")) {
            variant.sources.assets?.addGeneratedSourceDirectory(copyGoogleNotices, CopyLegalAssets::output)
        }
        val prune = tasks.register<PruneAssets>("prune${variant.name.replaceFirstChar(Char::uppercase)}Assets") {
            withoutOcrFont.set(variant.productFlavors.contains("edition" to "lite"))
        }
        variant.artifacts.use(prune)
            .wiredWithDirectories(PruneAssets::input, PruneAssets::output)
            .toTransform(SingleArtifact.ASSETS)
    }
    // Real phones are ARM. The x86_64 copies of the OCR engine only matter for emulators, so release
    // builds of the OCR edition leave them out (arm64-v8a and armeabi-v7a stay). Debug builds keep
    // them for testing.
    onVariants(selector().withFlavor("edition" to "ocr").withBuildType("release")) { variant ->
        variant.packaging.jniLibs.excludes.addAll("lib/x86/**", "lib/x86_64/**")
    }
    // The same for Usugami's translating (ML Kit's translation and language identification). Its native
    // code is 29 MB stored as it is; kept compressed in the APK it is 14 MB, which the phone unpacks
    // once when it installs the app: the APK is 19 MB instead of 35 MB, for about 1 MB more room on
    // the phone.
    onVariants(selector().withFlavor("edition" to "standard").withBuildType("release")) { variant ->
        variant.packaging.jniLibs.excludes.addAll("lib/x86/**", "lib/x86_64/**")
        variant.packaging.jniLibs.useLegacyPackaging.set(true)
    }
}
