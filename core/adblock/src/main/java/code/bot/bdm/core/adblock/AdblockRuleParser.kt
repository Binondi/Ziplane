package code.bot.bdm.core.adblock

import java.util.Locale

internal data class RuleOptions(
    val thirdPartyOnly: Boolean? = null,
    val includedDomains: Set<String> = emptySet(),
    val excludedDomains: Set<String> = emptySet(),
) {
    fun matches(requestHost: String, pageHost: String?): Boolean {
        if (thirdPartyOnly != null && !pageHost.isNullOrBlank()) {
            val isThirdParty = !AdblockRuleParser.isSameSiteOrSubdomain(requestHost, pageHost)
            if (thirdPartyOnly && !isThirdParty) return false
            if (!thirdPartyOnly && isThirdParty) return false
        }

        if (includedDomains.isNotEmpty()) {
            if (pageHost.isNullOrBlank()) return false
            if (!AdblockRuleParser.matchesAnyDomain(pageHost, includedDomains)) return false
        }

        if (excludedDomains.isNotEmpty() && !pageHost.isNullOrBlank()) {
            if (AdblockRuleParser.matchesAnyDomain(pageHost, excludedDomains)) return false
        }

        return true
    }
}

internal data class CompiledPatternRule(
    val isException: Boolean,
    val rawPattern: String,
    val anchoredToDomain: Boolean,
    val anchorDomain: String?,
    val needle: String?,
    val regex: Regex?,
    val options: RuleOptions,
) {
    fun matches(
        normalizedUrl: String,
        requestHost: String,
        pageHost: String?,
    ): Boolean {
        if (!options.matches(requestHost, pageHost)) return false

        if (anchoredToDomain && anchorDomain != null) {
            if (!AdblockRuleParser.isSameSiteOrSubdomain(requestHost, anchorDomain)) {
                return false
            }
        }

        return when {
            regex != null -> regex.containsMatchIn(normalizedUrl)
            needle != null -> normalizedUrl.contains(needle)
            else -> true
        }
    }
}

internal class CompiledRuleSet(
    val blockDomains: Set<String>,
    val exceptionDomains: Set<String>,
    val blockPatternRules: List<CompiledPatternRule>,
    val exceptionPatternRules: List<CompiledPatternRule>,
) {
    val totalRuleCount: Int
        get() = blockDomains.size + exceptionDomains.size +
            blockPatternRules.size + exceptionPatternRules.size

    companion object {
        val EMPTY = CompiledRuleSet(emptySet(), emptySet(), emptyList(), emptyList())
    }
}

internal object AdblockRuleParser {

    private val simpleDomainRegex = Regex("^[a-z0-9.-]+\\.[a-z]{2,}$")

    fun parse(rawLists: Iterable<String>): CompiledRuleSet {
        val blockDomains = HashSet<String>()
        val exceptionDomains = HashSet<String>()
        val blockPatterns = ArrayList<CompiledPatternRule>()
        val exceptionPatterns = ArrayList<CompiledPatternRule>()

        for (rawList in rawLists) {
            rawList.lineSequence().forEach { line ->
                parseLine(line, blockDomains, exceptionDomains, blockPatterns, exceptionPatterns)
            }
        }

        return CompiledRuleSet(
            blockDomains = blockDomains,
            exceptionDomains = exceptionDomains,
            blockPatternRules = blockPatterns,
            exceptionPatternRules = exceptionPatterns,
        )
    }

    private fun parseLine(
        rawLine: String,
        blockDomains: MutableSet<String>,
        exceptionDomains: MutableSet<String>,
        blockPatterns: MutableList<CompiledPatternRule>,
        exceptionPatterns: MutableList<CompiledPatternRule>,
    ) {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty()) return
        if (trimmed.startsWith("!") || trimmed.startsWith("[")) return

        if (trimmed.contains("##") || trimmed.contains("#@#") || trimmed.contains("#?#")) return

        val isException = trimmed.startsWith("@@")
        val body = if (isException) trimmed.removePrefix("@@") else trimmed

        val optionIndex = body.lastIndexOf('$')
        val patternPart = if (optionIndex > 0) body.substring(0, optionIndex) else body
        val optionsPart = if (optionIndex > 0) body.substring(optionIndex + 1) else ""
        if (patternPart.isEmpty()) return

        val options = parseOptions(optionsPart) ?: return

        val hasNoOptions = options.thirdPartyOnly == null &&
            options.includedDomains.isEmpty() &&
            options.excludedDomains.isEmpty()

