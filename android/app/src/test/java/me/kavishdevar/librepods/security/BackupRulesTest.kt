package me.kavishdevar.librepods.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class BackupRulesTest {
    private val appDir = File("src/main")

    @Test
    fun manifestReferencesBothBackupRuleFiles() {
        val document = parse(File(appDir, "AndroidManifest.xml"))
        val application = document.getElementsByTagName("application").item(0)
        assertTrue(application.attributes.getNamedItem("android:allowBackup").nodeValue.toBoolean())
        assertEquals(
            "@xml/backup_rules",
            application.attributes.getNamedItem("android:fullBackupContent").nodeValue
        )
        assertEquals(
            "@xml/data_extraction_rules",
            application.attributes.getNamedItem("android:dataExtractionRules").nodeValue
        )
    }

    @Test
    fun backupRulesExcludePairingKeyPreferencesInAllSections() {
        val fullBackup = parse(File(appDir, "res/xml/backup_rules.xml"))
        assertExcludesKeyFiles(fullBackup.documentElement)

        val extraction = parse(File(appDir, "res/xml/data_extraction_rules.xml"))
        val cloud = extraction.getElementsByTagName("cloud-backup").item(0)
        val transfer = extraction.getElementsByTagName("device-transfer").item(0)
        assertTrue(cloud != null && transfer != null)
        assertExcludesKeyFiles(cloud)
        assertExcludesKeyFiles(transfer)
    }

    @Test
    fun billingPermissionIsDeclaredOnlyForPlayFlavor() {
        val mainManifest = parse(File(appDir, "AndroidManifest.xml"))
        assertEquals(0, mainManifest.getElementsByTagName("uses-permission").length.let { index ->
            (0 until index).count {
                mainManifest.getElementsByTagName("uses-permission").item(it).attributes
                    .getNamedItem("android:name")?.nodeValue == "com.android.vending.BILLING"
            }
        })

        val playManifest = parse(File("src/play/AndroidManifest.xml"))
        assertTrue(
            (0 until playManifest.getElementsByTagName("uses-permission").length).any {
                playManifest.getElementsByTagName("uses-permission").item(it).attributes
                    .getNamedItem("android:name")?.nodeValue == "com.android.vending.BILLING"
            }
        )
    }

    private fun assertExcludesKeyFiles(section: org.w3c.dom.Node) {
        val excludes = (0 until section.childNodes.length).mapNotNull { index ->
            val child = section.childNodes.item(index)
            if (child.nodeName != "exclude") return@mapNotNull null
            val domain = child.attributes.getNamedItem("domain")?.nodeValue
            val path = child.attributes.getNamedItem("path")?.nodeValue
            if (domain == "sharedpref") path else null
        }
        assertTrue("settings.xml must be excluded, found $excludes", "settings.xml" in excludes)
        assertTrue("device.xml must be excluded, found $excludes", "device.xml" in excludes)
    }

    private fun parse(file: File) = DocumentBuilderFactory.newInstance()
        .newDocumentBuilder()
        .parse(file)
}
