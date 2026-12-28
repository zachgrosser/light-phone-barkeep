package com.zachgrosser.barkeep

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.dp
import com.thelightphone.sdk.ui.LightBarButtonDefaults
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.gridUnitsAsDp

// Light's icons don't include a bookmark, so this is ours, with the same line as their star. A top
// bar draws a custom icon as it is, without tinting it, so it takes the theme's color here.
@Composable
internal fun bookmarkPainter(filled: Boolean): Painter {
    val color = LightThemeTokens.colors.content
    val image = remember(filled, color) {
        ImageVector.Builder("Bookmark", 46.dp, 46.dp, 46f, 46f).path(
            fill = if (filled) SolidColor(color) else null,
            stroke = SolidColor(color),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(11f, 4f)
            lineTo(35f, 4f)
            lineTo(35f, 42f)
            lineTo(23f, 32f)
            lineTo(11f, 42f)
            close()
        }.build()
    }
    return rememberVectorPainter(image)
}

@Composable
internal fun BookmarkIcon() {
    Image(bookmarkPainter(filled = true), "Bookmarked", Modifier.size(LightBarButtonDefaults.ICON_SIZE_UNITS.gridUnitsAsDp()))
}