        if (patternPart.startsWith("||") && patternPart.endsWith("^") && hasNoOptions) {
            val candidateDomain = patternPart
                .removePrefix("||")
                .removeSuffix("^")
                .lowercase(Locale.ROOT)
            if (simpleDomainRegex.matches(candidateDomain)) {
                if (isException) exceptionDomains.add(candidateDomain) else blockDomains.add(candidateDomain)
                return
            }
        }

        val rule = compilePatternRule(patternPart, isException, options) ?: return
        if (isException) exceptionPatterns.add(rule) else blockPatterns.add(rule)
    }

    private fun parseOptions(rawOptions: String): RuleOptions? {
        if (rawOptions.isBlank()) return RuleOptions()

        var thirdParty: Boolean? = null
        val included = mutableSetOf<String>()
        val excluded = mutableSetOf<String>()

        for (token in rawOptions.split(',')) {
            val opt = token.trim().lowercase(Locale.ROOT)
            when {
                opt.isEmpty() -> continue
                opt == "third-party" || opt == "3p" -> thirdParty = true
                opt == "~third-party" || opt == "first-party" || opt == "1p" -> thirdParty = false
                opt.startsWith("domain=") -> {
                    val domainList = opt.removePrefix("domain=")
                    for (entry in domainList.split('|')) {
                        val d = entry.trim()
                        if (d.startsWith("~")) {
                            excluded.add(d.removePrefix("~"))
                        } else if (d.isNotEmpty()) {
                            included.add(d)
                        }
                    }
                }
                opt.startsWith("csp=") || opt.startsWith("redirect=") || opt.startsWith("rewrite=") -> return null
            }
        }

        return RuleOptions(
            thirdPartyOnly = thirdParty,
            includedDomains = included,
            excludedDomains = excluded,
        )
    }

    private fun compilePatternRule(
        pattern: String,
        isException: Boolean,
        options: RuleOptions,
    ): CompiledPatternRule? {
        val lower = pattern.lowercase(Locale.ROOT)
        val anchoredToDomain = lower.startsWith("||")
        val withoutAnchor = if (anchoredToDomain) lower.removePrefix("||") else lower

        val anchorDomain = if (anchoredToDomain) {
            val endIdx = withoutAnchor.indexOfAny(charArrayOf('/', '^', '*', '?', ':'))
            val domain = if (endIdx == -1) withoutAnchor else withoutAnchor.substring(0, endIdx)
            domain.takeIf { it.isNotEmpty() && !it.contains('*') }
        } else {
            null
        }

        val rest = if (anchorDomain != null) withoutAnchor.removePrefix(anchorDomain) else withoutAnchor
        val cleaned = rest.trimEnd('|')

        if (cleaned.isEmpty() || cleaned == "^") {
            return if (anchorDomain != null) {
                CompiledPatternRule(
                    isException = isException,
                    rawPattern = pattern,
                    anchoredToDomain = true,
                    anchorDomain = anchorDomain,
                    needle = null,
                    regex = null,
                    options = options,
                )
            } else {
                null
            }
        }
        if (!cleaned.contains('*') && !cleaned.contains('^')) {
            return CompiledPatternRule(
                isException = isException,
                rawPattern = pattern,
                anchoredToDomain = anchoredToDomain,
                anchorDomain = anchorDomain,
                needle = cleaned,
                regex = null,
                options = options,
            )
        }

        val regex = runCatching {
            val escaped = buildString {
                for (ch in cleaned) {
                    when (ch) {
                        '*' -> append(".*")
                        '^' -> append("(?:[^a-z0-9._%-]|$)")
                        '.', '+', '?', '(', ')', '[', ']', '{', '}', '\\', '|', '$' -> {
                            append('\\')
                            append(ch)
                        }
                        else -> append(ch)
                    }
                }
            }
            Regex(escaped)
        }.getOrNull() ?: return null

        return CompiledPatternRule(
            isException = isException,
            rawPattern = pattern,
            anchoredToDomain = anchoredToDomain,
            anchorDomain = anchorDomain,
            needle = null,
            regex = regex,
            options = options,
        )
    }

    fun isSameSiteOrSubdomain(host: String, domain: String): Boolean {
        return host == domain || host.endsWith(".$domain")
    }

    fun matchesAnyDomain(host: String, domains: Set<String>): Boolean {
        var current = host
        while (true) {
            if (current in domains) return true
            val dot = current.indexOf('.')
            if (dot == -1) return false
            current = current.substring(dot + 1)
        }
    }
}

