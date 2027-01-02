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

/** Exclamation mark inside a circle for uncategorized debit or credit transactions. */
internal val UncategorizedAlertIcon: ImageVector by lazy {
    buildLineIcon("UncategorizedAlertIcon") {
        moveTo(12f, 3.5f)
        arcTo(8.5f, 8.5f, 0f, isMoreThanHalf = true, isPositiveArc = false, 12f, 20.5f)
        arcTo(8.5f, 8.5f, 0f, isMoreThanHalf = true, isPositiveArc = false, 12f, 3.5f)
        moveTo(12f, 8f)
        lineTo(12f, 13f)
        moveTo(12f, 16.2f)
        lineTo(12f, 16.5f)
    }
}

/** Utensils icon for Food & dining. */
internal val CategoryFoodIcon: ImageVector by lazy {
    buildLineIcon("CategoryFoodIcon") {
        moveTo(6.5f, 3.5f)
        lineTo(6.5f, 10.5f)
        quadTo(6.5f, 12f, 8f, 12f)
        quadTo(9.5f, 12f, 9.5f, 10.5f)
        lineTo(9.5f, 3.5f)
        moveTo(8f, 3.5f)
        lineTo(8f, 20.5f)
        moveTo(16.5f, 20.5f)
        lineTo(16.5f, 3.5f)
        quadTo(19.5f, 5.5f, 19.5f, 10f)
        quadTo(19.5f, 12.5f, 16.5f, 12.5f)
    }
}

/** Shopping cart icon for Groceries. */
internal val CategoryGroceriesIcon: ImageVector by lazy {
    buildLineIcon("CategoryGroceriesIcon") {
        moveTo(3.5f, 5f)
        lineTo(6f, 5f)
        lineTo(8.2f, 15.5f)
        lineTo(18.5f, 15.5f)
        lineTo(20.5f, 8f)
        lineTo(6.8f, 8f)
        moveTo(9.5f, 19.2f)
        arcTo(1.2f, 1.2f, 0f, isMoreThanHalf = true, isPositiveArc = false, 9.5f, 19.19f)
        moveTo(17f, 19.2f)
        arcTo(1.2f, 1.2f, 0f, isMoreThanHalf = true, isPositiveArc = false, 17f, 19.19f)
    }
}

/** Shopping bag icon for Shopping. */
internal val CategoryShoppingIcon: ImageVector by lazy {
    buildLineIcon("CategoryShoppingIcon") {
        roundedBox(5f, 8f, 19f, 20.5f, 2f)
        moveTo(8.5f, 8f)
        lineTo(8.5f, 6.5f)
        quadTo(8.5f, 3.5f, 12f, 3.5f)
        quadTo(15.5f, 3.5f, 15.5f, 6.5f)
        lineTo(15.5f, 8f)
    }
}

/** Car silhouette icon for Transport. */
internal val CategoryTransportIcon: ImageVector by lazy {
    buildLineIcon("CategoryTransportIcon") {
        moveTo(5f, 11f)
        lineTo(6.8f, 6.2f)
        quadTo(7.4f, 5f, 9f, 5f)
        lineTo(15f, 5f)
        quadTo(16.6f, 5f, 17.2f, 6.2f)
        lineTo(19f, 11f)
        moveTo(4f, 11f)
        lineTo(20f, 11f)
        quadTo(21f, 11f, 21f, 12.2f)
        lineTo(21f, 16.5f)
        lineTo(3f, 16.5f)
        lineTo(3f, 12.2f)
        quadTo(3f, 11f, 4f, 11f)
        close()
        moveTo(6.5f, 16.5f)
        lineTo(6.5f, 19f)
        moveTo(17.5f, 16.5f)
        lineTo(17.5f, 19f)
        moveTo(7f, 13.8f)
        lineTo(7.3f, 13.8f)
        moveTo(16.7f, 13.8f)
        lineTo(17f, 13.8f)
    }
}

