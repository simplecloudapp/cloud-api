plugins {
    id("cloud-api.platform-conventions")
}

dependencies {
    compileOnly(libs.bungeecord)
    compileOnly(libs.luckperms)
    compileOnly(libs.jnats)
    compileOnly(libs.adventure.api)
    compileOnly(libs.adventure.gson)
    implementation(libs.adventure.bungeecord)
    implementation(project(":platform:shared"))
    implementation(project(":api")) {
        exclude(group = "net.kyori")
    }

    testImplementation(libs.mockito.core)
    testImplementation(libs.bungeecord)
    testImplementation(libs.adventure.api)
}

modrinth {
    loaders.addAll("bungeecord", "waterfall")
}
