package com.example.search

import com.example.screens.FlippToolCatalog
import com.example.screens.FlippToolEntry
import com.example.screens.ToolCategory
import kotlin.math.abs

data class ScoredToolMatch(
    val tool: FlippToolEntry,
    val score: Double,
    val matchReason: String? = null
)

data class ToolSearchResponse(
    val results: List<ScoredToolMatch>,
    val crossCategoryMatches: List<ScoredToolMatch> = emptyList(),
    val correctedQuerySuggestion: String? = null
) {
    val tools: List<FlippToolEntry> get() = results.map { it.tool }
}

/**
 * Offline, zero-network tool search engine for Flipp's 17-tool catalog.
 *
 * Combines 3 retrieval layers:
 * 1. Weighted token/field ranking + query normalization + acronym & order tiebreaking.
 * 2. Curated offline intent/synonym dictionary + Double Metaphone phonetic matching.
 * 3. Length-bounded Damerau-Levenshtein typo tolerance + cross-category rescue & suggestion cues.
 */
object ToolSearchEngine {

    private val fillerTokens = setOf(
        "a", "an", "the", "my", "file", "files", "document", "documents", "tool", "tools",
        "make", "turn", "get", "put", "how", "can", "please", "want", "need"
    )
    private val connectorTokens = setOf("to", "in", "on", "of", "for", "with", "into", "from", "and", "or", "out")

    private data class IntentProfile(
        val phrases: List<String>,
        val keywords: List<String>
    )

    private val intentCatalog: Map<String, IntentProfile> = mapOf(
        "compress_pdf" to IntentProfile(
            phrases = listOf("reduce file size", "reduce size", "make smaller", "shrink pdf", "smaller size", "optimize pdf", "compress file"),
            keywords = listOf("shrink", "smaller", "reduce", "size", "minify", "optimize", "kb", "mb", "zip", "lightweight")
        ),
        "pdf_png" to IntentProfile(
            phrases = listOf("pdf to image", "pdf to jpg", "pdf to jpeg", "pdf to png", "export images", "extract images", "save as image", "pages to image"),
            keywords = listOf("jpg", "jpeg", "png", "image", "images", "picture", "pictures", "photo", "photos", "snapshot", "export", "extract")
        ),
        "pdf_word" to IntentProfile(
            phrases = listOf("pdf to docx", "pdf to doc", "convert to word", "export word"),
            keywords = listOf("word", "docx", "doc", "editable", "writer", "office")
        ),
        "merge_pdf" to IntentProfile(
            phrases = listOf("join pdf", "join pdfs", "combine pdf", "combine files", "append pdf", "put together", "stitch pdf"),
            keywords = listOf("join", "combine", "append", "stitch", "unite", "concat", "bind", "together")
        ),
        "pdf_text" to IntentProfile(
            phrases = listOf("copy text", "extract text", "get text", "pdf to txt", "read text", "plain text"),
            keywords = listOf("txt", "text", "extract", "copy", "ocr", "transcript", "plain", "read")
        ),
        "split_pdf" to IntentProfile(
            phrases = listOf("separate pages", "cut pdf", "divide pdf", "break pdf", "extract pages", "split pages"),
            keywords = listOf("separate", "cut", "divide", "extract", "slice", "chunk", "break", "range", "part")
        ),
        "protect_pdf" to IntentProfile(
            phrases = listOf("password lock", "lock pdf", "add password", "set password", "encrypt pdf", "secure pdf", "password protect"),
            keywords = listOf("lock", "encrypt", "encryption", "password", "passcode", "pin", "secure", "cipher", "aes", "protect")
        ),
        "add_watermark" to IntentProfile(
            phrases = listOf("stamp text", "add stamp", "draft watermark", "confidential stamp", "copyright stamp"),
            keywords = listOf("watermark", "stamp", "confidential", "draft", "overlay", "brand", "copyright", "mark")
        ),
        "rearrange_pdf" to IntentProfile(
            phrases = listOf("reorder pages", "change order", "sort pages", "move pages", "swap pages", "organize pages"),
            keywords = listOf("reorder", "rearrange", "sort", "swap", "sequence", "order", "move", "shuffle", "organize")
        ),
        "delete_pdf" to IntentProfile(
            phrases = listOf("remove pages", "erase pages", "drop pages", "trim pages", "delete pages", "take out pages"),
            keywords = listOf("delete", "remove", "erase", "drop", "trim", "discard", "prune")
        ),
        "edit_pdf" to IntentProfile(
            phrases = listOf("annotate pdf", "draw on pdf", "markup pdf", "highlight pdf", "add notes"),
            keywords = listOf("edit", "editor", "annotate", "annotation", "markup", "draw", "highlight", "pen", "shapes", "note")
        ),
        "sign_pdf" to IntentProfile(
            phrases = listOf("add signature", "sign document", "e sign", "electronic signature"),
            keywords = listOf("sign", "signature", "esign", "autograph", "initials", "approve")
        ),
        "image_pdf" to IntentProfile(
            phrases = listOf("photo to pdf", "photos to pdf", "jpg to pdf", "jpeg to pdf", "png to pdf", "picture to pdf", "image to pdf", "images to pdf"),
            keywords = listOf("photo", "photos", "picture", "pictures", "jpg", "jpeg", "png", "gallery", "images", "image")
        ),
        "pdf_scanner" to IntentProfile(
            phrases = listOf("scan paper", "scan document", "camera scan", "scan receipt"),
            keywords = listOf("scan", "scanner", "camera", "receipt", "capture", "crop", "paper")
        ),
        "unlock_pdf" to IntentProfile(
            phrases = listOf("remove password", "decrypt pdf", "unlock password", "strip password", "open locked pdf"),
            keywords = listOf("unlock", "decrypt", "decryption", "unprotect", "unseal", "unblock", "remove", "password")
        ),
        "add_page_num" to IntentProfile(
            phrases = listOf("page numbers", "number pages", "add page numbers", "page numbering"),
            keywords = listOf("number", "numbers", "numbering", "pagination", "footer", "header", "index")
        ),
        "text_pdf" to IntentProfile(
            phrases = listOf("text to pdf", "txt to pdf", "write pdf", "typed text pdf"),
            keywords = listOf("write", "type", "typed", "txt", "note", "notes", "create", "plain")
        )
    )

