package com.example.pdfengine.word

import kotlin.math.abs

/**
 * Reconstructs semantic document hierarchy (headings, paragraphs, lists, alignments, ruled and
 * borderless tables, multi-column reading order, and embedded images) from raw positioned page
 * primitives extracted by [PdfPageLayoutExtractor].
 */
internal object PdfStructuralAnalyzer {

    private data class VisualLine(
        val spans: MutableList<ExtractedSpan>,
        var leftPt: Float,
        var rightPt: Float,
        var topPt: Float,
        var bottomPt: Float,
        var baselinePt: Float
    ) {
        val text: String
            get() = buildLineText(spans)

        val avgFontSizePt: Float
            get() = spans.maxOfOrNull { it.fontSizePt } ?: 11f

        val dominantBold: Boolean
            get() {
                val totalChars = spans.sumOf { it.text.length }.coerceAtLeast(1)
                val boldChars = spans.filter { it.isBold }.sumOf { it.text.length }
                return boldChars * 2 >= totalChars
            }

        val heightPt: Float get() = (bottomPt - topPt).coerceAtLeast(8f)
    }

    fun analyzePage(extraction: PageLayoutExtraction): AnalyzedPageContent {
        val displayW = extraction.displayWidthPt.coerceAtLeast(1f)
        val displayH = extraction.displayHeightPt.coerceAtLeast(1f)
        val allSpans = extraction.spans.filter { it.text.any { ch -> !ch.isWhitespace() } }

        val elements = mutableListOf<DocElement>()
        val consumedSpans = HashSet<Int>(allSpans.size)
        var tablesDetected = 0
        var headingsDetected = 0

        // 1. Detect ruled tables using horizontal & vertical line grids
        val ruledTables = detectRuledTables(allSpans, extraction.segments, consumedSpans)
        for (table in ruledTables) {
            elements += table
            tablesDetected++
        }

        // 2. Group remaining spans into visual lines
        val remainingSpans = allSpans.mapIndexedNotNull { idx, span ->
            if (idx in consumedSpans) null else idx to span
        }
        val lines = groupSpansIntoVisualLines(remainingSpans)

        // 3. Detect borderless multi-column tabular clusters from consecutive multi-cell lines
        val consumedLineIndices = HashSet<Int>()
        val borderlessTables = detectBorderlessTables(lines, displayW, consumedLineIndices)
        for (table in borderlessTables) {
            elements += table
            tablesDetected++
        }

        val rawProseLines = lines.filterIndexed { idx, _ -> idx !in consumedLineIndices }
        val proseLines = splitWideColumnChunks(rawProseLines)
        val bodyFontSizePt = estimateBodyFontSizePt(proseLines)

        // 4. Filter out redundant background-only images on pure digital pages if needed, keep real images
        val keptImages = extraction.images.filter { img ->
            val coverage = img.normalizedAreaFraction / (displayW * displayH).coerceAtLeast(1f)
            // Keep scanned page visuals or real embedded figures; ignore near-empty hairline slivers
            !(coverage > 0.96f && !extraction.isScannedPage && proseLines.isNotEmpty() && img.mediaRef.pixelWidth <= 64)
        }

        // 5. Partition prose lines into column-aware reading regions
        val gutterResult = detectMultiColumnGutter(proseLines, displayW)
        val isMultiColumn = gutterResult != null

        if (gutterResult == null) {
            val proseLeft = estimateContentLeft(proseLines, displayW)
            val proseRight = maxOf(estimateContentRight(proseLines, displayW), displayW - proseLeft)
            val proseElements = buildProseElements(
                lines = proseLines,
                contentLeft = proseLeft,
                contentRight = proseRight,
                bodyFontSizePt = bodyFontSizePt
            )
            headingsDetected += proseElements.count { it is DocElement.Heading }
            elements += proseElements
        } else {
            val (gutterX, topBreakY, bottomBreakY) = gutterResult
            val topFull = proseLines.filter { it.bottomPt <= topBreakY }
            val bottomFull = proseLines.filter { it.topPt >= bottomBreakY }
            val middle = proseLines.filter { it.bottomPt > topBreakY && it.topPt < bottomBreakY }
            val leftCol = middle.filter { (it.leftPt + it.rightPt) * 0.5f < gutterX }
            val rightCol = middle.filter { (it.leftPt + it.rightPt) * 0.5f >= gutterX }

            val sections = listOf(
                Triple(topFull, 0f, displayW),
                Triple(leftCol, 0f, gutterX - 4f),
                Triple(rightCol, gutterX + 4f, displayW),
                Triple(bottomFull, 0f, displayW)
            )
            for ((sectionLines, boundL, boundR) in sections) {
                if (sectionLines.isEmpty()) continue
                val secLeft = estimateContentLeft(sectionLines, displayW).coerceAtLeast(boundL)
                val secRight = estimateContentRight(sectionLines, displayW).coerceAtMost(boundR)
                val built = buildProseElements(sectionLines, secLeft, secRight, bodyFontSizePt)
                headingsDetected += built.count { it is DocElement.Heading }
                elements += built
            }
        }

        // 6. Insert images in reading order
        for (img in keptImages) {
            elements += DocElement.Image(img)
        }

        // 7. Sort top-level elements while preserving column order when multi-column is active
        val orderedElements = if (!isMultiColumn) {
            elements.sortedWith(compareBy<DocElement> { it.topPt }.thenBy { it.leftPt })
        } else {
            elements
        }

        // 8. If page was scanned and OCR wasn't available, append a clean italic fallback notice
        val finalElements = orderedElements.toMutableList()
        if (extraction.isScannedPage && !extraction.ocrApplied && extraction.ocrMissingWarning != null) {
            finalElements += DocElement.Paragraph(
                runs = listOf(
                    DocRun(
                        text = "[Note: ${extraction.ocrMissingWarning}]",
                        isItalic = true,
                        fontSizePt = 9.5f,
                        colorRgb = 0x555555
                    )
                ),
                alignment = DocAlignment.LEFT,
                isItalicNote = true,
                topPt = displayH - 20f,
                leftPt = 36f,
                bottomPt = displayH - 8f
            )
        }

        return AnalyzedPageContent(
            pageNumber = extraction.pageNumber,
            displayWidthPt = displayW,
            displayHeightPt = displayH,
            elements = finalElements,
            tablesDetected = tablesDetected,
            headingsDetected = headingsDetected,
            isMultiColumn = isMultiColumn
        )
    }

