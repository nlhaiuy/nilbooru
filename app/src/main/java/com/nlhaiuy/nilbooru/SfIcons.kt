package com.nlhaiuy.nilbooru

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * SF Symbols 风格图标（自绘描边，24 视口、线宽 1.8、圆头圆角），
 * 替代 Material 图标。命名按 SF 符号名。
 */
private fun sfIcon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply(block).build()

private fun ImageVector.Builder.strokePath(data: PathBuilder.() -> Unit) {
    path(
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathFillType = PathFillType.NonZero,
        pathBuilder = data,
    )
}

val SfHouse: ImageVector = sfIcon("house") {
    strokePath {
        moveTo(4f, 10.5f)
        lineTo(12f, 3.5f)
        lineTo(20f, 10.5f)
        moveTo(6f, 8.8f)
        lineTo(6f, 20f)
        lineTo(18f, 20f)
        lineTo(18f, 8.8f)
        moveTo(10f, 20f)
        lineTo(10f, 14.5f)
        lineTo(14f, 14.5f)
        lineTo(14f, 20f)
    }
}

val SfHeart: ImageVector = sfIcon("heart") {
    strokePath {
        moveTo(12f, 20f)
        curveTo(6f, 16.5f, 3.5f, 13.2f, 3.5f, 9.8f)
        curveTo(3.5f, 7f, 5.6f, 5f, 8f, 5f)
        curveTo(9.7f, 5f, 11.2f, 5.9f, 12f, 7.2f)
        curveTo(12.8f, 5.9f, 14.3f, 5f, 16f, 5f)
        curveTo(18.4f, 5f, 20.5f, 7f, 20.5f, 9.8f)
        curveTo(20.5f, 13.2f, 18f, 16.5f, 12f, 20f)
        close()
    }
}

val SfGearshape: ImageVector = sfIcon("gearshape") {
    strokePath {
        // 齿轮外圈（八齿简化为圆 + 短齿线）+ 中心圆
        moveTo(12f, 3f); lineTo(12f, 5.2f)
        moveTo(12f, 18.8f); lineTo(12f, 21f)
        moveTo(3f, 12f); lineTo(5.2f, 12f)
        moveTo(18.8f, 12f); lineTo(21f, 12f)
        moveTo(5.6f, 5.6f); lineTo(7.2f, 7.2f)
        moveTo(16.8f, 16.8f); lineTo(18.4f, 18.4f)
        moveTo(18.4f, 5.6f); lineTo(16.8f, 7.2f)
        moveTo(7.2f, 16.8f); lineTo(5.6f, 18.4f)
    }
    path(
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ) {
        moveTo(19f, 12f)
        arcTo(7f, 7f, 0f, false, true, 5f, 12f)
        arcTo(7f, 7f, 0f, false, true, 19f, 12f)
        close()
        moveTo(15f, 12f)
        arcTo(3f, 3f, 0f, false, true, 9f, 12f)
        arcTo(3f, 3f, 0f, false, true, 15f, 12f)
        close()
    }
}

val SfMagnifyingglass: ImageVector = sfIcon("magnifyingglass") {
    strokePath {
        moveTo(16.5f, 10.5f)
        arcTo(6f, 6f, 0f, false, true, 4.5f, 10.5f)
        arcTo(6f, 6f, 0f, false, true, 16.5f, 10.5f)
        close()
        moveTo(15.2f, 15.2f)
        lineTo(20.5f, 20.5f)
    }
}

val SfChevronLeft: ImageVector = sfIcon("chevron.left") {
    strokePath {
        moveTo(14.5f, 5f)
        lineTo(8f, 12f)
        lineTo(14.5f, 19f)
    }
}

val SfChevronRight: ImageVector = sfIcon("chevron.right") {
    strokePath {
        moveTo(9.5f, 5f)
        lineTo(16f, 12f)
        lineTo(9.5f, 19f)
    }
}

val SfXmark: ImageVector = sfIcon("xmark") {
    strokePath {
        moveTo(6f, 6f); lineTo(18f, 18f)
        moveTo(18f, 6f); lineTo(6f, 18f)
    }
}

val SfInfoCircle: ImageVector = sfIcon("info.circle") {
    strokePath {
        moveTo(21f, 12f)
        arcTo(9f, 9f, 0f, false, true, 3f, 12f)
        arcTo(9f, 9f, 0f, false, true, 21f, 12f)
        close()
        moveTo(12f, 11f); lineTo(12f, 16.5f)
        moveTo(12f, 7.6f); lineTo(12f, 7.7f)
    }
}

val SfSquareAndArrowUp: ImageVector = sfIcon("square.and.arrow.up") {
    strokePath {
        moveTo(12f, 15f); lineTo(12f, 4f)
        moveTo(7.5f, 8f); lineTo(12f, 3.5f); lineTo(16.5f, 8f)
        moveTo(5f, 12f); lineTo(5f, 20f); lineTo(19f, 20f); lineTo(19f, 12f)
    }
}

val SfHandThumbsup: ImageVector = sfIcon("hand.thumbsup") {
    strokePath {
        moveTo(7f, 21f); lineTo(7f, 10f)
        moveTo(7f, 10f)
        curveTo(10f, 9.5f, 11.5f, 7f, 12f, 3.5f)
        curveTo(14.5f, 4f, 15f, 6.5f, 14.2f, 9f)
        lineTo(19f, 9f)
        curveTo(20.2f, 9f, 20.8f, 10f, 20.4f, 11.2f)
        lineTo(18.6f, 19f)
        curveTo(18.3f, 20.2f, 17.4f, 21f, 16.2f, 21f)
        lineTo(7f, 21f)
        moveTo(3.5f, 10f); lineTo(7f, 10f); lineTo(7f, 21f); lineTo(3.5f, 21f); close()
    }
}