    private data class IndexedTool(
        val tool: FlippToolEntry,
        val normalizedTitle: String,
        val titleTokens: List<String>,
        val badgeTokens: List<String>,
        val descriptionTokens: List<String>,
        val intentPhrases: List<String>,
        val intentKeywords: List<String>,
        val fuzzyTitleTargets: List<String>,
        val fuzzyKeywordTargets: List<String>,
        val acronyms: Set<String>,
        val phoneticTitleTargets: List<Pair<String, Pair<String, String>>>,
        val phoneticKeywordTargets: List<Pair<String, Pair<String, String>>>
    )

    private val indexedCatalog: List<IndexedTool> by lazy {
        buildIndex(FlippToolCatalog.allTools)
    }

    private fun buildIndex(catalog: List<FlippToolEntry>): List<IndexedTool> {
        return catalog.map { tool ->
            val titleTokens = tokenizeText(tool.title)
            val badgeTokens = tokenizeText(tool.badge.replace("→", " to "))
            val descTokens = tokenizeText(tool.description)
            val profile = intentCatalog[tool.screenKey]
            val intentPhrases = profile?.phrases.orEmpty()
            val intentKeywords = profile?.keywords.orEmpty()

            val phraseTokens = intentPhrases.flatMap { tokenizeText(it) }
            val fuzzyTitleTargets = titleTokens.distinct().filter { it.length >= 3 && it != "pdf" }
            val fuzzyKeywordTargets = (intentKeywords + phraseTokens).distinct()
                .filter { it.length >= 3 && it != "pdf" && it !in fillerTokens && it !in connectorTokens && it !in fuzzyTitleTargets }

            val phoneticTitleTargets = fuzzyTitleTargets.mapNotNull { token ->
                val codes = DoubleMetaphone.encode(token)
                if (codes.first.length >= 3) token to codes else null
            }
            val phoneticKeywordTargets = fuzzyKeywordTargets.mapNotNull { token ->
                val codes = DoubleMetaphone.encode(token)
                if (codes.first.length >= 3) token to codes else null
            }

            IndexedTool(
                tool = tool,
                normalizedTitle = titleTokens.joinToString(" "),
                titleTokens = titleTokens,
                badgeTokens = badgeTokens,
                descriptionTokens = descTokens,
                intentPhrases = intentPhrases,
                intentKeywords = intentKeywords,
                fuzzyTitleTargets = fuzzyTitleTargets,
                fuzzyKeywordTargets = fuzzyKeywordTargets,
                acronyms = buildAcronyms(titleTokens, badgeTokens),
                phoneticTitleTargets = phoneticTitleTargets,
                phoneticKeywordTargets = phoneticKeywordTargets
            )
        }
    }