/** Map pin icon for Travel. */
internal val CategoryTravelIcon: ImageVector by lazy {
    buildLineIcon("CategoryTravelIcon") {
        moveTo(12f, 21f)
        quadTo(5.5f, 15f, 5.5f, 9.8f)
        arcTo(6.5f, 6.5f, 0f, isMoreThanHalf = false, isPositiveArc = true, 18.5f, 9.8f)
        quadTo(18.5f, 15f, 12f, 21f)
        close()
        moveTo(12f, 7.5f)
        arcTo(2.3f, 2.3f, 0f, isMoreThanHalf = true, isPositiveArc = false, 12f, 12.1f)
        arcTo(2.3f, 2.3f, 0f, isMoreThanHalf = true, isPositiveArc = false, 12f, 7.5f)
    }
}

/** House icon for Housing. */
internal val CategoryHousingIcon: ImageVector by lazy {
    buildLineIcon("CategoryHousingIcon") {
        moveTo(3.5f, 11f)
        lineTo(12f, 4f)
        lineTo(20.5f, 11f)
        moveTo(6f, 9.5f)
        lineTo(6f, 20f)
        lineTo(18f, 20f)
        lineTo(18f, 9.5f)
        moveTo(10f, 20f)
        lineTo(10f, 14f)
        lineTo(14f, 14f)
        lineTo(14f, 20f)
    }
}

/** Lightning bolt icon for Bills & utilities. */
internal val CategoryBillsIcon: ImageVector by lazy {
    buildLineIcon("CategoryBillsIcon") {
        moveTo(13.2f, 3f)
        lineTo(5.5f, 13.5f)
        lineTo(11.5f, 13.5f)
        lineTo(10.8f, 21f)
        lineTo(18.5f, 10.5f)
        lineTo(12.5f, 10.5f)
        close()
    }
}

/** Calendar-card icon for Subscriptions. */
internal val CategorySubscriptionsIcon: ImageVector by lazy {
    buildLineIcon("CategorySubscriptionsIcon") {
        roundedBox(4f, 5.5f, 20f, 20f, 2f)
        moveTo(4f, 10f)
        lineTo(20f, 10f)
        moveTo(8.5f, 3.5f)
        lineTo(8.5f, 7f)
        moveTo(15.5f, 3.5f)
        lineTo(15.5f, 7f)
        moveTo(9f, 14.8f)
        lineTo(15f, 14.8f)
    }
}

/** Heart icon for Health. */
internal val CategoryHealthIcon: ImageVector by lazy {
    buildLineIcon("CategoryHealthIcon") {
        moveTo(12f, 19.5f)
        lineTo(5f, 12.6f)
        quadTo(2.8f, 10.2f, 4.6f, 7.2f)
        quadTo(6.6f, 4.2f, 9.8f, 5.8f)
        lineTo(12f, 7.6f)
        lineTo(14.2f, 5.8f)
        quadTo(17.4f, 4.2f, 19.4f, 7.2f)
        quadTo(21.2f, 10.2f, 19f, 12.6f)
        close()
    }
}

/** Ticket/play icon for Entertainment. */
internal val CategoryEntertainmentIcon: ImageVector by lazy {
    buildLineIcon("CategoryEntertainmentIcon") {
        roundedBox(3.5f, 6f, 20.5f, 18f, 2f)
        moveTo(10f, 9.2f)
        lineTo(15.5f, 12f)
        lineTo(10f, 14.8f)
        close()
    }
}

/** Open book icon for Education. */
internal val CategoryEducationIcon: ImageVector by lazy {
    buildLineIcon("CategoryEducationIcon") {
        moveTo(12f, 6.5f)
        quadTo(8f, 4.5f, 3.5f, 6f)
        lineTo(3.5f, 18.5f)
        quadTo(8f, 17f, 12f, 19f)
        quadTo(16f, 17f, 20.5f, 18.5f)
        lineTo(20.5f, 6f)
        quadTo(16f, 4.5f, 12f, 6.5f)
        moveTo(12f, 6.5f)
        lineTo(12f, 19f)
    }
}

