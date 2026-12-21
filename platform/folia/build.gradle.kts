plugins {
    id("cloud-api.platform-conventions")
}

dependencies {
    compileOnly(libs.folia.api)
    compileOnly(libs.jnats)
    compileOnly(libs.adventure.proto)
    compileOnly(libs.adventure.api)
    implementation(project(":api")) {
        exclude(group = "net.kyori")
    }

    testImplementation(libs.folia.api)
    testImplementation(libs.jnats)
    testImplementation(libs.mockito.core)
}

modrinth {
    loaders.add("folia")
}