    private fun buildAcronyms(titleTokens: List<String>, badgeTokens: List<String>): Set<String> {
        val out = mutableSetOf<String>()
        fun addFrom(tokens: List<String>) {
            if (tokens.size >= 2) {
                out.add(tokens.joinToString("") { it.first().toString() })
                out.add(tokens.joinToString("") { if (it == "to") "2" else it.first().toString() })
            }
        }
        addFrom(titleTokens)
        addFrom(badgeTokens)
        return out
    }

    internal fun tokenizeQuery(raw: String): List<String> {
        val spaced = raw.lowercase()
            .replace("→", " to ")
            .replace("->", " to ")
            .replace(Regex("\\binto\\b"), " to ")
            .replace(Regex("([a-z])2([a-z])"), "$1 to $2")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
        if (spaced.isEmpty()) return emptyList()
        return spaced.split(Regex("\\s+")).filter { it.isNotEmpty() }
    }

    private fun tokenizeText(raw: String): List<String> {
        val spaced = raw.lowercase()
            .replace("→", " to ")
            .replace("->", " to ")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
        if (spaced.isEmpty()) return emptyList()
        return spaced.split(Regex("\\s+")).filter { it.isNotEmpty() }
    }

    fun search(
        query: String,
        selectedCategory: ToolCategory = ToolCategory.ALL,
        catalog: List<FlippToolEntry> = FlippToolCatalog.allTools
    ): ToolSearchResponse {
        val trimmed = query.trim().lowercase()
        val categoryTools = if (selectedCategory == ToolCategory.ALL) {
            catalog
        } else {
            catalog.filter { it.category == selectedCategory }
        }

        if (trimmed.isEmpty()) {
            return ToolSearchResponse(
                results = categoryTools.map { ScoredToolMatch(tool = it, score = 1.0) }
            )
        }

        val index = if (catalog === FlippToolCatalog.allTools) indexedCatalog else buildIndex(catalog)
        val rawTokens = tokenizeQuery(trimmed)
        val compactQuery = trimmed.replace(Regex("[^a-z0-9]"), "")
        val substantiveTokens = rawTokens.filter { it !in fillerTokens && it !in connectorTokens }
            .ifEmpty { rawTokens.filter { it !in fillerTokens } }
            .ifEmpty { rawTokens }

        val allMatches = scoreIndexEntries(index, trimmed, compactQuery, rawTokens, substantiveTokens)
        val filteredMatches = if (selectedCategory == ToolCategory.ALL) {
            allMatches
        } else {
            allMatches.filter { it.tool.category == selectedCategory }
        }

        val crossCategoryRescue = if (selectedCategory != ToolCategory.ALL && filteredMatches.isEmpty()) {
            allMatches
        } else {
            emptyList()
        }

        val topMatch = (filteredMatches.firstOrNull() ?: crossCategoryRescue.firstOrNull())
        val suggestion = if (topMatch != null && topMatch.matchReason != null) {
            topMatch.tool.title
        } else {
            null
        }

        return ToolSearchResponse(
            results = filteredMatches,
            crossCategoryMatches = crossCategoryRescue,
            correctedQuerySuggestion = suggestion
        )
    }

