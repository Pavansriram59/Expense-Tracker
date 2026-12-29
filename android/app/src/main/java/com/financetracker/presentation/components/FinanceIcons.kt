package com.financetracker.presentation.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** 2x2 rounded-square grid icon for the Dashboard tab (Option B). */
internal val DashboardGridIcon: ImageVector by lazy {
    buildLineIcon("DashboardGridIcon") {
        roundedBox(3.5f, 3.5f, 10.5f, 10.5f, 1.8f)
        roundedBox(13.5f, 3.5f, 20.5f, 10.5f, 1.8f)
        roundedBox(3.5f, 13.5f, 10.5f, 20.5f, 1.8f)
        roundedBox(13.5f, 13.5f, 20.5f, 20.5f, 1.8f)
    }
}

/** Itemized receipt outline icon for the Transactions tab (Option B). */
internal val TransactionsReceiptIcon: ImageVector by lazy {
    buildLineIcon("TransactionsReceiptIcon") {
        moveTo(5.5f, 4.5f)
        quadTo(5.5f, 3f, 7f, 3f)
        lineTo(17f, 3f)
        quadTo(18.5f, 3f, 18.5f, 4.5f)
        lineTo(18.5f, 20.5f)
        lineTo(15.5f, 18.8f)
        lineTo(12f, 20.6f)
        lineTo(8.5f, 18.8f)
        lineTo(5.5f, 20.5f)
        close()
        moveTo(9f, 8.5f)
        lineTo(15f, 8.5f)
        moveTo(9f, 12.2f)
        lineTo(15f, 12.2f)
        moveTo(9f, 15.8f)
        lineTo(12.5f, 15.8f)
    }
}

/** Diverging branch-arrow icon for the Splits tab. */
internal val SplitBranchIcon: ImageVector by lazy {
    buildLineIcon("SplitBranchIcon") {
        moveTo(12f, 20f)
        lineTo(12f, 12f)
        lineTo(6f, 6f)
        moveTo(12f, 12f)
        lineTo(18f, 6f)
        moveTo(6f, 10f)
        lineTo(6f, 6f)
        lineTo(10f, 6f)
        moveTo(14f, 6f)
        lineTo(18f, 6f)
        lineTo(18f, 10f)
    }
}

/** Circular pie-chart icon for the Budgets tab and Analytics row (Option B). */
internal val BudgetsPieIcon: ImageVector by lazy {
    buildLineIcon("BudgetsPieIcon") {
        // Outer circle
        moveTo(12f, 3.5f)
        arcTo(8.5f, 8.5f, 0f, isMoreThanHalf = true, isPositiveArc = false, 20.5f, 12f)
        arcTo(8.5f, 8.5f, 0f, isMoreThanHalf = false, isPositiveArc = false, 12f, 3.5f)
        // Top-right slice wedge
        moveTo(12f, 3.5f)
        lineTo(12f, 12f)
        lineTo(20.5f, 12f)
    }
}

/** Rising trend-line arrow icon for the Trends segmented option. */
internal val TrendsLineIcon: ImageVector by lazy {
    buildLineIcon("TrendsLineIcon") {
        moveTo(3.5f, 16.5f)
        lineTo(9.5f, 10.5f)
        lineTo(13.5f, 14.5f)
        lineTo(20.5f, 7.5f)
        moveTo(16f, 7.5f)
        lineTo(20.5f, 7.5f)
        lineTo(20.5f, 12f)
    }
}

/** Clean chat/review bubble icon for the Import review row (Option B). */
internal val ImportReviewIcon: ImageVector by lazy {
    buildLineIcon("ImportReviewIcon") {
        moveTo(5.5f, 5f)
        lineTo(18.5f, 5f)
        quadTo(20f, 5f, 20f, 6.5f)
        lineTo(20f, 15f)
        quadTo(20f, 16.5f, 18.5f, 16.5f)
        lineTo(10.5f, 16.5f)
        lineTo(6.5f, 19.8f)
        lineTo(6.5f, 16.5f)
        lineTo(5.5f, 16.5f)
        quadTo(4f, 16.5f, 4f, 15f)
        lineTo(4f, 6.5f)
        quadTo(4f, 5f, 5.5f, 5f)
        close()
    }
}

