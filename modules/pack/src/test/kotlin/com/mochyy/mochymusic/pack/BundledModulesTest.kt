package com.mochyy.mochymusic.pack

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.util.zip.InflaterInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BundledModulesTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val provider = PackProviderEntry(id = "p1", name = "P1", capabilities = PackCapability.LYRICS.bit, entryClass = "test.P1")

    private fun zipOf(vararg files: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((path, bytes) in files) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun check(vararg files: Pair<String, ByteArray>) = BundledModuleRules.check(zipOf(*files).inputStream())

    private fun write(modules: List<PackModuleEntry>, extra: Map<String, ByteArray> = emptyMap()) = temp.newFile().also { out ->
        MochyPackWriter.write(
            outputFile = out,
            moduleApiVersion = 4,
            draftIndex = MochyPackIndex(packId = "test.pack", name = "Test", version = "1.0", providers = listOf(provider), modules = modules),
            payloadFiles = mapOf("code/providers.apk" to "apk".toByteArray()) + extra,
        )
    }

    @Test
    fun packWithoutModulesStaysOnIndexV1() {
        // packs built before bundled modules existed must come out byte for byte the same, so older mochy still reads them
        val bytes = write(emptyList()).readBytes()
        val header = MochyPackCodec.decodeHeader(bytes.inputStream())
        val index = bytes.copyOfRange(MochyPackConstants.HEADER_SIZE_BYTES, header.payloadOffset.toInt())
        val plain = InflaterInputStream(index.inputStream()).readBytes()
        assertEquals(1, (plain[0].toInt() shl 8) or plain[1].toInt())
    }

    @Test
    fun zipAndStoreModulesRoundTrip() {
        val look = zipOf("manifest.json" to """{"id":"neon","name":"Neon"}""".toByteArray())
        val out = write(
            listOf(
                PackModuleEntry(name = "Neon", zipPath = "modules/neon.zip", moduleId = "neon"),
                PackModuleEntry(name = "Liquid Glass", storePost = "1311234567890123456", storeItem = "glass", selectedByDefault = false),
            ),
            mapOf("modules/neon.zip" to look),
        )
        val verified = MochyPackReader.verify(out, expectedApiVersion = 4)
        assertTrue("Expected verified, got $verified", verified is PackVerifyResult.Verified)
        val modules = (verified as PackVerifyResult.Verified).index.modules
        assertEquals(2, modules.size)
        assertEquals("modules/neon.zip", modules[0].zipPath)
        assertEquals("neon", modules[0].moduleId)
        assertTrue(modules[0].selectedByDefault)
        assertEquals("glass", modules[1].storeItem)
        assertEquals(false, modules[1].selectedByDefault)
    }

    @Test
    fun readerRefusesModulesThatPointOutsideTheModulesFolder() {
        val out = write(listOf(PackModuleEntry(name = "Sneaky", zipPath = "code/providers.apk")))
        assertTrue(MochyPackReader.verify(out) is PackVerifyResult.Invalid)
    }

    @Test
    fun readerRefusesAModuleWithBothAZipAndAStoreId() {
        val out = write(
            listOf(PackModuleEntry(name = "Both", zipPath = "modules/a.zip", storePost = "123")),
            mapOf("modules/a.zip" to zipOf("manifest.json" to "{}".toByteArray())),
        )
        assertTrue(MochyPackReader.verify(out) is PackVerifyResult.Invalid)
    }

    @Test
    fun readerRefusesAStoreIdThatIsntANumber() {
        val out = write(listOf(PackModuleEntry(name = "Link", storePost = "https://evil.example/x")))
        assertTrue(MochyPackReader.verify(out) is PackVerifyResult.Invalid)
    }

    @Test
    fun acceptsALookAndReadsItsIdAndName() {
        val result = check(
            "neon/manifest.json" to """{"id":"neon","name":"Neon Night","look":{"accent":"#ff00ff"}}""".toByteArray(),
            "neon/images/bg.png" to byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47),
        )
        assertEquals(BundledZipCheck.Ok(moduleId = "neon", name = "Neon Night"), result)
    }

    @Test
    fun refusesCodeServerLinksAndHiddenArchives() {
        val manifest = "manifest.json" to """{"id":"x"}""".toByteArray()
        assertTrue(check("manifest.json" to """{"id":"x","code":"module.apk"}""".toByteArray()) is BundledZipCheck.Refused)
        assertTrue(check("manifest.json" to """{"id":"x","url":"https://grab.example"}""".toByteArray()) is BundledZipCheck.Refused)
        assertTrue(check(manifest, "module.apk" to "x".toByteArray()) is BundledZipCheck.Refused)
        assertTrue(check(manifest, "lib/arm64/libx.so" to "x".toByteArray()) is BundledZipCheck.Refused)
        // renamed to look like a picture, still caught by what's inside
        assertTrue(check(manifest, "cover.png" to "dex\n035".toByteArray()) is BundledZipCheck.Refused)
        assertTrue(check(manifest, "cover.png" to zipOf("a" to "b".toByteArray())) is BundledZipCheck.Refused)
        assertTrue(check(manifest, "../escape.json" to "{}".toByteArray()) is BundledZipCheck.Refused)
        assertTrue(check("images/a.png" to byteArrayOf(1, 2, 3)) is BundledZipCheck.Refused)
    }

    @Test
    fun anEmptyUrlIsTheSameAsNoUrl() {
        assertTrue(check("manifest.json" to """{"id":"x","url":""}""".toByteArray()) is BundledZipCheck.Ok)
    }
}