    private fun detectRuledTables(
        allSpans: List<ExtractedSpan>,
        segments: List<ExtractedSegment>,
        consumedSpans: MutableSet<Int>
    ): List<DocElement.Table> {
        val hSegs = segments.filter { it.isHorizontal }
        val vSegs = segments.filter { it.isVertical }
        if (hSegs.size < 3 || vSegs.size < 3) return emptyList()

        // Cluster horizontal Y lines and vertical X lines
        val yLines = clusterAxisValues(hSegs.map { (it.y1 + it.y2) * 0.5f }, tolerance = 4f)
        val xLines = clusterAxisValues(vSegs.map { (it.x1 + it.x2) * 0.5f }, tolerance = 4f)
        if (yLines.size < 3 || xLines.size < 3) return emptyList()

        // Find spans that lie inside the bounding rectangle of the ruled grid
        val minX = xLines.first()
        val maxX = xLines.last()
        val minY = yLines.first()
        val maxY = yLines.last()
        if (maxX - minX < 40f || maxY - minY < 24f) return emptyList()

        val rowCount = yLines.size - 1
        val colCount = xLines.size - 1
        if (rowCount > 80 || colCount > 24) return emptyList()

        val gridSpans = Array(rowCount) { Array(colCount) { mutableListOf<ExtractedSpan>() } }
        val candidateSpanIndices = mutableListOf<Int>()

        for ((idx, span) in allSpans.withIndex()) {
            if (idx in consumedSpans) continue
            val cx = span.centerX
            val cy = (span.topPt + span.bottomPt) * 0.5f
            if (cx in (minX - 2f)..(maxX + 2f) && cy in (minY - 2f)..(maxY + 2f)) {
                val r = (0 until rowCount).firstOrNull { row ->
                    cy >= yLines[row] - 3f && cy <= yLines[row + 1] + 3f
                }
                val c = (0 until colCount).firstOrNull { col ->
                    cx >= xLines[col] - 3f && cx <= xLines[col + 1] + 3f
                }
                if (r != null && c != null) {
                    gridSpans[r][c] += span
                    candidateSpanIndices += idx
                }
            }
        }

        // Verify at least 2 rows and 2 columns have actual content so decorative boxes don't trigger tables
        val populatedCells = gridSpans.sumOf { row -> row.count { it.isNotEmpty() } }
        if (populatedCells < 3 || candidateSpanIndices.size < 2) return emptyList()

        consumedSpans.addAll(candidateSpanIndices)
        val colWidths = (0 until colCount).map { col -> (xLines[col + 1] - xLines[col]).coerceAtLeast(18f) }
        val tableRows = (0 until rowCount).map { r ->
            (0 until colCount).map { c ->
                val cellSpans = gridSpans[r][c]
                val cellLines = groupRawSpansIntoLines(cellSpans)
                val paragraphs = cellLines.map { line -> spansToRuns(line.spans) }
                TableCell(
                    paragraphs = if (paragraphs.isEmpty()) listOf(listOf(DocRun(""))) else paragraphs,
                    alignment = DocAlignment.LEFT,
                    isHeaderLike = r == 0 && cellLines.any { it.dominantBold }
                )
            }
        }
        return listOf(
            DocElement.Table(
                columnWidthsPt = colWidths,
                rows = tableRows,
                hasVisibleBorders = true,
                topPt = minY,
                leftPt = minX,
                bottomPt = maxY
            )
        )
    }

