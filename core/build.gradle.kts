plugins {
    id("org.jetbrains.kotlin.jvm")
    alias(libs.plugins.kotlin.serialization)
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
dependencies {
    api(libs.serialization.json)
    // The same encryption as in the browser page: X25519, XSalsa20 and Poly1305. Android 9 has none of them.
    implementation(libs.bouncycastle)
    testImplementation(libs.junit)
}