    private fun scoreIndexEntries(
        index: List<IndexedTool>,
        trimmed: String,
        compactQuery: String,
        rawTokens: List<String>,
        substantiveTokens: List<String>
    ): List<ScoredToolMatch> {
        return index.mapNotNull { entry ->
            scoreTool(entry, trimmed, compactQuery, rawTokens, substantiveTokens)
        }.sortedWith(
            compareByDescending<ScoredToolMatch> { it.score }
                .thenBy { FlippToolCatalog.allTools.indexOf(it.tool) }
        )
    }

    private fun scoreTool(
        entry: IndexedTool,
        rawTrimmed: String,
        compactQuery: String,
        rawTokens: List<String>,
        substantiveTokens: List<String>
    ): ScoredToolMatch? {
        if (rawTokens.isEmpty()) return null

        val isShortSingleQuery = rawTokens.size == 1 && rawTokens[0].length <= 2
        val normalizedQuery = rawTokens.joinToString(" ")
        val coreNormalizedQuery = rawTokens.filter { it !in fillerTokens }.joinToString(" ")
        var score = 0.0
        var matchedSubstantiveCount = 0
        var reason: String? = null

        when {
            entry.normalizedTitle == normalizedQuery -> score += 140.0
            entry.normalizedTitle.startsWith(normalizedQuery) -> score += 95.0
            rawTrimmed.length >= 3 && entry.normalizedTitle.contains(normalizedQuery) -> score += 55.0
        }

        var phraseMatched = false
        for (phrase in entry.intentPhrases) {
            val normPhrase = tokenizeText(phrase).joinToString(" ")
            if (normalizedQuery == normPhrase || rawTrimmed == normPhrase || coreNormalizedQuery == normPhrase) {
                score += 110.0
                phraseMatched = true
                reason = "Matched \"$phrase\""
                break
            } else if (normPhrase.contains(normalizedQuery) && normalizedQuery.length >= 4) {
                score += 55.0
                phraseMatched = true
                reason = "Related to \"$phrase\""
                break
            } else if (
                (normalizedQuery.contains(normPhrase) || coreNormalizedQuery.contains(normPhrase)) &&
                normPhrase.length >= 5
            ) {
                score += 65.0
                phraseMatched = true
                reason = "Matched \"$phrase\""
                break
            }
        }

        if (compactQuery.length >= 2 && compactQuery in entry.acronyms) {
            score += 95.0
            matchedSubstantiveCount = substantiveTokens.size
            if (reason == null) reason = "Shortcut match"
        } else {
            for (token in substantiveTokens) {
                val (tokenScore, tokenReason) = scoreTokenAcrossLayers(
                    entry = entry,
                    token = token,
                    allowDescription = !isShortSingleQuery,
                    allowFuzzyOrPhonetic = !isShortSingleQuery && token.length >= 3
                )
                if (tokenScore > 0.0) {
                    matchedSubstantiveCount++
                    score += tokenScore
                    if (reason == null && tokenReason != null) {
                        reason = tokenReason
                    }
                }
            }
        }

        if (score <= 0.0) return null

        if (phraseMatched) {
            matchedSubstantiveCount = maxOf(matchedSubstantiveCount, substantiveTokens.size)
        }

        if (matchedSubstantiveCount == 0) return null

        if (substantiveTokens.size > 1 && matchedSubstantiveCount < substantiveTokens.size) {
            return null
        }

        if (rawTokens.size >= 2) {
            score += sequenceOrderBonus(rawTokens, entry.titleTokens) * 1.4
            score += sequenceOrderBonus(rawTokens, entry.badgeTokens) * 1.2
        }

        return ScoredToolMatch(tool = entry.tool, score = score, matchReason = reason)
    }