    private fun detectBorderlessTables(
        lines: List<VisualLine>,
        displayW: Float,
        consumedLineIndices: MutableSet<Int>
    ): List<DocElement.Table> {
        if (lines.size < 3) return emptyList()
        // Split each line into visual cell chunks separated by large horizontal gaps (>= 2.0x fontSize)
        data class LineChunk(val spans: List<ExtractedSpan>, val left: Float, val right: Float)

        val lineChunks = lines.map { line ->
            val sorted = line.spans.sortedBy { it.leftPt }
            val chunks = mutableListOf<LineChunk>()
            var cur = mutableListOf<ExtractedSpan>()
            for (sp in sorted) {
                if (cur.isNotEmpty()) {
                    val gap = sp.leftPt - cur.last().rightPt
                    val threshold = maxOf(cur.last().fontSizePt * 2.0f, 16f)
                    if (gap >= threshold) {
                        chunks += LineChunk(cur.toList(), cur.first().leftPt, cur.last().rightPt)
                        cur = mutableListOf()
                    }
                }
                cur += sp
            }
            if (cur.isNotEmpty()) {
                chunks += LineChunk(cur.toList(), cur.first().leftPt, cur.last().rightPt)
            }
            chunks
        }

        val tables = mutableListOf<DocElement.Table>()
        var i = 0
        while (i < lines.size) {
            if (lineChunks[i].size < 2) {
                i++
                continue
            }
            var j = i + 1
            while (j < lines.size &&
                lineChunks[j].size >= 2 &&
                (lines[j].topPt - lines[j - 1].bottomPt) <= lines[j].heightPt * 2.6f
            ) {
                j++
            }
            val runLen = j - i
            if (runLen >= 3) {
                // Cluster chunk left coordinates to verify true column alignment
                val allStarts = (i until j).flatMap { row -> lineChunks[row].map { it.left } }
                val colClusters = clusterAxisValues(allStarts, tolerance = 18f)
                if (colClusters.size in 2..8) {
                    // Distinguish genuine 2-column prose split near page center from 2-column numeric/metric tables
                    val isLikelyTwoColumnProse = if (colClusters.size == 2) {
                        val splitLooksLikeMidGutter = colClusters[0] < displayW * 0.28f &&
                            colClusters[1] in (displayW * 0.40f)..(displayW * 0.65f)
                        if (splitLooksLikeMidGutter) {
                            val col2Texts = (i until j).mapNotNull { r ->
                                lineChunks[r].lastOrNull()?.spans?.let { buildLineText(it).trim() }
                            }
                            val tabularValueCount = col2Texts.count { PURE_TABLE_VALUE_REGEX.matches(it) }
                            tabularValueCount * 5 < col2Texts.size * 2 // < 40% numeric/metric/date values -> treat as 2-col prose
                        } else {
                            false
                        }
                    } else {
                        false
                    }
                    if (!isLikelyTwoColumnProse) {
                        val colCount = colClusters.size
                        val rowLines = (i until j)
                        val tableMaxRight = rowLines.maxOf { lines[it].rightPt }
                        val colWidths = colClusters.indices.map { c ->
                            val nextLeft = if (c + 1 < colCount) colClusters[c + 1] else (tableMaxRight + 12f)
                            (nextLeft - colClusters[c]).coerceAtLeast(36f)
                        }
                        val tableRows = rowLines.mapIndexed { relRow, lineIdx ->
                            consumedLineIndices += lineIdx
                            val rowChunks = lineChunks[lineIdx]
                            val cells = Array(colCount) { mutableListOf<ExtractedSpan>() }
                            for (chunk in rowChunks) {
                                val bestCol = colClusters.indices.minByOrNull { c ->
                                    abs(chunk.left - colClusters[c])
                                } ?: 0
                                cells[bestCol].addAll(chunk.spans)
                            }
                            cells.map { cellSpans ->
                                val runs = if (cellSpans.isEmpty()) listOf(DocRun("")) else spansToRuns(cellSpans)
                                TableCell(
                                    paragraphs = listOf(runs),
                                    alignment = DocAlignment.LEFT,
                                    isHeaderLike = relRow == 0 && cellSpans.any { it.isBold }
                                )
                            }
                        }
                        tables += DocElement.Table(
                            columnWidthsPt = colWidths,
                            rows = tableRows,
                            hasVisibleBorders = false,
                            topPt = lines[i].topPt,
                            leftPt = colClusters.first(),
                            bottomPt = lines[j - 1].bottomPt
                        )
                        i = j
                        continue
                    }
                }
            }
            i++
        }
        return tables
    }

