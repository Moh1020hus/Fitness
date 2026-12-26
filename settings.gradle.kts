pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "offline-fit"
include(":core")
// `-PcoreOnly` builds just the calculation code, which needs no Android SDK.
if (!providers.gradleProperty("coreOnly").isPresent) include(":app")
