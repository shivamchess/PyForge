plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.chaquopy)
}

val includeX86 = providers.gradleProperty("pyforge.includeX86_64")
    .map { it.equals("true", ignoreCase = true) }
    .orElse(false)
    .get()

val configuredBuildPython = providers.gradleProperty("pyforge.buildPython").orNull
    ?: System.getenv("PYFORGE_BUILD_PYTHON")

android {
    namespace = "dev.pyforge.ide.core.python"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        minSdk = 26
        ndk {
            abiFilters += buildList {
                add("arm64-v8a")
                if (includeX86) add("x86_64")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

chaquopy {
    defaultConfig {
        version = "3.13"
        if (!configuredBuildPython.isNullOrBlank()) {
            buildPython(configuredBuildPython)
        }
        // Keep source lines readable in Python tracebacks for clickable file:line navigation
        pyc {
            src = false
        }
        pip {
            // Tier 2 prebuilt cp313 android_24_arm64_v8a (16 KB aligned) scientific wheels
            install("numpy==1.26.2")
            install("pandas==2.1.3")
            install("pillow==11.0.0")
            install("matplotlib==3.8.4")
            // High-demand pure-Python libraries bundled offline-first
            install("requests")
            install("beautifulsoup4")
            install("flask")
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    api(libs.kotlinx.serialization.json)
}
