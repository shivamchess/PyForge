package dev.pyforge.ide.core.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Custom crisp geometric vector icons (24x24, 1.75dp stroke) matching
 * precision hardware/developer tools. Zero emojis used as UI icons.
 */
object PyForgeIcons {
    private fun strokeIcon(
        name: String,
        strokeWidth: Float = 1.8f,
        block: ImageVector.Builder.() -> Unit,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply(block).build()

    private fun ImageVector.Builder.strokePath(
        width: Float = 1.8f,
        fill: Color? = null,
        block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit,
    ) {
        path(
            fill = fill?.let { SolidColor(it) },
            stroke = SolidColor(Color.White),
            strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathFillType = PathFillType.NonZero,
            pathBuilder = block,
        )
    }

    val Home: ImageVector by lazy {
        strokeIcon("Home") {
            strokePath {
                moveTo(3f, 10.5f); lineTo(12f, 3f); lineTo(21f, 10.5f)
                moveTo(5f, 9.5f); lineTo(5f, 20f); lineTo(19f, 20f); lineTo(19f, 9.5f)
                moveTo(9.5f, 20f); lineTo(9.5f, 13.5f); lineTo(14.5f, 13.5f); lineTo(14.5f, 20f)
            }
        }
    }

    val Code: ImageVector by lazy {
        strokeIcon("Code") {
            strokePath {
                moveTo(8f, 7f); lineTo(3f, 12f); lineTo(8f, 17f)
                moveTo(16f, 7f); lineTo(21f, 12f); lineTo(16f, 17f)
                moveTo(13.5f, 5f); lineTo(10.5f, 19f)
            }
        }
    }

    val Terminal: ImageVector by lazy {
        strokeIcon("Terminal") {
            strokePath {
                moveTo(3f, 5f); lineTo(21f, 5f); lineTo(21f, 19f); lineTo(3f, 19f); close()
                moveTo(7f, 10f); lineTo(10f, 12.5f); lineTo(7f, 15f)
                moveTo(12.5f, 15f); lineTo(17f, 15f)
            }
        }
    }

    val Play: ImageVector by lazy {
        ImageVector.Builder("Play", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = SolidColor(Color.White),
                pathBuilder = {
                    moveTo(7f, 5f); lineTo(19f, 12f); lineTo(7f, 19f); close()
                },
            )
        }.build()
    }

