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
import androidx.compose.ui.unit.Dp
import com.spendpulse.data.Txn

/** The icon of the payment's sub-category, or null when it has none and the category's own shows. */
@Composable
internal fun subIcon(t: Txn): SubCategory? =
    t.subCategory?.let { name -> categoryInfo(t.category).subs.firstOrNull { it.name == name } }

/** Shows that icon in the category's colour, and pops to the new one when it is changed. */
@Composable
internal fun SubMark(category: String, sub: SubCategory, size: Dp) {
    AnimatedContent(
        category to sub,
        transitionSpec = {
            (scaleIn(spring(dampingRatio = .45f, stiffness = Spring.StiffnessMediumLow)) + fadeIn())
                .togetherWith(scaleOut(tween(120)) + fadeOut(tween(120)))
        },
        label = "sub"
    ) { (cat, shown) ->
        val mark: @Composable () -> Unit = {
            Box(
                Modifier.size(size).clip(CircleShape).background(Color(categoryInfo(cat).color)),
                contentAlignment = Alignment.Center
            ) { Icon(shown.icon, shown.name, Modifier.size(size * .56f), tint = Color.White) }
        }
        // A named subscription keeps its own brand icon, when icons are switched on.
        val domain = brandDomains[shown.name]?.takeIf { cat == "Subscriptions" && MerchantIcons.enabled }
        if (domain != null) SiteIcon(domain, shown.name, Modifier.size(size).clip(CircleShape)) { mark() }
        else mark()
    }
}
