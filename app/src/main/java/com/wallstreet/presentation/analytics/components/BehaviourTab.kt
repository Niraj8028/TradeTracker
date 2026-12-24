package com.wallstreet.presentation.analytics.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wallstreet.core.util.formatPnl
import com.wallstreet.domain.analytics.BehaviourAnalysis
import com.wallstreet.domain.analytics.PlanAdherence
import com.wallstreet.domain.model.insights.Insight
import com.wallstreet.presentation.components.InsightsCard
import com.wallstreet.ui.theme.DangerRed
import com.wallstreet.ui.theme.LocalCurrencySymbol
import com.wallstreet.ui.theme.PrimaryBlue
import com.wallstreet.ui.theme.SuccessGreen
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun BehaviourTab(
    behaviour: BehaviourAnalysis,
    plan: PlanAdherence?,
    insights: List<Insight>,
    onEditPlan: () -> Unit,
) {
    if (behaviour.byTradeOfDay.isEmpty()) {
        EmptyAnalysis(
            icon = Icons.Outlined.Psychology,
            title = "No closed trades yet",
            message = "Close a few trades in this period to see how you trade after wins, after losses and on busy days.",
        )
        return
    }
    AnalysisPage {
        InsightsCard(title = "Habit coaching", insights = insights, icon = Icons.Outlined.Psychology)
        PlanCard(plan, onEditPlan)

        AnalysisCard(
            title = "After a win, after a loss",
            subtitle = "Your next trade on the same day",
            help = "Losing makes most people want to win it back. If the trade after a loss does much worse than your " +
                "usual one, a short break after each loss is worth real money.",
        ) {
            val groups = listOfNotNull(behaviour.afterWin, behaviour.afterLoss, behaviour.afterLossStreak)
            if (groups.isEmpty()) {
                UnlockHint("Needs a day with more than one closed trade.")
            } else {
                GroupBars(groups = groups)
                behaviour.sizeAfterLossRatio?.let { ratio ->
                    CardDivider()
                    MetricRow(
                        label = "Position size after a loss",
                        value = "${String.format(Locale.US, "%.1f", ratio)}x",
                        valueColor = if (ratio >= 1.3) DangerRed else MaterialTheme.colorScheme.onSurface,
                        meaning = when {
                            ratio >= 1.3 -> "You trade bigger right after losing. This is how small losses turn into big ones"
                            ratio <= 0.8 -> "You trade smaller right after losing"
                            else -> "You keep your size steady after losing"
                        },
                    )
                }
            }
        }

        AnalysisCard(title = "First trade to last", subtitle = "Results by order within the day") {
            GroupBars(groups = behaviour.byTradeOfDay)
        }

        AnalysisCard(title = "Quiet days and busy days", subtitle = "Total result by trades per day") {
            GroupBars(groups = behaviour.byDailyCount, unit = "day")
        }

        AnalysisCard(title = "How you felt") {
            if (behaviour.byEmotion.isEmpty()) {
                UnlockHint("Pick how you felt when you log a trade to see which moods cost you.")
            } else {
                GroupBars(groups = behaviour.byEmotion)
            }
        }

        val planGroups = listOfNotNull(behaviour.followedPlan, behaviour.brokePlan)
        AnalysisCard(title = "Following your plan") {
            if (planGroups.isEmpty()) {
                UnlockHint("Mark whether each trade followed your plan to see what that is worth.")
            } else {
                GroupBars(groups = planGroups)
            }
        }

        AnalysisCard(title = "Setup quality", subtitle = "By the grade you gave the trade") {
            if (behaviour.byRating.isEmpty()) {
                UnlockHint("Grade each setup from 1 to 5 stars to check that your best setups really do pay best.")
            } else {
                GroupBars(groups = behaviour.byRating)
            }
        }
    }
}

@Composable
private fun PlanCard(plan: PlanAdherence?, onEditPlan: () -> Unit) {
    val currency = LocalCurrencySymbol.current
    AnalysisCard(
        title = "Your limits",
        subtitle = if (plan == null) null else "Checked against every closed trade in this period",
    ) {
        if (plan == null) {
            UnlockHint("Set a daily loss limit, a trade limit or a risk per trade, and this will show how well you keep to them.")
        } else {
            MetricRow(
                label = "Days within your limits",
                value = "${plan.adherence.roundToInt()}%",
                meaning = "${plan.cleanDays} of ${plan.tradingDays} trading days",
                valueColor = if (plan.adherence >= 80) SuccessGreen else MaterialTheme.colorScheme.onSurface,
            )
            Meter(fraction = (plan.adherence / 100).toFloat(), color = PrimaryBlue)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniStat("Days past the loss limit", "${plan.daysOverLossLimit}", Modifier.weight(1f))
                MiniStat("Days over the trade limit", "${plan.daysOverTradeLimit}", Modifier.weight(1f))
                MiniStat("Trades risking too much", "${plan.oversizedTrades}", Modifier.weight(1f))
            }
            if (plan.tradesAfterLimit > 0) {
                CardDivider()
                MetricRow(
                    label = "Trades after a limit was hit",
                    value = plan.pnlAfterLimit.formatPnl(currency),
                    valueColor = resultColor(plan.pnlAfterLimit),
                    meaning = "${plan.tradesAfterLimit} ${if (plan.tradesAfterLimit == 1) "trade" else "trades"} you had planned not to take",
                )
            }
        }
        TextButton(onClick = onEditPlan) {
            Text(
                text = if (plan == null) "Set your limits" else "Edit limits",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = PrimaryBlue,
            )
        }
    }
}