    val Stop: ImageVector by lazy {
        ImageVector.Builder("Stop", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = SolidColor(Color.White),
                pathBuilder = {
                    moveTo(6f, 6f); lineTo(18f, 6f); lineTo(18f, 18f); lineTo(6f, 18f); close()
                },
            )
        }.build()
    }

    val Folder: ImageVector by lazy {
        strokeIcon("Folder") {
            strokePath {
                moveTo(3f, 6f); lineTo(9.5f, 6f); lineTo(11.5f, 8.5f); lineTo(21f, 8.5f)
                lineTo(21f, 19f); lineTo(3f, 19f); close()
            }
        }
    }

    val File: ImageVector by lazy {
        strokeIcon("File") {
            strokePath {
                moveTo(6f, 3f); lineTo(14.5f, 3f); lineTo(19f, 7.5f); lineTo(19f, 21f); lineTo(6f, 21f); close()
                moveTo(14.5f, 3f); lineTo(14.5f, 7.5f); lineTo(19f, 7.5f)
            }
        }
    }

    val PackageBox: ImageVector by lazy {
        strokeIcon("PackageBox") {
            strokePath {
                moveTo(12f, 2.5f); lineTo(20.5f, 7f); lineTo(20.5f, 17f); lineTo(12f, 21.5f)
                lineTo(3.5f, 17f); lineTo(3.5f, 7f); close()
                moveTo(3.5f, 7f); lineTo(12f, 11.5f); lineTo(20.5f, 7f)
                moveTo(12f, 11.5f); lineTo(12f, 21.5f)
            }
        }
    }

    val Snippet: ImageVector by lazy {
        strokeIcon("Snippet") {
            strokePath {
                moveTo(4f, 5f); lineTo(20f, 5f); lineTo(20f, 19f); lineTo(4f, 19f); close()
                moveTo(8f, 9.5f); lineTo(16f, 9.5f)
                moveTo(8f, 13f); lineTo(13f, 13f)
                moveTo(8f, 16f); lineTo(11f, 16f)
            }
        }
    }

    val Save: ImageVector by lazy {
        strokeIcon("Save") {
            strokePath {
                moveTo(5f, 3f); lineTo(16.5f, 3f); lineTo(20f, 6.5f); lineTo(20f, 20f); lineTo(5f, 20f); close()
                moveTo(8f, 3f); lineTo(8f, 8.5f); lineTo(15.5f, 8.5f); lineTo(15.5f, 3f)
                moveTo(8f, 20f); lineTo(8f, 13f); lineTo(17f, 13f); lineTo(17f, 20f)
            }
        }
    }

    val Undo: ImageVector by lazy {
        strokeIcon("Undo") {
            strokePath {
                moveTo(9f, 7f); lineTo(4f, 12f); lineTo(9f, 17f)
                moveTo(4f, 12f); lineTo(15f, 12f)
                arcTo(5f, 5f, 0f, false, true, 20f, 17f)
            }
        }
    }

    val Redo: ImageVector by lazy {
        strokeIcon("Redo") {
            strokePath {
                moveTo(15f, 7f); lineTo(20f, 12f); lineTo(15f, 17f)
                moveTo(20f, 12f); lineTo(9f, 12f)
                arcTo(5f, 5f, 0f, false, false, 4f, 17f)
            }
        }
    }

    val Search: ImageVector by lazy {
        strokeIcon("Search") {
            strokePath {
                moveTo(11f, 4f)
                arcTo(7f, 7f, 0f, true, true, 10.99f, 4f)
                moveTo(16.2f, 16.2f); lineTo(20.5f, 20.5f)
            }
        }
    }

    val Plus: ImageVector by lazy {
        strokeIcon("Plus") {
            strokePath {
                moveTo(12f, 5f); lineTo(12f, 19f)
                moveTo(5f, 12f); lineTo(19f, 12f)
            }
        }
    }

    val Close: ImageVector by lazy {
        strokeIcon("Close") {
            strokePath {
                moveTo(6f, 6f); lineTo(18f, 18f)
                moveTo(18f, 6f); lineTo(6f, 18f)
            }
        }
    }

    val Trash: ImageVector by lazy {
        strokeIcon("Trash") {
            strokePath {
                moveTo(4f, 7f); lineTo(20f, 7f)
                moveTo(9f, 7f); lineTo(9f, 4f); lineTo(15f, 4f); lineTo(15f, 7f)
                moveTo(6.5f, 7f); lineTo(7.5f, 20f); lineTo(16.5f, 20f); lineTo(17.5f, 7f)
                moveTo(10f, 11f); lineTo(10f, 16.5f)
                moveTo(14f, 11f); lineTo(14f, 16.5f)
            }
        }
    }

    val Copy: ImageVector by lazy {
        strokeIcon("Copy") {
            strokePath {
                moveTo(9f, 9f); lineTo(20f, 9f); lineTo(20f, 20f); lineTo(9f, 20f); close()
                moveTo(5f, 15f); lineTo(4f, 15f); lineTo(4f, 4f); lineTo(15f, 4f); lineTo(15f, 5f)
            }
        }
    }

    val Edit: ImageVector by lazy {
        strokeIcon("Edit") {
            strokePath {
                moveTo(4f, 20f); lineTo(8f, 19f); lineTo(19.5f, 7.5f); lineTo(16.5f, 4.5f); lineTo(5f, 16f); close()
                moveTo(14f, 7f); lineTo(17f, 10f)
            }
        }
    }

    val Download: ImageVector by lazy {
        strokeIcon("Download") {
            strokePath {
                moveTo(12f, 4f); lineTo(12f, 15f)
                moveTo(7.5f, 10.5f); lineTo(12f, 15f); lineTo(16.5f, 10.5f)
                moveTo(4f, 19f); lineTo(20f, 19f)
            }
        }
    }

    val Upload: ImageVector by lazy {
        strokeIcon("Upload") {
            strokePath {
                moveTo(12f, 15f); lineTo(12f, 4f)
                moveTo(7.5f, 8.5f); lineTo(12f, 4f); lineTo(16.5f, 8.5f)
                moveTo(4f, 19f); lineTo(20f, 19f)
            }
        }
    }

    val Share: ImageVector by lazy {
        strokeIcon("Share") {
            strokePath {
                moveTo(12f, 15f); lineTo(12f, 3.5f)
                moveTo(8f, 7.5f); lineTo(12f, 3.5f); lineTo(16f, 7.5f)
                moveTo(5f, 12f); lineTo(5f, 20f); lineTo(19f, 20f); lineTo(19f, 12f)
            }
        }
    }

    val Plot: ImageVector by lazy {
        strokeIcon("Plot") {
            strokePath {
                moveTo(4f, 4f); lineTo(4f, 20f); lineTo(20f, 20f)
                moveTo(7f, 16f); lineTo(10.5f, 11f); lineTo(14f, 13.5f); lineTo(19f, 7f)
            }
        }
    }

    val Globe: ImageVector by lazy {
        strokeIcon("Globe") {
            strokePath {
                moveTo(12f, 3f); arcTo(9f, 9f, 0f, true, true, 11.99f, 3f)
                moveTo(3f, 12f); lineTo(21f, 12f)
                moveTo(12f, 3f); curveTo(15f, 6.5f, 15f, 17.5f, 12f, 21f)
                moveTo(12f, 3f); curveTo(9f, 6.5f, 9f, 17.5f, 12f, 21f)
            }
        }
    }

    val Cpu: ImageVector by lazy {
        strokeIcon("Cpu") {
            strokePath {
                moveTo(7f, 7f); lineTo(17f, 7f); lineTo(17f, 17f); lineTo(7f, 17f); close()
                moveTo(10f, 10f); lineTo(14f, 10f); lineTo(14f, 14f); lineTo(10f, 14f); close()
                moveTo(9f, 3f); lineTo(9f, 7f); moveTo(15f, 3f); lineTo(15f, 7f)
                moveTo(9f, 17f); lineTo(9f, 21f); moveTo(15f, 17f); lineTo(15f, 21f)
                moveTo(3f, 9f); lineTo(7f, 9f); moveTo(3f, 15f); lineTo(7f, 15f)
                moveTo(17f, 9f); lineTo(21f, 9f); moveTo(17f, 15f); lineTo(21f, 15f)
            }
        }
    }

    val Check: ImageVector by lazy {
        strokeIcon("Check") {
            strokePath {
                moveTo(5f, 12.5f); lineTo(9.5f, 17f); lineTo(19f, 7f)
            }
        }
    }

    val Warning: ImageVector by lazy {
        strokeIcon("Warning") {
            strokePath {
                moveTo(12f, 3.5f); lineTo(21f, 19.5f); lineTo(3f, 19.5f); close()
                moveTo(12f, 9.5f); lineTo(12f, 14f)
                moveTo(12f, 16.8f); lineTo(12f, 17f)
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        strokeIcon("ChevronRight") {
            strokePath { moveTo(9f, 6f); lineTo(15f, 12f); lineTo(9f, 18f) }
        }
    }

    val ChevronDown: ImageVector by lazy {
        strokeIcon("ChevronDown") {
            strokePath { moveTo(6f, 9f); lineTo(12f, 15f); lineTo(18f, 9f) }
        }
    }

    val ArrowUp: ImageVector by lazy {
        strokeIcon("ArrowUp") {
            strokePath { moveTo(12f, 19f); lineTo(12f, 5f); moveTo(6.5f, 10.5f); lineTo(12f, 5f); lineTo(17.5f, 10.5f) }
        }
    }

    val ArrowDown: ImageVector by lazy {
        strokeIcon("ArrowDown") {
            strokePath { moveTo(12f, 5f); lineTo(12f, 19f); moveTo(6.5f, 13.5f); lineTo(12f, 19f); lineTo(17.5f, 13.5f) }
        }
    }

    val ArrowLeft: ImageVector by lazy {
        strokeIcon("ArrowLeft") {
            strokePath { moveTo(19f, 12f); lineTo(5f, 12f); moveTo(10.5f, 6.5f); lineTo(5f, 12f); lineTo(10.5f, 17.5f) }
        }
    }

    val ExternalLink: ImageVector by lazy {
        strokeIcon("ExternalLink") {
            strokePath {
                moveTo(14f, 4f); lineTo(20f, 4f); lineTo(20f, 10f)
                moveTo(20f, 4f); lineTo(10.5f, 13.5f)
                moveTo(18f, 13f); lineTo(18f, 20f); lineTo(4f, 20f); lineTo(4f, 6f); lineTo(11f, 6f)
            }
        }
    }

    val Refresh: ImageVector by lazy {
        strokeIcon("Refresh") {
            strokePath {
                moveTo(20f, 12f); arcTo(8f, 8f, 0f, true, true, 17.5f, 6.2f)
                moveTo(20f, 4f); lineTo(20f, 8.5f); lineTo(15.5f, 8.5f)
            }
        }
    }

    val Info: ImageVector by lazy {
        strokeIcon("Info") {
            strokePath {
                moveTo(12f, 3f); arcTo(9f, 9f, 0f, true, true, 11.99f, 3f)
                moveTo(12f, 11f); lineTo(12f, 16.5f)
                moveTo(12f, 7.7f); lineTo(12f, 8f)
            }
        }
    }

    val Settings: ImageVector by lazy {
        strokeIcon("Settings") {
            strokePath {
                moveTo(12f, 8.5f); arcTo(3.5f, 3.5f, 0f, true, true, 11.99f, 8.5f)
                moveTo(12f, 3f); lineTo(12f, 5.5f)
                moveTo(12f, 18.5f); lineTo(12f, 21f)
                moveTo(3f, 12f); lineTo(5.5f, 12f)
                moveTo(18.5f, 12f); lineTo(21f, 12f)
                moveTo(5.6f, 5.6f); lineTo(7.4f, 7.4f)
                moveTo(16.6f, 16.6f); lineTo(18.4f, 18.4f)
                moveTo(18.4f, 5.6f); lineTo(16.6f, 7.4f)
                moveTo(7.4f, 16.6f); lineTo(5.6f, 18.4f)
            }
        }
    }

    val Turtle: ImageVector by lazy {
        strokeIcon("Turtle") {
            strokePath {
                moveTo(12f, 6f); arcTo(4.5f, 6f, 0f, true, true, 11.99f, 6f)
                moveTo(12f, 4f); lineTo(12f, 6f)
                moveTo(7.5f, 9f); lineTo(5f, 7.5f)
                moveTo(16.5f, 9f); lineTo(19f, 7.5f)
                moveTo(7.5f, 15f); lineTo(5f, 16.5f)
                moveTo(16.5f, 15f); lineTo(19f, 16.5f)
                moveTo(12f, 18f); lineTo(12f, 20.5f)
            }
        }
    }

    val Shield: ImageVector by lazy {
        strokeIcon("Shield") {
            strokePath {
                moveTo(12f, 3f); lineTo(19.5f, 6f); lineTo(19.5f, 12f)
                curveTo(19.5f, 16.5f, 16f, 19.5f, 12f, 21f)
                curveTo(8f, 19.5f, 4.5f, 16.5f, 4.5f, 12f)
                lineTo(4.5f, 6f); close()
                moveTo(9f, 12f); lineTo(11f, 14f); lineTo(15.5f, 9.5f)
            }
        }
    }

    val Layers: ImageVector by lazy {
        strokeIcon("Layers") {
            strokePath {
                moveTo(12f, 3.5f); lineTo(20.5f, 8f); lineTo(12f, 12.5f); lineTo(3.5f, 8f); close()
                moveTo(3.5f, 12f); lineTo(12f, 16.5f); lineTo(20.5f, 12f)
                moveTo(3.5f, 16f); lineTo(12f, 20.5f); lineTo(20.5f, 16f)
            }
        }
    }

    val Replace: ImageVector by lazy {
        strokeIcon("Replace") {
            strokePath {
                moveTo(5f, 8f); lineTo(16f, 8f)
                moveTo(13f, 5f); lineTo(16f, 8f); lineTo(13f, 11f)
                moveTo(19f, 16f); lineTo(8f, 16f)
                moveTo(11f, 13f); lineTo(8f, 16f); lineTo(11f, 19f)
            }
        }
    }
}