/** Tag icon for Other expense category. */
internal val CategoryOtherIcon: ImageVector by lazy {
    buildLineIcon("CategoryOtherIcon") {
        moveTo(4f, 12.5f)
        lineTo(12.2f, 4.3f)
        lineTo(19.5f, 4.3f)
        lineTo(19.5f, 11.6f)
        lineTo(11.3f, 19.8f)
        close()
        moveTo(15.5f, 8.2f)
        lineTo(15.8f, 8.2f)
    }
}

/** Briefcase icon for Salary. */
internal val CategorySalaryIcon: ImageVector by lazy {
    buildLineIcon("CategorySalaryIcon") {
        roundedBox(3.5f, 7.5f, 20.5f, 19.5f, 2f)
        moveTo(8.5f, 7.5f)
        lineTo(8.5f, 5.5f)
        quadTo(8.5f, 4f, 10f, 4f)
        lineTo(14f, 4f)
        quadTo(15.5f, 4f, 15.5f, 5.5f)
        lineTo(15.5f, 7.5f)
        moveTo(3.5f, 12.5f)
        lineTo(20.5f, 12.5f)
    }
}

/** Laptop icon for Freelance income. */
internal val CategoryFreelanceIcon: ImageVector by lazy {
    buildLineIcon("CategoryFreelanceIcon") {
        roundedBox(5f, 5f, 19f, 15.5f, 1.8f)
        moveTo(2.5f, 18.8f)
        lineTo(21.5f, 18.8f)
    }
}

/** Return arrow icon for Refund credits. */
internal val CategoryRefundIcon: ImageVector by lazy {
    buildLineIcon("CategoryRefundIcon") {
        moveTo(9f, 5.5f)
        lineTo(4.5f, 9.5f)
        lineTo(9f, 13.5f)
        moveTo(4.5f, 9.5f)
        lineTo(14.5f, 9.5f)
        quadTo(19.5f, 9.5f, 19.5f, 14f)
        quadTo(19.5f, 18.5f, 14.5f, 18.5f)
        lineTo(9f, 18.5f)
    }
}

/** Gift box icon for Cashback & rewards. */
internal val CategoryCashbackIcon: ImageVector by lazy {
    buildLineIcon("CategoryCashbackIcon") {
        roundedBox(4f, 9f, 20f, 19.5f, 1.5f)
        moveTo(12f, 9f)
        lineTo(12f, 19.5f)
        moveTo(4f, 13f)
        lineTo(20f, 13f)
        moveTo(12f, 9f)
        quadTo(9.5f, 4.5f, 7.5f, 6.2f)
        quadTo(6.2f, 7.5f, 9.5f, 9f)
        moveTo(12f, 9f)
        quadTo(14.5f, 4.5f, 16.5f, 6.2f)
        quadTo(17.8f, 7.5f, 14.5f, 9f)
    }
}

/** Growth/interest arrow icon for Interest & dividends. */
internal val CategoryInterestIcon: ImageVector by lazy {
    buildLineIcon("CategoryInterestIcon") {
        moveTo(3.5f, 17f)
        lineTo(9f, 11.5f)
        lineTo(13f, 15f)
        lineTo(20f, 7.5f)
        moveTo(15f, 7.5f)
        lineTo(20f, 7.5f)
        lineTo(20f, 12.5f)
    }
}

/** Split/return-people arrow icon for Reimbursement. */
internal val CategoryReimbursementIcon: ImageVector by lazy {
    buildLineIcon("CategoryReimbursementIcon") {
        moveTo(12f, 4.5f)
        arcTo(7.5f, 7.5f, 0f, isMoreThanHalf = true, isPositiveArc = false, 19.5f, 12f)
        moveTo(12f, 4.5f)
        lineTo(12f, 8f)
        moveTo(12f, 4.5f)
        lineTo(8.5f, 5.5f)
        moveTo(9f, 12.5f)
        lineTo(11.3f, 14.8f)
        lineTo(15.5f, 10.5f)
    }
}

