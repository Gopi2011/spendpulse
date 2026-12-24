package com.spendpulse.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import com.spendpulse.data.Txn

/** The icon of a transfer's sub-category (Family, Friends and so on), or null for anything else. */
@Composable
internal fun transferIcon(t: Txn): ImageVector? =
    if (t.category != "Transfers") null
    else categoryInfo(t.category).subs.firstOrNull { it.name == t.subCategory }?.icon

/** Shows that icon, and pops to the new one when the sub-category is changed. */
@Composable
internal fun TransferMark(icon: ImageVector, size: Dp) {
    AnimatedContent(
        icon,
        transitionSpec = {
            (scaleIn(spring(dampingRatio = .45f, stiffness = Spring.StiffnessMediumLow)) + fadeIn())
                .togetherWith(scaleOut(tween(120)) + fadeOut(tween(120)))
        },
        label = "transfer"
    ) { shown ->
        Box(
            Modifier.size(size).clip(CircleShape).background(Color(categoryInfo("Transfers").color)),
            contentAlignment = Alignment.Center
        ) { Icon(shown, null, Modifier.size(size * .56f), tint = Color.White) }
    }
}
