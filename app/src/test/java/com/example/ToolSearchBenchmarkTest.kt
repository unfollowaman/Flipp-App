package com.example

import com.example.screens.FlippToolCatalog
import com.example.screens.ToolCategory
import com.example.search.ToolSearchEngine
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class ToolSearchBenchmarkTest {

    enum class Bucket(val label: String) {
        EXACT_PREFIX("Exact & Prefix"),
        SYNONYMS_INTENT("Synonyms & Wrong Name"),
        TYPOS_TRANSPOSITIONS("Typos & Transpositions"),
        PHONETIC_SPELLING("Phonetic & Spelling"),
        FORMAT_ORDER_QUIRKS("Format & Order Quirks"),
        SHORT_PREFIX("Short Queries (1-2 chars)")
    }

    data class PositiveCase(
        val query: String,
        val bucket: Bucket,
        val expectedPrimaryKey: String,
        val acceptableTop3Keys: Set<String> = setOf(expectedPrimaryKey),
        val maxResults: Int = 17
    )

    data class NegativeCase(
        val query: String,
        val description: String
    )

    private val positiveCases = listOf(
        // 1. Exact & Prefix (10)
        PositiveCase("compress", Bucket.EXACT_PREFIX, "compress_pdf"),
        PositiveCase("merge", Bucket.EXACT_PREFIX, "merge_pdf"),
        PositiveCase("split", Bucket.EXACT_PREFIX, "split_pdf"),
        PositiveCase("unlock", Bucket.EXACT_PREFIX, "unlock_pdf"),
        PositiveCase("sign", Bucket.EXACT_PREFIX, "sign_pdf"),
        PositiveCase("watermark", Bucket.EXACT_PREFIX, "add_watermark"),
        PositiveCase("scan", Bucket.EXACT_PREFIX, "pdf_scanner"),
        PositiveCase("rearrange", Bucket.EXACT_PREFIX, "rearrange_pdf"),
        PositiveCase("delete", Bucket.EXACT_PREFIX, "delete_pdf"),
        PositiveCase("edit", Bucket.EXACT_PREFIX, "edit_pdf"),

        // 2. Synonyms, Intent & Wrong Tool Name (22)
        PositiveCase("shrink pdf", Bucket.SYNONYMS_INTENT, "compress_pdf"),
        PositiveCase("reduce file size", Bucket.SYNONYMS_INTENT, "compress_pdf"),
        PositiveCase("make smaller", Bucket.SYNONYMS_INTENT, "compress_pdf"),
        PositiveCase("join pdfs", Bucket.SYNONYMS_INTENT, "merge_pdf"),
        PositiveCase("combine files", Bucket.SYNONYMS_INTENT, "merge_pdf"),
        PositiveCase("separate pages", Bucket.SYNONYMS_INTENT, "split_pdf"),
        PositiveCase("cut pdf", Bucket.SYNONYMS_INTENT, "split_pdf"),
        PositiveCase("password lock", Bucket.SYNONYMS_INTENT, "protect_pdf"),
        PositiveCase("encrypt pdf", Bucket.SYNONYMS_INTENT, "protect_pdf"),
        PositiveCase("remove password", Bucket.SYNONYMS_INTENT, "unlock_pdf"),
        PositiveCase("decrypt pdf", Bucket.SYNONYMS_INTENT, "unlock_pdf"),
        PositiveCase("docx", Bucket.SYNONYMS_INTENT, "pdf_word"),
        PositiveCase("txt", Bucket.SYNONYMS_INTENT, "pdf_text", setOf("pdf_text", "text_pdf")),
        PositiveCase("jpeg", Bucket.SYNONYMS_INTENT, "pdf_png", setOf("pdf_png", "image_pdf")),
        PositiveCase("photo to pdf", Bucket.SYNONYMS_INTENT, "image_pdf"),
        PositiveCase("copy text", Bucket.SYNONYMS_INTENT, "pdf_text"),
        PositiveCase("page numbers", Bucket.SYNONYMS_INTENT, "add_page_num"),
        PositiveCase("reorder pages", Bucket.SYNONYMS_INTENT, "rearrange_pdf"),
        PositiveCase("remove pages", Bucket.SYNONYMS_INTENT, "delete_pdf"),
        PositiveCase("annotate pdf", Bucket.SYNONYMS_INTENT, "edit_pdf", setOf("edit_pdf", "pdf_scanner")),
        PositiveCase("signature", Bucket.SYNONYMS_INTENT, "sign_pdf"),
        PositiveCase("stamp", Bucket.SYNONYMS_INTENT, "add_watermark", setOf("add_watermark", "add_page_num")),

        // 3. Typos & Transpositions (12)
        PositiveCase("mereg", Bucket.TYPOS_TRANSPOSITIONS, "merge_pdf"),
        PositiveCase("slpit", Bucket.TYPOS_TRANSPOSITIONS, "split_pdf"),
        PositiveCase("cmopress", Bucket.TYPOS_TRANSPOSITIONS, "compress_pdf"),
        PositiveCase("protcet", Bucket.TYPOS_TRANSPOSITIONS, "protect_pdf"),
        PositiveCase("watrmrk", Bucket.TYPOS_TRANSPOSITIONS, "add_watermark"),
        PositiveCase("rearannge", Bucket.TYPOS_TRANSPOSITIONS, "rearrange_pdf"),
        PositiveCase("unlcok", Bucket.TYPOS_TRANSPOSITIONS, "unlock_pdf"),
        PositiveCase("dlete", Bucket.TYPOS_TRANSPOSITIONS, "delete_pdf"),
        PositiveCase("imags to pdf", Bucket.TYPOS_TRANSPOSITIONS, "image_pdf"),
        PositiveCase("scannr", Bucket.TYPOS_TRANSPOSITIONS, "pdf_scanner"),
        PositiveCase("editr", Bucket.TYPOS_TRANSPOSITIONS, "edit_pdf"),
        PositiveCase("numbrs", Bucket.TYPOS_TRANSPOSITIONS, "add_page_num"),

        // 4. Phonetic & Spelling Mistakes (8)
        PositiveCase("kompress", Bucket.PHONETIC_SPELLING, "compress_pdf"),
        PositiveCase("wartermark", Bucket.PHONETIC_SPELLING, "add_watermark"),
        PositiveCase("skaner", Bucket.PHONETIC_SPELLING, "pdf_scanner"),
        PositiveCase("sgin", Bucket.PHONETIC_SPELLING, "sign_pdf"),
        PositiveCase("enkrypt", Bucket.PHONETIC_SPELLING, "protect_pdf"),
        PositiveCase("reorenge", Bucket.PHONETIC_SPELLING, "rearrange_pdf"),
        PositiveCase("dekrypt", Bucket.PHONETIC_SPELLING, "unlock_pdf"),
        PositiveCase("merj", Bucket.PHONETIC_SPELLING, "merge_pdf"),

        // 5. Formatting, Token Order & Punctuation Quirks (8)
        PositiveCase("pdf2word", Bucket.FORMAT_ORDER_QUIRKS, "pdf_word"),
        PositiveCase("img2pdf", Bucket.FORMAT_ORDER_QUIRKS, "image_pdf"),
        PositiveCase("pdf-to-png", Bucket.FORMAT_ORDER_QUIRKS, "pdf_png"),
        PositiveCase("word pdf", Bucket.FORMAT_ORDER_QUIRKS, "pdf_word"),
        PositiveCase("p2i", Bucket.FORMAT_ORDER_QUIRKS, "pdf_png"),
        PositiveCase("txt pdf", Bucket.FORMAT_ORDER_QUIRKS, "text_pdf", setOf("text_pdf", "pdf_text")),
        PositiveCase("pdf lock", Bucket.FORMAT_ORDER_QUIRKS, "protect_pdf"),
        PositiveCase("pages delete", Bucket.FORMAT_ORDER_QUIRKS, "delete_pdf"),

        // 6. Short Queries (1-2 chars) - precision guard (5)
        PositiveCase("s", Bucket.SHORT_PREFIX, "split_pdf", setOf("split_pdf", "sign_pdf", "pdf_scanner"), maxResults = 8),
        PositiveCase("ed", Bucket.SHORT_PREFIX, "edit_pdf", setOf("edit_pdf"), maxResults = 5),
        PositiveCase("un", Bucket.SHORT_PREFIX, "unlock_pdf", setOf("unlock_pdf"), maxResults = 5),
        PositiveCase("co", Bucket.SHORT_PREFIX, "compress_pdf", setOf("compress_pdf"), maxResults = 6),
        PositiveCase("me", Bucket.SHORT_PREFIX, "merge_pdf", setOf("merge_pdf"), maxResults = 6),

        // 7. Extra Multi-Word & Natural User Queries (10)
        PositiveCase("make pdf smaller", Bucket.SYNONYMS_INTENT, "compress_pdf"),
        PositiveCase("turn photos into pdf", Bucket.SYNONYMS_INTENT, "image_pdf"),
        PositiveCase("extract images from pdf", Bucket.SYNONYMS_INTENT, "pdf_png"),
        PositiveCase("put page numbers", Bucket.SYNONYMS_INTENT, "add_page_num"),
        PositiveCase("take out pages", Bucket.SYNONYMS_INTENT, "delete_pdf"),
        PositiveCase("passwrd protect", Bucket.TYPOS_TRANSPOSITIONS, "protect_pdf"),
        PositiveCase("remoev password", Bucket.TYPOS_TRANSPOSITIONS, "unlock_pdf"),
        PositiveCase("cmbine pdf", Bucket.TYPOS_TRANSPOSITIONS, "merge_pdf"),
        PositiveCase("signatur", Bucket.PHONETIC_SPELLING, "sign_pdf"),
        PositiveCase("compres", Bucket.TYPOS_TRANSPOSITIONS, "compress_pdf")
    )

    private val negativeCases = listOf(
        NegativeCase("mp3 converter", "Unsupported audio conversion"),
        NegativeCase("video editor", "Unsupported video editing"),
        NegativeCase("calculator", "Completely unrelated tool"),
        NegativeCase("spreadsheet", "Unsupported spreadsheet editor"),
        NegativeCase("asdfghjkl", "Random keyboard mash"),
        NegativeCase("excel sheet", "Unsupported spreadsheet format"),
        NegativeCase("audio trim", "Unsupported audio tool"),
        NegativeCase("qr code", "Unsupported QR tool"),
        NegativeCase("123456", "Numeric gibberish")
    )

    @Test
    fun benchmarkSearchAccuracyAndPrintReport() {
        var top1Hits = 0
        var top3Hits = 0
        var mrrSum = 0.0
        var shortFocusedPasses = 0

        val bucketCounts = mutableMapOf<Bucket, Int>()
        val bucketTop1 = mutableMapOf<Bucket, Int>()
        val bucketTop3 = mutableMapOf<Bucket, Int>()
        val failures = mutableListOf<String>()

        for (case in positiveCases) {
            val response = ToolSearchEngine.search(case.query, ToolCategory.ALL, FlippToolCatalog.allTools)
            val resultKeys = response.tools.map { it.screenKey }

            val top1Ok = resultKeys.firstOrNull() == case.expectedPrimaryKey ||
                (case.bucket == Bucket.SHORT_PREFIX && resultKeys.firstOrNull() in case.acceptableTop3Keys)
            val rankIndex = resultKeys.indexOfFirst { it in case.acceptableTop3Keys }
            val top3Ok = rankIndex in 0..2
            val exactRankIndex = resultKeys.indexOf(case.expectedPrimaryKey)
            val effectiveRank = when {
                exactRankIndex >= 0 -> exactRankIndex + 1
                rankIndex >= 0 -> rankIndex + 1
                else -> 0
            }

            bucketCounts[case.bucket] = (bucketCounts[case.bucket] ?: 0) + 1
            if (top1Ok) {
                top1Hits++
                bucketTop1[case.bucket] = (bucketTop1[case.bucket] ?: 0) + 1
            }
            if (top3Ok) {
                top3Hits++
                bucketTop3[case.bucket] = (bucketTop3[case.bucket] ?: 0) + 1
            }
            if (effectiveRank > 0) {
                mrrSum += 1.0 / effectiveRank
            }
            if (case.bucket == Bucket.SHORT_PREFIX && resultKeys.size <= case.maxResults && top3Ok) {
                shortFocusedPasses++
            }
            if (!top1Ok || !top3Ok) {
                failures.add("[${case.bucket.label}] '${case.query}' -> expected=${case.expectedPrimaryKey}, got=${resultKeys.take(3)}")
            }
        }

        var negativePasses = 0
        for (neg in negativeCases) {
            val response = ToolSearchEngine.search(neg.query, ToolCategory.ALL, FlippToolCatalog.allTools)
            if (response.tools.isEmpty()) {
                negativePasses++
            } else {
                failures.add("[Negative] '${neg.query}' -> expected [], got=${response.tools.map { it.screenKey }}")
            }
        }

        // Cross-category check: query "lock pdf" when Convert tab is selected
        val crossCatResponse = ToolSearchEngine.search("lock pdf", ToolCategory.CONVERT, FlippToolCatalog.allTools)
        val crossCatRescued = crossCatResponse.crossCategoryMatches.any { it.tool.screenKey == "protect_pdf" }

        val totalPos = positiveCases.size.toDouble()
        val top1Pct = (top1Hits / totalPos) * 100.0
        val top3Pct = (top3Hits / totalPos) * 100.0
        val mrr = mrrSum / totalPos
        val negPct = (negativePasses / negativeCases.size.toDouble()) * 100.0
        val compositeScore = (0.40 * top1Pct) + (0.30 * top3Pct) + (0.20 * mrr * 100.0) + (0.10 * negPct)

        val report = buildString {
            appendLine("=== FLIPP SEARCH BENCHMARK REPORT ===")
            appendLine(String.format(Locale.US, "Queries: %d positive, %d negative", positiveCases.size, negativeCases.size))
            appendLine(String.format(Locale.US, "Top-1 Accuracy : %d/%d (%.1f%%)", top1Hits, positiveCases.size, top1Pct))
            appendLine(String.format(Locale.US, "Top-3 Recall   : %d/%d (%.1f%%)", top3Hits, positiveCases.size, top3Pct))
            appendLine(String.format(Locale.US, "MRR            : %.3f", mrr))
            appendLine(String.format(Locale.US, "Negative Clean : %d/%d (%.1f%%)", negativePasses, negativeCases.size, negPct))
            appendLine(String.format(Locale.US, "CrossCat Rescue: %s", if (crossCatRescued) "YES" else "NO"))
            appendLine(String.format(Locale.US, "COMPOSITE SCORE: %.2f / 100.00", compositeScore))
            appendLine("--- Breakdown by Bucket ---")
            for (b in Bucket.entries) {
                val c = bucketCounts[b] ?: 0
                val t1 = bucketTop1[b] ?: 0
                val t3 = bucketTop3[b] ?: 0
                appendLine(String.format(Locale.US, "  %-24s Top1=%2d/%-2d  Top3=%2d/%-2d", b.label, t1, c, t3, c))
            }
            if (failures.isNotEmpty()) {
                appendLine("--- Misses / Non-Top1 (${failures.size}) ---")
                failures.forEach { appendLine("  $it") }
            }
        }
        println(report)

        assertTrue("Expected positive benchmark size >= 70", positiveCases.size >= 70)
        assertTrue("Expected Top-1 accuracy >= 95%, got $top1Pct%", top1Pct >= 95.0)
        assertTrue("Expected Top-3 recall >= 98%, got $top3Pct%", top3Pct >= 98.0)
        assertTrue("Expected MRR >= 0.96, got $mrr", mrr >= 0.96)
        assertTrue("Expected 100% negative cleanliness, got $negPct%", negPct == 100.0)
        assertTrue("Expected cross-category rescue to find protect_pdf", crossCatRescued)
    }
}