/** Wallet icon for Other income. */
internal val CategoryOtherIncomeIcon: ImageVector by lazy {
    buildLineIcon("CategoryOtherIncomeIcon") {
        roundedBox(3.5f, 6f, 20.5f, 18.5f, 2f)
        moveTo(15.5f, 11f)
        lineTo(20.5f, 11f)
        lineTo(20.5f, 14.5f)
        lineTo(15.5f, 14.5f)
        quadTo(14f, 14.5f, 14f, 12.75f)
        quadTo(14f, 11f, 15.5f, 11f)
        close()
    }
}

/** Down-left incoming arrow icon for the Owed to you bento tile. */
internal val ArrowDownLeftIcon: ImageVector by lazy {
    buildLineIcon("ArrowDownLeftIcon") {
        moveTo(17f, 7f)
        lineTo(7f, 17f)
        moveTo(7f, 9f)
        lineTo(7f, 17f)
        lineTo(15f, 17f)
    }
}

/** Up-right outgoing arrow icon for the You owe bento tile. */
internal val ArrowUpRightIcon: ImageVector by lazy {
    buildLineIcon("ArrowUpRightIcon") {
        moveTo(7f, 17f)
        lineTo(17f, 7f)
        moveTo(9f, 7f)
        lineTo(17f, 7f)
        lineTo(17f, 15f)
    }
}

/** Two-person group icon for split group cards. */
internal val UsersGroupIcon: ImageVector by lazy {
    buildLineIcon("UsersGroupIcon") {
        moveTo(9.5f, 6.5f)
        arcTo(3f, 3f, 0f, isMoreThanHalf = true, isPositiveArc = false, 9.5f, 12.5f)
        arcTo(3f, 3f, 0f, isMoreThanHalf = false, isPositiveArc = false, 9.5f, 6.5f)
        moveTo(4f, 18.5f)
        quadTo(4f, 14.8f, 9.5f, 14.8f)
        quadTo(15f, 14.8f, 15f, 18.5f)
        moveTo(15.5f, 7.2f)
        arcTo(2.4f, 2.4f, 0f, isMoreThanHalf = false, isPositiveArc = true, 15.5f, 12f)
        moveTo(16.8f, 14.9f)
        quadTo(20f, 15.3f, 20f, 18.5f)
    }
}

/** Single person with plus icon for adding group members. */
internal val PersonAddIcon: ImageVector by lazy {
    buildLineIcon("PersonAddIcon") {
        moveTo(10f, 6.5f)
        arcTo(3f, 3f, 0f, isMoreThanHalf = true, isPositiveArc = false, 10f, 12.5f)
        arcTo(3f, 3f, 0f, isMoreThanHalf = false, isPositiveArc = false, 10f, 6.5f)
        moveTo(4.5f, 18.5f)
        quadTo(4.5f, 14.8f, 10f, 14.8f)
        quadTo(15.5f, 14.8f, 15.5f, 18.5f)
        moveTo(19f, 8.5f)
        lineTo(19f, 13.5f)
        moveTo(16.5f, 11f)
        lineTo(21.5f, 11f)
    }
}

/** Circular checkmark icon for empty settlement history. */
internal val CheckCircleOutlineIcon: ImageVector by lazy {
    buildLineIcon("CheckCircleOutlineIcon") {
        moveTo(12f, 4f)
        arcTo(8f, 8f, 0f, isMoreThanHalf = true, isPositiveArc = false, 20f, 12f)
        arcTo(8f, 8f, 0f, isMoreThanHalf = false, isPositiveArc = false, 12f, 4f)
        moveTo(8.5f, 12.2f)
        lineTo(10.8f, 14.5f)
        lineTo(15.5f, 9.8f)
    }
}

