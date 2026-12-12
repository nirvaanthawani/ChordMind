// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

// OneDrive locks files while it syncs them, which breaks Gradle when it cleans its build folders.
// When the project lives inside OneDrive, keep build output in the local app-data folder instead.
val localAppData: String? = System.getenv("LOCALAPPDATA")
if (localAppData != null && rootDir.absolutePath.contains("OneDrive")) {
    allprojects {
        layout.buildDirectory = File(localAppData, "ChordMindBuild/${project.path.replace(':', '/')}")
    }
}
