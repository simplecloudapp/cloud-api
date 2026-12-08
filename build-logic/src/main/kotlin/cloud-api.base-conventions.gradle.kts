import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import net.ltgt.gradle.errorprone.CheckSeverity
import net.ltgt.gradle.errorprone.errorprone
import org.gradle.accessors.dm.LibrariesForLibs
import org.gradle.authentication.http.BasicAuthentication

plugins {
    id("java-library")
    id("maven-publish")
    id("com.gradleup.shadow")
    id("com.diffplug.spotless")
    id("net.ltgt.errorprone")
    checkstyle
}

val libs = the<LibrariesForLibs>()

repositories {
    mavenCentral()
    mavenLocal()
    maven("https://repo.papermc.io/repository/maven-public")
    maven("https://repo.simplecloud.app/snapshots")
    maven("https://buf.build/gen/maven")
    maven("https://central.sonatype.com/repository/maven-snapshots/") {
        mavenContent { snapshotsOnly() }
    }
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(21)
}

dependencies {
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    errorprone(libs.errorprone.core)
    errorprone(libs.nullaway)
}

tasks.withType<JavaCompile>().configureEach {
    options.errorprone {
        disableWarningsInGeneratedCode = true
        excludedPaths = ".*/build/generated/.*"
        disable(
            "EmptyCatch",
            "FutureReturnValueIgnored",
            "InlineMeSuggester",
            "MissingSummary",
            "ReferenceEquality",
            "StringSplitter",
            "TypeParameterUnusedInFormals",
        )
        check("NullAway", if (name == "compileJava") CheckSeverity.ERROR else CheckSeverity.OFF)
        option("NullAway:AnnotatedPackages", "app.simplecloud")
        option("NullAway:UnannotatedSubPackages", "app.simplecloud.api.web")
    }
}

spotless {
    java {
        target("src/*/java/**/*.java")
        palantirJavaFormat(libs.versions.palantir.java.format.get())
        formatAnnotations()
        trimTrailingWhitespace()
        endWithNewline()
    }
    kotlinGradle {
        target("*.gradle.kts")
        ktlint()
    }
}

checkstyle {
    toolVersion = libs.versions.checkstyle.get()
    configDirectory = isolated.rootProject.projectDirectory.dir(".checkstyle")
    maxWarnings = 0
}

tasks.withType<Checkstyle>().configureEach {
    val generatedSources = layout.buildDirectory.get().asFile
    exclude { it.file.startsWith(generatedSources) }
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    jvmArgs("-Xshare:off")
}

tasks.withType<ShadowJar>().configureEach {
    duplicatesStrategy = DuplicatesStrategy.INCLUDE
    filesNotMatching(listOf("META-INF/services/**", "META-INF/*.kotlin_module")) {
        duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    }
}

publishing {
    repositories {
        maven {
            name = "simplecloud"
            val repository = providers.environmentVariable("SIMPLECLOUD_REPOSITORY").getOrElse("snapshots")
            url = uri("https://repo.simplecloud.app/$repository/")
            credentials {
                username = providers.environmentVariable("SIMPLECLOUD_USERNAME").orNull
                password = providers.environmentVariable("SIMPLECLOUD_PASSWORD").orNull
            }
            authentication {
                create<BasicAuthentication>("basic")
            }
        }
    }
}
