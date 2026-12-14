package dev.vikingsen.runereader.core.dictionary

object StarDictIfoParser {
    private const val MAGIC_HEADER = "StarDict's dict ifo file"

    fun parse(content: String): StarDictInfo {
        val lines = content.lineSequence()
            .map { it.trimEnd('\r') }
            .filter { it.isNotBlank() }
            .toList()

        require(lines.isNotEmpty() && lines.first().trim() == MAGIC_HEADER) {
            "Invalid StarDict .ifo header: expected '$MAGIC_HEADER'"
        }

        val props = mutableMapOf<String, String>()
        for (line in lines.drop(1)) {
            val eqIdx = line.indexOf('=')
            if (eqIdx > 0) {
                val key = line.substring(0, eqIdx).trim().lowercase()
                val value = line.substring(eqIdx + 1).trim()
                props[key] = value
            }
        }

        val version = props["version"]
            ?: throw IllegalArgumentException("Missing 'version' in StarDict .ifo file")
        val bookName = props["bookname"]?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Missing 'bookname' in StarDict .ifo file")
        val wordCount = props["wordcount"]?.toIntOrNull()
            ?: throw IllegalArgumentException("Missing or invalid 'wordcount' in StarDict .ifo file")
        val synWordCount = props["synwordcount"]?.toIntOrNull() ?: 0
        val idxFileSize = props["idxfilesize"]?.toLongOrNull() ?: 0L
        val idxOffsetBits = props["idxoffsetbits"]?.toIntOrNull() ?: 32
        require(idxOffsetBits == 32 || idxOffsetBits == 64) {
            "Unsupported idxoffsetbits: $idxOffsetBits"
        }

        return StarDictInfo(
            version = version,
            bookName = bookName,
            wordCount = wordCount,
            synWordCount = synWordCount,
            idxFileSize = idxFileSize,
            idxOffsetBits = idxOffsetBits,
            sameTypeSequence = props["sametypesequence"]?.takeIf { it.isNotBlank() },
            author = props["author"]?.takeIf { it.isNotBlank() },
            description = props["description"]?.takeIf { it.isNotBlank() },
        )
    }
}
