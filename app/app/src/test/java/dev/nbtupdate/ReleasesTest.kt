package dev.nbtupdate

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleasesTest {
    private fun release(version: String, preview: Boolean = false, draft: Boolean = false, digest: String? = "sha256:ab") =
        JSONObject().put("tag_name", "v$version").put("prerelease", preview).put("draft", draft).put("body", "text")
            .put("html_url", "https://example.org/$version").put("assets", JSONArray().put(
                JSONObject().put("name", "SHA256SUMS.txt").put("size", 1).put("browser_download_url", "x"),
            ).put(JSONObject().put("name", "Installer-$version-python.zip").put("size", 5_700_009)
                .put("browser_download_url", "https://example.org/$version.zip").put("digest", digest)))

    private fun read(vararg releases: JSONObject) = readReleases(JSONArray(releases.toList()).toString())

    @Test fun `newest first, whatever GitHub's order is`() {
        val found = read(release("2026.12.25.154-0d6c4616"), release("2026.12.25.161-f2580048", preview = true),
            release("2027.1.2.9-aaaaaaaa"), release("2026.12.24.150-31509936"))
        assertEquals(listOf("2027.1.2.9-aaaaaaaa", "2026.12.25.161-f2580048", "2026.12.25.154-0d6c4616",
            "2026.12.24.150-31509936"), found.map { it.version })
        assertTrue(found[1].preview)
        assertEquals("ab", found[1].sha256)
        assertEquals(5_700_009L, found[1].size)
    }

    @Test fun `leaves out what cannot be installed`() {
        val bare = release("2026.12.30.200-aaaaaaaa").put("assets", JSONArray())
        assertEquals(emptyList<Release>(), read(bare, release("2026.12.30.201-aaaaaaaa", draft = true),
            release("2026.12.30.202-aaaaaaaa", digest = null), release("2026.12.14.48-be19f03d")))
    }

    @Test fun `compares the date and the build`() {
        assertTrue(newer("2026.12.25.161-f2580048", "2026.12.25.154-0d6c4616"))
        assertTrue(newer("2026.12.25.1000-a", "2026.12.25.999-b"))
        assertFalse(newer("2026.12.25.154-0d6c4616", "2026.12.25.161-f2580048"))
        assertFalse(newer("2026.12.25.161-f2580048", "2026.12.25.161-0badcafe"))
        assertTrue(newer("2026.12.25.161-f2580048", "2026.12.15-851a8f1e+CLEAN"))
        assertTrue(same("2026.12.25.161-f2580048+CLEAN", "2026.12.25.161-f2580048"))
        assertFalse(same("2026.12.25.161-f2580048", null))
    }

    @Test fun `news only when it is newer than the app's own`() {
        val shelf = Shelf(read(release("2026.12.25.154-0d6c4616"), release("2026.12.25.161-f2580048", preview = true)))
        assertEquals("2026.12.25.161-f2580048", shelf.news("2026.12.25.154-0d6c4616+CLEAN")?.version)
        assertNull(shelf.news("2026.12.25.161-f2580048+CLEAN"))
        assertNull(shelf.news("2026.12.26.170-aaaaaaaa"))
        assertNull(Shelf().news("2026.12.25.154-0d6c4616"))
        assertTrue(shelf.preview("2026.12.25.161-f2580048+CLEAN"))
        assertFalse(shelf.preview("2026.12.25.154-0d6c4616"))
    }
}