    private fun splitWideColumnChunks(lines: List<VisualLine>): List<VisualLine> {
        if (lines.isEmpty()) return lines
        val out = ArrayList<VisualLine>(lines.size)
        for (line in lines) {
            val sorted = line.spans.sortedBy { it.leftPt }
            if (sorted.size <= 1) {
                out += line
                continue
            }
            val segments = mutableListOf<MutableList<ExtractedSpan>>()
            var current = mutableListOf(sorted.first())
            for (k in 1 until sorted.size) {
                val prev = current.last()
                val sp = sorted[k]
                val gap = sp.leftPt - prev.rightPt
                val splitThreshold = maxOf(prev.fontSizePt * 2.2f, 20f)
                if (gap >= splitThreshold) {
                    segments += current
                    current = mutableListOf(sp)
                } else {
                    current += sp
                }
            }
            segments += current
            if (segments.size == 1) {
                out += line
            } else {
                for (seg in segments) {
                    out += VisualLine(
                        spans = seg,
                        leftPt = seg.minOf { it.leftPt },
                        rightPt = seg.maxOf { it.rightPt },
                        topPt = seg.minOf { it.topPt },
                        bottomPt = seg.maxOf { it.bottomPt },
                        baselinePt = seg.map { it.baselinePt }.average().toFloat()
                    )
                }
            }
        }
        return out.sortedWith(compareBy<VisualLine> { it.topPt }.thenBy { it.leftPt })
    }

    private fun detectMultiColumnGutter(lines: List<VisualLine>, displayW: Float): Triple<Float, Float, Float>? {
        if (lines.size < 6) return null
        val midX = displayW * 0.5f
        val leftLines = lines.filter { it.rightPt < midX - 8f }
        val rightLines = lines.filter { it.leftPt > midX + 8f }
        if (leftLines.size < 3 || rightLines.size < 3) return null

        // Verify substantial vertical overlap between left and right columns (true side-by-side columns, not sequential text)
        val leftMinY = leftLines.minOf { it.topPt }
        val leftMaxY = leftLines.maxOf { it.bottomPt }
        val rightMinY = rightLines.minOf { it.topPt }
        val rightMaxY = rightLines.maxOf { it.bottomPt }
        val overlap = minOf(leftMaxY, rightMaxY) - maxOf(leftMinY, rightMinY)
        if (overlap < 36f) return null

        val fullWidthSpans = lines.filter { it.leftPt < midX - 24f && it.rightPt > midX + 24f }
        val colZoneTop = maxOf(leftMinY, rightMinY)
        val colZoneBottom = minOf(leftMaxY, rightMaxY)
        val crossingInZone = fullWidthSpans.count { it.topPt >= colZoneTop && it.bottomPt <= colZoneBottom }
        if (crossingInZone > 1) return null

        val topBreakY = fullWidthSpans
            .filter { it.bottomPt <= minOf(leftMinY, rightMinY) + 8f }
            .maxOfOrNull { it.bottomPt }
            ?: Float.NEGATIVE_INFINITY
        val bottomBreakY = fullWidthSpans
            .filter { it.topPt >= maxOf(leftMaxY, rightMaxY) - 8f }
            .minOfOrNull { it.topPt }
            ?: Float.POSITIVE_INFINITY

        return Triple(midX, topBreakY, bottomBreakY)
    }

