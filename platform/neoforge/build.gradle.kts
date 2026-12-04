import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar

plugins {
    id("cloud-api.platform-conventions")
    alias(libs.plugins.neoforge.moddev)
}

val shade = configurations.create("shade")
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
    implementation(project(":api")) {
        exclude(group = "com.google.code.gson")
        exclude(group = "org.jspecify")
    }

    shade(project(":api"))
}

tasks.named<ShadowJar>("shadowJar") {
    configurations = listOf(shade)

    // Bouncy Castle's service file names a class its jar lacks, and NeoForge refuses to boot on that.
    exclude("META-INF/services/java.security.Provider")
}

sourceSets {
    main {
        blossom {
            resources {
                property("minecraftVersionRange", "[${minecraftVersions.first()},${minecraftVersions.last()}]")
                property("neoForgeVersion", libs.versions.neoforge.get())
            }
        }
    }
}

modrinth {
    gameVersions = minecraftVersions
    loaders.add("neoforge")
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 25
}
