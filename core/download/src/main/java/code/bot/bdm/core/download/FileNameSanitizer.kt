package code.bot.bdm.core.download

object FileNameSanitizer {
    private const val DEFAULT_NAME = "download"
    private val INVALID_CHARS = Regex("""[<>:"/\\|?*\u0000-\u001F]""")
    private val MULTI_DOT = Regex("""\.{2,}""")

    fun sanitize(raw: String?): String {
        if (raw.isNullOrBlank()) return DEFAULT_NAME

        val base = raw
            .replace('\\', '/')
            .substringAfterLast('/')
            .trim()

        val cleaned = base
            .replace(INVALID_CHARS, "_")
            .replace(MULTI_DOT, ".")
            .trim(' ', '.')

        return if (cleaned.isEmpty() || cleaned == ".") DEFAULT_NAME else cleaned
    }
}

