plugins {
    id("cloud-api.base-conventions")
    id("application")
}

dependencies {
    implementation(project(":api"))
}

application {
    mainClass = providers.gradleProperty("localDevMainClass").orElse("app.simplecloud.api.Test")
}

distributions {
    main {
        contents {
            duplicatesStrategy = DuplicatesStrategy.EXCLUDE
        }
    }
}