    private fun scoreTokenAcrossLayers(
        entry: IndexedTool,
        token: String,
        allowDescription: Boolean,
        allowFuzzyOrPhonetic: Boolean
    ): Pair<Double, String?> {
        var best = 0.0
        var bestReason: String? = null

        // Layer 1a: Title & Badge lexical matches
        for ((idx, titleToken) in entry.titleTokens.withIndex()) {
            val posBoost = if (idx == 0) 6.0 else 0.0
            val candidate = when {
                titleToken == token -> 48.0 + posBoost
                titleToken.startsWith(token) -> 32.0 + posBoost
                token.length >= 3 && titleToken.contains(token) -> 16.0
                else -> 0.0
            }
            if (candidate > best) {
                best = candidate
                bestReason = null
            }
        }

        for ((idx, badgeToken) in entry.badgeTokens.withIndex()) {
            val posBoost = if (idx == 0) 3.0 else 0.0
            val candidate = when {
                badgeToken == token -> 30.0 + posBoost
                badgeToken.startsWith(token) -> 18.0 + posBoost
                else -> 0.0
            }
            if (candidate > best) {
                best = candidate
                bestReason = null
            }
        }

        // Layer 2a: Intent / synonym keyword matching
        for (kw in entry.intentKeywords) {
            val candidate = when {
                kw == token -> 38.0
                token.length >= 3 && kw.startsWith(token) -> 24.0
                else -> 0.0
            }
            if (candidate > best) {
                best = candidate
                bestReason = "Related to \"$kw\""
            }
        }

        // Layer 1b: Description lexical match
        if (allowDescription) {
            for (descToken in entry.descriptionTokens) {
                val candidate = when {
                    descToken == token -> 12.0
                    descToken.startsWith(token) -> 7.0
                    token.length >= 4 && descToken.contains(token) -> 3.0
                    else -> 0.0
                }
                if (candidate > best) {
                    best = candidate
                    bestReason = null
                }
            }
        }

        // Layer 3: Bounded Damerau-Levenshtein typo tolerance (ranked ahead of phonetic-only!)
        if (allowFuzzyOrPhonetic && best < 24.0 && token != "pdf") {
            val maxEdits = if (token.length <= 5) 1 else 2

            for (target in entry.fuzzyTitleTargets) {
                val candidate = scoreFuzzyCandidate(token, target, maxEdits, baseScore = 30.0, editPenalty = 11.0)
                if (candidate > best) {
                    best = candidate
                    bestReason = "Did you mean \"$target\"?"
                }
            }

            for (target in entry.fuzzyKeywordTargets) {
                val candidate = scoreFuzzyCandidate(token, target, maxEdits, baseScore = 24.0, editPenalty = 9.0)
                if (candidate > best) {
                    best = candidate
                    bestReason = "Did you mean \"$target\"?"
                }
            }
        }

        // Layer 2b: Double Metaphone phonetic fallback (only if lexical & fuzzy didn't produce a strong match)
        if (allowFuzzyOrPhonetic && best < 16.0 && token != "pdf") {
            val (qPrimary, qSecondary) = DoubleMetaphone.encode(token)
            if (qPrimary.length >= 3) {
                for ((targetToken, codes) in entry.phoneticTitleTargets) {
                    if (abs(token.length - targetToken.length) > 2) continue
                    val score = phoneticMatchScore(qPrimary, qSecondary, codes.first, codes.second, primaryWeight = 18.0, altWeight = 14.0)
                    if (score > best) {
                        best = score
                        bestReason = "Sounds like \"$targetToken\""
                    }
                }
                for ((targetToken, codes) in entry.phoneticKeywordTargets) {
                    if (abs(token.length - targetToken.length) > 2) continue
                    val score = phoneticMatchScore(qPrimary, qSecondary, codes.first, codes.second, primaryWeight = 14.0, altWeight = 10.0)
                    if (score > best) {
                        best = score
                        bestReason = "Sounds like \"$targetToken\""
                    }
                }
            }
        }

        return best to bestReason
    }

    private fun phoneticMatchScore(
        qPrimary: String,
        qSecondary: String,
        tPrimary: String,
        tSecondary: String,
        primaryWeight: Double,
        altWeight: Double
    ): Double {
        if (qPrimary == tPrimary) return primaryWeight
        val altMatch = (qPrimary.isNotEmpty() && qPrimary == tSecondary) ||
            (qSecondary.isNotEmpty() && (qSecondary == tPrimary || qSecondary == tSecondary))
        return if (altMatch) altWeight else 0.0
    }

