package com.example.kasir.cloud

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class DailyRevenuePoint(
    val dateIso: String,
    val shortLabel: String,
    val displayLabel: String,
    val revenue: Long,
    val orderCount: Int
)

object DailyRevenueChartHelper {
    fun buildDailySeries(
        allOrders: List<CloudOrder>,
        startIso: String,
        endIso: String
    ): List<DailyRevenuePoint> {
        val validOrders = allOrders.filter { it.parsedStatus() != CloudOrderStatus.CANCELLED }
        val revByDate = mutableMapOf<String, Long>()
        val countByDate = mutableMapOf<String, Int>()
        validOrders.forEach { order ->
            revByDate[order.dateIso] = (revByDate[order.dateIso] ?: 0L) + order.totalAmount
            countByDate[order.dateIso] = (countByDate[order.dateIso] ?: 0) + 1
        }

        val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val shortFmt = SimpleDateFormat("dd/MM", Locale.forLanguageTag("id-ID"))
        val displayFmt = SimpleDateFormat("EEE, dd MMM", Locale.forLanguageTag("id-ID"))

        val cal = Calendar.getInstance()
        val endDate = try {
            parser.parse(endIso)
        } catch (_: Exception) {
            null
        } ?: cal.time
        val startDate = try {
            parser.parse(startIso)
        } catch (_: Exception) {
            null
        } ?: endDate

        cal.time = startDate
        val points = mutableListOf<DailyRevenuePoint>()
        var guard = 0
        while (!cal.time.after(endDate) && guard < 31) {
            val iso = parser.format(cal.time)
            points.add(
                DailyRevenuePoint(
                    dateIso = iso,
                    shortLabel = shortFmt.format(cal.time),
                    displayLabel = displayFmt.format(cal.time),
                    revenue = revByDate[iso] ?: 0L,
                    orderCount = countByDate[iso] ?: 0
                )
            )
            cal.add(Calendar.DAY_OF_YEAR, 1)
            guard++
        }
        return points
    }

    fun formatCompactRupiah(amount: Long): String = when {
        amount >= 1_000_000L -> {
            val jt = amount / 1_000_000.0
            if (jt % 1.0 == 0.0) "${jt.toInt()}jt" else String.format(Locale.US, "%.1fjt", jt)
        }
        amount >= 1_000L -> "${amount / 1_000L}rb"
        amount > 0L -> amount.toString()
        else -> "0"
    }
}

/**
 * Interactive Material 3 Canvas bar chart showing daily revenue trends.
 * Tapping any bar highlights it and shows the exact date, order count, and Rupiah total.
 */