/** Three horizontal dots icon matching the app's line-icon style. */
internal val MoreHorizontalIcon: ImageVector by lazy {
    buildLineIcon("MoreHorizontalIcon") {
        moveTo(6f, 12f)
        lineTo(6.1f, 12f)
        moveTo(12f, 12f)
        lineTo(12.1f, 12f)
        moveTo(18f, 12f)
        lineTo(18.1f, 12f)
    }
}

/** Edit pencil outline icon for Friend/Group quick actions. */
internal val EditPencilIcon: ImageVector by lazy {
    buildLineIcon("EditPencilIcon") {
        moveTo(4f, 20f)
        lineTo(8.5f, 19f)
        lineTo(19f, 8.5f)
        lineTo(15.5f, 5f)
        lineTo(5f, 15.5f)
        close()
        moveTo(13.5f, 7f)
        lineTo(17f, 10.5f)
    }
}

/** Archive box outline icon for Friend/Group quick actions. */
internal val ArchiveBoxIcon: ImageVector by lazy {
    buildLineIcon("ArchiveBoxIcon") {
        roundedBox(3.5f, 4.5f, 20.5f, 8.5f, 1.2f)
        moveTo(5f, 8.5f)
        lineTo(5f, 18.5f)
        quadTo(5f, 20f, 6.5f, 20f)
        lineTo(17.5f, 20f)
        quadTo(19f, 20f, 19f, 18.5f)
        lineTo(19f, 8.5f)
        moveTo(9.5f, 13f)
        lineTo(14.5f, 13f)
    }
}

/** Destructive trash bin outline icon for Delete actions. */
internal val TrashDeleteIcon: ImageVector by lazy {
    buildLineIcon("TrashDeleteIcon") {
        moveTo(4.5f, 7f)
        lineTo(19.5f, 7f)
        moveTo(9f, 7f)
        lineTo(9f, 4.5f)
        lineTo(15f, 4.5f)
        lineTo(15f, 7f)
        moveTo(6.5f, 7f)
        lineTo(7.5f, 19f)
        quadTo(7.7f, 20.2f, 9f, 20.2f)
        lineTo(15f, 20.2f)
        quadTo(16.3f, 20.2f, 16.5f, 19f)
        lineTo(17.5f, 7f)
        moveTo(10f, 11f)
        lineTo(10f, 16.5f)
        moveTo(14f, 11f)
        lineTo(14f, 16.5f)
    }
}

/** Compact X icon for removing group members. */
internal val CloseSmallIcon: ImageVector by lazy {
    buildLineIcon("CloseSmallIcon") {
        moveTo(7f, 7f)
        lineTo(17f, 17f)
        moveTo(17f, 7f)
        lineTo(7f, 17f)
    }
}

/** Envelope outline icon for Gmail and email connections. */
internal val MailOutlineIcon: ImageVector by lazy {
    buildLineIcon("MailOutlineIcon") {
        roundedBox(3.5f, 5.5f, 20.5f, 18.5f, 2f)
        moveTo(4f, 7f)
        lineTo(12f, 13f)
        lineTo(20f, 7f)
    }
}

/** Inbox tray outline icon for pending transaction reviews. */
internal val InboxTrayIcon: ImageVector by lazy {
    buildLineIcon("InboxTrayIcon") {
        moveTo(4f, 13f)
        lineTo(6.2f, 5.8f)
        quadTo(6.6f, 4.5f, 8f, 4.5f)
        lineTo(16f, 4.5f)
        quadTo(17.4f, 4.5f, 17.8f, 5.8f)
        lineTo(20f, 13f)
        lineTo(20f, 18f)
        quadTo(20f, 19.5f, 18.5f, 19.5f)
        lineTo(5.5f, 19.5f)
        quadTo(4f, 19.5f, 4f, 18f)
        close()
        moveTo(4f, 13f)
        lineTo(8.5f, 13f)
        lineTo(10f, 15.5f)
        lineTo(14f, 15.5f)
        lineTo(15.5f, 13f)
        lineTo(20f, 13f)
    }
}