    private fun buildProseElements(
        lines: List<VisualLine>,
        contentLeft: Float,
        contentRight: Float,
        bodyFontSizePt: Float
    ): List<DocElement> {
        if (lines.isEmpty()) return emptyList()
        val sorted = lines.sortedWith(compareBy<VisualLine> { it.topPt }.thenBy { it.leftPt })
        val contentWidth = (contentRight - contentLeft).coerceAtLeast(60f)
        val result = mutableListOf<DocElement>()

        var idx = 0
        while (idx < sorted.size) {
            val line = sorted[idx]
            val lineText = line.text.trim()
            if (lineText.isEmpty()) {
                idx++
                continue
            }

            // 1. Check for list items
            val listMatch = matchListItem(lineText)
            if (listMatch != null) {
                val (kind, marker, bodyOffset) = listMatch
                val mergedSpans = line.spans.toMutableList()
                var endBottom = line.bottomPt
                while (idx + 1 < sorted.size) {
                    val next = sorted[idx + 1]
                    val nextTrim = next.text.trim()
                    val vGap = next.topPt - endBottom
                    if (vGap <= line.heightPt * 1.1f &&
                        matchListItem(nextTrim) == null &&
                        classifyHeadingLevel(next, bodyFontSizePt) == null &&
                        next.leftPt >= line.leftPt - 4f &&
                        abs(next.avgFontSizePt - line.avgFontSizePt) <= 1.2f
                    ) {
                        mergedSpans += next.spans
                        endBottom = next.bottomPt
                        idx++
                    } else {
                        break
                    }
                }
                val itemRuns = stripPrefixFromRuns(spansToRuns(mergedSpans), bodyOffset)
                result += DocElement.ListItem(
                    kind = kind,
                    markerText = marker,
                    runs = itemRuns,
                    indentLevel = ((line.leftPt - contentLeft) / 24f).toInt().coerceIn(0, 3),
                    topPt = line.topPt,
                    leftPt = line.leftPt,
                    bottomPt = endBottom
                )
                idx++
                continue
            }

            // 2. Check for Heading
            val headingLevel = classifyHeadingLevel(line, bodyFontSizePt)
            if (headingLevel != null) {
                val headingSpans = line.spans.toMutableList()
                var endBottom = line.bottomPt
                // Allow a multi-line heading continuation of matching large font
                while (idx + 1 < sorted.size) {
                    val next = sorted[idx + 1]
                    val vGap = next.topPt - endBottom
                    if (vGap <= line.heightPt * 1.15f &&
                        abs(next.avgFontSizePt - line.avgFontSizePt) <= 0.8f &&
                        next.dominantBold == line.dominantBold &&
                        matchListItem(next.text.trim()) == null &&
                        headingSpans.sumOf { it.text.length } < 140
                    ) {
                        headingSpans += next.spans
                        endBottom = next.bottomPt
                        idx++
                    } else {
                        break
                    }
                }
                result += DocElement.Heading(
                    level = headingLevel,
                    runs = spansToRuns(headingSpans),
                    alignment = inferAlignment(line, contentLeft, contentRight, contentWidth),
                    topPt = line.topPt,
                    leftPt = line.leftPt,
                    bottomPt = endBottom
                )
                idx++
                continue
            }

            // 3. Regular Paragraph: merge wrapped continuation lines
            val paraLines = mutableListOf(line)
            var prev = line
            while (idx + 1 < sorted.size) {
                val next = sorted[idx + 1]
                val vGap = next.topPt - prev.bottomPt
                val prevWidth = (prev.rightPt - prev.leftPt).coerceAtLeast(1f)
                val nextTrim = next.text.trim()
                val looksShortHardBreak = prevWidth < contentWidth * 0.58f &&
                    (prev.text.trimEnd().endsWith('.') ||
                        prev.text.trimEnd().endsWith('!') ||
                        prev.text.trimEnd().endsWith('?') ||
                        prev.text.trimEnd().endsWith(':'))
                val newIndentParagraph = next.leftPt - contentLeft > 14f &&
                    prev.leftPt - contentLeft <= 6f
                val canMerge = vGap <= prev.heightPt * 1.25f &&
                    abs(next.avgFontSizePt - line.avgFontSizePt) <= 1.2f &&
                    matchListItem(nextTrim) == null &&
                    classifyHeadingLevel(next, bodyFontSizePt) == null &&
                    !looksShortHardBreak &&
                    !newIndentParagraph
                if (!canMerge) break
                paraLines += next
                prev = next
                idx++
            }

            val mergedRuns = mergeLineRunsWithSpaces(paraLines)
            val alignment = inferParagraphAlignment(paraLines, contentLeft, contentRight, contentWidth)
            val indentLeft = (paraLines.first().leftPt - contentLeft).coerceIn(0f, 72f)
            result += DocElement.Paragraph(
                runs = mergedRuns,
                alignment = alignment,
                indentLeftPt = if (indentLeft >= 12f) indentLeft else 0f,
                topPt = paraLines.first().topPt,
                leftPt = paraLines.minOf { it.leftPt },
                bottomPt = paraLines.last().bottomPt
            )
            idx++
        }
        return result
    }

