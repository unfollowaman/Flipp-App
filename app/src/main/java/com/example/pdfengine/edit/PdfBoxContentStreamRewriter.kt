package com.example.pdfengine.edit

import com.example.PagePoint
import com.example.PdfNormalizedRect
import com.example.PdfPageGeometry
import com.example.toNormalizedPoint
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSFloat
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdfwriter.ContentStreamWriter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.util.Matrix
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.math.abs

/**
 * Low-level PDF content-stream and Form XObject operator rewriter that physically removes
 * targeted text glyphs (even sub-runs inside composite `Tj`/`TJ` arrays) and interior vector paths
 * without corrupting surrounding graphics state (`CTM`, `Tm`, colors, or unaffected text positions).
 */
internal object PdfBoxContentStreamRewriter {

    private const val MAX_FORM_DEPTH = 32

    data class StreamRewriteStats(
        val textOperatorsAffected: Int = 0,
        val glyphsRemoved: Int = 0,
        val vectorPathsRemoved: Int = 0,
        val modified: Boolean = false,
        val unparseableFontEncountered: Boolean = false,
        val incompleteFormTraversal: Boolean = false
    )

    private data class ParsedOp(
        val operands: List<COSBase>,
        val operator: Operator
    )

    private data class GraphicsState(
        var ctm: Matrix = Matrix(),
        var font: PDFont? = null,
        var fontSize: Float = 12f,
        var charSpacing: Float = 0f,
        var wordSpacing: Float = 0f,
        var horizontalScaling: Float = 100f,
        var leading: Float = 0f,
        var textRise: Float = 0f,
        var textMatrix: Matrix = Matrix(),
        var textLineMatrix: Matrix = Matrix()
    ) {
        fun copyState(): GraphicsState = GraphicsState(
            ctm = ctm.clone(),
            font = font,
            fontSize = fontSize,
            charSpacing = charSpacing,
            wordSpacing = wordSpacing,
            horizontalScaling = horizontalScaling,
            leading = leading,
            textRise = textRise,
            textMatrix = textMatrix.clone(),
            textLineMatrix = textLineMatrix.clone()
        )
    }

    fun rewritePageAndForms(
        doc: PDDocument,
        page: PDPage,
        geometry: PdfPageGeometry,
        removalRects: List<PdfNormalizedRect>,
        stripInteriorPathsRects: List<PdfNormalizedRect>
    ): StreamRewriteStats {
        if (removalRects.isEmpty() && stripInteriorPathsRects.isEmpty()) {
            return StreamRewriteStats()
        }
        val normalizedRemovals = removalRects.map { it.normalized() }
        val normalizedPathRemovals = stripInteriorPathsRects.map { it.normalized() }

        // Concatenate page content streams if there are multiple, or rewrite cleanly as a single normalized PDStream
        val parser = PDFStreamParser(page)
        parser.parse()
        val tokens = parser.tokens
        val ops = groupTokensIntoOps(tokens)

        val resources = isolateResources(page.resources ?: PDResources()).also { page.resources = it }
        val rewrittenFormCache = mutableMapOf<COSName, Pair<COSName, PDFormXObject>>()
        val activeFormStreams = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<COSStream, Boolean>())

        val result = rewriteOperatorSequence(
            doc = doc,
            ops = ops,
            resources = resources,
            geometry = geometry,
            initialCtm = Matrix(),
            removalRects = normalizedRemovals,
            stripInteriorPathsRects = normalizedPathRemovals,
            rewrittenFormCache = rewrittenFormCache,
            activeFormStreams = activeFormStreams,
            depth = 0
        )

        if (!result.stats.modified) {
            return result.stats
        }

