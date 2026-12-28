package com.example.screens

import androidx.annotation.DrawableRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.R
import com.example.ui.components.CandyIcons
import com.example.ui.theme.CandyBlue
import com.example.ui.theme.CandyCoral
import com.example.ui.theme.CandyCyan
import com.example.ui.theme.CandyLavender
import com.example.ui.theme.CandyMint
import com.example.ui.theme.CandyPink
import com.example.ui.theme.CandyYellow

enum class ToolCategory(val label: String) {
    ALL("All"),
    CONVERT("Convert"),
    ORGANIZE("Organize"),
    EDIT("Edit"),
    SECURITY("Security")
}

data class FlippToolEntry(
    val screenKey: String,
    val title: String,
    val shortTitle: String,
    val description: String,
    val badge: String,
    val candyColor: Color,
    val icon: ImageVector,
    @DrawableRes val iconRes: Int,
    val category: ToolCategory,
    val monogram: String? = null
)

/**
 * Canonical catalog of all 17 offline Flipp PDF & Image tools.
 * Colors, ordering, and descriptions match Stitch Files 03 & 04 with honest capabilities (D4–D9).
 */
object FlippToolCatalog {

    val compressPdf = FlippToolEntry(
        screenKey = "compress_pdf",
        title = "Compress PDF",
        shortTitle = "Compress PDF",
        description = "Compress PDF images or streams locally and view actual size savings.",
        badge = "COMPRESS",
        candyColor = CandyYellow,
        icon = CandyIcons.Compress,
        iconRes = R.drawable.ic_tool_compress,
        category = ToolCategory.ORGANIZE
    )

    val pdfToImages = FlippToolEntry(
        screenKey = "pdf_png",
        title = "PDF to Images",
        shortTitle = "PDF to Images",
        description = "Export PDF pages as crisp PNG or JPG images at 1x, 2x, or 3x resolution.",
        badge = "PDF → IMG",
        candyColor = CandyPink,
        icon = CandyIcons.Image,
        iconRes = R.drawable.ic_tool_image,
        category = ToolCategory.CONVERT
    )

    val pdfToWord = FlippToolEntry(
        screenKey = "pdf_word",
        title = "PDF to Word",
        shortTitle = "PDF to Word",
        description = "Convert digital and scanned PDFs into editable Word (.docx) documents offline.",
        badge = "PDF → DOCX",
        candyColor = CandyBlue,
        icon = CandyIcons.Description,
        iconRes = R.drawable.ic_tool_document,
        category = ToolCategory.CONVERT,
        monogram = "W"
    )

    val mergePdf = FlippToolEntry(
        screenKey = "merge_pdf",
        title = "Merge PDFs",
        shortTitle = "Merge PDFs",
        description = "Combine multiple PDF documents into a single file in your preferred order.",
        badge = "MERGE",
        candyColor = CandyMint,
        icon = CandyIcons.Layers,
        iconRes = R.drawable.ic_tool_merge,
        category = ToolCategory.ORGANIZE
    )

    val pdfToText = FlippToolEntry(
        screenKey = "pdf_text",
        title = "PDF to Text",
        shortTitle = "PDF to Text",
        description = "Extract selectable PDF text or recognize scanned PDFs and photos offline.",
        badge = "PDF → TXT",
        candyColor = CandyLavender,
        icon = CandyIcons.TextSnippet,
        iconRes = R.drawable.ic_tool_paste_text,
        category = ToolCategory.CONVERT
    )

    val splitPdf = FlippToolEntry(
        screenKey = "split_pdf",
        title = "Split PDF",
        shortTitle = "Split PDF",
        description = "Extract a page range or individual pages into a new PDF file.",
        badge = "SPLIT",
        candyColor = CandyBlue,
        icon = CandyIcons.CallSplit,
        iconRes = R.drawable.ic_tool_split,
        category = ToolCategory.ORGANIZE
    )

    val protectPdf = FlippToolEntry(
        screenKey = "protect_pdf",
        title = "Protect PDF",
        shortTitle = "Protect PDF",
        description = "Lock a PDF with on-device AES-256 password encryption.",
        badge = "PROTECT",
        candyColor = CandyYellow,
        icon = Icons.Rounded.Lock,
        iconRes = R.drawable.ic_tool_lock,
        category = ToolCategory.SECURITY
    )

    val addWatermark = FlippToolEntry(
        screenKey = "add_watermark",
        title = "Add Watermark",
        shortTitle = "Add Watermark",
        description = "Stamp custom text on PDFs or text and logo watermarks on images offline.",
        badge = "WATERMARK",
        candyColor = CandyPink,
        icon = CandyIcons.Approval,
        iconRes = R.drawable.ic_tool_watermark,
        category = ToolCategory.EDIT
    )