/** Cloud outline icon for synchronization status rows. */
internal val CloudSyncIcon: ImageVector by lazy {
    buildLineIcon("CloudSyncIcon") {
        moveTo(7f, 18f)
        lineTo(17.5f, 18f)
        arcTo(3.5f, 3.5f, 0f, isMoreThanHalf = false, isPositiveArc = false, 18f, 11.05f)
        arcTo(5.2f, 5.2f, 0f, isMoreThanHalf = false, isPositiveArc = false, 7.9f, 9.6f)
        arcTo(4.2f, 4.2f, 0f, isMoreThanHalf = false, isPositiveArc = false, 7f, 18f)
        close()
    }
}

/** Slashed link icon for disconnecting an external account. */
internal val UnlinkIcon: ImageVector by lazy {
    buildLineIcon("UnlinkIcon") {
        moveTo(9.5f, 14.5f)
        lineTo(14.5f, 9.5f)
        moveTo(11f, 6.5f)
        lineTo(12.5f, 5f)
        arcTo(3.5f, 3.5f, 0f, isMoreThanHalf = false, isPositiveArc = true, 17.5f, 10f)
        lineTo(16f, 11.5f)
        moveTo(13f, 17.5f)
        lineTo(11.5f, 19f)
        arcTo(3.5f, 3.5f, 0f, isMoreThanHalf = false, isPositiveArc = true, 6.5f, 14f)
        lineTo(8f, 12.5f)
        moveTo(4f, 4f)
        lineTo(20f, 20f)
    }
}

/** Exit door arrow icon for signing out of the app. */
internal val SignOutIcon: ImageVector by lazy {
    buildLineIcon("SignOutIcon") {
        moveTo(10f, 4.5f)
        lineTo(6f, 4.5f)
        quadTo(4.5f, 4.5f, 4.5f, 6f)
        lineTo(4.5f, 18f)
        quadTo(4.5f, 19.5f, 6f, 19.5f)
        lineTo(10f, 19.5f)
        moveTo(10f, 12f)
        lineTo(20f, 12f)
        moveTo(16f, 8f)
        lineTo(20f, 12f)
        lineTo(16f, 16f)
    }
}

/** Compact SMS message outline icon for the Import SMS header pill. */
internal val MessageImportIcon: ImageVector by lazy {
    buildLineIcon("MessageImportIcon") {
        moveTo(5.5f, 5f)
        lineTo(18.5f, 5f)
        quadTo(20f, 5f, 20f, 6.5f)
        lineTo(20f, 15f)
        quadTo(20f, 16.5f, 18.5f, 16.5f)
        lineTo(9.5f, 16.5f)
        lineTo(5.5f, 19.5f)
        lineTo(5.5f, 16.5f)
        quadTo(4f, 16.5f, 4f, 15f)
        lineTo(4f, 6.5f)
        quadTo(4f, 5f, 5.5f, 5f)
        close()
    }
}

/** Clean checkmark icon for inline quick-approve buttons. */
internal val CheckSmallIcon: ImageVector by lazy {
    buildLineIcon("CheckSmallIcon") {
        moveTo(5.5f, 12.5f)
        lineTo(10f, 17f)
        lineTo(18.5f, 7.5f)
    }
}

/** Crisp banknote outline icon for cash accounts. */
internal val CashNoteIcon: ImageVector by lazy {
    buildLineIcon("CashNoteIcon") {
        roundedBox(3f, 6.5f, 21f, 17.5f, 2f)
        moveTo(14.5f, 12f)
        arcTo(2.5f, 2.5f, 0f, isMoreThanHalf = true, isPositiveArc = false, 9.5f, 12f)
        arcTo(2.5f, 2.5f, 0f, isMoreThanHalf = true, isPositiveArc = false, 14.5f, 12f)
        moveTo(6.5f, 12f)
        lineTo(6.5f, 12.01f)
        moveTo(17.5f, 12f)
        lineTo(17.5f, 12.01f)
    }
}