    private fun groupSpansIntoVisualLines(indexedSpans: List<Pair<Int, ExtractedSpan>>): List<VisualLine> {
        if (indexedSpans.isEmpty()) return emptyList()
        val sorted = indexedSpans.map { it.second }
            .sortedWith(compareBy<ExtractedSpan> { it.baselinePt }.thenBy { it.leftPt })
        val lines = mutableListOf<VisualLine>()
        for (span in sorted) {
            val matchingLine = lines.lastOrNull { line ->
                val baselineTol = maxOf(line.avgFontSizePt, span.fontSizePt) * 0.48f
                abs(span.baselinePt - line.baselinePt) <= baselineTol
            }
            if (matchingLine != null) {
                matchingLine.spans += span
                matchingLine.leftPt = minOf(matchingLine.leftPt, span.leftPt)
                matchingLine.rightPt = maxOf(matchingLine.rightPt, span.rightPt)
                matchingLine.topPt = minOf(matchingLine.topPt, span.topPt)
                matchingLine.bottomPt = maxOf(matchingLine.bottomPt, span.bottomPt)
            } else {
                lines += VisualLine(
                    spans = mutableListOf(span),
                    leftPt = span.leftPt,
                    rightPt = span.rightPt,
                    topPt = span.topPt,
                    bottomPt = span.bottomPt,
                    baselinePt = span.baselinePt
                )
            }
        }
        lines.forEach { it.spans.sortBy { sp -> sp.leftPt } }
        return lines.sortedBy { it.topPt }
    }

    private fun groupRawSpansIntoLines(spans: List<ExtractedSpan>): List<VisualLine> =
        groupSpansIntoVisualLines(spans.mapIndexed { idx, sp -> idx to sp })

    private fun spansToRuns(spans: List<ExtractedSpan>): List<DocRun> {
        if (spans.isEmpty()) return emptyList()
        val sorted = spans.sortedWith(compareBy<ExtractedSpan> { it.topPt }.thenBy { it.leftPt })
        val out = mutableListOf<DocRun>()
        var prevRight = Float.NaN
        for (sp in sorted) {
            val clean = sp.text
            if (clean.isEmpty()) continue
            val needsSpace = !prevRight.isNaN() &&
                (sp.leftPt - prevRight) > (sp.fontSizePt * 0.16f) &&
                !clean.first().isWhitespace() &&
                out.lastOrNull()?.text?.lastOrNull()?.isWhitespace() != true
            val textWithSpace = if (needsSpace) " $clean" else clean
            val last = out.lastOrNull()
            if (last != null &&
                last.isBold == sp.isBold &&
                last.isItalic == sp.isItalic &&
                abs(last.fontSizePt - sp.fontSizePt) <= 0.5f &&
                last.colorRgb == sp.colorRgb
            ) {
                out[out.lastIndex] = last.copy(text = last.text + textWithSpace)
            } else {
                out += DocRun(
                    text = textWithSpace,
                    isBold = sp.isBold,
                    isItalic = sp.isItalic,
                    fontSizePt = sp.fontSizePt,
                    colorRgb = sp.colorRgb
                )
            }
            prevRight = sp.rightPt
        }
        return out
    }

