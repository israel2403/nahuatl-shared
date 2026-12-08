import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.kover)
    `maven-publish`
}

kotlin {
    explicitApi()

    jvm {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_21) }
    }

    android {
        namespace = "mx.edu.orizaba.nahuatlcorpus.shared"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
        withHostTestBuilder {}
    }

    iosArm64()
    iosSimulatorArm64()
    iosX64()

    sourceSets {
        commonMain.dependencies {
            api(libs.kotlinx.serialization.json)
            api(libs.kotlinx.io.core)
            implementation(libs.kotlincrypto.sha2)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotest.assertions)
            implementation(libs.kotest.property)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

publishing {
    repositories {
        maven {
            name = "GitHubPackages"
            url = uri("https://maven.pkg.github.com/israel2403/nahuatl-shared")
            credentials {
                username = providers.gradleProperty("gpr.user").orElse(providers.environmentVariable("GITHUB_ACTOR")).orNull
                password = providers.gradleProperty("gpr.key").orElse(providers.environmentVariable("GITHUB_TOKEN")).orNull
            }
        }
    }
    publications.withType<MavenPublication>().configureEach {
        pom {
            name.set("nahuatl-shared")
            description.set("Shared Kotlin Multiplatform code for the Náhuatl corpus app and services")
            url.set("https://github.com/israel2403/nahuatl-shared")
        }
    }
}

val errorCatalog = rootProject.layout.projectDirectory.file("docs/error-catalog.json")
val catalogGenerator = rootProject.layout.projectDirectory.file("tools/ErrorCatalogTool.java")
val catalogCompilation = kotlin.targets.getByName("jvm").compilations.getByName("main")

fun JavaExec.configureCatalog(mode: String) {
    inputs.file(catalogGenerator)
    mainClass.set(catalogGenerator.asFile.absolutePath)
    classpath(catalogCompilation.output.allOutputs, catalogCompilation.runtimeDependencyFiles)
    args(mode, errorCatalog.asFile.absolutePath)
}

tasks.register<JavaExec>("generateErrorCatalog") {
    group = "documentation"
    description = "Regenerates docs/error-catalog.json from the shared enum."
    configureCatalog("write")
    outputs.file(errorCatalog)
}

val checkErrorCatalog by tasks.registering(JavaExec::class) {
    group = "verification"
    description = "Checks that docs/error-catalog.json matches the shared enum."
    configureCatalog("check")
    inputs.file(errorCatalog)
}

tasks.named("check") { dependsOn(checkErrorCatalog) }

// Embed resource fixtures for common tests, including Native where JVM classpath
// resource loaders are unavailable.
val fixtureFiles = layout.projectDirectory.dir("src/commonTest/resources/fixtures")
val fixtureSource = layout.buildDirectory.dir("generated/contractFixtures/kotlin")
val generateContractFixtures by tasks.registering {
    inputs.dir(fixtureFiles)
    outputs.dir(fixtureSource)
    val input = fixtureFiles.asFile
    val output = fixtureSource.map { it.file("ContractFixtures.kt").asFile }
    doLast {
        output.get().apply {
            parentFile.mkdirs()
            writeText(buildString {
                appendLine("package mx.edu.orizaba.nahuatlcorpus.shared")
                appendLine("internal val contractFixtures = mapOf(")
                for (fixture in input.listFiles().orEmpty().filter { it.extension == "json" }.sortedBy { it.name }) {
                    val text = fixture.readText()
                        .replace("\\", "\\\\").replace("\"", "\\\"")
                        .replace("\r", "\\r").replace("\n", "\\n")
                        .replace("$", "\\$")
                    appendLine("    \"${fixture.nameWithoutExtension}\" to \"$text\",")
                }
                appendLine(")")
            })
        }
    }
}
kotlin.sourceSets.named("commonTest") { kotlin.srcDir(generateContractFixtures) }
