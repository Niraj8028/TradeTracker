package com.wallstreet.presentation.analytics.components

import androidx.compose.foundation.background
import androidx.compose.material3.Divider
import androidx.compose.ui.platform.LocalView
import com.wallstreet.core.util.HapticStyle
import com.wallstreet.core.util.haptic
import androidx.compose.material3.DividerDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabPosition
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.ui.unit.dp

data class TabItem(val name: String)

/** More than this can't share the width of a phone, so the row scrolls instead. */
private const val MAX_FIXED_TABS = 4

@Composable
fun AppTabRow(tabs: List<TabItem>, selectedIndex: Int, onTabChange: (Int) -> Unit) {
    val view = LocalView.current
    val indicator: @Composable (List<TabPosition>) -> Unit = { positions ->
        TabRowDefaults.Indicator(
            modifier = Modifier.tabIndicatorOffset(positions[selectedIndex]),
            color = MaterialTheme.colorScheme.primary
        )
    }
    val divider: @Composable () -> Unit = {
        HorizontalDivider(
            Modifier,
            DividerDefaults.Thickness,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
        )
    }
    val content: @Composable () -> Unit = {
        tabs.forEachIndexed { index, tab ->
            Tab(
                selected = index == selectedIndex,
                onClick = { view.haptic(HapticStyle.Light); onTabChange(index) },
                text = {
                    Text(
                        tab.name,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        color = if (index == selectedIndex)
                            MaterialTheme.colorScheme.primary
                        else
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                },
            )
        }
    }

    if (tabs.size > MAX_FIXED_TABS) {
        ScrollableTabRow(
            selectedTabIndex = selectedIndex,
            edgePadding = 8.dp,
            containerColor = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.primary,
            indicator = indicator,
            divider = divider,
            tabs = content
        )
    } else {
        TabRow(
            selectedTabIndex = selectedIndex,
            containerColor = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.primary,
            indicator = indicator,
            divider = divider,
            tabs = content
        )
    }
}
