package com.example.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
    SECURITY("Security"),
    EDIT("Edit")
}

data class FlippToolEntry(
    val screenKey: String,
    val title: String,
    val shortTitle: String,
    val description: String,
    val badge: String,
    val candyColor: Color,
    val icon: ImageVector,
    val category: ToolCategory
)

/**
 * Canonical catalog of all 16 offline Flipp PDF & Image tools.
 * Colors and icons match the Candy Brutalism Home specification.
 */
object FlippToolCatalog {

    val compressPdf = FlippToolEntry(
        screenKey = "compress_pdf",
        title = "Compress PDF",
        shortTitle = "Compress PDF",
        description = "Shrink PDF file size locally with smart quality presets.",
        badge = "COMPRESS",
        candyColor = CandyYellow,
        icon = CandyIcons.Compress,
        category = ToolCategory.ORGANIZE
    )

    val pdfToImages = FlippToolEntry(
        screenKey = "pdf_png",
        title = "PDF to Images",
        shortTitle = "PDF to Images",
        description = "Render every PDF page into crisp PNG or JPG images.",
        badge = "PDF → PNG",
        candyColor = CandyPink,
        icon = CandyIcons.Image,
        category = ToolCategory.CONVERT
    )

    val pdfToWord = FlippToolEntry(
        screenKey = "pdf_word",
        title = "PDF to Word",
        shortTitle = "PDF to Word",
        description = "Convert PDF text into an editable DOCX document.",
        badge = "PDF → DOCX",
        candyColor = CandyBlue,
        icon = CandyIcons.Description,
        category = ToolCategory.CONVERT
    )

    val mergePdf = FlippToolEntry(
        screenKey = "merge_pdf",
        title = "Merge PDFs",
        shortTitle = "Merge PDFs",
        description = "Combine multiple PDF documents into a single file.",
        badge = "MERGE",
        candyColor = CandyMint,
        icon = CandyIcons.Layers,
        category = ToolCategory.ORGANIZE
    )

    val pdfToText = FlippToolEntry(
        screenKey = "pdf_text",
        title = "PDF to Text",
        shortTitle = "PDF to Text",
        description = "Extract selectable text from any PDF document.",
        badge = "PDF → TXT",
        candyColor = CandyLavender,
        icon = CandyIcons.TextSnippet,
        category = ToolCategory.CONVERT
    )

    val splitPdf = FlippToolEntry(
        screenKey = "split_pdf",
        title = "Split PDF",
        shortTitle = "Split PDF",
        description = "Extract a page range or split into separate PDFs.",
        badge = "SPLIT",
        candyColor = CandyBlue,
        icon = CandyIcons.CallSplit,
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
        category = ToolCategory.SECURITY
    )

    val addWatermark = FlippToolEntry(
        screenKey = "add_watermark",
        title = "Add Watermark",
        shortTitle = "Add Watermark",
        description = "Stamp custom text or image watermarks across pages.",
        badge = "WATERMARK",
        candyColor = CandyPink,
        icon = CandyIcons.Approval,
        category = ToolCategory.EDIT
    )

    val rearrangePdf = FlippToolEntry(
        screenKey = "rearrange_pdf",
        title = "Rearrange PDF",
        shortTitle = "Rearrange PDF",
        description = "Reorder and organize PDF pages visually on-device.",
        badge = "REORDER",
        candyColor = CandyMint,
        icon = CandyIcons.SwapVert,
        category = ToolCategory.ORGANIZE
    )

    val deletePages = FlippToolEntry(
        screenKey = "delete_pdf",
        title = "Delete Pages",
        shortTitle = "Delete Pages",
        description = "Remove unwanted pages and export a clean PDF.",
        badge = "DELETE",
        candyColor = CandyCoral,
        icon = Icons.Rounded.Delete,
        category = ToolCategory.ORGANIZE
    )

    val editPdf = FlippToolEntry(
        screenKey = "edit_pdf",
        title = "Edit PDF",
        shortTitle = "Edit PDF",
        description = "Draw, highlight, and annotate PDF pages directly.",
        badge = "EDIT",
        candyColor = CandyLavender,
        icon = Icons.Rounded.Edit,
        category = ToolCategory.EDIT
    )

    val signPdf = FlippToolEntry(
        screenKey = "sign_pdf",
        title = "Sign PDF",
        shortTitle = "Sign PDF",
        description = "Draw or type a signature and place it on any page.",
        badge = "SIGN",
        candyColor = CandyCyan,
        icon = CandyIcons.Draw,
        category = ToolCategory.SECURITY
    )

    // Remaining 4 tools surfaced in full Tools Directory & Search
    val imagesToPdf = FlippToolEntry(
        screenKey = "image_pdf",
        title = "Images to PDF",
        shortTitle = "Images to PDF",
        description = "Combine multiple PNG or JPG photos into one PDF.",
        badge = "IMG → PDF",
        candyColor = CandyBlue,
        icon = CandyIcons.Image,
        category = ToolCategory.CONVERT
    )

    val unlockPdf = FlippToolEntry(
        screenKey = "unlock_pdf",
        title = "Unlock PDF",
        shortTitle = "Unlock PDF",
        description = "Remove password encryption locally with your password.",
        badge = "UNLOCK",
        candyColor = CandyMint,
        icon = CandyIcons.LockOpen,
        category = ToolCategory.SECURITY
    )

    val addPageNumbers = FlippToolEntry(
        screenKey = "add_page_num",
        title = "Add Page Numbers",
        shortTitle = "Page Numbers",
        description = "Stamp clean page numbers at any corner or margin.",
        badge = "PAGES",
        candyColor = CandyYellow,
        icon = CandyIcons.Numbers,
        category = ToolCategory.EDIT
    )

    val pdfScanner = FlippToolEntry(
        screenKey = "pdf_scanner",
        title = "PDF Scanner",
        shortTitle = "PDF Scanner",
        description = "Scan paper pages with auto edge detection, crop, enhance, annotate, and export A4 PDFs.",
        badge = "SCAN → PDF",
        candyColor = CandyYellow,
        icon = CandyIcons.DocumentScanner,
        category = ToolCategory.CONVERT
    )

    val textToPdf = FlippToolEntry(
        screenKey = "text_pdf",
        title = "Text to PDF",
        shortTitle = "Text to PDF",
        description = "Turn plain typed or pasted text into a formatted PDF.",
        badge = "TXT → PDF",
        candyColor = CandyPink,
        icon = CandyIcons.TextSnippet,
        category = ToolCategory.CONVERT
    )

    /** 2x2 Quick-Access Grid on Home Screen (Document #2) */
    val quickAccessTools: List<FlippToolEntry> = listOf(
        compressPdf,
        pdfToImages,
        pdfToWord,
        mergePdf
    )

    /** 4x2 All Tools Preview Grid on Home Screen (Document #2) */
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
    val allTools: List<FlippToolEntry> = listOf(pdfScanner) + quickAccessTools + homePreviewTools + listOf(
        imagesToPdf,
        unlockPdf,
        addPageNumbers,
        textToPdf
    )
}
