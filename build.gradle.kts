import java.util.Properties

plugins {
    id("com.gtnewhorizons.gtnhconvention")
}

val targets = Properties().apply { file("targets.properties").inputStream().use { load(it) } }
val beta = providers.gradleProperty("ae2Beta").get()
val gtnh = targets.getProperty(beta) ?: error("Unknown AE2 build $beta")
val ae2 = "rv3-beta-$beta-GTNH"
val addonVersion = providers.gradleProperty("modVersion").get() +
        "_forge_1.7.10_gtnh+" + gtnh + "_ae2-" + ae2
version = addonVersion
base.archivesName.set("ae2vm-nodetect")

val generatedVersion = layout.buildDirectory.dir("generated/sources/ae2vmTarget")
val generateAe2vmTarget by tasks.registering {
    inputs.property("version", addonVersion)
    outputs.dir(generatedVersion)
    doLast {
        val output = generatedVersion.get().file("com/ae2vm/addon/AE2VMTarget.java").asFile
        output.parentFile.mkdirs()
        output.writeText("package com.ae2vm.addon;\npublic final class AE2VMTarget { " +
                "public static final String VERSION = \"$addonVersion\"; }\n")
    }
}
sourceSets.main { java.srcDir(generateAe2vmTarget) }

tasks.named<ProcessResources>("processResources") {
    inputs.property("version", addonVersion)
    filesMatching("ae2vm/support.txt") {
        expand(mapOf("gtnhVersion" to gtnh, "ae2Version" to ae2))
    }
    filesMatching("ae2vm/blockedmode.txt") { expand(mapOf("blockedMode" to "warn")) }
}
tasks.withType<Jar>().configureEach {
    manifest.attributes(mapOf(
        "Implementation-Version" to addonVersion, "GTNH-Target" to gtnh, "AE2-Target" to ae2))
}
tasks.test {
    useJUnitPlatform()
    failOnNoDiscoveredTests = true
    testLogging { events("failed", "skipped") }
}

// Forge 1.7.10's block and item registries expect a LaunchClassLoader.
// This entry point runs the same JUnit tests without starting a game.
sourceSets.test { java.srcDir("src/gtnhTestLauncher/java") }
tasks.register<JavaExec>("gtnhTest") {
    group = "verification"
    description = "Run GTNH tests under LaunchWrapper with a Java 8 JVM"
    dependsOn(tasks.testClasses)
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(8)) })
    // Crafting pattern proxy signatures reference legacy LWJGL 2 classes.
    classpath = sourceSets.test.get().runtimeClasspath + configurations.getByName("lwjgl2Classpath")
    mainClass.set("GtnhTestLauncher")
    maxHeapSize = "2g"
    args("execute", "--scan-class-path=" + sourceSets.test.get().output.classesDirs.asPath,
         "--include-classname=.*", "--include-engine=junit-jupiter", "--fail-if-no-tests", "--details=summary")
}
