import groovy.json.JsonSlurper
import java.util.Properties
import javax.inject.Inject
import org.gradle.process.ExecOperations
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// ---------------------------------------------------------------------------------------------
// Non-secret build policy: build-config.json is the single source of truth for the application
// id, version and SDK levels (build-release.bat verifies the built APK against the same file).
// ---------------------------------------------------------------------------------------------
@Suppress("UNCHECKED_CAST")
val buildPolicy = JsonSlurper().parse(rootProject.file("build-config.json")) as Map<String, Any?>

@Suppress("UNCHECKED_CAST")
fun policySection(name: String): Map<String, Any?> =
    buildPolicy[name] as? Map<String, Any?> ?: throw GradleException("build-config.json: missing \"$name\" section")

fun policyInt(section: Map<String, Any?>, key: String): Int =
    (section[key] as? Number)?.toInt() ?: throw GradleException("build-config.json: \"$key\" must be a number")

fun policyString(section: Map<String, Any?>, key: String): String =
    (section[key] as? String)?.takeIf { it.isNotBlank() } ?: throw GradleException("build-config.json: \"$key\" must be text")

val appPolicy = policySection("app")
val androidPolicy = policySection("android")

// ---------------------------------------------------------------------------------------------
// Signing. The release key, its password file and the public certificate fingerprint are created
// or validated by build-release.bat (scripts/build-release.ps1) BEFORE Gradle runs; they live in
// the project's private signing/ folder. A release is never built unsigned or with a debug key.
// ---------------------------------------------------------------------------------------------
val releaseSigningFile: File = rootProject.file("signing/release.properties")
val releaseSigning = Properties().apply {
    if (releaseSigningFile.isFile) releaseSigningFile.inputStream().use { load(it) }
}
val debugKeystoreFile: File = rootProject.file("signing/debug.p12")

android {
    namespace = "com.vislupus.bulgariana1"
    compileSdk = policyInt(androidPolicy, "compileSdk")
    // build-release.bat passes the newest installed build-tools version so nothing is downloaded.
    (findProperty("vislupus.buildToolsVersion") as String?)?.takeIf { it.isNotBlank() }?.let { buildToolsVersion = it }

    defaultConfig {
        applicationId = policyString(appPolicy, "applicationId")
        minSdk = policyInt(androidPolicy, "minSdk")
        targetSdk = policyInt(androidPolicy, "targetSdk")
        versionCode = policyInt(appPolicy, "versionCode")
        versionName = policyString(appPolicy, "versionName")
    }

    signingConfigs {
        create("release") {
            if (releaseSigningFile.isFile) {
                storeFile = rootProject.file("signing/" + releaseSigning.getProperty("storeFile", ""))
                storePassword = releaseSigning.getProperty("storePassword")
                keyAlias = releaseSigning.getProperty("keyAlias")
                keyPassword = releaseSigning.getProperty("keyPassword")
                storeType = releaseSigning.getProperty("storeType", "PKCS12")
            }
        }
        // Project-local debug identity (never the global ~/.android/debug.keystore).
        getByName("debug") {
            storeFile = debugKeystoreFile
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
            storeType = "PKCS12"
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
        getByName("debug") {
            // Debug and release can be installed side by side.
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = false
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = true
        warningsAsErrors = false
    }

    packaging {
        resources {
            // Kotlin reflection metadata and version stamps are not used at runtime (no kotlin-reflect).
            excludes += listOf("/kotlin/**", "/META-INF/*.version", "/META-INF/*.kotlin_module", "/DebugProbesKt.bin")
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // No runtime libraries: the app uses only the Android framework and the Kotlin standard library.
    testImplementation("junit:junit:4.13.2")
    // Real org.json implementation for JVM unit tests (Android's copy is only a stub there).
    testImplementation("org.json:json:20240303")
}

// ---------------------------------------------------------------------------------------------
// Project-local debug key: created automatically (with the JDK's keytool) the first time a debug
// build needs it. The debug key uses the conventional public password "android"; it is not secret.
// ---------------------------------------------------------------------------------------------
abstract class EnsureProjectDebugKeystore : DefaultTask() {
    @get:Inject
    abstract val execOperations: ExecOperations

    @get:Internal
    abstract val keystore: RegularFileProperty

    @TaskAction
    fun ensure() {
        val target = keystore.get().asFile
        if (target.isFile) return
        target.parentFile.mkdirs()
        val windows = System.getProperty("os.name").startsWith("Windows", ignoreCase = true)
        val keytool = File(System.getProperty("java.home"), "bin/" + if (windows) "keytool.exe" else "keytool")
        if (!keytool.isFile) throw GradleException("keytool not found next to the Gradle JDK: $keytool")
        val staging = File(target.parentFile, ".debug-${System.nanoTime()}.p12.tmp")
        try {
            execOperations.exec {
                commandLine(
                    keytool.absolutePath, "-genkeypair", "-noprompt",
                    "-keystore", staging.absolutePath, "-storetype", "PKCS12",
                    "-alias", "androiddebugkey", "-keyalg", "RSA", "-keysize", "2048", "-validity", "10950",
                    "-dname", "CN=Android Debug,O=Android,C=US",
                    "-storepass", "android", "-keypass", "android",
                )
            }
            if (!target.exists() && !staging.renameTo(target)) {
                throw GradleException("Could not create $target")
            }
        } finally {
            staging.delete()
        }
    }
}

val ensureProjectDebugKeystore = tasks.register<EnsureProjectDebugKeystore>("ensureProjectDebugKeystore") {
    group = "signing"
    description = "Creates the project-local debug signing key signing/debug.p12 if it is missing."
    keystore.set(debugKeystoreFile)
}

tasks.configureEach {
    if (name.startsWith("validateSigning") && name.contains("Debug")) dependsOn(ensureProjectDebugKeystore)
}

// Refuse to package a release without the project's release key (no unsigned or debug-signed release).
gradle.taskGraph.whenReady {
    val packagesRelease = allTasks.any { it.project == project && (it.name == "packageRelease" || it.name == "validateSigningRelease") }
    if (packagesRelease) {
        val missing = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
            .filter { releaseSigning.getProperty(it).isNullOrBlank() }
        val keystore = rootProject.file("signing/" + releaseSigning.getProperty("storeFile", ""))
        if (!releaseSigningFile.isFile || missing.isNotEmpty() || !keystore.isFile) {
            throw GradleException(
                "Release signing material is missing or incomplete (signing/release.properties). " +
                    "Build releases with build-release.bat: it creates or validates the project's signing key before Gradle runs.",
            )
        }
    }
}
