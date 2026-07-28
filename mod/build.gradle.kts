plugins {
    id("java-library")
    alias(libs.plugins.indra.base)
    alias(libs.plugins.indra.git)
    alias(libs.plugins.shadow)
}

description = "Minecraft client mod for automatic skin blinking"
val releaseName = "dryeye-mod"
val releaseVersion = if (!indraGit.isPresent || "master" == indraGit.branchName().orNull) {
    "${rootProject.version}"
} else {
    "${rootProject.version}+${indraGit.commit().get().abbreviate(7).name()}"
}

repositories {
    mavenCentral()
}

dependencies {
    implementation(project(":mod:base"))
    implementation(project(":mod:fabric"))
    implementation(project(":mod:neoforge"))
    implementation(project(":mod:forge"))
}

indra {
    github("WasabiThumb", "dryeye")
    apache2License()
    javaVersions {
        target(25)
    }
    configurePublications {
        artifactId = releaseName
    }
}

tasks.jar {
    archiveBaseName = releaseName
    archiveVersion = releaseVersion
}

tasks.shadowJar {
    archiveClassifier = ""
    archiveBaseName = releaseName
    archiveVersion = releaseVersion
    manifest.attributes["Implementation-Version"] = "${rootProject.version}"
    indraGit.applyVcsInformationToManifest(manifest)

    // For Forge; exclusions avoid JPMS issues that only occur there
    manifest.attributes["MixinConfigs"] = "dryeye.mixins.json"
    exclude("org/intellij/lang/annotations/**/*", "org/jetbrains/**/*", "org/jspecify/**/*")
}

tasks.assemble {
    dependsOn(tasks.shadowJar)
}

tasks.javadocJar {
    enabled = false
}

tasks.sourcesJar {
    enabled = false
}