/** Opposing horizontal repeat arrows for the Recurring payments row (Option B). */
internal val RecurringRepeatIcon: ImageVector by lazy {
    buildLineIcon("RecurringRepeatIcon") {
        moveTo(17f, 4.5f)
        lineTo(20f, 7.5f)
        lineTo(17f, 10.5f)
        moveTo(4f, 11.5f)
        lineTo(4f, 10f)
        quadTo(4f, 7.5f, 6.5f, 7.5f)
        lineTo(20f, 7.5f)
        moveTo(7f, 19.5f)
        lineTo(4f, 16.5f)
        lineTo(7f, 13.5f)
        moveTo(20f, 12.5f)
        lineTo(20f, 14f)
        quadTo(20f, 16.5f, 17.5f, 16.5f)
        lineTo(4f, 16.5f)
    }
}

/** Classical bank/columns icon for the Accounts summary card (Option B). */
internal val BankAccountIcon: ImageVector by lazy {
    buildLineIcon("BankAccountIcon") {
        // Pediment roof
        moveTo(3.5f, 9.5f)
        lineTo(12f, 4f)
        lineTo(20.5f, 9.5f)
        close()
        // Pillars
        moveTo(6.5f, 12.5f)
        lineTo(6.5f, 17.5f)
        moveTo(12f, 12.5f)
        lineTo(12f, 17.5f)
        moveTo(17.5f, 12.5f)
        lineTo(17.5f, 17.5f)
        // Base
        moveTo(3.5f, 20f)
        lineTo(20.5f, 20f)
    }
}

/** Clean filter-bars vector (matching Material FilterList silhouette) without extra dependencies. */
internal val FilterFunnelIcon: ImageVector by lazy {
    buildLineIcon("FilterFunnelIcon") {
        moveTo(3f, 6f)
        lineTo(21f, 6f)
        moveTo(6f, 12f)
        lineTo(18f, 12f)
        moveTo(10f, 18f)
        lineTo(14f, 18f)
    }
}

/** Outgoing/expense diagonal arrow pointing up-right. */
internal val ExpenseArrowIcon: ImageVector by lazy {
    buildLineIcon("ExpenseArrowIcon") {
        moveTo(7f, 17f)
        lineTo(17f, 7f)
        moveTo(9f, 7f)
        lineTo(17f, 7f)
        lineTo(17f, 15f)
    }
}

/** Incoming/income diagonal arrow pointing down-left. */
internal val IncomeArrowIcon: ImageVector by lazy {
    buildLineIcon("IncomeArrowIcon") {
        moveTo(17f, 7f)
        lineTo(7f, 17f)
        moveTo(7f, 9f)
        lineTo(7f, 17f)
        lineTo(15f, 17f)
    }
}

/** Bidirectional horizontal arrows for transfers. */
internal val TransferArrowIcon: ImageVector by lazy {
    buildLineIcon("TransferArrowIcon") {
        moveTo(5f, 9f)
        lineTo(19f, 9f)
        moveTo(15f, 5f)
        lineTo(19f, 9f)
        lineTo(15f, 13f)
        moveTo(19f, 15f)
        lineTo(5f, 15f)
        moveTo(9f, 11f)
        lineTo(5f, 15f)
        lineTo(9f, 19f)
    }
}

private fun PathBuilder.roundedBox(left: Float, top: Float, right: Float, bottom: Float, r: Float) {
    moveTo(left + r, top)
    lineTo(right - r, top)
    quadTo(right, top, right, top + r)
    lineTo(right, bottom - r)
    quadTo(right, bottom, right - r, bottom)
    lineTo(left + r, bottom)
    quadTo(left, bottom, left, bottom - r)
    lineTo(left, top + r)
    quadTo(left, top, left + r, top)
    close()
}

private fun buildLineIcon(name: String, block: PathBuilder.() -> Unit): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = block,
        )
    }.build()