    private fun scoreFuzzyCandidate(
        queryToken: String,
        targetToken: String,
        maxEdits: Int,
        baseScore: Double,
        editPenalty: Double
    ): Double {
        if (abs(queryToken.length - targetToken.length) > maxEdits) return 0.0
        val dist = damerauLevenshtein(queryToken, targetToken, maxEdits)
        if (dist > maxEdits) return 0.0
        val maxLen = maxOf(queryToken.length, targetToken.length).toDouble()
        val similarity = 1.0 - (dist / maxLen)
        // Guard against noisy 2-edit hits on medium tokens
        if (dist >= 2 && similarity < 0.65) return 0.0
        if (dist >= 2 && queryToken.first() != targetToken.first() && similarity < 0.72) return 0.0
        return (baseScore - ((dist - 1) * editPenalty)).coerceAtLeast(8.0)
    }

    /**
     * Optimal String Alignment (restricted Damerau-Levenshtein) with early-exit row pruning.
     * Adjacent character transpositions ("mereg"->"merge", "slpit"->"split") cost 1 edit.
     */
    internal fun damerauLevenshtein(a: String, b: String, limit: Int = Int.MAX_VALUE): Int {
        val m = a.length
        val n = b.length
        if (abs(m - n) > limit) return limit + 1
        if (m == 0) return n
        if (n == 0) return m

        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in 0..m) dp[i][0] = i
        for (j in 0..n) dp[0][j] = j

        for (i in 1..m) {
            var rowMin = Int.MAX_VALUE
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var best = minOf(
                    dp[i - 1][j] + 1,      // deletion
                    dp[i][j - 1] + 1,      // insertion
                    dp[i - 1][j - 1] + cost // substitution
                )
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    best = minOf(best, dp[i - 2][j - 2] + 1) // adjacent transposition
                }
                dp[i][j] = best
                if (best < rowMin) rowMin = best
            }
            if (rowMin > limit) return limit + 1
        }
        return dp[m][n]
    }

    private fun sequenceOrderBonus(queryTokens: List<String>, targetTokens: List<String>): Double {
        var searchStart = 0
        var inOrderHits = 0
        for (qt in queryTokens) {
            var foundIdx = -1
            for (i in searchStart until targetTokens.size) {
                val tt = targetTokens[i]
                if (tt == qt || tt.startsWith(qt)) {
                    foundIdx = i
                    break
                }
            }
            if (foundIdx >= 0) {
                inOrderHits++
                searchStart = foundIdx + 1
            }
        }
        return if (inOrderHits >= 2) inOrderHits * 10.0 else 0.0
    }
}

/**
 * Lightweight, 100% offline phonetic encoder tailored for English/Latin tool queries.
 */
