package com.example.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Bundled, 100% offline Material Symbols-aligned vector icons for Flipp's Candy Brutalism UI.
 * Avoids network font/icon dependencies and avoids adding heavy icon libraries to the APK.
 */
object CandyIcons {

    private fun buildIcon(
        name: String,
        block: ImageVector.Builder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply(block).build()

    val Compress: ImageVector by lazy {
        buildIcon("Compress") {
            path(fill = SolidColor(Color.Black)) {
                // Top arrow pointing down
                moveTo(11f, 2f); horizontalLineTo(13f); verticalLineTo(5.17f)
                lineTo(14.59f, 3.58f); lineTo(16f, 5f); lineTo(12f, 9f); lineTo(8f, 5f)
                lineTo(9.41f, 3.59f); lineTo(11f, 5.17f); close()
                // Center horizontal compression bars
                moveTo(4f, 10f); horizontalLineTo(20f); verticalLineTo(11.8f); horizontalLineTo(4f); close()
                moveTo(4f, 13.2f); horizontalLineTo(20f); verticalLineTo(15f); horizontalLineTo(4f); close()
                // Bottom arrow pointing up
                moveTo(12f, 16f); lineTo(16f, 20f); lineTo(14.59f, 21.41f)
                lineTo(13f, 19.83f); verticalLineTo(22f); horizontalLineTo(11f)
                verticalLineTo(19.83f); lineTo(9.41f, 21.41f); lineTo(8f, 20f); close()
            }
        }
    }

    val Image: ImageVector by lazy {
        buildIcon("Image") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(5f, 21f); curveTo(3.9f, 21f, 3f, 20.1f, 3f, 19f)
                verticalLineTo(5f); curveTo(3f, 3.9f, 3.9f, 3f, 5f, 3f)
                horizontalLineTo(19f); curveTo(20.1f, 3f, 21f, 3.9f, 21f, 5f)
                verticalLineTo(19f); curveTo(21f, 20.1f, 20.1f, 21f, 19f, 21f); close()
                moveTo(5f, 19f); horizontalLineTo(19f); verticalLineTo(5f); horizontalLineTo(5f); close()
                moveTo(6f, 17f); horizontalLineTo(18f); lineTo(14.25f, 12f); lineTo(11.25f, 16f)
                lineTo(9f, 13f); close()
            }
        }
    }

    val Description: ImageVector by lazy {
        buildIcon("Description") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(8f, 18f); horizontalLineTo(16f); verticalLineTo(16f); horizontalLineTo(8f); close()
                moveTo(8f, 14f); horizontalLineTo(16f); verticalLineTo(12f); horizontalLineTo(8f); close()
                moveTo(6f, 22f); curveTo(4.9f, 22f, 4f, 21.1f, 4f, 20f)
                verticalLineTo(4f); curveTo(4f, 2.9f, 4.9f, 2f, 6f, 2f)
                horizontalLineTo(14f); lineTo(20f, 8f); verticalLineTo(20f)
                curveTo(20f, 21.1f, 19.1f, 22f, 18f, 22f); close()
                moveTo(13f, 9f); verticalLineTo(4f); horizontalLineTo(6f); verticalLineTo(20f)
                horizontalLineTo(18f); verticalLineTo(9f); close()
            }
        }
    }

    val Layers: ImageVector by lazy {
        buildIcon("Layers") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 21.05f); lineTo(3f, 14.05f); lineTo(4.65f, 12.8f)
                lineTo(12f, 18.5f); lineTo(19.35f, 12.8f); lineTo(21f, 14.05f); close()
                moveTo(12f, 16f); lineTo(3f, 9f); lineTo(12f, 2f); lineTo(21f, 9f); close()
                moveTo(12f, 13.45f); lineTo(17.75f, 9f); lineTo(12f, 4.55f); lineTo(6.25f, 9f); close()
            }
        }
    }

    val TextSnippet: ImageVector by lazy {
        buildIcon("TextSnippet") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(5f, 21f); curveTo(3.9f, 21f, 3f, 20.1f, 3f, 19f)
                verticalLineTo(5f); curveTo(3f, 3.9f, 3.9f, 3f, 5f, 3f)
                horizontalLineTo(15f); lineTo(21f, 9f); verticalLineTo(19f)
                curveTo(21f, 20.1f, 20.1f, 21f, 19f, 21f); close()
                moveTo(5f, 19f); horizontalLineTo(19f); verticalLineTo(9.85f)
                lineTo(14.15f, 5f); horizontalLineTo(5f); close()
                moveTo(7f, 17f); horizontalLineTo(17f); verticalLineTo(15f); horizontalLineTo(7f); close()
                moveTo(7f, 13f); horizontalLineTo(17f); verticalLineTo(11f); horizontalLineTo(7f); close()
                moveTo(7f, 9f); horizontalLineTo(12f); verticalLineTo(7f); horizontalLineTo(7f); close()
            }
        }
    }

    val CallSplit: ImageVector by lazy {
        buildIcon("CallSplit") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(14f, 4f); lineTo(16.29f, 6.29f); lineTo(13.41f, 9.17f)
                lineTo(14.83f, 10.59f); lineTo(17.71f, 7.71f); lineTo(20f, 10f)
                verticalLineTo(4f); close()
                moveTo(10f, 4f); horizontalLineTo(4f); verticalLineTo(10f)
                lineTo(6.29f, 7.71f); lineTo(11f, 12.41f); verticalLineTo(20f)
                horizontalLineTo(13f); verticalLineTo(11.59f); lineTo(7.71f, 6.29f); close()
            }
        }
    }

    val LockOpen: ImageVector by lazy {
        buildIcon("LockOpen") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(18f, 8f); horizontalLineTo(17f); verticalLineTo(6f)
                curveTo(17f, 3.24f, 14.76f, 1f, 12f, 1f)
                curveTo(9.72f, 1f, 7.8f, 2.53f, 7.2f, 4.62f); lineTo(9.12f, 5.18f)
                curveTo(9.48f, 3.92f, 10.64f, 3f, 12f, 3f)
                curveTo(13.66f, 3f, 15f, 4.34f, 15f, 6f); verticalLineTo(8f)
                horizontalLineTo(6f); curveTo(4.9f, 8f, 4f, 8.9f, 4f, 10f)
                verticalLineTo(20f); curveTo(4f, 21.1f, 4.9f, 22f, 6f, 22f)
                horizontalLineTo(18f); curveTo(19.1f, 22f, 20f, 21.1f, 20f, 20f)
                verticalLineTo(10f); curveTo(20f, 8.9f, 19.1f, 8f, 18f, 8f); close()
                moveTo(18f, 20f); horizontalLineTo(6f); verticalLineTo(10f)
                horizontalLineTo(18f); close()
                moveTo(12f, 17f); curveTo(13.1f, 17f, 14f, 16.1f, 14f, 15f)
                curveTo(14f, 13.9f, 13.1f, 13f, 12f, 13f)
                curveTo(10.9f, 13f, 10f, 13.9f, 10f, 15f)
                curveTo(10f, 16.1f, 10.9f, 17f, 12f, 17f); close()
            }
        }
    }

    val Approval: ImageVector by lazy {
        buildIcon("Approval") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(4f, 16f); verticalLineTo(22f); horizontalLineTo(20f); verticalLineTo(16f)
                curveTo(20f, 14.9f, 19.1f, 14f, 18f, 14f); horizontalLineTo(6f)
                curveTo(4.9f, 14f, 4f, 14.9f, 4f, 16f); close()
                moveTo(18f, 18f); horizontalLineTo(6f); verticalLineTo(16f); horizontalLineTo(18f); close()
                moveTo(12f, 2f); curveTo(9.24f, 2f, 7f, 4.24f, 7f, 7f)
                lineTo(12f, 14f); lineTo(17f, 7f); curveTo(17f, 4.24f, 14.76f, 2f, 12f, 2f); close()
                moveTo(12f, 10.6f); lineTo(9.2f, 6.7f)
                curveTo(9.35f, 5.18f, 10.55f, 4f, 12f, 4f)
                curveTo(13.45f, 4f, 14.65f, 5.18f, 14.8f, 6.7f); close()
            }
        }
    }

    val SwapVert: ImageVector by lazy {
        buildIcon("SwapVert") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(16f, 17.01f); verticalLineTo(10f); horizontalLineTo(14f)
                verticalLineTo(17.01f); horizontalLineTo(11f); lineTo(15f, 21f)
                lineTo(19f, 17.01f); close()
                moveTo(9f, 3f); lineTo(5f, 6.99f); horizontalLineTo(8f)
                verticalLineTo(14f); horizontalLineTo(10f); verticalLineTo(6.99f)
                horizontalLineTo(13f); close()
            }
        }
    }

    val Draw: ImageVector by lazy {
        buildIcon("Draw") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(18.85f, 10.39f); lineTo(17.44f, 8.98f); lineTo(14.61f, 11.81f)
                lineTo(16.02f, 13.22f); close()
                moveTo(13.2f, 13.22f); lineTo(11.79f, 14.63f); verticalLineTo(16.04f)
                horizontalLineTo(13.2f); lineTo(14.61f, 14.63f); close()
                moveTo(20.97f, 8.27f); lineTo(19.56f, 6.86f)
                curveTo(19.17f, 6.47f, 18.54f, 6.47f, 18.15f, 6.86f)
                lineTo(16.73f, 8.27f); lineTo(19.56f, 11.1f); lineTo(20.97f, 9.69f)
                curveTo(21.36f, 9.3f, 21.36f, 8.66f, 20.97f, 8.27f); close()
                moveTo(3f, 19f); curveTo(3f, 15.8f, 5.2f, 14f, 7.5f, 14f)
                curveTo(9.2f, 14f, 10.2f, 15f, 10.2f, 16.3f)
                curveTo(10.2f, 17.3f, 9.5f, 18f, 8.5f, 18f)
                curveTo(7.7f, 18f, 7.2f, 17.5f, 7.2f, 16.8f)
                horizontalLineTo(5.2f); curveTo(5.2f, 18.6f, 6.6f, 20f, 8.5f, 20f)
                horizontalLineTo(21f); verticalLineTo(18f); horizontalLineTo(11.6f)
                curveTo(11.95f, 17.45f, 12.2f, 16.85f, 12.2f, 16.2f)
                curveTo(12.2f, 13.8f, 10.2f, 12f, 7.5f, 12f)
                curveTo(4.2f, 12f, 1f, 14.6f, 1f, 19f); close()
            }
        }
    }

    val VerifiedUserFilled: ImageVector by lazy {
        buildIcon("VerifiedUserFilled") {
            path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) {
                moveTo(12f, 1f); lineTo(3f, 5f); verticalLineTo(11f)
                curveTo(3f, 16.55f, 6.84f, 21.74f, 12f, 23f)
                curveTo(17.16f, 21.74f, 21f, 16.55f, 21f, 11f)
                verticalLineTo(5f); close()
                moveTo(10.6f, 16.2f); lineTo(6.8f, 12.4f); lineTo(8.2f, 11f)
                lineTo(10.6f, 13.4f); lineTo(16.2f, 7.8f); lineTo(17.6f, 9.2f); close()
            }
        }
    }

    val GridView: ImageVector by lazy {
        buildIcon("GridView") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(3f, 11f); verticalLineTo(3f); horizontalLineTo(11f); verticalLineTo(11f); close()
                moveTo(5f, 9f); horizontalLineTo(9f); verticalLineTo(5f); horizontalLineTo(5f); close()
                moveTo(13f, 11f); verticalLineTo(3f); horizontalLineTo(21f); verticalLineTo(11f); close()
                moveTo(15f, 9f); horizontalLineTo(19f); verticalLineTo(5f); horizontalLineTo(15f); close()
                moveTo(3f, 21f); verticalLineTo(13f); horizontalLineTo(11f); verticalLineTo(21f); close()
                moveTo(5f, 19f); horizontalLineTo(9f); verticalLineTo(15f); horizontalLineTo(5f); close()
                moveTo(13f, 21f); verticalLineTo(13f); horizontalLineTo(21f); verticalLineTo(21f); close()
                moveTo(15f, 19f); horizontalLineTo(19f); verticalLineTo(15f); horizontalLineTo(15f); close()
            }
        }
    }

    val GridViewFilled: ImageVector by lazy {
        buildIcon("GridViewFilled") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(3f, 11f); verticalLineTo(3f); horizontalLineTo(11f); verticalLineTo(11f); close()
                moveTo(13f, 11f); verticalLineTo(3f); horizontalLineTo(21f); verticalLineTo(11f); close()
                moveTo(3f, 21f); verticalLineTo(13f); horizontalLineTo(11f); verticalLineTo(21f); close()
                moveTo(13f, 21f); verticalLineTo(13f); horizontalLineTo(21f); verticalLineTo(21f); close()
            }
        }
    }

    val ViewList: ImageVector by lazy {
        buildIcon("ViewList") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(3f, 5f); verticalLineTo(9f); horizontalLineTo(7f); verticalLineTo(5f); close()
                moveTo(9f, 5f); verticalLineTo(9f); horizontalLineTo(21f); verticalLineTo(5f); close()
                moveTo(3f, 10.5f); verticalLineTo(14.5f); horizontalLineTo(7f); verticalLineTo(10.5f); close()
                moveTo(9f, 10.5f); verticalLineTo(14.5f); horizontalLineTo(21f); verticalLineTo(10.5f); close()
                moveTo(3f, 16f); verticalLineTo(20f); horizontalLineTo(7f); verticalLineTo(16f); close()
                moveTo(9f, 16f); verticalLineTo(20f); horizontalLineTo(21f); verticalLineTo(16f); close()
            }
        }
    }

    val Folder: ImageVector by lazy {
        buildIcon("Folder") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(4f, 20f); curveTo(2.9f, 20f, 2f, 19.1f, 2f, 18f)
                verticalLineTo(6f); curveTo(2f, 4.9f, 2.9f, 4f, 4f, 4f)
                horizontalLineTo(10f); lineTo(12f, 6f); horizontalLineTo(20f)
                curveTo(21.1f, 6f, 22f, 6.9f, 22f, 8f); verticalLineTo(18f)
                curveTo(22f, 19.1f, 21.1f, 20f, 20f, 20f); close()
                moveTo(4f, 18f); horizontalLineTo(20f); verticalLineTo(8f)
                horizontalLineTo(11.17f); lineTo(9.17f, 6f); horizontalLineTo(4f); close()
            }
        }
    }

    val FolderFilled: ImageVector by lazy {
        buildIcon("FolderFilled") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(4f, 20f); curveTo(2.9f, 20f, 2f, 19.1f, 2f, 18f)
                verticalLineTo(6f); curveTo(2f, 4.9f, 2.9f, 4f, 4f, 4f)
                horizontalLineTo(10f); lineTo(12f, 6f); horizontalLineTo(20f)
                curveTo(21.1f, 6f, 22f, 6.9f, 22f, 8f); verticalLineTo(18f)
                curveTo(22f, 19.1f, 21.1f, 20f, 20f, 20f); close()
            }
        }
    }

    val WorkspacePremium: ImageVector by lazy {
        buildIcon("WorkspacePremium") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(9.68f, 13.69f); lineTo(12f, 11.93f); lineTo(14.31f, 13.69f)
                lineTo(13.43f, 10.97f); lineTo(15.75f, 9.25f); horizontalLineTo(12.91f)
                lineTo(12f, 6.5f); lineTo(11.09f, 9.25f); horizontalLineTo(8.25f)
                lineTo(10.56f, 10.97f); close()
                moveTo(20f, 10f); curveTo(20f, 5.58f, 16.42f, 2f, 12f, 2f)
                curveTo(7.58f, 2f, 4f, 5.58f, 4f, 10f)
                curveTo(4f, 12.03f, 4.76f, 13.87f, 6f, 15.28f)
                verticalLineTo(23f); lineTo(12f, 21f); lineTo(18f, 23f)
                verticalLineTo(15.28f); curveTo(19.24f, 13.87f, 20f, 12.03f, 20f, 10f); close()
                moveTo(12f, 4f); curveTo(15.31f, 4f, 18f, 6.69f, 18f, 10f)
                curveTo(18f, 13.31f, 15.31f, 16f, 12f, 16f)
                curveTo(8.69f, 16f, 6f, 13.31f, 6f, 10f)
                curveTo(6f, 6.69f, 8.69f, 4f, 12f, 4f); close()
                moveTo(12f, 19f); lineTo(8f, 20.02f); verticalLineTo(16.92f)
                curveTo(9.18f, 17.6f, 10.54f, 18f, 12f, 18f)
                curveTo(13.46f, 18f, 14.82f, 17.6f, 16f, 16.92f)
                verticalLineTo(20.02f); close()
            }
        }
    }

    val Numbers: ImageVector by lazy {
        buildIcon("Numbers") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(9f, 4f); lineTo(7f, 20f)
                moveTo(17f, 4f); lineTo(15f, 20f)
                moveTo(4f, 9f); horizontalLineTo(20f)
                moveTo(3f, 15f); horizontalLineTo(19f)
            }
        }
    }

    val DarkMode: ImageVector by lazy {
        buildIcon("DarkMode") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 3f); curveTo(7.03f, 3f, 3f, 7.03f, 3f, 12f)
                curveTo(3f, 16.97f, 7.03f, 21f, 12f, 21f)
                curveTo(16.97f, 21f, 21f, 16.97f, 21f, 12f)
                curveTo(21f, 11.54f, 20.96f, 11.08f, 20.9f, 10.64f)
                curveTo(19.92f, 12.01f, 18.32f, 12.9f, 16.5f, 12.9f)
                curveTo(13.52f, 12.9f, 11.1f, 10.48f, 11.1f, 7.5f)
                curveTo(11.1f, 5.69f, 11.99f, 4.08f, 13.36f, 3.1f)
                curveTo(12.92f, 3.04f, 12.46f, 3f, 12f, 3f); close()
            }
        }
    }

    val LightMode: ImageVector by lazy {
        buildIcon("LightMode") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 7f); curveTo(9.24f, 7f, 7f, 9.24f, 7f, 12f)
                curveTo(7f, 14.76f, 9.24f, 17f, 12f, 17f)
                curveTo(14.76f, 17f, 17f, 14.76f, 17f, 12f)
                curveTo(17f, 9.24f, 14.76f, 7f, 12f, 7f); close()
            }
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(12f, 2f); verticalLineTo(4f)
                moveTo(12f, 20f); verticalLineTo(22f)
                moveTo(4.93f, 4.93f); lineTo(6.34f, 6.34f)
                moveTo(17.66f, 17.66f); lineTo(19.07f, 19.07f)
                moveTo(2f, 12f); horizontalLineTo(4f)
                moveTo(20f, 12f); horizontalLineTo(22f)
                moveTo(4.93f, 19.07f); lineTo(6.34f, 17.66f)
                moveTo(17.66f, 6.34f); lineTo(19.07f, 4.93f)
            }
        }
    }

    val DocumentScanner: ImageVector by lazy {
        buildIcon("DocumentScanner") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                // Four viewfinder corners
                moveTo(3f, 7f); verticalLineTo(4f); horizontalLineTo(7f)
                moveTo(17f, 4f); horizontalLineTo(21f); verticalLineTo(7f)
                moveTo(3f, 17f); verticalLineTo(20f); horizontalLineTo(7f)
                moveTo(17f, 20f); horizontalLineTo(21f); verticalLineTo(17f)
                // Document lines inside
                moveTo(7f, 9f); horizontalLineTo(17f)
                moveTo(7f, 12.5f); horizontalLineTo(17f)
                moveTo(7f, 16f); horizontalLineTo(13f)
            }
        }
    }

    val CameraAlt: ImageVector by lazy {
        buildIcon("CameraAlt") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(9f, 3f); lineTo(7.17f, 5f); horizontalLineTo(4f)
                curveTo(2.9f, 5f, 2f, 5.9f, 2f, 7f); verticalLineTo(19f)
                curveTo(2f, 20.1f, 2.9f, 21f, 4f, 21f); horizontalLineTo(20f)
                curveTo(21.1f, 21f, 22f, 20.1f, 22f, 19f); verticalLineTo(7f)
                curveTo(22f, 5.9f, 21.1f, 5f, 20f, 5f); horizontalLineTo(16.83f)
                lineTo(15f, 3f); close()
                moveTo(12f, 18f); curveTo(9.24f, 18f, 7f, 15.76f, 7f, 13f)
                curveTo(7f, 10.24f, 9.24f, 8f, 12f, 8f)
                curveTo(14.76f, 8f, 17f, 10.24f, 17f, 13f)
                curveTo(17f, 15.76f, 14.76f, 18f, 12f, 18f); close()
            }
        }
    }

    val FlashOn: ImageVector by lazy {
        buildIcon("FlashOn") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(7f, 2f); verticalLineTo(13f); horizontalLineTo(10f)
                verticalLineTo(22f); lineTo(17f, 10f); horizontalLineTo(13f)
                lineTo(17f, 2f); close()
            }
        }
    }

    val FlashOff: ImageVector by lazy {
        buildIcon("FlashOff") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(17f, 10f); horizontalLineTo(13.39f); lineTo(15.67f, 12.28f); close()
                moveTo(17f, 2f); horizontalLineTo(7f); verticalLineTo(3.61f)
                lineTo(13.13f, 9.74f); close()
                moveTo(3.41f, 2.86f); lineTo(2f, 4.27f); lineTo(7f, 9.27f)
                verticalLineTo(13f); horizontalLineTo(10f); verticalLineTo(22f)
                lineTo(13.58f, 15.86f); lineTo(17.73f, 20f); lineTo(19.14f, 18.59f); close()
            }
        }
    }

    val Crop: ImageVector by lazy {
        buildIcon("Crop") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(7f, 3f); verticalLineTo(17f); horizontalLineTo(21f)
                moveTo(3f, 7f); horizontalLineTo(17f); verticalLineTo(21f)
            }
        }
    }

    val RotateRight: ImageVector by lazy {
        buildIcon("RotateRight") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(15.5f, 4.5f); lineTo(19.5f, 8.5f); lineTo(15.5f, 12.5f)
                moveTo(19f, 8.5f); horizontalLineTo(11f)
                curveTo(7.13f, 8.5f, 4f, 11.63f, 4f, 15.5f)
                curveTo(4f, 18.26f, 6.24f, 20.5f, 9f, 20.5f)
                horizontalLineTo(13f)
            }
        }
    }

    val Tune: ImageVector by lazy {
        buildIcon("Tune") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(3f, 6f); horizontalLineTo(21f)
                moveTo(3f, 12f); horizontalLineTo(21f)
                moveTo(3f, 18f); horizontalLineTo(21f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(9f, 3.5f); horizontalLineTo(11.5f); verticalLineTo(8.5f); horizontalLineTo(9f); close()
                moveTo(14f, 9.5f); horizontalLineTo(16.5f); verticalLineTo(14.5f); horizontalLineTo(14f); close()
                moveTo(7f, 15.5f); horizontalLineTo(9.5f); verticalLineTo(20.5f); horizontalLineTo(7f); close()
            }
        }
    }

    val Undo: ImageVector by lazy {
        buildIcon("Undo") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(9f, 7f); lineTo(4f, 12f); lineTo(9f, 17f)
                moveTo(4.5f, 12f); horizontalLineTo(14.5f)
                curveTo(17.54f, 12f, 20f, 14.46f, 20f, 17.5f)
                verticalLineTo(18f)
            }
        }
    }

    val Redo: ImageVector by lazy {
        buildIcon("Redo") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(15f, 7f); lineTo(20f, 12f); lineTo(15f, 17f)
                moveTo(19.5f, 12f); horizontalLineTo(9.5f)
                curveTo(6.46f, 12f, 4f, 14.46f, 4f, 17.5f)
                verticalLineTo(18f)
            }
        }
    }

    val ContentCopy: ImageVector by lazy {
        buildIcon("ContentCopy") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(9f, 9f); horizontalLineTo(20f); verticalLineTo(20f); horizontalLineTo(9f); close()
                moveTo(5f, 15f); horizontalLineTo(4f); verticalLineTo(4f); horizontalLineTo(15f); verticalLineTo(5f)
            }
        }
    }

    val Eraser: ImageVector by lazy {
        buildIcon("Eraser") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(15f, 5f); lineTo(20f, 10f); lineTo(11f, 19f); lineTo(6f, 19f); lineTo(4f, 17f); close()
                moveTo(11f, 19f); horizontalLineTo(20f)
            }
        }
    }

    val WaterDrop: ImageVector by lazy {
        buildIcon("WaterDrop") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 2f)
                curveTo(12f, 2f, 6f, 9.2f, 6f, 14f)
                curveTo(6f, 17.31f, 8.69f, 20f, 12f, 20f)
                curveTo(15.31f, 20f, 18f, 17.31f, 18f, 14f)
                curveTo(18f, 9.2f, 12f, 2f, 12f, 2f); close()
                moveTo(12f, 18f)
                curveTo(9.79f, 18f, 8f, 16.21f, 8f, 14f)
                curveTo(8f, 11.1f, 10.6f, 7.1f, 12f, 5.2f)
                curveTo(13.4f, 7.1f, 16f, 11.1f, 16f, 14f)
                curveTo(16f, 16.21f, 14.21f, 18f, 12f, 18f); close()
            }
        }
    }

    val Highlight: ImageVector by lazy {
        buildIcon("Highlight") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(15f, 4f); lineTo(20f, 9f); lineTo(11f, 18f); lineTo(6f, 13f); close()
                moveTo(6f, 13f); lineTo(4f, 19f); lineTo(10f, 17f)
                moveTo(4f, 21f); horizontalLineTo(20f)
            }
        }
    }

    val Shapes: ImageVector by lazy {
        buildIcon("Shapes") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3f); lineTo(18f, 12f); horizontalLineTo(6f); close()
                moveTo(4f, 15f); horizontalLineTo(11f); verticalLineTo(21f); horizontalLineTo(4f); close()
                moveTo(17.5f, 14.5f)
                curveTo(19.43f, 14.5f, 21f, 16.07f, 21f, 18f)
                curveTo(21f, 19.93f, 19.43f, 21.5f, 17.5f, 21.5f)
                curveTo(15.57f, 21.5f, 14f, 19.93f, 14f, 18f)
                curveTo(14f, 16.07f, 15.57f, 14.5f, 17.5f, 14.5f); close()
            }
        }
    }

    val TextFields: ImageVector by lazy {
        buildIcon("TextFields") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(2.5f, 4f); verticalLineTo(7f); horizontalLineTo(7.5f); verticalLineTo(19f)
                horizontalLineTo(10.5f); verticalLineTo(7f); horizontalLineTo(15.5f); verticalLineTo(4f); close()
                moveTo(21.5f, 9f); horizontalLineTo(12.5f); verticalLineTo(12f); horizontalLineTo(15.5f)
                verticalLineTo(19f); horizontalLineTo(18.5f); verticalLineTo(12f); horizontalLineTo(21.5f); close()
            }
        }
    }

    val Visibility: ImageVector by lazy {
        buildIcon("Visibility") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(2f, 12f)
                curveTo(4.5f, 7.5f, 8f, 5.5f, 12f, 5.5f)
                curveTo(16f, 5.5f, 19.5f, 7.5f, 22f, 12f)
                curveTo(19.5f, 16.5f, 16f, 18.5f, 12f, 18.5f)
                curveTo(8f, 18.5f, 4.5f, 16.5f, 2f, 12f); close()
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 9.5f)
                curveTo(13.38f, 9.5f, 14.5f, 10.62f, 14.5f, 12f)
                curveTo(14.5f, 13.38f, 13.38f, 14.5f, 12f, 14.5f)
                curveTo(10.62f, 14.5f, 9.5f, 13.38f, 9.5f, 12f)
                curveTo(9.5f, 10.62f, 10.62f, 9.5f, 12f, 9.5f); close()
            }
        }
    }

    val VisibilityOff: ImageVector by lazy {
        buildIcon("VisibilityOff") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3f, 3f); lineTo(21f, 21f)
                moveTo(9.9f, 5.8f)
                curveTo(10.58f, 5.6f, 11.28f, 5.5f, 12f, 5.5f)
                curveTo(16f, 5.5f, 19.5f, 7.5f, 22f, 12f)
                curveTo(21.1f, 13.6f, 20f, 14.9f, 18.7f, 15.9f)
                moveTo(14.1f, 18.2f)
                curveTo(13.42f, 18.4f, 12.72f, 18.5f, 12f, 18.5f)
                curveTo(8f, 18.5f, 4.5f, 16.5f, 2f, 12f)
                curveTo(3.1f, 10.1f, 4.5f, 8.6f, 6.1f, 7.5f)
            }
        }
    }

    val UploadFile: ImageVector by lazy {
        buildIcon("UploadFile") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(14f, 2f); horizontalLineTo(6f)
                curveTo(4.9f, 2f, 4f, 2.9f, 4f, 4f); verticalLineTo(20f)
                curveTo(4f, 21.1f, 4.9f, 22f, 6f, 22f); horizontalLineTo(18f)
                curveTo(19.1f, 22f, 20f, 21.1f, 20f, 20f); verticalLineTo(8f); close()
                moveTo(14f, 2f); verticalLineTo(8f); horizontalLineTo(20f)
                moveTo(12f, 18f); verticalLineTo(12f)
                moveTo(9f, 15f); lineTo(12f, 12f); lineTo(15f, 15f)
            }
        }
    }

    val Download: ImageVector by lazy {
        buildIcon("Download") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3f); verticalLineTo(15f)
                moveTo(7f, 10f); lineTo(12f, 15f); lineTo(17f, 10f)
                moveTo(4f, 19f); horizontalLineTo(20f)
            }
        }
    }

    val ShieldCheck: ImageVector by lazy {
        buildIcon("ShieldCheck") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 2f); lineTo(4f, 5.5f); verticalLineTo(11f)
                curveTo(4f, 16.2f, 7.4f, 20.8f, 12f, 22f)
                curveTo(16.6f, 20.8f, 20f, 16.2f, 20f, 11f); verticalLineTo(5.5f); close()
                moveTo(9f, 12f); lineTo(11f, 14f); lineTo(15.5f, 9.5f)
            }
        }
    }

    val DeleteSweep: ImageVector by lazy {
        buildIcon("DeleteSweep") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3f, 6f); horizontalLineTo(19f)
                moveTo(8f, 6f); verticalLineTo(4f); horizontalLineTo(14f); verticalLineTo(6f)
                moveTo(5f, 6f); lineTo(6f, 20f); horizontalLineTo(16f); lineTo(17f, 6f)
                moveTo(9.5f, 10.5f); verticalLineTo(16f)
                moveTo(12.5f, 10.5f); verticalLineTo(16f)
            }
        }
    }

    val DragHandle: ImageVector by lazy {
        buildIcon("DragHandle") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(4f, 9f); horizontalLineTo(20f)
                moveTo(4f, 15f); horizontalLineTo(20f)
            }
        }
    }

    val CloudOff: ImageVector by lazy {
        buildIcon("CloudOff") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3f, 3f); lineTo(21f, 21f)
                moveTo(19f, 18f); horizontalLineTo(7f)
                curveTo(4.79f, 18f, 3f, 16.21f, 3f, 14f)
                curveTo(3f, 11.9f, 4.6f, 10.17f, 6.65f, 10.01f)
                moveTo(9.4f, 6.2f)
                curveTo(10.2f, 5.45f, 11.3f, 5f, 12.5f, 5f)
                curveTo(15f, 5f, 17f, 7f, 17f, 9.5f)
                curveTo(19.2f, 9.7f, 21f, 11.55f, 21f, 13.8f)
                curveTo(21f, 14.8f, 20.6f, 15.7f, 20f, 16.4f)
            }
        }
    }

    val GitHub: ImageVector by lazy {
        buildIcon("GitHub") {
            path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) {
                moveTo(12f, 2f)
                curveTo(6.475f, 2f, 2f, 6.475f, 2f, 12f)
                curveTo(2f, 16.425f, 4.862f, 20.162f, 8.838f, 21.488f)
                curveTo(9.338f, 21.575f, 9.525f, 21.275f, 9.525f, 21.012f)
                curveTo(9.525f, 20.775f, 9.512f, 19.988f, 9.512f, 19.15f)
                curveTo(7f, 19.612f, 6.35f, 18.538f, 6.15f, 17.975f)
                curveTo(6.038f, 17.688f, 5.55f, 16.8f, 5.125f, 16.562f)
                curveTo(4.775f, 16.375f, 4.275f, 15.912f, 5.112f, 15.9f)
                curveTo(5.9f, 15.888f, 6.462f, 16.625f, 6.65f, 16.925f)
                curveTo(7.55f, 18.438f, 8.988f, 18.012f, 9.562f, 17.75f)
                curveTo(9.65f, 17.1f, 9.912f, 16.662f, 10.2f, 16.412f)
                curveTo(7.975f, 16.162f, 5.65f, 15.3f, 5.65f, 11.475f)
                curveTo(5.65f, 10.388f, 6.038f, 9.488f, 6.675f, 8.788f)
                curveTo(6.575f, 8.538f, 6.225f, 7.512f, 6.775f, 6.138f)
                curveTo(6.775f, 6.138f, 7.612f, 5.875f, 9.525f, 7.162f)
                curveTo(10.325f, 6.938f, 11.175f, 6.825f, 12.025f, 6.825f)
                curveTo(12.875f, 6.825f, 13.725f, 6.938f, 14.525f, 7.162f)
                curveTo(16.438f, 5.862f, 17.275f, 6.138f, 17.275f, 6.138f)
                curveTo(17.825f, 7.512f, 17.475f, 8.538f, 17.375f, 8.788f)
                curveTo(18.012f, 9.488f, 18.4f, 10.375f, 18.4f, 11.475f)
                curveTo(18.4f, 15.312f, 16.062f, 16.162f, 13.838f, 16.412f)
                curveTo(14.2f, 16.725f, 14.512f, 17.325f, 14.512f, 18.262f)
                curveTo(14.512f, 19.6f, 14.5f, 20.675f, 14.5f, 21.012f)
                curveTo(14.5f, 21.275f, 14.688f, 21.588f, 15.188f, 21.488f)
                curveTo(19.138f, 20.162f, 22f, 16.412f, 22f, 12f)
                curveTo(22f, 6.475f, 17.525f, 2f, 12f, 2f)
                close()
            }
        }
    }

    val XLogo: ImageVector by lazy {
        buildIcon("XLogo") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(18.244f, 3f)
                horizontalLineTo(21.552f)
                lineTo(14.325f, 11.26f)
                lineTo(22.827f, 21f)
                horizontalLineTo(16.17f)
                lineTo(10.956f, 14.878f)
                lineTo(4.99f, 21f)
                horizontalLineTo(1.68f)
                lineTo(9.41f, 12.164f)
                lineTo(1.254f, 3f)
                horizontalLineTo(8.08f)
                lineTo(12.793f, 8.594f)
                close()
                moveTo(17.083f, 19.172f)
                horizontalLineTo(18.916f)
                lineTo(7.084f, 4.732f)
                horizontalLineTo(5.117f)
                close()
            }
        }
    }

    val OpenInNew: ImageVector by lazy {
        buildIcon("OpenInNew") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(14f, 4f); horizontalLineTo(20f); verticalLineTo(10f)
                moveTo(20f, 4f); lineTo(10f, 14f)
                moveTo(18f, 14f); verticalLineTo(19f)
                curveTo(18f, 20.1f, 17.1f, 21f, 16f, 21f); horizontalLineTo(5f)
                curveTo(3.9f, 21f, 3f, 20.1f, 3f, 19f); verticalLineTo(8f)
                curveTo(3f, 6.9f, 3.9f, 6f, 5f, 6f); horizontalLineTo(10f)
            }
        }
    }
}