@Composable
fun DailyRevenueTrendChartCard(
    points: List<DailyRevenuePoint>,
    badgeLabel: String,
    todayIso: String
) {
    var selectedDateIso by remember(points) {
        mutableStateOf(
            points.lastOrNull { it.dateIso == todayIso }?.dateIso
                ?: points.maxByOrNull { it.revenue }?.dateIso
                ?: points.lastOrNull()?.dateIso
        )
    }
    val selectedPoint = points.firstOrNull { it.dateIso == selectedDateIso }
    val maxRevenue = remember(points) { (points.maxOfOrNull { it.revenue } ?: 0L).coerceAtLeast(1L) }

    val primaryColor = MaterialTheme.colorScheme.primary
    val primaryMuted = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
    val zeroBarColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("report_revenue_trend_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BarChart,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.report_trend_chart_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (points.all { it.revenue == 0L }) {
                Text(
                    text = stringResource(R.string.report_analytics_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                // Selected bar readout pill
                if (selectedPoint != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.report_trend_selected_meta,
                                    selectedPoint.displayLabel,
                                    selectedPoint.orderCount
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = CloudPosViewModel.formatRupiah(selectedPoint.revenue),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                // Scrollable bar chart for up to 30 days
                val useHorizontalScroll = points.size > 8
                val barColumnModifier = if (useHorizontalScroll) {
                    Modifier.width(44.dp)
                } else {
                    Modifier
                }

                Box(modifier = Modifier.fillMaxWidth()) {
                    // Subtle dashed reference lines
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                    ) {
                        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
                        listOf(0.05f, 0.5f, 0.95f).forEach { frac ->
                            val y = size.height * frac
                            drawLine(
                                color = gridColor.copy(alpha = 0.55f),
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = 1.5f,
                                pathEffect = dash
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (useHorizontalScroll) {
                                    Modifier.horizontalScroll(rememberScrollState())
                                } else {
                                    Modifier
                                }
                            ),
                        horizontalArrangement = if (useHorizontalScroll) {
                            Arrangement.spacedBy(4.dp)
                        } else {
                            Arrangement.SpaceEvenly
                        },
                        verticalAlignment = Alignment.Bottom
                    ) {
                        points.forEach { point ->
                            val isSelected = point.dateIso == selectedDateIso
                            val ratio = if (point.revenue > 0L) {
                                (point.revenue.toFloat() / maxRevenue.toFloat()).coerceIn(0.08f, 1f)
                            } else {
                                0.04f
                            }
                            Column(
                                modifier = (if (useHorizontalScroll) barColumnModifier else Modifier.weight(1f))
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { selectedDateIso = point.dateIso }
                                    .padding(vertical = 2.dp, horizontal = 2.dp)
                                    .testTag("trend_bar_${point.dateIso}"),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Bottom
                            ) {
                                Text(
                                    text = if (point.revenue > 0L) {
                                        DailyRevenueChartHelper.formatCompactRupiah(point.revenue)
                                    } else {
                                        ""
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) primaryColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(112.dp)
                                ) {
                                    val barWidth = (size.width * 0.62f).coerceIn(14f, 44f)
                                    val barHeight = size.height * ratio
                                    val x = (size.width - barWidth) / 2f
                                    val y = size.height - barHeight
                                    val color = when {
                                        point.revenue <= 0L -> zeroBarColor
                                        isSelected -> primaryColor
                                        else -> primaryMuted
                                    }
                                    drawRoundRect(
                                        color = color,
                                        topLeft = Offset(x, y),
                                        size = Size(barWidth, barHeight),
                                        cornerRadius = CornerRadius(12f, 12f)
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = point.shortLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isSelected || point.dateIso == todayIso) {
                                        FontWeight.Bold
                                    } else {
                                        FontWeight.Normal
                                    },
                                    color = if (isSelected) {
                                        primaryColor
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.report_trend_tap_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Enhanced Top 5 Selling Menus card with rank badges, percentage share, and proportional bars.
 */
@Composable
fun TopMenusVisualChartCard(topMenus: List<TopMenuStat>) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("report_top_menus_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.EmojiEvents,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.report_top_menus_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            if (topMenus.isEmpty()) {
                Text(
                    text = stringResource(R.string.report_analytics_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val maxQty = topMenus.maxOf { it.qty }.coerceAtLeast(1)
                val totalQty = topMenus.sumOf { it.qty }.coerceAtLeast(1)
                topMenus.forEachIndexed { idx, stat ->
                    val frac = stat.qty.toFloat() / maxQty.toFloat()
                    val sharePct = ((stat.qty.toFloat() / totalQty.toFloat()) * 100f).toInt()
                    val badgeColor = when (idx) {
                        0 -> MaterialTheme.colorScheme.primary
                        1 -> MaterialTheme.colorScheme.secondary
                        else -> MaterialTheme.colorScheme.surfaceContainerHighest
                    }
                    val badgeTextColor = when (idx) {
                        0 -> MaterialTheme.colorScheme.onPrimary
                        1 -> MaterialTheme.colorScheme.onSecondary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(badgeColor),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = badgeTextColor
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stat.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = stringResource(R.string.report_top_menus_share, sharePct),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "${stat.qty}× · ${CloudPosViewModel.formatRupiah(stat.revenue)}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(frac.coerceIn(0.06f, 1f))
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(
                                        if (idx == 0) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.primary.copy(alpha = (0.85f - idx * 0.14f).coerceAtLeast(0.35f))
                                    )
                            )
                        }
                    }
                }
            }
        }
    }
}