/** Crisp card outline icon for credit card accounts. */
internal val CreditCardIcon: ImageVector by lazy {
    buildLineIcon("CreditCardIcon") {
        roundedBox(3f, 5.5f, 21f, 18.5f, 2f)
        moveTo(3f, 10f)
        lineTo(21f, 10f)
        moveTo(7f, 14.5f)
        lineTo(11f, 14.5f)
    }
}

/** Crisp wallet outline icon for digital/UPI wallet accounts. */
internal val WalletIcon: ImageVector by lazy {
    buildLineIcon("WalletIcon") {
        moveTo(4f, 7f)
        quadTo(4f, 5f, 6f, 5f)
        lineTo(18f, 5f)
        quadTo(20f, 5f, 20f, 7f)
        lineTo(20f, 17f)
        quadTo(20f, 19f, 18f, 19f)
        lineTo(6f, 19f)
        quadTo(4f, 19f, 4f, 17f)
        close()
        moveTo(15f, 12f)
        quadTo(15f, 10.5f, 16.5f, 10.5f)
        lineTo(20f, 10.5f)
        lineTo(20f, 13.5f)
        lineTo(16.5f, 13.5f)
        quadTo(15f, 13.5f, 15f, 12f)
    }
}

/** Notification bell outline icon for bill reminders. */
internal val BellOutlineIcon: ImageVector by lazy {
    buildLineIcon("BellOutlineIcon") {
        moveTo(18f, 9f)
        arcTo(6f, 6f, 0f, isMoreThanHalf = false, isPositiveArc = false, 6f, 9f)
        curveTo(6f, 14f, 4f, 16f, 4f, 16f)
        lineTo(20f, 16f)
        curveTo(20f, 16f, 18f, 14f, 18f, 9f)
        moveTo(10f, 19f)
        arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = false, 14f, 19f)
    }
}

/** Horizontal tuning sliders icon for reminder preferences. */
internal val SlidersTuneIcon: ImageVector by lazy {
    buildLineIcon("SlidersTuneIcon") {
        moveTo(4f, 7f)
        lineTo(13f, 7f)
        moveTo(17f, 7f)
        lineTo(20f, 7f)
        moveTo(15f, 5f)
        arcTo(2f, 2f, 0f, isMoreThanHalf = true, isPositiveArc = false, 15f, 9f)
        arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = false, 15f, 5f)
        moveTo(4f, 12f)
        lineTo(7f, 12f)
        moveTo(11f, 12f)
        lineTo(20f, 12f)
        moveTo(9f, 10f)
        arcTo(2f, 2f, 0f, isMoreThanHalf = true, isPositiveArc = false, 9f, 14f)
        arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = false, 9f, 10f)
        moveTo(4f, 17f)
        lineTo(13f, 17f)
        moveTo(17f, 17f)
        lineTo(20f, 17f)
        moveTo(15f, 15f)
        arcTo(2f, 2f, 0f, isMoreThanHalf = true, isPositiveArc = false, 15f, 19f)
        arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = false, 15f, 15f)
    }
}

/** Calendar with corner repeat arrows for the recurring empty state. */
internal val CalendarRepeatIcon: ImageVector by lazy {
    buildLineIcon("CalendarRepeatIcon") {
        moveTo(4f, 8f)
        quadTo(4f, 6f, 6f, 6f)
        lineTo(16f, 6f)
        quadTo(18f, 6f, 18f, 8f)
        lineTo(18f, 11.5f)
        moveTo(4f, 8f)
        lineTo(4f, 17.5f)
        quadTo(4f, 19.5f, 6f, 19.5f)
        lineTo(11f, 19.5f)
        moveTo(4f, 10.5f)
        lineTo(18f, 10.5f)
        moveTo(8f, 4f)
        lineTo(8f, 7f)
        moveTo(14f, 4f)
        lineTo(14f, 7f)
        moveTo(14f, 16.5f)
        arcTo(3.5f, 3.5f, 0f, isMoreThanHalf = false, isPositiveArc = true, 20f, 14.3f)
        moveTo(18.5f, 12.8f)
        lineTo(20.2f, 14.4f)
        lineTo(18.2f, 15.2f)
        moveTo(20.5f, 16.5f)
        arcTo(3.5f, 3.5f, 0f, isMoreThanHalf = false, isPositiveArc = true, 14.5f, 18.7f)
        moveTo(16f, 20.2f)
        lineTo(14.3f, 18.6f)
        lineTo(16.3f, 17.8f)
    }
}

