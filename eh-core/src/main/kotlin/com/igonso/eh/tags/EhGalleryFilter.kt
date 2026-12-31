package com.igonso.eh.tags

import com.igonso.eh.model.GallerySummary
import com.igonso.eh.model.GalleryTag

/**
 * Compiled local gallery filter rule produced from a user's blocked tag / keyword string.
 * - If [namespace] is non-null, matches ONLY tags in that namespace with exact [name].
 * - If [namespace] is null, matches tags in any namespace with exact [name], optional translated
 *   Chinese tag name, and (when [matchTitleKeyword] is non-null) gallery title/titleJpn substring.
 */
data class NormalizedBlockedRule(
    val namespace: String?,
    val name: String,
    val matchTitleKeyword: String? = null,
)

/**
 * Unified, quote-safe, bilingual gallery tag & keyword filter engine used across all list screens
 * (`POPULAR`, `FRONT`, `TOPLIST`, `WATCHED`, search results, cold-start snapshots, and detail chips).
 */
object EhGalleryFilter {
    private val KNOWN_NAMESPACES = setOf(
        "reclass", "language", "parody", "character", "group",
        "artist", "cosplayer", "male", "female", "mixed", "other", "misc",
    )
    private val MULTI_SPACE_REGEX = Regex("""\s+""")

    fun hasActiveFilters(
        onlyChinese: Boolean,
        hideAi: Boolean,
        blockedTags: Collection<String>,
    ): Boolean = onlyChinese || hideAi || blockedTags.any { it.isNotBlank() }

    /**
     * Parses any E-Hentai tag expression (`male:"males only$"`, `-male:"males only$"`,
     * `male:males only`, `"males only$"`, `纯男性`) into a clean `(namespaceOrNull, normalizedName)` pair.
     */
    fun parseSingleToken(raw: String): Pair<String?, String> {
        val cleaned = raw.trim()
            .removePrefix("-")
            .trim()
            .replace("\"", "")
            .trim()
            .removeSuffix("$")
            .trim()
            .replace(MULTI_SPACE_REGEX, " ")
            .lowercase()
        if (cleaned.isEmpty()) return null to ""

        val colonIdx = cleaned.indexOf(':')
        if (colonIdx > 0) {
            val maybeNs = cleaned.substring(0, colonIdx).trim()
            val body = cleaned.substring(colonIdx + 1).trim()
            if (body.isNotEmpty() && maybeNs in KNOWN_NAMESPACES) {
                return maybeNs to body
            }
        }
        return null to cleaned
    }

    /** Formats a `(namespace?, name)` pair into standard E-Hentai exact search token syntax. */
    fun toCanonicalSearchToken(namespace: String?, name: String): String {
        val cleanName = name.trim().replace("\"", "").removeSuffix("$").trim()
        if (cleanName.isEmpty()) return ""
        val body = if (' ' in cleanName) "\"$cleanName$\"" else "$cleanName$"
        return if (namespace.isNullOrBlank() || namespace == "misc") body else "$namespace:$body"
    }

    /**
     * Normalizes user input before saving into `blockedTags`:
     * - Namespaced input (`male:males only` / `-male:"males only$"`) -> `male:"males only$"`
     * - Namespaced Chinese input (`male:纯男性`) -> resolves via translator to `male:"males only$"`
     * - Bare Chinese/English tag (`纯男性`) -> if translator has an exact match, resolves to its
     *   canonical token (e.g. `male:"males only$"`) when unambiguous; otherwise preserves clean text.
     */
    fun canonicalizeForStorage(raw: String, translator: EhTagTranslator? = null): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val (ns, name) = parseSingleToken(trimmed)
        if (name.isEmpty()) return ""

        if (ns != null) {
            if (translator != null && !isAsciiOnly(name)) {
                val resolved = translator.findExactByZhOrRaw(name, namespaceFilter = ns).firstOrNull()
                if (resolved != null) return resolved.toSearchToken()
            }
            return toCanonicalSearchToken(ns, name)
        }