    private fun mergeLineRunsWithSpaces(lines: List<VisualLine>): List<DocRun> {
        val allRuns = mutableListOf<DocRun>()
        for ((index, line) in lines.withIndex()) {
            val lineRuns = spansToRuns(line.spans)
            if (index > 0 && lineRuns.isNotEmpty()) {
                val prevLast = allRuns.lastOrNull()
                if (prevLast != null && prevLast.text.endsWith("-") && !prevLast.text.endsWith(" -")) {
                    allRuns[allRuns.lastIndex] = prevLast.copy(text = prevLast.text.dropLast(1))
                } else if (prevLast != null && !prevLast.text.endsWith(" ")) {
                    val firstRun = lineRuns.first()
                    if (!firstRun.text.startsWith(" ")) {
                        allRuns[allRuns.lastIndex] = prevLast.copy(text = prevLast.text + " ")
                    }
                }
            }
            for (run in lineRuns) {
                val prev = allRuns.lastOrNull()
                if (prev != null &&
                    prev.isBold == run.isBold &&
                    prev.isItalic == run.isItalic &&
                    abs(prev.fontSizePt - run.fontSizePt) <= 0.5f &&
                    prev.colorRgb == run.colorRgb
                ) {
                    allRuns[allRuns.lastIndex] = prev.copy(text = prev.text + run.text)
                } else {
                    allRuns += run
                }
            }
        }
        return allRuns
    }

    private fun buildLineText(spans: List<ExtractedSpan>): String {
        val sb = StringBuilder()
        var prevRight = Float.NaN
        for (sp in spans.sortedBy { it.leftPt }) {
            if (!prevRight.isNaN() &&
                (sp.leftPt - prevRight) > (sp.fontSizePt * 0.16f) &&
                sb.isNotEmpty() && !sb.last().isWhitespace() &&
                sp.text.isNotEmpty() && !sp.text.first().isWhitespace()
            ) {
                sb.append(' ')
            }
            sb.append(sp.text)
            prevRight = sp.rightPt
        }
        return sb.toString()
    }

    private fun classifyHeadingLevel(line: VisualLine, bodyFontSizePt: Float): Int? {
        val text = line.text.trim()
        if (text.isEmpty() || text.length > 140) return null
        if (text.endsWith(".") && text.length > 45) return null
        val ratio = line.avgFontSizePt / bodyFontSizePt.coerceAtLeast(8f)
        return when {
            ratio >= 1.50f -> 1
            ratio >= 1.25f -> 2
            ratio >= 1.12f || (line.dominantBold && text.length <= 72 && ratio >= 0.98f) -> 3
            else -> null
        }
    }

    private fun matchListItem(trimmed: String): Triple<DocListKind, String, Int>? {
        val bulletMatch = BULLET_PREFIX_REGEX.find(trimmed)
        if (bulletMatch != null) {
            return Triple(DocListKind.BULLET, "•", bulletMatch.range.last + 1)
        }
        val numMatch = NUMBERED_PREFIX_REGEX.find(trimmed)
        if (numMatch != null) {
            val marker = numMatch.groupValues[1]
            return Triple(DocListKind.NUMBERED, marker, numMatch.range.last + 1)
        }
        return null
    }

    private fun stripPrefixFromRuns(runs: List<DocRun>, charsToStrip: Int): List<DocRun> {
        var remaining = charsToStrip
        val out = mutableListOf<DocRun>()
        for (run in runs) {
            if (remaining <= 0) {
                out += run
                continue
            }
            val text = run.text.trimStart()
            if (remaining >= run.text.length) {
                remaining -= run.text.length
            } else {
                val sliced = run.text.substring(remaining).trimStart()
                remaining = 0
                if (sliced.isNotEmpty()) {
                    out += run.copy(text = sliced)
                }
            }
            if (text.isEmpty()) continue
        }
        return if (out.isEmpty()) runs else out
    }