/** Counter-clockwise clock arrow icon for payment history. */
internal val HistoryClockIcon: ImageVector by lazy {
    buildLineIcon("HistoryClockIcon") {
        moveTo(4.2f, 12f)
        arcTo(7.8f, 7.8f, 0f, isMoreThanHalf = true, isPositiveArc = false, 6.8f, 6.2f)
        moveTo(4f, 6.5f)
        lineTo(4f, 10f)
        lineTo(7.5f, 10f)
        moveTo(12f, 8f)
        lineTo(12f, 12.2f)
        lineTo(15f, 14f)
    }
}

/** Pause symbol inside a circle for pausing a recurring schedule. */
internal val PauseCircleOutlineIcon: ImageVector by lazy {
    buildLineIcon("PauseCircleOutlineIcon") {
        moveTo(12f, 3.8f)
        arcTo(8.2f, 8.2f, 0f, isMoreThanHalf = true, isPositiveArc = false, 20.2f, 12f)
        arcTo(8.2f, 8.2f, 0f, isMoreThanHalf = false, isPositiveArc = false, 12f, 3.8f)
        moveTo(10f, 9f)
        lineTo(10f, 15f)
        moveTo(14f, 9f)
        lineTo(14f, 15f)
    }
}

/** Play triangle inside a circle for resuming a paused schedule. */
internal val PlayCircleOutlineIcon: ImageVector by lazy {
    buildLineIcon("PlayCircleOutlineIcon") {
        moveTo(12f, 3.8f)
        arcTo(8.2f, 8.2f, 0f, isMoreThanHalf = true, isPositiveArc = false, 20.2f, 12f)
        arcTo(8.2f, 8.2f, 0f, isMoreThanHalf = false, isPositiveArc = false, 12f, 3.8f)
        moveTo(10.2f, 8.8f)
        lineTo(15.2f, 12f)
        lineTo(10.2f, 15.2f)
        close()
    }
}

/** Cross inside a circle for destructive schedule cancellation. */
internal val CancelCircleOutlineIcon: ImageVector by lazy {
    buildLineIcon("CancelCircleOutlineIcon") {
        moveTo(12f, 3.8f)
        arcTo(8.2f, 8.2f, 0f, isMoreThanHalf = true, isPositiveArc = false, 20.2f, 12f)
        arcTo(8.2f, 8.2f, 0f, isMoreThanHalf = false, isPositiveArc = false, 12f, 3.8f)
        moveTo(9.2f, 9.2f)
        lineTo(14.8f, 14.8f)
        moveTo(14.8f, 9.2f)
        lineTo(9.2f, 14.8f)
    }
}

/** Calendar outline icon for custom date-range imports. */
internal val CalendarOutlineIcon: ImageVector by lazy {
    buildLineIcon("CalendarOutlineIcon") {
        roundedBox(3.5f, 5f, 20.5f, 20f, 2f)
        moveTo(3.5f, 10f)
        lineTo(20.5f, 10f)
        moveTo(8f, 3f)
        lineTo(8f, 7f)
        moveTo(16f, 3f)
        lineTo(16f, 7f)
    }
}

/** Downward chevron outline icon for expandable rows. */
internal val ChevronDownIcon: ImageVector by lazy {
    buildLineIcon("ChevronDownIcon") {
        moveTo(6f, 9.5f)
        lineTo(12f, 15.5f)
        lineTo(18f, 9.5f)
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