    val rearrangePdf = FlippToolEntry(
        screenKey = "rearrange_pdf",
        title = "Rearrange PDF",
        shortTitle = "Rearrange PDF",
        description = "Reorder and organize PDF pages visually on your device.",
        badge = "REORDER",
        candyColor = CandyMint,
        icon = CandyIcons.SwapVert,
        iconRes = R.drawable.ic_tool_reorder,
        category = ToolCategory.ORGANIZE
    )

    val deletePages = FlippToolEntry(
        screenKey = "delete_pdf",
        title = "Delete Pages",
        shortTitle = "Delete Pages",
        description = "Select and remove unwanted pages to export a cleaner PDF.",
        badge = "DELETE",
        candyColor = CandyCoral,
        icon = Icons.Rounded.Delete,
        iconRes = R.drawable.ic_tool_delete_pages,
        category = ToolCategory.ORGANIZE
    )

    val editPdf = FlippToolEntry(
        screenKey = "edit_pdf",
        title = "Edit PDF",
        shortTitle = "Edit PDF",
        description = "Draw, highlight, add shapes, and place text notes on PDF pages.",
        badge = "EDIT",
        candyColor = CandyLavender,
        icon = Icons.Rounded.Edit,
        iconRes = R.drawable.ic_tool_edit,
        category = ToolCategory.EDIT
    )

    val signPdf = FlippToolEntry(
        screenKey = "sign_pdf",
        title = "Sign PDF",
        shortTitle = "Sign PDF",
        description = "Draw, type, or upload a signature and place it directly onto any page.",
        badge = "SIGN",
        candyColor = CandyCyan,
        icon = CandyIcons.Draw,
        iconRes = R.drawable.ic_tool_sign_edit,
        category = ToolCategory.SECURITY
    )

    // Companion utilities preserved in Tools Directory & Search (Phase 8 alignment)
    val imagesToPdf = FlippToolEntry(
        screenKey = "image_pdf",
        title = "Images to PDF",
        shortTitle = "Images to PDF",
        description = "Combine multiple PNG or JPG photos into a single PDF document.",
        badge = "IMG → PDF",
        candyColor = CandyBlue,
        icon = CandyIcons.Image,
        iconRes = R.drawable.ic_tool_image,
        category = ToolCategory.CONVERT
    )

    val pdfScanner = FlippToolEntry(
        screenKey = "pdf_scanner",
        title = "PDF Scanner",
        shortTitle = "PDF Scanner",
        description = "Scan paper pages with auto-crop, enhance, annotate, and export A4 PDFs.",
        badge = "SCAN → PDF",
        candyColor = CandyYellow,
        icon = CandyIcons.DocumentScanner,
        iconRes = R.drawable.ic_tool_pdf_doc,
        category = ToolCategory.CONVERT
    )

    val unlockPdf = FlippToolEntry(
        screenKey = "unlock_pdf",
        title = "Unlock PDF",
        shortTitle = "Unlock PDF",
        description = "Remove password encryption locally using your existing password.",
        badge = "UNLOCK",
        candyColor = CandyMint,
        icon = CandyIcons.LockOpen,
        iconRes = R.drawable.ic_tool_unlock,
        category = ToolCategory.SECURITY
    )

    val addPageNumbers = FlippToolEntry(
        screenKey = "add_page_num",
        title = "Add Page Numbers",
        shortTitle = "Page Numbers",
        description = "Stamp clean page numbers at any corner or margin across pages.",
        badge = "PAGES",
        candyColor = CandyYellow,
        icon = CandyIcons.Numbers,
        iconRes = R.drawable.ic_tool_page_numbers,
        category = ToolCategory.EDIT
    )

    val textToPdf = FlippToolEntry(
        screenKey = "text_pdf",
        title = "Text to PDF",
        shortTitle = "Text to PDF",
        description = "Turn plain typed or pasted text into a formatted PDF document.",
        badge = "TXT → PDF",
        candyColor = CandyPink,
        icon = CandyIcons.TextSnippet,
        iconRes = R.drawable.ic_tool_pdf_doc,
        category = ToolCategory.CONVERT
    )

    /** 2x2 Quick-Access Grid on Home Screen (Stitch File 03) */
    val quickAccessTools: List<FlippToolEntry> = listOf(
        compressPdf,
        pdfToImages,
        pdfToWord,
        mergePdf
    )

    /** 4x2 All Tools Preview Grid on Home Screen (Stitch File 03) */
    val homePreviewTools: List<FlippToolEntry> = listOf(
        pdfToText,
        splitPdf,
        protectPdf,
        addWatermark,
        rearrangePdf,
        deletePages,
        editPdf,
        signPdf
    )

    /** Complete 17-Tool Directory (Tools Tab + Search) */
    val allTools: List<FlippToolEntry> = quickAccessTools + homePreviewTools + listOf(
        imagesToPdf,
        pdfScanner,
        unlockPdf,
        addPageNumbers,
        textToPdf
    )
}