    private fun inferAlignment(
        line: VisualLine,
        contentLeft: Float,
        contentRight: Float,
        contentWidth: Float
    ): DocAlignment {
        val leftMargin = (line.leftPt - contentLeft).coerceAtLeast(0f)
        val rightMargin = (contentRight - line.rightPt).coerceAtLeast(0f)
        val width = (line.rightPt - line.leftPt).coerceAtLeast(1f)
        val sectionMidX = (contentLeft + contentRight) * 0.5f
        val lineMidX = (line.leftPt + line.rightPt) * 0.5f
        if (width < contentWidth * 0.72f) {
            if (leftMargin > 24f && (abs(leftMargin - rightMargin) <= 24f || abs(lineMidX - sectionMidX) <= 22f)) {
                return DocAlignment.CENTER
            }
            if (leftMargin > contentWidth * 0.32f && rightMargin <= 16f) {
                return DocAlignment.RIGHT
            }
        }
        return DocAlignment.LEFT
    }

    private fun inferParagraphAlignment(
        paraLines: List<VisualLine>,
        contentLeft: Float,
        contentRight: Float,
        contentWidth: Float
    ): DocAlignment {
        if (paraLines.size == 1) {
            return inferAlignment(paraLines.first(), contentLeft, contentRight, contentWidth)
        }
        val nonLast = paraLines.dropLast(1)
        val allHitLeft = nonLast.all { abs(it.leftPt - contentLeft) <= 12f }
        val allHitRight = nonLast.all { abs(contentRight - it.rightPt) <= 14f }
        if (allHitLeft && allHitRight && nonLast.size >= 2) {
            return DocAlignment.JUSTIFIED
        }
        val sectionMidX = (contentLeft + contentRight) * 0.5f
        val allCentered = paraLines.all {
            val l = (it.leftPt - contentLeft).coerceAtLeast(0f)
            val r = (contentRight - it.rightPt).coerceAtLeast(0f)
            val mid = (it.leftPt + it.rightPt) * 0.5f
            l > 20f && (abs(l - r) <= 24f || abs(mid - sectionMidX) <= 22f)
        }
        if (allCentered) return DocAlignment.CENTER
        val allRight = paraLines.all {
            val r = (contentRight - it.rightPt).coerceAtLeast(0f)
            val l = (it.leftPt - contentLeft).coerceAtLeast(0f)
            r <= 14f && l > contentWidth * 0.25f
        }
        if (allRight) return DocAlignment.RIGHT
        return DocAlignment.LEFT
    }

    private fun estimateBodyFontSizePt(lines: List<VisualLine>): Float {
        if (lines.isEmpty()) return 11f
        val buckets = HashMap<Int, Int>()
        for (line in lines) {
            for (sp in line.spans) {
                val bucket = (sp.fontSizePt * 2f).toInt()
                buckets[bucket] = (buckets[bucket] ?: 0) + sp.text.length
            }
        }
        val modeBucket = buckets.maxByOrNull { it.value }?.key ?: 22
        return (modeBucket / 2f).coerceIn(8f, 24f)
    }

    private fun estimateContentLeft(lines: List<VisualLine>, displayW: Float): Float =
        lines.minOfOrNull { it.leftPt }?.coerceIn(18f, displayW * 0.45f) ?: 54f

    private fun estimateContentRight(lines: List<VisualLine>, displayW: Float): Float =
        lines.maxOfOrNull { it.rightPt }?.coerceIn(displayW * 0.55f, displayW - 18f) ?: (displayW - 54f)

    private fun clusterAxisValues(values: List<Float>, tolerance: Float): List<Float> {
        if (values.isEmpty()) return emptyList()
        val sorted = values.sorted()
        val clusters = mutableListOf<MutableList<Float>>()
        for (v in sorted) {
            val last = clusters.lastOrNull()
            if (last != null && abs(v - last.average().toFloat()) <= tolerance) {
                last += v
            } else {
                clusters += mutableListOf(v)
            }
        }
        return clusters.map { it.average().toFloat() }
    }

    private val BULLET_PREFIX_REGEX = Regex("^[•●▪▫‣◦\\-*–—]\\s+")
    private val NUMBERED_PREFIX_REGEX = Regex("^((?:\\(?\\d{1,3}[\\.)]|\\(?[a-zA-Z][\\.)]|(?:[ivxIVX]{1,4})[\\.)]))\\s+")
    private val PURE_TABLE_VALUE_REGEX = Regex("^(?:[\\$€£¥+-]?\\d[\\d,.:/\\-]*%?|(?:\\d+(?:\\.\\d+)?\\s*(?:%|ms|s|kb|mb|gb|tb|kg|g|ml|l|pcs|units)))$", RegexOption.IGNORE_CASE)
}
