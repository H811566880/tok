package io.github.meiyongai.toki.util

import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** The alert text lives separately so the settings catalogs retain their 323 keys. */
class VideoDurationAlertResourcesTest {
    private val name = "zzzzzz_video_duration_alert_message"
    private fun strings(file: File): Map<String, String> {
        assertTrue("Missing resource: $file", file.isFile)
        val factory = DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            isXIncludeAware = false
            isExpandEntityReferences = false
        }
        val nodes = factory.newDocumentBuilder().parse(file).getElementsByTagName("string")
        val result = linkedMapOf<String, String>()
        for (index in 0 until nodes.length) {
            val node = nodes.item(index) as Element
            assertNull("Duplicate ${file.path}", result.put(node.getAttribute("name"), node.textContent))
        }
        return result
    }
    private fun catalogs(): List<File> = listOf(File("src/main/res/values/strings.xml")) +
        AppLanguage.entries.filter { it != AppLanguage.SYSTEM }.map(::languageResourceFile)

    @Test fun existingSettingsTitleSummaryAndThresholdUnitsAlreadyCoverAll58Configs() {
        val keys = setOf("duration_alert_title", "duration_alert_summary", "duration_threshold_title",
            "duration_threshold_hint", "duration_threshold_input", "duration_threshold_example",
            "duration_threshold_invalid", "duration_threshold_current", "duration_threshold_presets",
            "status_feature_duration")
        assertEquals(58, catalogs().size)
        val baseline = strings(catalogs().first())
        for (file in catalogs()) {
            val catalog = strings(file)
            assertEquals("Released settings catalog must retain all localized UI strings", 328, catalog.size)
            for (key in keys) {
                assertTrue("$file/$key", catalog.getValue(key).trim('"', ' ').isNotEmpty())
                val parameters = Regex("%[1-9][0-9]*\\$[sd]")
                assertEquals("$file/$key", parameters.findAll(baseline.getValue(key)).map { it.value }.toList(),
                    parameters.findAll(catalog.getValue(key)).map { it.value }.toList())
            }
        }
    }

    @Test fun everyConfigHasOneSafelyQuotedMessageAndOneIndexedStringArgument() {
        for (catalog in catalogs()) {
            val file = File(catalog.parentFile, "duration_alert.xml")
            val entries = strings(file)
            assertEquals(setOf(name), entries.keys)
            val message = entries.getValue(name)
            assertTrue(message.startsWith('"') && message.endsWith('"'))
            assertFalse(message.contains('\uFFFD'))
            assertTrue(message.contains("%1\$s"))
            assertEquals(1, message.count { it == '%' })
            assertTrue(message.replace("%1\$s", "3.5").trim('"', ' ').isNotEmpty())
        }
        assertEquals("\"Heads up! Video length: %1\$s s.\"",
            strings(File("src/main/res/values/duration_alert.xml")).getValue(name))
    }

    @Test fun newMessageNameSortsAfterEveryReleasedStringName() {
        val root = File("src/main/res")
        val existing = root.listFiles()!!.filter { it.isDirectory && it.name.startsWith("values") }
            .flatMap { it.listFiles()!!.filter { file -> file.extension == "xml" && file.name != "duration_alert.xml" } }
            .flatMap { strings(it).keys }
        assertTrue(existing.isNotEmpty())
        assertTrue("Adding this entry must not shift sorted old string IDs", existing.all { it < name })
    }
}
