package me.rerere.rikkahub.data.files

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.ByteBuffer
import java.nio.ByteOrder

class PcmWaveSinkTest {
    @get:Rule val temp = TemporaryFolder()
    @Test fun `16k mono PCM is lossless through streaming and WAV size fields are correct`() {
        val file = temp.newFile()
        val input = ByteBuffer.allocate(10).order(ByteOrder.LITTLE_ENDIAN).apply {
            listOf<Short>(0, 32767, -32768, 1234, -5678).forEach { putShort(it) }
        }.array()
        PcmWaveSink(file, 16000, 1, false, 1024).use { sink ->
            input.forEach { sink.write(ByteBuffer.wrap(byteArrayOf(it))) }
            sink.finish()
        }
        val result = file.readBytes()
        assertArrayEquals(input, result.copyOfRange(44, result.size))
        val header = ByteBuffer.wrap(result).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(result.size - 8, header.getInt(4)); assertEquals(10, header.getInt(40))
        assertEquals(16000, header.getInt(24)); assertEquals(1.toShort(), header.getShort(22))
    }

    @Test fun `48k stereo downmix produces exactly 16k samples per second and respects chunk boundaries`() {
        val file = temp.newFile()
        val input = ByteBuffer.allocate(48000 * 4).order(ByteOrder.LITTLE_ENDIAN).apply {
            repeat(48000) { putShort(2000); putShort(4000) }
        }.array()
        PcmWaveSink(file, 48000, 2, false, 40000).use { sink ->
            var index = 0
            while (index < input.size) {
                val size = minOf(113, input.size - index)
                sink.write(ByteBuffer.wrap(input, index, size)); index += size
            }
            sink.finish()
        }
        assertEquals(32044, file.length().toInt())
        val pcm = ByteBuffer.wrap(file.readBytes(), 44, 32000).order(ByteOrder.LITTLE_ENDIAN)
        while (pcm.hasRemaining()) assertEquals(3000.toShort(), pcm.short)
    }

    @Test fun `float PCM is bounded and nonfinite samples are rejected`() {
        val file = temp.newFile()
        PcmWaveSink(file, 8000, 1, true, 100).use { sink ->
            sink.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putFloat(0.5f).putFloat(-0.5f).apply { flip() })
            sink.finish()
        }
        assertEquals(52, file.length().toInt())
        PcmWaveSink(temp.newFile(), 16000, 1, true, 100).use { sink ->
            assertThrows(IllegalArgumentException::class.java) {
                sink.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putFloat(Float.NaN).apply { flip() })
            }
        }
    }

    @Test fun `oversize and partial frame audio fail without an unbounded allocation`() {
        PcmWaveSink(temp.newFile(), 16000, 1, false, 46).use { sink ->
            assertThrows(IllegalArgumentException::class.java) { sink.write(ByteBuffer.wrap(ByteArray(4))) }
        }
        PcmWaveSink(temp.newFile(), 16000, 1, false, 100).use { sink ->
            sink.write(ByteBuffer.wrap(byteArrayOf(0)))
            assertThrows(IllegalStateException::class.java) { sink.finish() }
        }
        assertThrows(IllegalArgumentException::class.java) { PcmWaveSink(temp.newFile(), 0, Int.MAX_VALUE, false, 100) }
    }
}
