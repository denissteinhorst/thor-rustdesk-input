// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) Denis Steinhorst and Thor RustDesk Input contributors
// Thor RustDesk Input is free software; see LICENSE and ADDITIONAL_TERMS for details.
import javax.inject.Inject

plugins {
    id("com.android.application")
}

/**
 * Compiles the root input helper (src/main/cpp/inputhelper.c) into an arm64 executable named like
 * a native library, so Android extracts it next to the app and pservice can run it as root.
 */
abstract class BuildInputHelper : DefaultTask() {
    @get:InputFile abstract val source: RegularFileProperty
    @get:Input abstract val clang: Property<String>
    @get:OutputDirectory abstract val outputDir: DirectoryProperty
    @get:Inject abstract val execOps: ExecOperations

    @TaskAction
    fun compile() {
        val abiDir = outputDir.get().dir("arm64-v8a").asFile.apply { mkdirs() }
        execOps.exec {
            commandLine(
                clang.get(), "--target=aarch64-linux-android30", "-O2", "-Wall", "-Wextra", "-Werror", "-s",
                "-o", File(abiDir, "libinputhelper.so").path, source.get().asFile.path,
            )
        }
    }
}

val ndkHostTag = System.getProperty("os.name").lowercase().let {
    when {
        it.contains("mac") -> "darwin-x86_64"
        it.contains("win") -> "windows-x86_64"
        else -> "linux-x86_64"
    }
}

val buildInputHelper = tasks.register<BuildInputHelper>("buildInputHelper") {
    source.set(layout.projectDirectory.file("src/main/cpp/inputhelper.c"))
    clang.set(androidComponents.sdkComponents.ndkDirectory.map {
        it.file("toolchains/llvm/prebuilt/$ndkHostTag/bin/clang").asFile.path
    })
    outputDir.set(layout.buildDirectory.dir("generated/inputhelper/jniLibs"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.jniLibs?.addGeneratedSourceDirectory(buildInputHelper, BuildInputHelper::outputDir)
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

abstract class PackageLegalNotices : DefaultTask() {
    @get:InputFiles abstract val notices: ConfigurableFileCollection
    @get:OutputDirectory abstract val outputDir: DirectoryProperty
    @get:Inject abstract val files: FileSystemOperations

    @TaskAction
    fun copyNotices() {
        files.sync {
            from(notices)
            into(outputDir.dir("legal"))
        }
    }
}

val packageLegalNotices = tasks.register<PackageLegalNotices>("packageLegalNotices") {
    notices.from(
        rootProject.file("LICENSE"),
        rootProject.file("ADDITIONAL_TERMS"),
        rootProject.file("THIRD_PARTY_NOTICES"),
        rootProject.fileTree("licenses"),
    )
    outputDir.set(layout.buildDirectory.dir("generated/legalAssets"))
}

androidComponents.onVariants { variant ->
    variant.sources.assets?.addGeneratedSourceDirectory(packageLegalNotices, PackageLegalNotices::outputDir)
}

val releaseKeystore = providers.environmentVariable("RELEASE_KEYSTORE_PATH")
val releasePassword = providers.environmentVariable("RELEASE_KEYSTORE_PASSWORD")

android {
    if (releaseKeystore.isPresent) {
        signingConfigs.create("release") {
            storeFile = file(releaseKeystore.get())
            storePassword = releasePassword.get()
            keyAlias = "thor-rustdesk-input"
            keyPassword = releasePassword.get()
            storeType = "PKCS12"
        }
        buildTypes.getByName("release").signingConfig = signingConfigs.getByName("release")
    }
    namespace = "dev.steinhorst.thorrustdeskinput"
    compileSdk = 34
    ndkVersion = "29.0.14206865"

    defaultConfig {
        applicationId = "dev.steinhorst.thorrustdeskinput"
        minSdk = 30
        targetSdk = 34
        versionCode = 2
        versionName = "0.1.1"
        ndk { abiFilters += "arm64-v8a" }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        // pservice runs the helper from nativeLibraryDir, which only exists when libs are extracted.
        jniLibs.useLegacyPackaging = true
    }
}


dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20231013")
}
