package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.data.places.SavedPlace
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.common.glassChrome
import io.github.seijikohara.femto.ui.common.imageVector
import io.github.seijikohara.femto.ui.home.HomeAction
import io.github.seijikohara.femto.ui.locale.contentDirection
import io.github.seijikohara.femto.ui.theme.FemtoDimens

@Composable
internal fun DestinationShortcuts(
    places: List<SavedPlace>,
    onAction: (HomeAction) -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState = rememberHazeState(),
    glassConfig: GlassConfig = GlassConfig(),
    enabled: Boolean = true,
) = LazyRow(
    modifier = modifier,
    horizontalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
) {
    items(places, key = { it.id }) { place ->
        Row(
            modifier =
                Modifier
                    .height(FemtoDimens.MinTouchTarget)
                    .widthIn(min = FemtoDimens.MinTouchTarget, max = FemtoDimens.MinTouchTarget * 4)
                    .glassChrome(MaterialTheme.shapes.large, hazeState, glassConfig)
                    .clickable(
                        enabled = enabled,
                        role = Role.Button,
                    ) { onAction(HomeAction.Navigate(place.target, place.title)) }
                    .padding(horizontal = FemtoDimens.OverlayPaddingHorizontal),
            horizontalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = place.displayIcon.imageVector,
                contentDescription = null,
                modifier = Modifier.size(FemtoDimens.ControlIconSize),
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = place.title,
                style = MaterialTheme.typography.titleMedium.contentDirection(),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
