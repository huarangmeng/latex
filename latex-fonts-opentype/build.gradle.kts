import java.security.MessageDigest
import org.gradle.api.tasks.testing.AbstractTestTask
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.targets.js.testing.KotlinJsTest

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.mavenPublish)
}

// Prepared explicitly before tests; no downloads or font assets in production tasks.
val openTypeTestResources = rootProject.layout.buildDirectory.dir("opentype-test-resources")

kotlin {
    jvmToolchain(21)

    android {
        namespace = "com.hrm.latex.fonts.opentype"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
    }

    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "LatexFontsOpenType"
            isStatic = true
        }
    }
    macosArm64()

    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
            freeCompilerArgs.add("-Xjdk-release=11")
        }
    }
    js {
        browser { testTask { useKarma { useChromeHeadless() } } }
        binaries.executable()
    }
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser { testTask { useKarma { useChromeHeadless() } } }
        binaries.executable()
    }

    applyDefaultHierarchyTemplate()

    sourceSets {
        commonMain.dependencies {
            api(projects.latexRenderer)
            implementation(libs.compose.runtime)
            implementation(libs.compose.ui)
        }
        val skiaMain = create("skiaMain") {
            dependsOn(commonMain.get())
            dependencies { implementation(libs.atomicfu) }
        }
        jvmMain { dependsOn(skiaMain) }
        appleMain { dependsOn(skiaMain) }
        jsMain { dependsOn(skiaMain) }
        wasmJsMain { dependsOn(skiaMain) }
        commonTest {
            // Also compiled into the demo's androidTest APK, never into either main artifact.
            kotlin.srcDir("src/sharedTest/kotlin")
            resources.srcDir(openTypeTestResources)
            dependencies {
                implementation(libs.kotlin.test)
                implementation(libs.kotlinx.coroutines.core)
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:${libs.versions.kotlinx.coroutines.get()}")
                implementation(libs.compose.components.resources)
                implementation(libs.compose.foundation)
            }
        }
        val skiaTest = create("skiaTest") {
            dependsOn(commonTest.get())
        }
        jvmTest {
            dependsOn(skiaTest)
            dependencies { implementation(compose.desktop.currentOs) }
        }
        appleTest { dependsOn(skiaTest) }
        jsTest { dependsOn(skiaTest) }
        wasmJsTest { dependsOn(skiaTest) }
    }
}

tasks.withType<KotlinJsTest>().configureEach {
    environment("OPENTYPE_TEST_RESOURCES", openTypeTestResources.get().asFile.absolutePath)
}

val verifyOpenTypeTestFonts = tasks.register("verifyOpenTypeTestFonts") {
    val directory = openTypeTestResources.map {
        it.dir("composeResources/com.hrm.latex.fonts.opentype.tests/files/opentype-test-fonts")
    }
    // A missing directory must reach the check below so it can print the setup command.
    inputs.files(directory.map { it.asFileTree })
    doLast {
        val prepare = "python3 -I tools/prepare_opentype_test_fonts.py --output build/opentype-test-resources"
        val fonts = directory.get().asFile
        val hashes = mapOf(
            "NewCMMath-Regular.otf" to "d66ac1cc91c55c24d3636ae2df1238076debdff51841f9893fc5419cc2df3df7",
            "STIXTwoMath-Regular.otf" to "3a5f3f26f40d5698b3c62dd085d48d6663696a3f80825aab8b553d5097518e8c",
        )
        hashes.forEach { (name, expected) ->
            val font = fonts.resolve(name)
            check(font.isFile) { "Missing OpenType test font: $name. Run from the repository root: $prepare" }
            val digest = MessageDigest.getInstance("SHA-256").digest(font.readBytes())
                .joinToString("") { "%02x".format(it.toInt() and 255) }
            check(digest == expected) { "Unexpected OpenType test font: $name ($digest). Run from the repository root: $prepare" }
        }
        listOf("NCM-GUST-FONT-LICENSE.txt", "NCM-LPPL-1.3c.txt", "STIX-OFL.txt", "FONT-SOURCES.txt")
            .forEach { name ->
                val file = fonts.resolve(name)
                check(file.isFile && file.length() > 0) { "Missing test font license: $name. Run from the repository root: $prepare" }
            }
    }
}

tasks.withType<AbstractTestTask>().configureEach {
    dependsOn(verifyOpenTypeTestFonts)
}

mavenPublishing {
    publishToMavenCentral(true)
    signAllPublications()
    coordinates("io.github.huarangmeng", "latex-fonts-opentype", rootProject.version.toString())

    pom {
        name.set("OpenType MATH metrics for the Kotlin Multiplatform LaTeX renderer")
        description.set("Optional bounded OpenType MATH metrics, math alphabet mapping and platform-backed vertical/horizontal glyph assembly; no bundled fonts or custom outline parser.")
        inceptionYear.set("2026")
        url.set("https://github.com/huarangmeng/latex")
        licenses {
            license {
                name.set("MIT License")
                url.set("https://opensource.org/licenses/MIT")
                distribution.set("repo")
            }
        }
        developers {
            developer {
                id.set("huarangmeng")
                name.set("Kotlin Multiplatform Specialist")
                url.set("https://github.com/huarangmeng/")
            }
        }
        scm {
            url.set("https://github.com/huarangmeng/latex")
            connection.set("scm:git:git://github.com/huarangmeng/latex.git")
            developerConnection.set("scm:git:ssh://git@github.com/huarangmeng/latex.git")
        }
    }
}
