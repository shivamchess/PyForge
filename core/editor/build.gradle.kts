plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.pyforge.ide.core.editor"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        minSdk = 26
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
}

dependencies {
    implementation(project(":core:ui"))
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    api(platform(libs.sora.editor.bom))
    api(libs.sora.editor)
    implementation(libs.sora.language.textmate)
    // Optional LSP hook available for external Jedi/Pyright TCP or local-socket language servers
    compileOnly(libs.sora.editor.lsp)

    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
}
