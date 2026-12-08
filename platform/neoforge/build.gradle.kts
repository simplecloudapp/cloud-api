import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar

plugins {
    id("cloud-api.platform-conventions")
    alias(libs.plugins.neoforge.moddev)
}

val shade = configurations.create("shade")
val adventurePlatformModVersion =
    libs.versions.adventure.platform.mod
        .get()
val minecraftVersions = listOf("26.2", "26.3")

neoForge {
    version = libs.versions.neoforge.get()

    runs {
        register("server") {
            server()
            programArgument("--nogui")
            gameDirectory = layout.projectDirectory.dir("run/server")
        }
    }

    mods {
        register("simplecloud_api") {
            sourceSet(sourceSets.main.get())
        }
    }
}

dependencies {
    compileOnly(libs.adventure.api)
    implementation(project(":api")) {
        exclude(group = "com.google.code.gson")
        exclude(group = "org.jspecify")
    }

    shade(project(":api")) {
        exclude(group = "net.kyori")
    }

    jarJar(libs.adventure.api)
    jarJar(libs.adventure.key)
    jarJar(libs.adventure.gson)
    jarJar(libs.adventure.json)
    jarJar(libs.adventure.serializer.commons)
    jarJar(libs.kyori.option)
}

val shadowJar =
    tasks.named<ShadowJar>("shadowJar") {
        configurations = listOf(shade)
        exclude("META-INF/services/java.security.Provider")
        archiveFileName = "${project.name}-shaded.jar"
    }

tasks.jar {
    from(shadowJar.map { zipTree(it.archiveFile) }) {
        exclude("META-INF/neoforge.mods.toml", "META-INF/MANIFEST.MF", "app/simplecloud/api/platform/neoforge/**")
    }
    archiveFileName = "${isolated.rootProject.name}-${project.name}.jar"
}

sourceSets {
    main {
        blossom {
            resources {
                property("minecraftVersionRange", "[${minecraftVersions.first()},${minecraftVersions.last()}]")
                property("neoForgeVersion", libs.versions.neoforge.get())
                property("adventurePlatformModVersion", adventurePlatformModVersion)
            }
        }
    }
}

modrinth {
    uploadFile.set(tasks.jar)
    gameVersions = minecraftVersions
    loaders.add("neoforge")
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 25
}
