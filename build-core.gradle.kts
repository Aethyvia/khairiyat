// Root build used with -PcoreOnly: builds and tests the plain-Kotlin core without the Android SDK.
plugins {
    alias(libs.plugins.kotlin.jvm) apply false
}
