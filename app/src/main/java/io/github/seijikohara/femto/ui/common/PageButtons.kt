package io.github.seijikohara.femto.ui.common

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.ChevronUp
import com.composables.icons.lucide.Lucide
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon
import kotlinx.coroutines.launch

// A narrower window is a phone or a small unit, where a swipe is easy and the column would crowd the content.
private val PageButtonsMinWindowWidth = 960.dp

// Less than a full page, so the last row before a tap is still in sight after it.
private const val PAGE_FRACTION = 0.8f

/**
 * [content], scrolled by [scroll], with page up and page down buttons beside it while it is longer than its space: a
 * tap needs less aim on a vibrating screen than a swipe. Swiping still works.
 */
@Composable
internal fun PageButtonsFrame(
    scroll: ScrollableState,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val windowWidth = with(density) {
        LocalWindowInfo.current.containerSize.width
            .toDp()
    }
    val scope = rememberCoroutineScope()
    var pageHeight by remember { mutableIntStateOf(0) }
    val turn: (Int) -> Unit = { direction ->
        scope.launch { scroll.animateScrollBy(direction * pageHeight * PAGE_FRACTION) }
    }
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap)) {
        Box(modifier = Modifier.weight(1f).fillMaxHeight().onSizeChanged { pageHeight = it.height }) { content() }
        if (windowWidth >= PageButtonsMinWindowWidth && (scroll.canScrollForward || scroll.canScrollBackward)) {
            Column(
                modifier = Modifier.fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PageButton(
                    icon = Lucide.ChevronUp,
                    description = stringResource(R.string.page_up),
                    enabled = scroll.canScrollBackward,
                    onClick = { turn(-1) },
                )
                PageButton(
                    icon = Lucide.ChevronDown,
                    description = stringResource(R.string.page_down),
                    enabled = scroll.canScrollForward,
                    onClick = { turn(1) },
                )
            }
        }
    }
}

@Composable
private fun PageButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = FilledTonalIconButton(
    onClick = onClick,
    enabled = enabled,
    modifier = modifier.size(FemtoDimens.MinTouchTarget),
) {
    FemtoIcon(
        imageVector = icon,
        contentDescription = description,
        modifier = Modifier.size(FemtoDimens.ControlIconSize),
    )
}
