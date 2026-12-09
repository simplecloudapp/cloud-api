import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar

plugins {
    id("cloud-api.platform-conventions")
    alias(libs.plugins.fabric.loom)
}

val shade = configurations.create("shade")
val adventurePlatformModVersion =
    libs.versions.adventure.platform.mod
        .get()
val minecraftVersions =
    listOf(
        libs.versions.fabric.minecraft
            .get(),
        "26.3",
    )

dependencies {
    minecraft("com.mojang:minecraft:${libs.versions.fabric.minecraft.get()}")

    implementation(libs.fabric.loader)
    compileOnly(libs.fabric.lifecycle.events)
    compileOnly(libs.fabric.networking.api)

    compileOnly(libs.adventure.api)
    implementation(project(":api"))

    shade(project(":api")) {
        exclude(group = "net.kyori")
    }

    include(libs.adventure.api)
    include(libs.adventure.key)
    include(libs.adventure.gson)
    include(libs.adventure.json)
    include(libs.adventure.serializer.commons)
    include(libs.kyori.option)
}

val shadowJar =
    tasks.named<ShadowJar>("shadowJar") {
        configurations = listOf(shade)
        archiveFileName = "${project.name}-shaded.jar"
    }

tasks.jar {
    from(shadowJar.map { zipTree(it.archiveFile) }) {
        exclude("fabric.mod.json", "META-INF/MANIFEST.MF", "app/simplecloud/api/platform/fabric/**")
    }
    archiveFileName = "${isolated.rootProject.name}-${project.name}.jar"
}

sourceSets {
    main {
        blossom {
            resources {
                property("minecraftVersionRange", ">=${minecraftVersions.first()} <=${minecraftVersions.last()}")
                property("adventurePlatformModVersion", adventurePlatformModVersion)
            }
        }
    }
}

modrinth {
    uploadFile.set(tasks.jar)
    gameVersions = minecraftVersions
    loaders.addAll("fabric", "quilt")
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 25
}
