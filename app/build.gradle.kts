import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) {
        keystorePropsFile.inputStream().use { load(it) }
    }
}

fun signingProp(envName: String, propName: String): String? =
    System.getenv(envName)?.takeIf { it.isNotBlank() }
        ?: keystoreProps.getProperty(propName)?.takeIf { it.isNotBlank() }

val releaseKeystorePath = signingProp("KEYSTORE_FILE", "storeFile")
val releaseStorePassword = signingProp("KEYSTORE_PASSWORD", "storePassword")
val releaseKeyAlias = signingProp("KEYSTORE_ALIAS", "keyAlias") ?: "neitl-clock"
val releaseKeyPassword = signingProp("KEYSTORE_KEY_PASSWORD", "keyPassword") ?: releaseStorePassword
val releaseStoreType = signingProp("KEYSTORE_TYPE", "storeType") ?: "pkcs12"
val hasReleaseSigning = !releaseKeystorePath.isNullOrEmpty() && !releaseStorePassword.isNullOrEmpty()

android {
    namespace = "com.neitl.clock"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.neitl.clock"
        minSdk = 26
        targetSdk = 34
        val minVersionCode = 3
        versionCode = maxOf(System.getenv("VERSION_CODE")?.toIntOrNull() ?: minVersionCode, minVersionCode)
        versionName = System.getenv("VERSION_NAME")?.takeIf { it.isNotBlank() } ?: "1.2.0"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseKeystorePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                storeType = releaseStoreType
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            val isCi = System.getenv("CI") == "true"
            val isTag = System.getenv("GITHUB_REF_TYPE") == "tag"
            if (!hasReleaseSigning) {
                if (isCi && isTag) {
                    throw GradleException("Release builds for tagged releases on CI must configure KEYSTORE_FILE and KEYSTORE_PASSWORD.")
                }
                logger.warn("Release keystore not configured: release build will use debug signing")
            }
            signingConfig = signingConfigs.getByName(if (hasReleaseSigning) "release" else "debug")
        }
        debug {
            isMinifyEnabled = false
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    lint {
        abortOnError = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.recyclerview:recyclerview:1.3.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