        val outStream = PDStream(doc)
        outStream.createOutputStream(COSName.FLATE_DECODE).use { os ->
            val writer = ContentStreamWriter(os)
            for (op in result.ops) {
                if (op.operands.isNotEmpty()) {
                    writer.writeTokens(op.operands)
                }
                writer.writeTokens(op.operator)
            }
        }
        page.setContents(outStream)
        return result.stats
    }

    private data class RewriteResult(
        val ops: List<ParsedOp>,
        val stats: StreamRewriteStats
    )

    private fun isolateResources(source: PDResources): PDResources {
        val copyDict = COSDictionary()
        for (entry in source.cosObject.entrySet()) {
            copyDict.setItem(entry.key, entry.value)
        }
        source.cosObject.getCOSDictionary(COSName.XOBJECT)?.let { origXObjDict ->
            val isolatedXObjDict = COSDictionary()
            for (entry in origXObjDict.entrySet()) {
                isolatedXObjDict.setItem(entry.key, entry.value)
            }
            copyDict.setItem(COSName.XOBJECT, isolatedXObjDict)
        }
        return PDResources(copyDict)
    }

    private fun rewriteOperatorSequence(
        doc: PDDocument,
        ops: List<ParsedOp>,
        resources: PDResources?,
        geometry: PdfPageGeometry,
        initialCtm: Matrix,
        removalRects: List<PdfNormalizedRect>,
        stripInteriorPathsRects: List<PdfNormalizedRect>,
        rewrittenFormCache: MutableMap<COSName, Pair<COSName, PDFormXObject>>? = null,
        activeFormStreams: MutableSet<COSStream> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap()),
        depth: Int = 0
    ): RewriteResult {
        val stateStack = ArrayDeque<GraphicsState>()
        var state = GraphicsState(ctm = initialCtm.clone())
        var inTextBlock = false
        val outOps = ArrayList<ParsedOp>(ops.size)
        val keptFormCalls = mutableSetOf<COSName>()
        val replacedFormNames = mutableSetOf<COSName>()

        // Track pending vector path ops to support permanent removal of interior vector content
        var pathOpsBuffer = mutableListOf<ParsedOp>()
        var pathPointsPdf = mutableListOf<Pair<Float, Float>>()
        var curPathX = 0f
        var curPathY = 0f
        var subPathStartX = 0f
        var subPathStartY = 0f

        var textOpsAffected = 0
        var glyphsRemoved = 0
        var pathsRemoved = 0
        var modified = false
        var unparseableFontEncountered = false
        var incompleteFormTraversal = false

        fun flushPathOps(paintOp: ParsedOp, isPaintStrokeOrFill: Boolean) {
            if (!isPaintStrokeOrFill || pathOpsBuffer.isEmpty() || stripInteriorPathsRects.isEmpty() || pathPointsPdf.isEmpty()) {
                outOps.addAll(pathOpsBuffer)
                outOps.add(paintOp)
                pathOpsBuffer.clear()
                pathPointsPdf.clear()
                return
            }

            // Map path points via current CTM -> normalized display rect
            var minU = Float.POSITIVE_INFINITY
            var maxU = Float.NEGATIVE_INFINITY
            var minV = Float.POSITIVE_INFINITY
            var maxV = Float.NEGATIVE_INFINITY
            for ((px, py) in pathPointsPdf) {
                val tp = state.ctm.transformPoint(px, py)
                val norm = geometry.toNormalizedPoint(tp.x, tp.y)
                minU = minOf(minU, norm.x)
                maxU = maxOf(maxU, norm.x)
                minV = minOf(minV, norm.y)
                maxV = maxOf(maxV, norm.y)
            }
            val pathNormBounds = PdfNormalizedRect(minU, minV, maxU, maxV).normalized()
            val shouldStripPath = stripInteriorPathsRects.any { redactBox ->
                isPathRedacted(pathNormBounds, redactBox)
            }

            if (shouldStripPath) {
                pathsRemoved++
                modified = true
                // Drop path construction + painting operators cleanly
            } else {
                outOps.addAll(pathOpsBuffer)
                outOps.add(paintOp)
            }
            pathOpsBuffer.clear()
            pathPointsPdf.clear()
        }

        for (item in ops) {
            val opName = item.operator.name
            val operands = item.operands

            // Capture path construction operators separately so interior paths can be cleanly removed
            when (opName) {
                "m" -> {
                    if (operands.size >= 2) {
                        val x = operands.floatAt(0)
                        val y = operands.floatAt(1)
                        curPathX = x; curPathY = y; subPathStartX = x; subPathStartY = y
                        pathPointsPdf += (x to y)
                    }
                    pathOpsBuffer += item
                    continue
                }
                "l" -> {
                    if (operands.size >= 2) {
                        val x = operands.floatAt(0)
                        val y = operands.floatAt(1)
                        curPathX = x; curPathY = y
                        pathPointsPdf += (x to y)
                    }
                    pathOpsBuffer += item
                    continue
                }
                "c" -> {
                    if (operands.size >= 6) {
                        pathPointsPdf += (operands.floatAt(0) to operands.floatAt(1))
                        pathPointsPdf += (operands.floatAt(2) to operands.floatAt(3))
                        val x3 = operands.floatAt(4)
                        val y3 = operands.floatAt(5)
                        curPathX = x3; curPathY = y3
                        pathPointsPdf += (x3 to y3)
                    }
                    pathOpsBuffer += item
                    continue
                }
                "v", "y" -> {
                    if (operands.size >= 4) {
                        pathPointsPdf += (operands.floatAt(0) to operands.floatAt(1))
                        val x3 = operands.floatAt(2)
                        val y3 = operands.floatAt(3)
                        curPathX = x3; curPathY = y3
                        pathPointsPdf += (x3 to y3)
                    }
                    pathOpsBuffer += item
                    continue
                }
                "h" -> {
                    curPathX = subPathStartX; curPathY = subPathStartY
                    pathOpsBuffer += item
                    continue
                }
                "re" -> {
                    if (operands.size >= 4) {
                        val rx = operands.floatAt(0)
                        val ry = operands.floatAt(1)
                        val rw = operands.floatAt(2)
                        val rh = operands.floatAt(3)
                        pathPointsPdf += (rx to ry)
                        pathPointsPdf += ((rx + rw) to (ry + rh))
                        curPathX = rx; curPathY = ry; subPathStartX = rx; subPathStartY = ry
                    }
                    pathOpsBuffer += item
                    continue
                }
                "S", "s", "f", "F", "f*", "B", "B*", "b", "b*" -> {
                    flushPathOps(item, isPaintStrokeOrFill = true)
                    continue
                }
                "n" -> {
                    flushPathOps(item, isPaintStrokeOrFill = false)
                    continue
                }
                "W", "W*" -> {
                    // Preserve clipping paths verbatim
                    outOps.addAll(pathOpsBuffer)
                    outOps.add(item)
                    pathOpsBuffer.clear()
                    pathPointsPdf.clear()
                    continue
                }
            }

            // If any unconsumed path ops exist before non-path operator, flush them safely
            if (pathOpsBuffer.isNotEmpty()) {
                outOps.addAll(pathOpsBuffer)
                pathOpsBuffer.clear()
                pathPointsPdf.clear()
            }

            when (opName) {
                "q" -> {
                    stateStack.addLast(state.copyState())
                    outOps += item
                }
                "Q" -> {
                    if (stateStack.isNotEmpty()) {
                        state = stateStack.removeLast()
                    }
                    outOps += item
                }
                "cm" -> {
                    if (operands.size >= 6) {
                        val m = matrixFromOperands(operands)
                        state.ctm = m.multiply(state.ctm)
                    }
                    outOps += item
                }
                "BT" -> {
                    inTextBlock = true
                    state.textMatrix = Matrix()
                    state.textLineMatrix = Matrix()
                    outOps += item
                }
                "ET" -> {
                    inTextBlock = false
                    outOps += item
                }
                "Tf" -> {
                    if (operands.size >= 2) {
                        val fontName = operands[0] as? COSName
                        state.fontSize = operands.floatAt(1)
                        if (fontName != null && resources != null) {
                            state.font = runCatching { resources.getFont(fontName) }.getOrNull()
                        }
                    }
                    outOps += item
                }
                "Tc" -> {
                    if (operands.isNotEmpty()) state.charSpacing = operands.floatAt(0)
                    outOps += item
                }
                "Tw" -> {
                    if (operands.isNotEmpty()) state.wordSpacing = operands.floatAt(0)
                    outOps += item
                }
                "Tz" -> {
                    if (operands.isNotEmpty()) state.horizontalScaling = operands.floatAt(0)
                    outOps += item
                }
                "TL" -> {
                    if (operands.isNotEmpty()) state.leading = operands.floatAt(0)
                    outOps += item
                }
                "Ts" -> {
                    if (operands.isNotEmpty()) state.textRise = operands.floatAt(0)
                    outOps += item
                }
                "Td" -> {
                    if (operands.size >= 2) {
                        val m = Matrix.getTranslateInstance(operands.floatAt(0), operands.floatAt(1))
                        state.textLineMatrix = m.multiply(state.textLineMatrix)
                        state.textMatrix = state.textLineMatrix.clone()
                    }
                    outOps += item
                }
                "TD" -> {
                    if (operands.size >= 2) {
                        val ty = operands.floatAt(1)
                        state.leading = -ty
                        val m = Matrix.getTranslateInstance(operands.floatAt(0), ty)
                        state.textLineMatrix = m.multiply(state.textLineMatrix)
                        state.textMatrix = state.textLineMatrix.clone()
                    }
                    outOps += item
                }
                "Tm" -> {
                    if (operands.size >= 6) {
                        val m = matrixFromOperands(operands)
                        state.textMatrix = m.clone()
                        state.textLineMatrix = m
                    }
                    outOps += item
                }
                "T*" -> {
                    val m = Matrix.getTranslateInstance(0f, -state.leading)
                    state.textLineMatrix = m.multiply(state.textLineMatrix)
                    state.textMatrix = state.textLineMatrix.clone()
                    outOps += item
                }
                "Do" -> {
                    val xObjName = operands.firstOrNull() as? COSName
                    if (xObjName != null && resources != null) {
                        val xo = runCatching { resources.getXObject(xObjName) }.getOrNull()
                        if (xo is PDFormXObject) {
                            if (depth >= MAX_FORM_DEPTH || !activeFormStreams.add(xo.cosObject)) {
                                incompleteFormTraversal = true
                                keptFormCalls += xObjName
                            } else {
                                try {
                                    val formCtm = (xo.matrix ?: Matrix()).multiply(state.ctm)
                                    val cached = rewrittenFormCache?.get(xObjName)
                                    if (cached != null) {
                                        replacedFormNames += xObjName
                                        modified = true
                                        outOps += ParsedOp(listOf(cached.first), item.operator)
                                        continue
                                    } else {
                                        val formParser = PDFStreamParser(xo)
                                        formParser.parse()
                                        val formOps = groupTokensIntoOps(formParser.tokens)
                                        val nestedReplacedCache = mutableMapOf<COSName, Pair<COSName, PDFormXObject>>()
                                        val isolatedFormRes = isolateResources(xo.resources ?: resources)
                                        val formResult = rewriteOperatorSequence(
                                            doc = doc,
                                            ops = formOps,
                                            resources = isolatedFormRes,
                                            geometry = geometry,
                                            initialCtm = formCtm,
                                            removalRects = removalRects,
                                            stripInteriorPathsRects = stripInteriorPathsRects,
                                            rewrittenFormCache = nestedReplacedCache,
                                            activeFormStreams = activeFormStreams,
                                            depth = depth + 1
                                        )
                                        if (formResult.stats.unparseableFontEncountered) {
                                            unparseableFontEncountered = true
                                        }
                                        if (formResult.stats.incompleteFormTraversal) {
                                            incompleteFormTraversal = true
                                        }
                                        if (formResult.stats.modified) {
                                            val clonedForm = cloneFormXObject(doc, xo, formResult.ops, isolatedFormRes)
                                            val uniqueName = COSName.getPDFName("${xObjName.name}_ed_${System.nanoTime()}")
                                            resources.put(uniqueName, clonedForm)
                                            rewrittenFormCache?.put(xObjName, uniqueName to clonedForm)
                                            replacedFormNames += xObjName
                                            textOpsAffected += formResult.stats.textOperatorsAffected
                                            glyphsRemoved += formResult.stats.glyphsRemoved
                                            pathsRemoved += formResult.stats.vectorPathsRemoved
                                            modified = true
                                            outOps += ParsedOp(listOf(uniqueName), item.operator)
                                            continue
                                        } else {
                                            keptFormCalls += xObjName
                                        }
                                    }
                                } finally {
                                    activeFormStreams.remove(xo.cosObject)
                                }
                            }
                        } else {
                            keptFormCalls += xObjName
                        }
                    }
                    outOps += item
                }
                "Tj", "TJ", "'", "\"" -> {
                    if (!inTextBlock || removalRects.isEmpty()) {
                        advanceTextState(opName, operands, state)
                        outOps += item
                        continue
                    }

                    // For ' and ", the line advance / Tw / Tc apply BEFORE showing the string
                    if (opName == "'" || opName == "\"") {
                        if (opName == "\"" && operands.size >= 3) {
                            state.wordSpacing = operands.floatAt(0)
                            state.charSpacing = operands.floatAt(1)
                            outOps += ParsedOp(listOf(operands[0]), Operator.getOperator("Tw"))
                            outOps += ParsedOp(listOf(operands[1]), Operator.getOperator("Tc"))
                        }
                        val m = Matrix.getTranslateInstance(0f, -state.leading)
                        state.textLineMatrix = m.multiply(state.textLineMatrix)
                        state.textMatrix = state.textLineMatrix.clone()
                        outOps += ParsedOp(emptyList(), Operator.getOperator("T*"))
                    }

                    val targetStringOrArray: COSBase? = when (opName) {
                        "Tj", "TJ" -> operands.firstOrNull()
                        "'" -> operands.firstOrNull()
                        "\"" -> operands.getOrNull(2)
                        else -> null
                    }

                    val rewritten = filterTextOperator(
                        target = targetStringOrArray,
                        state = state,
                        geometry = geometry,
                        removalRects = removalRects
                    )
                    if (rewritten.unparseableFont) {
                        unparseableFontEncountered = true
                    }

                    if (!rewritten.anyRemoved) {
                        if (opName == "'" || opName == "\"") {
                            // We already emitted T*, so convert to clean Tj
                            val str = targetStringOrArray as? COSString
                            if (str != null) {
                                outOps += ParsedOp(listOf(str), Operator.getOperator("Tj"))
                            }
                        } else {
                            outOps += item
                        }
                    } else {
                        textOpsAffected++
                        glyphsRemoved += rewritten.removedGlyphCount
                        modified = true

                        if (rewritten.replacementTjArray != null && rewritten.replacementTjArray.size() > 0) {
                            outOps += ParsedOp(
                                listOf(rewritten.replacementTjArray),
                                Operator.getOperator("TJ")
                            )
                        } else if (rewritten.totalDisplacementX != 0f) {
                            // Preserve exact cursor advance in case later text operators live in the same BT..ET
                            outOps += ParsedOp(
                                listOf(COSFloat(rewritten.totalDisplacementX), COSInteger.ZERO),
                                Operator.getOperator("Td")
                            )
                        }
                    }
                }
                else -> outOps += item
            }
        }

        if (pathOpsBuffer.isNotEmpty()) {
            outOps.addAll(pathOpsBuffer)
            pathOpsBuffer.clear()
        }

        // Remove unreferenced original Form XObject entries that were replaced with redacted clones
        // so original unredacted Form streams never linger inside this page's /Resources /XObject dict.
        if (resources != null && replacedFormNames.isNotEmpty()) {
            val xObjDict = resources.cosObject.getCOSDictionary(COSName.XOBJECT)
            for (oldName in replacedFormNames) {
                if (oldName !in keptFormCalls) {
                    xObjDict?.removeItem(oldName)
                }
            }
        }

        return RewriteResult(
            ops = outOps,
            stats = StreamRewriteStats(
                textOperatorsAffected = textOpsAffected,
                glyphsRemoved = glyphsRemoved,
                vectorPathsRemoved = pathsRemoved,
                modified = modified,
                unparseableFontEncountered = unparseableFontEncountered,
                incompleteFormTraversal = incompleteFormTraversal
            )
        )
    }

    private data class FilteredTextResult(
        val anyRemoved: Boolean,
        val removedGlyphCount: Int,
        val replacementTjArray: COSArray?,
        val totalDisplacementX: Float,
        val unparseableFont: Boolean = false
    )

    private fun filterTextOperator(
        target: COSBase?,
        state: GraphicsState,
        geometry: PdfPageGeometry,
        removalRects: List<PdfNormalizedRect>
    ): FilteredTextResult {
        if (target == null) return FilteredTextResult(false, 0, null, 0f)

        val elements = when (target) {
            is COSString -> listOf<COSBase>(target)
            is COSArray -> target.toList()
            else -> return FilteredTextResult(false, 0, null, 0f)
        }

        val font = state.font
        val fontSize = abs(state.fontSize).coerceAtLeast(1f)
        val hScale = (state.horizontalScaling / 100f).let { if (abs(it) < 0.01f) 1f else it }

        val outArray = COSArray()
        var pendingSurvivingBytes = ByteArrayOutputStream()
        var pendingNegativeKerningEm = 0f
        var anyRemoved = false
        var removedCount = 0
        var totalTextAdvanceX = 0f
        var unparseableFont = false

        fun flushPendingText() {
            if (pendingSurvivingBytes.size() > 0) {
                if (abs(pendingNegativeKerningEm) > 0.5f) {
                    outArray.add(COSFloat(pendingNegativeKerningEm))
                    pendingNegativeKerningEm = 0f
                }
                outArray.add(COSString(pendingSurvivingBytes.toByteArray()))
                pendingSurvivingBytes = ByteArrayOutputStream()
            }
        }

        for (el in elements) {
            when (el) {
                is COSNumber -> {
                    val adj = el.floatValue()
                    val tx = -(adj / 1000f) * fontSize * hScale
                    val trans = Matrix.getTranslateInstance(tx, 0f)
                    state.textMatrix = trans.multiply(state.textMatrix)
                    totalTextAdvanceX += tx
                    pendingNegativeKerningEm += adj
                }
                is COSString -> {
                    val bytes = el.bytes
                    if (font == null) {
                        unparseableFont = true
                        val estWidth = (bytes.size.coerceAtLeast(1) * (fontSize * 0.55f + state.charSpacing)) * hScale
                        val fallbackBox = computeGlyphNormalizedBox(state, geometry, estWidth, fontSize)
                        if (removalRects.any { it.intersects(fallbackBox, tolerance = 0.005f) }) {
                            anyRemoved = true
                            removedCount += bytes.size
                            pendingNegativeKerningEm -= (estWidth / (fontSize * hScale)) * 1000f
                        } else {
                            if (abs(pendingNegativeKerningEm) > 0.5f) {
                                outArray.add(COSFloat(pendingNegativeKerningEm))
                                pendingNegativeKerningEm = 0f
                            }
                            outArray.add(el)
                        }
                        state.textMatrix = Matrix.getTranslateInstance(estWidth, 0f).multiply(state.textMatrix)
                        totalTextAdvanceX += estWidth
                        continue
                    }

                    val bais = ByteArrayInputStream(bytes)
                    while (bais.available() > 0) {
                        val beforeAvail = bais.available()
                        val code = try {
                            font.readCode(bais)
                        } catch (_: Exception) {
                            break
                        }
                        val afterAvail = bais.available()
                        val consumedLen = (beforeAvail - afterAvail).coerceAtLeast(1)
                        val codeBytes = bytes.copyOfRange(bytes.size - beforeAvail, bytes.size - beforeAvail + consumedLen)

                        val unicode = runCatching { font.toUnicode(code) }.getOrNull().orEmpty()
                        val w1000 = runCatching { font.getWidth(code) }.getOrElse { 500f }
                        val glyphAdvancePt = (w1000 / 1000f) * fontSize
                        val wordExtra = if (consumedLen == 1 && code == 32) state.wordSpacing else 0f
                        val totalAdvanceX = (glyphAdvancePt + state.charSpacing + wordExtra) * hScale

                        // Build bounding box for this glyph in visual normalized space
                        val glyphBox = computeGlyphNormalizedBox(state, geometry, glyphAdvancePt.coerceAtLeast(fontSize * 0.25f), fontSize)
                        val isWhitespaceOnly = unicode.isNotEmpty() && unicode.all { it.isWhitespace() }

                        val hitsRemoval = if (isWhitespaceOnly) {
                            // Only remove spaces when they strictly lie inside a removal box with zero tolerance
                            removalRects.any { it.intersects(glyphBox, tolerance = 0f) }
                        } else {
                            removalRects.any { it.intersects(glyphBox, tolerance = 0.0035f) }
                        }

                        if (hitsRemoval) {
                            flushPendingText()
                            anyRemoved = true
                            removedCount++
                            // Convert removed advance back into TJ negative-thousandths adjustment
                            pendingNegativeKerningEm -= (totalAdvanceX / (fontSize * hScale)) * 1000f
                        } else {
                            pendingSurvivingBytes.write(codeBytes)
                        }

                        val advMat = Matrix.getTranslateInstance(totalAdvanceX, 0f)
                        state.textMatrix = advMat.multiply(state.textMatrix)
                        totalTextAdvanceX += totalAdvanceX
                    }
                }
            }
        }
        flushPendingText()

        val hasSurvivingText = outArray.any { it is COSString && it.bytes.isNotEmpty() }
        return FilteredTextResult(
            anyRemoved = anyRemoved,
            removedGlyphCount = removedCount,
            replacementTjArray = if (hasSurvivingText) outArray else null,
            totalDisplacementX = totalTextAdvanceX,
            unparseableFont = unparseableFont
        )
    }

    private fun computeGlyphNormalizedBox(
        state: GraphicsState,
        geometry: PdfPageGeometry,
        glyphWidthTextSpace: Float,
        fontSize: Float
    ): PdfNormalizedRect {
        val ascent = fontSize * 0.78f
        val descent = -fontSize * 0.20f
        val rise = state.textRise
        val trm = state.textMatrix.multiply(state.ctm)
        val corners = listOf(
            trm.transformPoint(0f, rise + descent),
            trm.transformPoint(glyphWidthTextSpace, rise + descent),
            trm.transformPoint(glyphWidthTextSpace, rise + ascent),
            trm.transformPoint(0f, rise + ascent)
        )
        var minU = Float.POSITIVE_INFINITY
        var maxU = Float.NEGATIVE_INFINITY
        var minV = Float.POSITIVE_INFINITY
        var maxV = Float.NEGATIVE_INFINITY
        for (pt in corners) {
            val n = geometry.toNormalizedPoint(pt.x, pt.y)
            minU = minOf(minU, n.x); maxU = maxOf(maxU, n.x)
            minV = minOf(minV, n.y); maxV = maxOf(maxV, n.y)
        }
        return PdfNormalizedRect(minU, minV, maxU, maxV).normalized()
    }

    private fun transformToVisualPoint(
        state: GraphicsState,
        geometry: PdfPageGeometry,
        tx: Float,
        ty: Float
    ): PagePoint {
        val trm = state.textMatrix.multiply(state.ctm)
        val p = trm.transformPoint(tx, ty)
        return geometry.toNormalizedPoint(p.x, p.y)
    }

    private fun advanceTextState(opName: String, operands: List<COSBase>, state: GraphicsState) {
        if (opName == "'" || opName == "\"") {
            if (opName == "\"" && operands.size >= 3) {
                state.wordSpacing = operands.floatAt(0)
                state.charSpacing = operands.floatAt(1)
            }
            val m = Matrix.getTranslateInstance(0f, -state.leading)
            state.textLineMatrix = m.multiply(state.textLineMatrix)
            state.textMatrix = state.textLineMatrix.clone()
        }
        val target = when (opName) {
            "Tj", "TJ", "'" -> operands.firstOrNull()
            "\"" -> operands.getOrNull(2)
            else -> null
        } ?: return

        val font = state.font
        val fontSize = abs(state.fontSize).coerceAtLeast(1f)
        val hScale = (state.horizontalScaling / 100f).let { if (abs(it) < 0.01f) 1f else it }
        val elements = when (target) {
            is COSString -> listOf<COSBase>(target)
            is COSArray -> target.toList()
            else -> return
        }
        for (el in elements) {
            when (el) {
                is COSNumber -> {
                    val tx = -(el.floatValue() / 1000f) * fontSize * hScale
                    state.textMatrix = Matrix.getTranslateInstance(tx, 0f).multiply(state.textMatrix)
                }
                is COSString -> {
                    if (font == null) {
                        val estWidth = (el.bytes.size.coerceAtLeast(1) * (fontSize * 0.55f + state.charSpacing)) * hScale
                        state.textMatrix = Matrix.getTranslateInstance(estWidth, 0f).multiply(state.textMatrix)
                    } else {
                        val bais = ByteArrayInputStream(el.bytes)
                        while (bais.available() > 0) {
                            val before = bais.available()
                            val code = runCatching { font.readCode(bais) }.getOrNull() ?: break
                            val len = before - bais.available()
                            val w1000 = runCatching { font.getWidth(code) }.getOrElse { 500f }
                            val wordExtra = if (len == 1 && code == 32) state.wordSpacing else 0f
                            val tx = ((w1000 / 1000f) * fontSize + state.charSpacing + wordExtra) * hScale
                            state.textMatrix = Matrix.getTranslateInstance(tx, 0f).multiply(state.textMatrix)
                        }
                    }
                }
            }
        }
    }

    private fun isPathRedacted(pathBounds: PdfNormalizedRect, redactBox: PdfNormalizedRect): Boolean {
        if (!pathBounds.intersects(redactBox, tolerance = 0f)) return false
        // Strip vector paths whose bounding box is substantially inside the redaction area
        // (e.g. hand-drawn annotations, underlines, sensitive diagrams) while keeping outer page borders.
        val pathArea = (pathBounds.width * pathBounds.height).coerceAtLeast(1e-6f)
        val interL = maxOf(pathBounds.left, redactBox.left)
        val interR = minOf(pathBounds.right, redactBox.right)
        val interT = maxOf(pathBounds.top, redactBox.top)
        val interB = minOf(pathBounds.bottom, redactBox.bottom)
        if (interR <= interL || interB <= interT) return false
        val interArea = (interR - interL) * (interB - interT)
        return (interArea / pathArea) >= 0.70f ||
            (pathBounds.left >= redactBox.left - 0.005f &&
                pathBounds.right <= redactBox.right + 0.005f &&
                pathBounds.top >= redactBox.top - 0.005f &&
                pathBounds.bottom <= redactBox.bottom + 0.005f)
    }

    private fun cloneFormXObject(
        doc: PDDocument,
        source: PDFormXObject,
        rewrittenOps: List<ParsedOp>,
        isolatedResources: PDResources? = null
    ): PDFormXObject {
        val stream = PDStream(doc)
        stream.createOutputStream(COSName.FLATE_DECODE).use { os ->
            val writer = ContentStreamWriter(os)
            for (op in rewrittenOps) {
                if (op.operands.isNotEmpty()) writer.writeTokens(op.operands)
                writer.writeTokens(op.operator)
            }
        }
        val clone = PDFormXObject(stream)
        val srcDict = source.cosObject
        clone.cosObject.setItem(COSName.BBOX, srcDict.getItem(COSName.BBOX))
        clone.cosObject.setItem(COSName.MATRIX, srcDict.getItem(COSName.MATRIX))
        val resToAttach = isolatedResources ?: source.resources
        resToAttach?.let { clone.resources = it }
        return clone
    }

    private fun groupTokensIntoOps(tokens: List<Any>): List<ParsedOp> {
        val ops = mutableListOf<ParsedOp>()
        val operands = mutableListOf<COSBase>()
        for (token in tokens) {
            if (token is Operator) {
                ops += ParsedOp(operands.toList(), token)
                operands.clear()
            } else if (token is COSBase) {
                operands += token
            }
        }
        return ops
    }

    private fun List<COSBase>.floatAt(index: Int): Float =
        (getOrNull(index) as? COSNumber)?.floatValue() ?: 0f

    private fun matrixFromOperands(operands: List<COSBase>): Matrix = Matrix(
        operands.floatAt(0),
        operands.floatAt(1),
        operands.floatAt(2),
        operands.floatAt(3),
        operands.floatAt(4),
        operands.floatAt(5)
    )
}
