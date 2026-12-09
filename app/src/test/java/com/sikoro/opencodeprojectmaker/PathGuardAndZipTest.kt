package com.sikoro.opencodeprojectmaker

import com.sikoro.opencodeprojectmaker.data.zip.PathGuard
import com.sikoro.opencodeprojectmaker.data.zip.PathTraversalException
import com.sikoro.opencodeprojectmaker.data.zip.ProjectZipper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class PathGuardTest {

    @Test
    fun `normalizes paths`() {
        assertEquals("app/src/main/AndroidManifest.xml", PathGuard.sanitize("app/src/main/AndroidManifest.xml"))
        assertEquals("app/src/main/AndroidManifest.xml", PathGuard.sanitize("app\\src\\main\\AndroidManifest.xml"))
        assertEquals("a/b.txt", PathGuard.sanitize("//a///b.txt"))
    }

    @Test
    fun `rejects traversal`() {
        for (bad in listOf("../evil.txt", "a/../../evil.txt", "..\\evil.txt")) {
            try {
                PathGuard.sanitize(bad)
                fail("Expected rejection: $bad")
            } catch (e: PathTraversalException) {
                // expected
            } catch (e: IllegalArgumentException) {
                // expected
            }
        }
    }

    @Test
    fun `rejects absolute paths`() {
        try {
            PathGuard.sanitize("/etc/passwd")
            fail("Expected rejection")
        } catch (e: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun `rejects empty paths`() {
        try {
            PathGuard.sanitize("   ")
            fail("Expected rejection")
        } catch (e: IllegalArgumentException) {
            // expected
        }
    }
}

class ProjectZipperTest {

    @Test
    fun `zip round trip with integrity check`() {
        val files = mapOf(
            "settings.gradle.kts" to "rootProject.name = \"App\"",
            "app/src/main/AndroidManifest.xml" to "<manifest />",
            "app/src/main/java/App.kt" to "package app\n\nclass App"
        )
        val out = File.createTempFile("project", ".zip")
        val result = ProjectZipper.zip(files, out)
        assertEquals(3, result.entryCount)
        assertTrue(ProjectZipper.verify(out).isEmpty())
        out.delete()
    }

    @Test
    fun `duplicate paths are rejected`() {
        try {
            ProjectZipper.zip(mapOf("a.txt" to "1", "./a.txt" to "2"), File.createTempFile("d", ".zip"))
            fail("Expected duplicate rejection")
        } catch (e: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun `traversal entries are rejected`() {
        try {
            ProjectZipper.zip(mapOf("../escape.txt" to "x"), File.createTempFile("t", ".zip"))
            fail("Expected traversal rejection")
        } catch (e: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun `verify reports missing file`() {
        assertTrue(ProjectZipper.verify(File("/nonexistent/project.zip")).isNotEmpty())
    }
}
