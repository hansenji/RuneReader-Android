package dev.vikingsen.runereader.core.dictionary

import okio.FileSystem
import okio.Path.Companion.toPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class StarDictEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val engine = StarDictEngine(fileSystem = FileSystem.SYSTEM)

    @Test
    fun `install and lookup plain StarDict with syn and HTML formatting`() {
        val entries = listOf(
            "run" to "<i>verb</i><ol><li>Move at a speed faster than a walk.</li><li>Operate a machine.</li></ol>",
            "café" to "<p>A small restaurant selling light meals and drinks.</p>",
            "book" to "<p>A written or printed work consisting of pages.</p>",
        )
        val synonyms = listOf(
            "ran" to 0,
            "running" to 0,
        )

        val zipFile = buildStarDictZip(
            name = "test-en",
            bookName = "Test English Dictionary",
            entries = entries,
            synonyms = synonyms,
            compressDictZip = false,
            sameTypeSequence = "h",
        )

        val destDir = File(tempFolder.root, "dict_plain").absolutePath.toPath()
        val installed = engine.installFromZip(zipFile.absolutePath.toPath(), destDir)

        assertEquals("Test English Dictionary", installed.info.bookName)
        assertEquals(3, installed.info.wordCount)
        assertTrue(installed.totalSizeBytes > 0L)

        // Direct lookup
        val directHits = engine.lookup(destDir, "run")
        assertEquals(1, directHits.size)
        assertEquals("run", directHits.first().headword)
        assertFalse(directHits.first().isSynonymMatch)
        assertEquals(2, directHits.first().definitions.size)
        assertEquals("verb", directHits.first().definitions.first().partOfSpeech)
        assertTrue(directHits.first().definitions.first().text.contains("faster than a walk"))

        // Synonym lookup (.syn)
        val synHits = engine.lookup(destDir, "Ran!")
        assertEquals(1, synHits.size)
        assertEquals("run", synHits.first().headword)
        assertTrue(synHits.first().isSynonymMatch)

        // Diacritic-folded lookup
        val cafeHits = engine.lookup(destDir, "cafe")
        assertEquals(1, cafeHits.size)
        assertEquals("café", cafeHits.first().headword)

        // Suffix fallback lookup (books -> book without .syn)
        val pluralHits = engine.lookup(destDir, "books")
        assertEquals(1, pluralHits.size)
        assertEquals("book", pluralHits.first().headword)

        // Missing word
        val missingHits = engine.lookup(destDir, "nonexistentword")
        assertTrue(missingHits.isEmpty())
    }

    @Test
    fun `install and lookup DictZip random-access multi-chunk archive`() {
        // Use small chunkLength (64 bytes) so definitions span multiple chunks
        val longDefA = "Alpha definition: " + "a".repeat(90)
        val longDefB = "Beta definition: " + "b".repeat(120)
        val longDefC = "Gamma definition: " + "c".repeat(80)

        val zipFile = buildStarDictZip(
            name = "test-dz",
            bookName = "DictZip Multi-Chunk Test",
            entries = listOf(
                "alpha" to longDefA,
                "beta" to longDefB,
                "gamma" to longDefC,
            ),
            synonyms = emptyList(),
            compressDictZip = true,
            dictZipChunkLength = 64,
            sameTypeSequence = "m",
        )

        val destDir = File(tempFolder.root, "dict_dz").absolutePath.toPath()
        engine.installFromZip(zipFile.absolutePath.toPath(), destDir)

        val hitB = engine.lookup(destDir, "BETA")
        assertEquals(1, hitB.size)
        assertEquals("beta", hitB.first().headword)
        assertEquals(longDefB, hitB.first().rawDefinition)

        val hitC = engine.lookup(destDir, "gamma")
        assertEquals(1, hitC.size)
        assertEquals(longDefC, hitC.first().rawDefinition)
    }

    @Test
    fun `parse 64-bit idxoffsetbits StarDict 3_0_0 archive`() {
        val zipFile = buildStarDictZip(
            name = "test-64",
            bookName = "StarDict 64-bit",
            entries = listOf("rune" to "A letter of an ancient Germanic alphabet."),
            synonyms = emptyList(),
            compressDictZip = false,
            idxOffsetBits = 64,
            sameTypeSequence = "m",
        )

        val destDir = File(tempFolder.root, "dict_64").absolutePath.toPath()
        val installed = engine.installFromZip(zipFile.absolutePath.toPath(), destDir)
        assertEquals(64, installed.info.idxOffsetBits)

        val hits = engine.lookup(destDir, "rune")
        assertEquals(1, hits.size)
        assertTrue(hits.first().rawDefinition.contains("Germanic alphabet"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects zip-slip traversal entries`() {
        val maliciousZip = File(tempFolder.root, "evil.zip")
        ZipOutputStream(FileOutputStream(maliciousZip)).use { zos ->
            zos.putNextEntry(ZipEntry("../../escaped.txt"))
            zos.write("nope".toByteArray())
            zos.closeEntry()
        }
        val destDir = File(tempFolder.root, "dict_evil").absolutePath.toPath()
        engine.installFromZip(maliciousZip.absolutePath.toPath(), destDir)
    }

    @Test
    fun `WordNormalizer extracts words and strips punctuation`() {
        val text = "“Hello,” she whispered—it's a café's charm."
        val hello = WordNormalizer.extractWordAt(text, 2)
        assertNotNull(hello)
        assertEquals("Hello", hello!!.word)

        val cafe = WordNormalizer.extractWordAt(text, text.indexOf("café"))
        assertNotNull(cafe)
        assertEquals("café's", cafe!!.word)
        val candidates = WordNormalizer.lookupCandidates(cafe.word)
        assertTrue(candidates.contains("cafe's"))
        assertTrue(candidates.contains("cafe"))
    }

    private fun buildStarDictZip(
        name: String,
        bookName: String,
        entries: List<Pair<String, String>>,
        synonyms: List<Pair<String, Int>>,
        compressDictZip: Boolean,
        dictZipChunkLength: Int = 58315,
        idxOffsetBits: Int = 32,
        sameTypeSequence: String = "m",
    ): File {
        val dictOut = ByteArrayOutputStream()
        val idxOut = ByteArrayOutputStream()

        for ((word, def) in entries) {
            val offset = dictOut.size().toLong()
            val defBytes = def.encodeToByteArray()
            dictOut.write(defBytes)

            idxOut.write(word.encodeToByteArray())
            idxOut.write(0)
            if (idxOffsetBits == 64) {
                idxOut.write(ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putLong(offset).array())
            } else {
                idxOut.write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(offset.toInt()).array())
            }
            idxOut.write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(defBytes.size).array())
        }

        val synOut = ByteArrayOutputStream()
        for ((syn, idx) in synonyms) {
            synOut.write(syn.encodeToByteArray())
            synOut.write(0)
            synOut.write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(idx).array())
        }

        val idxBytes = idxOut.toByteArray()
        val dictBytes = dictOut.toByteArray()
        val synBytes = synOut.toByteArray()

        val ifo = buildString {
            appendLine("StarDict's dict ifo file")
            appendLine("version=${if (idxOffsetBits == 64) "3.0.0" else "2.4.2"}")
            appendLine("wordcount=${entries.size}")
            if (synonyms.isNotEmpty()) appendLine("synwordcount=${synonyms.size}")
            appendLine("idxfilesize=${idxBytes.size}")
            if (idxOffsetBits == 64) appendLine("idxoffsetbits=64")
            appendLine("bookname=$bookName")
            appendLine("sametypesequence=$sameTypeSequence")
        }

        val zipFile = File(tempFolder.root, "$name.zip")
        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            zos.putNextEntry(ZipEntry("$name/$name.ifo"))
            zos.write(ifo.encodeToByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("$name/$name.idx"))
            zos.write(idxBytes)
            zos.closeEntry()

            if (synonyms.isNotEmpty()) {
                zos.putNextEntry(ZipEntry("$name/$name.syn"))
                zos.write(synBytes)
                zos.closeEntry()
            }

            if (compressDictZip) {
                zos.putNextEntry(ZipEntry("$name/$name.dict.dz"))
                zos.write(encodeDictZip(dictBytes, dictZipChunkLength))
                zos.closeEntry()
            } else {
                zos.putNextEntry(ZipEntry("$name/$name.dict"))
                zos.write(dictBytes)
                zos.closeEntry()
            }
        }
        return zipFile
    }

    private fun encodeDictZip(raw: ByteArray, chunkLength: Int): ByteArray {
        val compressedChunks = mutableListOf<ByteArray>()
        var offset = 0
        while (offset < raw.size) {
            val len = (raw.size - offset).coerceAtMost(chunkLength)
            val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
            deflater.setInput(raw, offset, len)
            deflater.finish()
            val chunkOut = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            while (!deflater.finished()) {
                val n = deflater.deflate(buf)
                if (n > 0) chunkOut.write(buf, 0, n)
            }
            deflater.end()
            compressedChunks.add(chunkOut.toByteArray())
            offset += len
        }

        val raPayloadLen = 6 + compressedChunks.size * 2
        val xlen = 4 + raPayloadLen
        val out = ByteArrayOutputStream()
        // GZIP fixed header with FEXTRA (0x04)
        out.write(byteArrayOf(0x1F, 0x8B.toByte(), 0x08, 0x04, 0, 0, 0, 0, 0, 3))
        // XLEN (LE)
        out.write(shortLE(xlen))
        // Subfield 'R', 'A', LEN (LE)
        out.write('R'.code)
        out.write('A'.code)
        out.write(shortLE(raPayloadLen))
        // VER=1, CHLEN, CHCNT
        out.write(shortLE(1))
        out.write(shortLE(chunkLength))
        out.write(shortLE(compressedChunks.size))
        for (chunk in compressedChunks) {
            out.write(shortLE(chunk.size))
        }
        for (chunk in compressedChunks) {
            out.write(chunk)
        }
        // GZIP trailer (CRC32 + ISIZE)
        val crc = CRC32().apply { update(raw) }.value.toInt()
        out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(crc).array())
        out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(raw.size).array())
        return out.toByteArray()
    }

    private fun shortLE(v: Int): ByteArray = byteArrayOf((v and 0xFF).toByte(), ((v ushr 8) and 0xFF).toByte())
}
