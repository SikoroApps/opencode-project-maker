package com.sikoro.opencodeprojectmaker

import com.sikoro.opencodeprojectmaker.data.validate.ProjectValidator
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectValidatorTest {

    private val validator = ProjectValidator()

    private fun minimalProject(packageId: String = "com.example.app"): Map<String, String> = mapOf(
        "settings.gradle.kts" to "rootProject.name = \"App\"\ninclude(\":app\")",
        "build.gradle.kts" to "plugins { id(\"com.android.application\") version \"8.5.2\" apply false }",
        "gradle.properties" to "android.useAndroidX=true",
        "app/build.gradle.kts" to """
            plugins { id("com.android.application") }
            android {
                namespace = "$packageId"
                defaultConfig { applicationId = "$packageId" }
                buildFeatures { compose = true }
            }
        """.trimIndent(),
        "app/src/main/AndroidManifest.xml" to """
            <manifest xmlns:android="http://schemas.android.com/apk/res/android">
                <application android:label="App">
                    <activity android:name=".MainActivity" android:exported="true">
                        <intent-filter>
                            <action android:name="android.intent.action.MAIN" />
                            <category android:name="android.intent.category.LAUNCHER" />
                        </intent-filter>
                    </activity>
                </application>
            </manifest>
        """.trimIndent(),
        "app/src/main/java/com/example/app/MainActivity.kt" to """
            package com.example.app

            class MainActivity
        """.trimIndent(),
        "app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml" to
            "<adaptive-icon xmlns:android=\"http://schemas.android.com/apk/res/android\" />",
        "README.md" to "# App"
    )

    @Test
    fun `minimal valid project passes`() {
        val errors = validator.validate(minimalProject(), "com.example.app")
        assertTrue(errors.joinToString { it.toString() }, errors.isEmpty())
    }

    @Test
    fun `missing required files are reported`() {
        val files = minimalProject() - "settings.gradle.kts" - "gradle.properties"
        val errors = validator.validate(files, "com.example.app")
        assertTrue(errors.any { it.code == "MISSING_REQUIRED_FILE" && it.path == "settings.gradle.kts" })
        assertTrue(errors.any { it.code == "MISSING_REQUIRED_FILE" && it.path == "gradle.properties" })
    }

    @Test
    fun `path traversal is rejected`() {
        val files = minimalProject() + ("../evil.txt" to "boom")
        val errors = validator.validate(files, "com.example.app")
        assertTrue(errors.any { it.code == "UNSAFE_PATH" })
    }

    @Test
    fun `package mismatch is reported`() {
        val files = minimalProject(packageId = "com.other.app")
        val errors = validator.validate(files, "com.example.app")
        assertTrue(errors.any { it.code == "NAMESPACE_MISMATCH" })
    }

    @Test
    fun `unbalanced braces are reported`() {
        val files = minimalProject() + (
            "app/src/main/java/com/example/app/Broken.kt" to
                "package com.example.app\n\nfun broken() {"
            )
        val errors = validator.validate(files, "com.example.app")
        assertTrue(errors.any { it.code == "UNBALANCED_BRACES" })
    }

    @Test
    fun `duplicate class file names are reported`() {
        val files = minimalProject() + (
            "app/src/main/java/com/example/other/MainActivity.kt" to
                "package com.example.other\n\nclass MainActivity"
            )
        val errors = validator.validate(files, "com.example.app")
        assertTrue(errors.any { it.code == "DUPLICATE_CLASS_NAME" })
    }

    @Test
    fun `missing launcher icon is reported`() {
        val files = minimalProject().filterKeys { !it.contains("ic_launcher") }
        val errors = validator.validate(files, "com.example.app")
        assertTrue(errors.any { it.code == "MISSING_LAUNCHER_ICON" })
    }

    @Test
    fun `manifest without launcher activity is reported`() {
        val files = minimalProject().toMutableMap().apply {
            put(
                "app/src/main/AndroidManifest.xml",
                "<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\"><application android:label=\"App\" /></manifest>"
            )
        }
        val errors = validator.validate(files, "com.example.app")
        assertTrue(errors.any { it.code == "NO_LAUNCHER" })
    }
}
