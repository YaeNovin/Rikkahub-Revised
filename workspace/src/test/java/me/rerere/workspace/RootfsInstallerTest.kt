package me.rerere.workspace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.OutputStream
import java.nio.file.Files
import java.util.zip.GZIPOutputStream

class RootfsInstallerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `extract skips OTHER entry data exactly once`() {
        // OTHER 条目 (如 GNU sparse) 带 size>0 数据区, 双重 skip 会让后续 header 错位
        val archive = tmp.newFile("rootfs.tar.gz")
        GZIPOutputStream(archive.outputStream()).use { out ->
            out.writeTarEntry("a.txt", '0', "hello".toByteArray())
            out.writeTarEntry("sparse.bin", 'S', ByteArray(700) { 1 })
            out.writeTarEntry("b.txt", '0', "world".toByteArray())
            out.write(ByteArray(TAR_BLOCK * 2))
        }

        val target = tmp.newFolder("out")
        createInstaller().extractTar(archive, target) {}

        assertEquals("hello", File(target, "a.txt").readText())
        assertEquals("world", File(target, "b.txt").readText())
        assertFalse(File(target, "sparse.bin").exists())
    }

    @Test
    fun `extract handles directories and zero size entries`() {
        val archive = tmp.newFile("rootfs.tar.gz")
        GZIPOutputStream(archive.outputStream()).use { out ->
            out.writeTarEntry("dir/", '5', ByteArray(0))
            out.writeTarEntry("dir/file.txt", '0', "content".toByteArray())
            out.write(ByteArray(TAR_BLOCK * 2))
        }

        val target = tmp.newFolder("out")
        createInstaller().extractTar(archive, target) {}

        assertEquals(true, File(target, "dir").isDirectory)
        assertEquals("content", File(target, "dir/file.txt").readText())
    }

    @Test
    fun `extract rejects invalid tar header checksum`() {
        val archive = tmp.newFile("invalid.tar.gz")
        GZIPOutputStream(archive.outputStream()).use { out ->
            out.writeTarEntry("file.txt", '0', "content".toByteArray(), corruptChecksum = true)
            out.write(ByteArray(TAR_BLOCK * 2))
        }

        assertThrows(IllegalArgumentException::class.java) {
            createInstaller().extractTar(archive, tmp.newFolder("invalid-out")) {}
        }
    }

    @Test
    fun `extract parses PAX path length as UTF-8 bytes`() {
        val archive = tmp.newFile("pax-unicode.tar.gz")
        val expectedPath = "packages/${"目录".repeat(31)}/𠮷-工具.txt"
        val pax = paxRecord("path", expectedPath)
        GZIPOutputStream(archive.outputStream()).use { out ->
            out.writeTarEntry("PaxHeaders/entry", 'x', pax)
            out.writeTarEntry("fallback-name", '0', "utf8-ok".toByteArray(Charsets.UTF_8))
            out.write(ByteArray(TAR_BLOCK * 2))
        }
        val target = tmp.newFolder("pax-output")

        createInstaller().extractTar(archive, target) {}

        assertEquals("utf8-ok", File(target, expectedPath).readText(Charsets.UTF_8))
        assertFalse(File(target, "fallback-name").exists())
    }

    @Test
    fun `extract rejects malformed UTF-8 byte-length PAX record`() {
        val archive = tmp.newFile("pax-invalid.tar.gz")
        GZIPOutputStream(archive.outputStream()).use { out ->
            out.writeTarEntry("PaxHeaders/entry", 'x', "12 path=目录\n".toByteArray(Charsets.UTF_8))
            out.writeTarEntry("fallback-name", '0', byteArrayOf(1))
            out.write(ByteArray(TAR_BLOCK * 2))
        }

        assertThrows(IllegalArgumentException::class.java) {
            createInstaller().extractTar(archive, tmp.newFolder("pax-invalid-output")) {}
        }
    }

    private fun createInstaller() = RootfsInstaller(WorkspaceManager(tmp.newFolder()))

    private fun paxRecord(key: String, value: String): ByteArray {
        val payload = "$key=$value\n".toByteArray(Charsets.UTF_8)
        var length = payload.size + 2
        while (true) {
            val updated = length.toString().length + 1 + payload.size
            if (updated == length) break
            length = updated
        }
        return "$length ".toByteArray(Charsets.US_ASCII) + payload
    }

    private fun OutputStream.writeTarEntry(
        name: String,
        type: Char,
        data: ByteArray,
        corruptChecksum: Boolean = false,
    ) {
        val header = ByteArray(TAR_BLOCK)
        name.toByteArray(Charsets.UTF_8).copyInto(header, 0)
        "0000755".toByteArray().copyInto(header, 100)
        data.size.toLong().toOctalField().copyInto(header, 124)
        header[156] = type.code.toByte()
        header.fill(' '.code.toByte(), 148, 156)
        val checksum = header.sumOf { it.toUByte().toInt() }
        checksum.toLong().toOctalField(8).copyInto(header, 148)
        if (corruptChecksum) header[0] = (header[0] + 1).toByte()
        write(header)
        write(data)
        val padding = (TAR_BLOCK - data.size % TAR_BLOCK) % TAR_BLOCK
        write(ByteArray(padding))
    }

    private fun Long.toOctalField(length: Int = 12): ByteArray =
        toString(8).padStart(length - 1, '0').toByteArray(Charsets.UTF_8) + byteArrayOf(0)

    companion object {
        private const val TAR_BLOCK = 512
    }
}
