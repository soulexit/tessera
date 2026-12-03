plugins {
    id("org.jetbrains.kotlin.jvm")
    application
}

kotlin {
    jvmToolchain(17)
}

application {
    mainClass.set("tessera.check.MainKt")
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
