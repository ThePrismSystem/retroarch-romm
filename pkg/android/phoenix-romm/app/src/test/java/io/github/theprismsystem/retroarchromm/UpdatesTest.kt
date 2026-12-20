package io.github.theprismsystem.retroarchromm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatesTest {
    @Test
    fun comparesReleasesByTheirNumbers() {
        assertTrue(Updates.isNewer("v1.22.2-romm.2", than = "1.22.2-romm.1"))
        assertTrue(Updates.isNewer("v1.22.2-romm.10", than = "1.22.2-romm.9"))
        assertTrue(Updates.isNewer("v1.23.0-romm.1", than = "1.22.10-romm.4"))
        assertFalse(Updates.isNewer("v1.22.2-romm.1", than = "1.22.2-romm.1"))
        assertFalse(Updates.isNewer("v1.22.1-romm.9", than = "1.22.2-romm.1"))
    }

    @Test
    fun buildsWithoutAReleaseAreLeftAlone() {
        assertFalse(Updates.isNewer("v1.22.3-romm.1", than = "1.22.2-34c7529211"))
        assertFalse(Updates.isNewer("nightly", than = "1.22.2-romm.1"))
    }

    @Test
    fun readsGitHubsAnswer() {
        val answer = """{"tag_name": "v1.22.2-romm.2", "html_url": "https://example.org/r", "draft": false, "assets": []}"""
        assertEquals(Release("v1.22.2-romm.2", "https://example.org/r"), Updates.parse(answer))
        assertNull(Updates.parse("""{"message": "Not Found"}"""))
        assertNull(Updates.parse("<html>"))
    }
}
