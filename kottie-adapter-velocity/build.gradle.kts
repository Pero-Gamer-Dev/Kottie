dependencies {
    api(project(":kottie-api"))
    api(project(":kottie-server-spi"))
    // Runtime builder, KottieRuntime, FallbackRegionScheduler live in core (required by host bridges)
    api(project(":kottie-core"))
    api(project(":kottie-packets"))
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.slf4j.api)
}