internal object DoubleMetaphone {
    fun encode(input: String): Pair<String, String> {
        val word = input.uppercase().filter { it in 'A'..'Z' }
        if (word.isEmpty()) return "" to ""

        val primary = StringBuilder(6)
        val secondary = StringBuilder(6)
        var i = 0
        val len = word.length

        fun charAt(idx: Int): Char = if (idx in 0 until len) word[idx] else '\u0000'
        fun isVowel(c: Char): Boolean = c == 'A' || c == 'E' || c == 'I' || c == 'O' || c == 'U' || c == 'Y'
        fun appendBoth(p: String, s: String = p) {
            primary.append(p)
            secondary.append(s)
        }

        if (word.startsWith("KN") || word.startsWith("GN") || word.startsWith("PN") || word.startsWith("WR")) {
            i = 1
        } else if (word.startsWith("X")) {
            appendBoth("S")
            i = 1
        }

        while (i < len && primary.length < 6) {
            val ch = word[i]
            val prev = charAt(i - 1)
            val next = charAt(i + 1)
            when (ch) {
                'A', 'E', 'I', 'O', 'U', 'Y' -> {
                    if (i == 0) appendBoth("A")
                    i++
                }
                'B' -> {
                    appendBoth("P")
                    i += if (next == 'B') 2 else 1
                }
                'C' -> {
                    when {
                        next == 'H' -> {
                            appendBoth("X", "K")
                            i += 2
                        }
                        next == 'I' || next == 'E' || next == 'Y' -> {
                            appendBoth("S")
                            i++
                        }
                        next == 'K' || next == 'Q' -> {
                            appendBoth("K")
                            i += 2
                        }
                        else -> {
                            appendBoth("K")
                            i += if (next == 'C') 2 else 1
                        }
                    }
                }
                'D' -> {
                    if (next == 'G' && (charAt(i + 2) == 'E' || charAt(i + 2) == 'I' || charAt(i + 2) == 'Y')) {
                        appendBoth("J")
                        i += 2
                    } else {
                        appendBoth("T")
                        i += if (next == 'D') 2 else 1
                    }
                }
                'F' -> {
                    appendBoth("F")
                    i += if (next == 'F') 2 else 1
                }
                'G' -> {
                    when {
                        next == 'H' -> {
                            if (i > 0 && !isVowel(prev)) {
                                i += 2
                            } else {
                                appendBoth("K")
                                i += 2
                            }
                        }
                        next == 'N' -> {
                            if (i == 0) appendBoth("N") else appendBoth("KN", "N")
                            i += 2
                        }
                        next == 'E' || next == 'I' || next == 'Y' -> {
                            appendBoth("J", "K")
                            i++
                        }
                        else -> {
                            appendBoth("K")
                            i += if (next == 'G') 2 else 1
                        }
                    }
                }
                'H' -> {
                    if ((i == 0 || isVowel(prev)) && isVowel(next)) {
                        appendBoth("H")
                        i += 2
                    } else {
                        i++
                    }
                }
                'J' -> {
                    appendBoth("J")
                    i += if (next == 'J') 2 else 1
                }
                'K' -> {
                    appendBoth("K")
                    i += if (next == 'K') 2 else 1
                }
                'L' -> {
                    appendBoth("L")
                    i += if (next == 'L') 2 else 1
                }
                'M' -> {
                    appendBoth("M")
                    i += if (next == 'M') 2 else 1
                }
                'N' -> {
                    appendBoth("N")
                    i += if (next == 'N') 2 else 1
                }
                'P' -> {
                    if (next == 'H') {
                        appendBoth("F")
                        i += 2
                    } else {
                        appendBoth("P")
                        i += if (next == 'P' || next == 'B') 2 else 1
                    }
                }
                'Q' -> {
                    appendBoth("K")
                    i += if (next == 'Q') 2 else 1
                }
                'R' -> {
                    appendBoth("R")
                    i += if (next == 'R') 2 else 1
                }
                'S' -> {
                    when {
                        next == 'H' -> {
                            appendBoth("X")
                            i += 2
                        }
                        next == 'C' && (charAt(i + 2) == 'I' || charAt(i + 2) == 'E' || charAt(i + 2) == 'Y') -> {
                            appendBoth("S")
                            i += 2
                        }
                        else -> {
                            appendBoth("S")
                            i += if (next == 'S' || next == 'Z') 2 else 1
                        }
                    }
                }
                'T' -> {
                    if (next == 'H') {
                        appendBoth("0", "T")
                        i += 2
                    } else {
                        appendBoth("T")
                        i += if (next == 'T' || next == 'D') 2 else 1
                    }
                }
                'V' -> {
                    appendBoth("F")
                    i += if (next == 'V') 2 else 1
                }
                'W' -> {
                    if (isVowel(next)) appendBoth("A")
                    i++
                }
                'X' -> {
                    appendBoth("KS")
                    i += if (next == 'X') 2 else 1
                }
                'Z' -> {
                    appendBoth("S")
                    i += if (next == 'Z') 2 else 1
                }
                else -> i++
            }
        }
        return primary.toString().take(6) to secondary.toString().take(6)
    }
}
