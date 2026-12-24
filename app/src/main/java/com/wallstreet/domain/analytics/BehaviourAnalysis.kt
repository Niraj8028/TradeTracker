package com.wallstreet.domain.analytics

import com.wallstreet.core.util.positionValue
import com.wallstreet.core.util.toLocalDate
import com.wallstreet.domain.model.Trade
import com.wallstreet.domain.model.TradeEmotion

/**
 * What the trader does under pressure. "After a loss" and trade order are judged within one day:
 * a loss on Friday doesn't put anyone on tilt on Monday.
 */
data class BehaviourAnalysis(
    val afterWin: GroupStat?,
    val afterLoss: GroupStat?,
    /** Trades taken after two or more losses in a row the same day. */
    val afterLossStreak: GroupStat?,
    /**
     * Typical position size straight after a loss divided by the typical size otherwise.
     * 1.5 means positions grow by half when the trader is trying to win it back.
     */
    val sizeAfterLossRatio: Double?,
    /** 1st, 2nd, 3rd… trade of the day, with everything from the 5th on in one group. */
    val byTradeOfDay: List<GroupStat>,
    /** Days grouped by how busy they were; [GroupStat.count] is the number of *days*. */
    val byDailyCount: List<GroupStat>,
    val byEmotion: List<GroupStat>,
    val followedPlan: GroupStat?,
    val brokePlan: GroupStat?,
    /** Setup grade, best first. */
    val byRating: List<GroupStat>,
) {
    companion object {
        private const val MIN_SIZE_SAMPLE = 5
        private const val LAST_TRADE_BUCKET = 5

        fun of(trades: List<Trade>): BehaviourAnalysis {
            val closed = trades.closedInOrder()
            val afterWin = ArrayList<Trade>()
            val afterLoss = ArrayList<Trade>()
            val afterStreak = ArrayList<Trade>()
            val calmSizes = ArrayList<Double>()
            val tiltSizes = ArrayList<Double>()
            val byOrder = sortedMapOf<Int, MutableList<Trade>>()

            val days = closed.groupBy { it.toLocalDate() }
            days.values.forEach { day ->
                var lossRun = 0
                day.forEachIndexed { index, trade ->
                    byOrder.getOrPut(minOf(index + 1, LAST_TRADE_BUCKET)) { ArrayList() } += trade
                    val previous = day.getOrNull(index - 1)?.net
                    if (previous != null && previous > 0.0) afterWin += trade
                    if (previous != null && previous < 0.0) {
                        afterLoss += trade
                        tiltSizes += trade.positionValue
                    } else {
                        calmSizes += trade.positionValue
                    }
                    if (lossRun >= 2) afterStreak += trade
                    lossRun = when {
                        trade.net < 0.0 -> lossRun + 1
                        trade.net > 0.0 -> 0
                        else -> lossRun
                    }
                }
            }

            fun groupOrNull(label: String, group: List<Trade>) =
                if (group.isEmpty()) null else GroupStat.of(label, group)

            return BehaviourAnalysis(
                afterWin = groupOrNull("After a win", afterWin),
                afterLoss = groupOrNull("After a loss", afterLoss),
                afterLossStreak = groupOrNull("After 2+ losses in a row", afterStreak),
                sizeAfterLossRatio = sizeRatio(tiltSizes, calmSizes),
                byTradeOfDay = byOrder.map { (order, group) ->
                    GroupStat.of(orderLabel(order), group)
                },
                byDailyCount = dailyCountGroups(days.values),
                byEmotion = TradeEmotion.entries.mapNotNull { emotion ->
                    groupOrNull(emotion.label, closed.filter { it.emotion == emotion })
                }.sortedByDescending { it.avgPnl },
                followedPlan = groupOrNull("Followed the plan", closed.filter { it.followedPlan == true }),
                brokePlan = groupOrNull("Broke the plan", closed.filter { it.followedPlan == false }),
                byRating = (5 downTo 1).mapNotNull { stars ->
                    groupOrNull("★".repeat(stars), closed.filter { it.rating == stars })
                },
            )
        }

        /** Medians, not averages: one unusually big position shouldn't look like a habit. */
        private fun sizeRatio(tilt: List<Double>, calm: List<Double>): Double? {
            if (tilt.size < MIN_SIZE_SAMPLE || calm.size < MIN_SIZE_SAMPLE) return null
            val base = median(calm)
            return if (base > 0.0) median(tilt) / base else null
        }

        private fun orderLabel(order: Int): String = when (order) {
            1 -> "1st trade"
            2 -> "2nd trade"
            3 -> "3rd trade"
            4 -> "4th trade"
            else -> "5th or later"
        }

        private fun dailyCountGroups(days: Collection<List<Trade>>): List<GroupStat> =
            listOf("1–2 trades" to 1..2, "3–5 trades" to 3..5, "6–10 trades" to 6..10, "Over 10" to 11..Int.MAX_VALUE)
                .mapNotNull { (label, range) ->
                    val totals = days.filter { it.size in range }.map { d -> d.sumOf { it.net } }
                    if (totals.isEmpty()) return@mapNotNull null
                    val gains = totals.filter { it > 0.0 }.sum()
                    val losses = -totals.filter { it < 0.0 }.sum()
                    GroupStat(
                        label = label,
                        count = totals.size,
                        netPnl = totals.sum(),
                        winRate = totals.count { it > 0.0 } * 100.0 / totals.size,
                        avgPnl = totals.average(),
                        profitFactor = if (losses > 0.0) gains / losses else null,
                    )
                }
    }
}
