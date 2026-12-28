package io.github.jn0v.traceglass

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * What the README promises about the network: the app may reach GitHub's API, to ask whether a
 * newer version is out, and nothing else. A permission or a host added to these files later
 * fails here; a permission brought in by a library does not show in them.
 */
class NetworkUseTest {

    private fun repoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null && !File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile
        }
        return requireNotNull(dir) { "repository root not found from user.dir" }
    }

    private fun xml(path: String): Element =
        DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File(repoRoot(), path)).documentElement

    private fun Element.all(tag: String): List<Element> =
        getElementsByTagName(tag).let { found -> (0 until found.length).map { found.item(it) as Element } }

    @Test
    fun `the app asks for the camera and the network, not for installing packages`() {
        val permissions = xml("app/src/main/AndroidManifest.xml").all("uses-permission")
            .map { it.getAttribute("android:name") }

        assertEquals(setOf("android.permission.CAMERA", "android.permission.INTERNET"), permissions.toSet())
    }

    @Test
    fun `the network config below is the one in force`() {
        val application = xml("app/src/main/AndroidManifest.xml").all("application").single()

        assertEquals("@xml/network_security_config", application.getAttribute("android:networkSecurityConfig"))
    }

    @Test
    fun `only GitHub's API is trusted, and never in cleartext`() {
        val config = xml("app/src/main/res/xml/network_security_config.xml")

        val base = config.all("base-config").single()
        assertEquals(1, base.all("trust-anchors").size, "without it, Android trusts every host")
        assertTrue(base.all("certificates").isEmpty(), "no certificate is trusted for other hosts")

        val github = config.all("domain-config").single()
        val host = github.all("domain").single()
        assertEquals("api.github.com", host.textContent.trim())
        assertEquals("false", host.getAttribute("includeSubdomains"))
        assertEquals(listOf("system"), github.all("certificates").map { it.getAttribute("src") })

        (listOf(base, github)).forEach {
            assertEquals("false", it.getAttribute("cleartextTrafficPermitted"))
        }
    }
}