        if (translator != null) {
            val matches = translator.findExactByZhOrRaw(name)
            if (matches.size == 1) {
                return matches[0].toSearchToken()
            }
        }
        return trimmed.removePrefix("-").trim()
    }

    /** Human-readable display label for settings chips (e.g. `纯男性 (male:males only)`). */
    fun formatDisplayLabel(storedToken: String, translator: EhTagTranslator?): String {
        val (ns, name) = parseSingleToken(storedToken)
        if (name.isEmpty()) return storedToken.trim()
        if (ns != null) {
            val zh = translator?.translateTag(ns, name)
            val cleanZh = zh?.takeIf { !it.equals(name, ignoreCase = true) }
            return if (cleanZh != null) "$cleanZh ($ns:$name)" else "$ns:$name"
        }
        return storedToken.trim()
    }

    /** Compiles user blocked tags/keywords into normalized local matching rules. */
    fun compileBlockedRules(
        blockedTags: Collection<String>,
        translator: EhTagTranslator? = null,
    ): List<NormalizedBlockedRule> {
        if (blockedTags.isEmpty()) return emptyList()
        val rules = LinkedHashSet<NormalizedBlockedRule>()
        for (raw in blockedTags) {
            val (ns, name) = parseSingleToken(raw)
            if (name.isEmpty()) continue
            if (ns != null) {
                rules.add(NormalizedBlockedRule(namespace = ns, name = name))
                if (translator != null && !isAsciiOnly(name)) {
                    translator.findExactByZhOrRaw(name, namespaceFilter = ns).forEach { sug ->
                        rules.add(NormalizedBlockedRule(namespace = sug.namespace, name = sug.rawName))
                    }
                }
            } else {
                rules.add(NormalizedBlockedRule(namespace = null, name = name, matchTitleKeyword = name))
                if (translator != null) {
                    translator.findExactByZhOrRaw(name).forEach { sug ->
                        rules.add(NormalizedBlockedRule(namespace = sug.namespace, name = sug.rawName))
                    }
                }
            }
        }
        return rules.toList()
    }

    /** Checks whether a specific gallery tag chip is covered by precompiled blocked rules (O(rules)). */
    fun isTagBlockedWithRules(
        namespace: String,
        rawName: String,
        compiledRules: List<NormalizedBlockedRule>,
        translator: EhTagTranslator? = null,
    ): Boolean {
        if (compiledRules.isEmpty()) return false
        return tagMatchesAnyRule(GalleryTag(namespace, rawName), compiledRules, translator)
    }

    /** Checks whether a specific gallery tag chip is covered by the user's blocked list. */
    fun isTagBlocked(
        namespace: String,
        rawName: String,
        blockedTags: Collection<String>,
        translator: EhTagTranslator? = null,
    ): Boolean {
        if (blockedTags.isEmpty()) return false
        val rules = compileBlockedRules(blockedTags, translator)
        return tagMatchesAnyRule(GalleryTag(namespace, rawName), rules, translator)
    }

    /** Checks whether a stored entry in `blockedTags` represents the same rule as [targetToken]. */
    fun isSameBlockedEntry(stored: String, targetToken: String): Boolean {
        if (stored.equals(targetToken, ignoreCase = true)) return true
        val a = parseSingleToken(stored)
        val b = parseSingleToken(targetToken)
        return a.second.isNotEmpty() && a == b
    }

    /**
     * Filters a gallery list locally using `onlyChinese`, `hideAi`, and `blockedTags`.
     * Safe to run on every tab (`POPULAR`, `FRONT`, `TOPLIST`, `WATCHED`, search, cold-start cache).
     */
    fun filterGalleries(
        items: List<GallerySummary>,
        onlyChinese: Boolean,
        hideAi: Boolean,
        blockedTags: Collection<String>,
        translator: EhTagTranslator? = null,
    ): List<GallerySummary> {
        if (items.isEmpty() || !hasActiveFilters(onlyChinese, hideAi, blockedTags)) return items
        val rules = compileBlockedRules(blockedTags, translator)
        return items.filter { gallery ->
            !shouldExcludeGallery(gallery, onlyChinese, hideAi, rules, translator)
        }
    }

    fun shouldExcludeGallery(
        gallery: GallerySummary,
        onlyChinese: Boolean,
        hideAi: Boolean,
        rules: List<NormalizedBlockedRule>,
        translator: EhTagTranslator? = null,
    ): Boolean {
        if (onlyChinese) {
            val hasZhTag = gallery.tags.any { tag ->
                (tag.namespace.equals("language", ignoreCase = true) && tag.name.equals("chinese", ignoreCase = true)) ||
                    (tag.namespace.isBlank() && tag.name.equals("chinese", ignoreCase = true))
            } || gallery.language.equals("chinese", ignoreCase = true)
            val hasZhTitle = containsChineseHint(gallery.title) || containsChineseHint(gallery.titleJpn)
            if (!hasZhTag && !hasZhTitle) return true
        }
        if (hideAi) {
            val isAi = gallery.tags.any { tag ->
                (tag.namespace.equals("other", ignoreCase = true) && tag.name.equals("ai generated", ignoreCase = true)) ||
                    tag.name.equals("ai generated", ignoreCase = true)
            } || gallery.title.contains("[AI Generated]", ignoreCase = true) ||
                gallery.title.contains("AI生成", ignoreCase = true) ||
                gallery.titleJpn.contains("[AI Generated]", ignoreCase = true)
            if (isAi) return true
        }
        if (rules.isNotEmpty()) {
            for (tag in gallery.tags) {
                if (tagMatchesAnyRule(tag, rules, translator)) return true
            }
            val titleLower = gallery.title.lowercase()
            val titleJpnLower = gallery.titleJpn.lowercase()
            for (rule in rules) {
                val kw = rule.matchTitleKeyword ?: continue
                if (kw.isNotEmpty() && (titleLower.contains(kw) || titleJpnLower.contains(kw))) {
                    return true
                }
            }
        }
        return false
    }

    /**
     * Converts local blocked tags into clean ASCII E-Hentai `f_search` exclusion tokens
     * (translating Chinese tags when possible and capping count to avoid E-Hentai query rejection).
     */
    fun toServerExclusionTokens(
        blockedTags: Collection<String>,
        hideAi: Boolean,
        translator: EhTagTranslator? = null,
        maxServerTerms: Int = 8,
    ): List<String> {
        val tokens = LinkedHashSet<String>()
        if (hideAi) {
            tokens.add("other:\"ai generated$\"")
        }
        for (raw in blockedTags) {
            if (tokens.size >= maxServerTerms) break
            val (ns, name) = parseSingleToken(raw)
            if (name.isEmpty()) continue
            if (ns != null) {
                if (isAsciiOnly(name)) {
                    tokens.add(toCanonicalSearchToken(ns, name))
                } else if (translator != null) {
                    translator.findExactByZhOrRaw(name, namespaceFilter = ns).firstOrNull()?.let {
                        tokens.add(it.toSearchToken())
                    }
                }
            } else if (isAsciiOnly(name)) {
                tokens.add(toCanonicalSearchToken(null, name))
            } else if (translator != null) {
                translator.findExactByZhOrRaw(name).forEach { sug ->
                    if (tokens.size < maxServerTerms) {
                        tokens.add(sug.toSearchToken())
                    }
                }
            }
        }
        return tokens.toList()
    }

    /**
     * Converts local blocked tags into E-Hentai official `mytags` canonical `namespace:name` format
     * (unquoted, lowercase, ASCII-only). Bare keywords that do not resolve to a `namespace:name`
     * tag are omitted because E-Hentai `mytags` only accepts canonical tags.
     */
    fun toMyTagNames(
        blockedTags: Collection<String>,
        hideAi: Boolean = false,
        translator: EhTagTranslator? = null,
    ): List<String> {
        val out = LinkedHashSet<String>()
        if (hideAi) out.add("other:ai generated")
        for (raw in blockedTags) {
            val (ns, name) = parseSingleToken(raw)
            if (name.isEmpty()) continue
            if (ns != null) {
                if (isAsciiOnly(name)) {
                    out.add("$ns:$name")
                } else if (translator != null) {
                    translator.findExactByZhOrRaw(name, namespaceFilter = ns).firstOrNull()?.let {
                        out.add("${it.namespace}:${it.rawName}")
                    }
                }
            } else if (translator != null) {
                translator.findExactByZhOrRaw(name).forEach { sug ->
                    if (sug.namespace.isNotBlank() && isAsciiOnly(sug.rawName)) {
                        out.add("${sug.namespace}:${sug.rawName}")
                    }
                }
            }
        }
        return out.toList()
    }

    private fun tagMatchesAnyRule(
        tag: GalleryTag,
        rules: List<NormalizedBlockedRule>,
        translator: EhTagTranslator?,
    ): Boolean {
        val tagNs = tag.namespace.trim().lowercase()
        val tagName = tag.name.trim().lowercase()
        var translatedZhNorm: String? = null
        for (rule in rules) {
            if (rule.namespace != null) {
                if (tagNs == rule.namespace && tagName == rule.name) return true
            } else {
                if (tagName == rule.name || tag.raw.equals(rule.name, ignoreCase = true)) return true
                if (!isAsciiOnly(rule.name) && translator != null) {
                    if (translatedZhNorm == null) {
                        translatedZhNorm = normalizeZh(translator.translateTag(tagNs, tagName))
                    }
                    val ruleZh = normalizeZh(rule.name)
                    if (translatedZhNorm == ruleZh ||
                        ('/' in translatedZhNorm && translatedZhNorm.split('/').any { it.trim() == ruleZh })
                    ) {
                        return true
                    }
                }
            }
        }
        return false
    }

    private fun containsChineseHint(text: String): Boolean {
        if (text.isBlank()) return false
        return text.contains("chinese", ignoreCase = true) ||
            text.contains("汉化") ||
            text.contains("漢化") ||
            text.contains("中文") ||
            text.contains("中国翻訳") ||
            text.contains("中國翻譯")
    }

    private fun normalizeZh(text: String): String =
        text.trim().replace("♂", "").replace("♀", "").trim().lowercase()

    private fun isAsciiOnly(text: String): Boolean = text.all { it.code < 128 }
}
