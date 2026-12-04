import org.jetbrains.intellij.platform.gradle.IntelliJPlatformType
import org.jetbrains.intellij.platform.gradle.TestFrameworkType
import org.jetbrains.intellij.platform.gradle.tasks.VerifyPluginTask

plugins {
    id("java")
    id("org.jetbrains.intellij.platform")
    id("org.jetbrains.changelog")
}

dependencies {
    testImplementation("junit:junit:4.13.2")

    // IntelliJ Platform Gradle Plugin Dependencies Extension:
    // https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin-dependencies-extension.html
    intellijPlatform {
        // Built against the oldest supported platform so the plugin loads in it and later ones
        intellijIdea("2026.1")
        bundledPlugin("org.jetbrains.plugins.terminal")
        testFramework(TestFrameworkType.Platform)
    }
}

intellijPlatform {
    pluginConfiguration {
        ideaVersion {
            sinceBuild = providers.gradleProperty("pluginSinceBuild")

            // No upper bound: the plugin is not limited to the platform it was built against
            untilBuild = provider { null }
        }
    }

    pluginVerification {
        // Internal API usages fail the build, as the plugin uses only public API
        failureLevel = listOf(
            VerifyPluginTask.FailureLevel.COMPATIBILITY_PROBLEMS,
            VerifyPluginTask.FailureLevel.INTERNAL_API_USAGES,
            VerifyPluginTask.FailureLevel.OVERRIDE_ONLY_API_USAGES,
        )
    }
}

// runIde263 starts a sandbox IDE of the 2026.3 platform (IntelliJ IDEA 2026.3.1 RC) with the plugin
intellijPlatformTesting {
    runIde {
        register("runIde263") {
            type = IntelliJPlatformType.IntellijIdea
            version = "263.8311.100"
        }
    }
}
