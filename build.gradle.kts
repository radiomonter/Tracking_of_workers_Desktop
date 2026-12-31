import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.0.21"
    kotlin("plugin.serialization") version "2.0.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
    id("org.jetbrains.compose") version "1.7.1"
    id("app.cash.sqldelight") version "2.0.2"
}

group = "com.dreamhaus.tracking"
version = "1.0.5"

// Workaround: a Windows handle locked old build\classes\kotlin\main\...\TrackingRepository$saveAdvance$2.class.
// Can be removed after restarting Windows / deleting the old build\ directory.
layout.buildDirectory.set(layout.projectDirectory.dir("build-out"))

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)

    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")

    // SQLDelight + SQLite JDBC driver
    implementation("app.cash.sqldelight:sqlite-driver:2.0.2")
    implementation("app.cash.sqldelight:coroutines-extensions:2.0.2")

    // Excel (.xlsx) export & import
    implementation("org.apache.poi:poi-ooxml:5.3.0")

    // Google Drive API v3 + OAuth 2.0 Desktop Loopback
    implementation("com.google.api-client:google-api-client:2.7.0")
    implementation("com.google.oauth-client:google-oauth-client-jetty:1.36.0")
    implementation("com.google.apis:google-api-services-drive:v3-rev20241027-2.0.0")
    implementation("com.google.http-client:google-http-client-gson:1.45.0")

    // Quiet SLF4J binding warning
    implementation("org.slf4j:slf4j-nop:2.0.16")
}

sqldelight {
    databases {
        create("DreamHausDatabase") {
            packageName.set("com.dreamhaus.tracking.db")
        }
    }
}

compose.desktop {
    application {
        mainClass = "com.dreamhaus.tracking.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "DreamHausTracking"
            packageVersion = "1.0.5"
            description = "DreamHaus Worker Tracking Desktop"
            vendor = "DreamHaus"

            modules(
                "java.sql",
                "java.net.http",
                "java.naming",
                "java.xml",
                "java.logging",
                "jdk.xml.dom",
                "jdk.httpserver",
                "jdk.crypto.ec",
                "jdk.localedata",
                "jdk.naming.dns",
                "jdk.unsupported"
            )

            windows {
                menuGroup = "DreamHaus"
                shortcut = true
                perUserInstall = true
                iconFile.set(project.file("src/main/resources/dreamhaus_icon.ico"))
            }
        }
    }
}
