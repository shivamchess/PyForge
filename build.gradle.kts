// Top-level build file. AGP 9.5+ enables built-in Kotlin by default;
// declaring the Kotlin Compose / Serialization plugins aligns KGP to 2.4.10
// (required by sora-editor 0.24.7 and Compose BOM 2026.11.01).
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.chaquopy) apply false
}
