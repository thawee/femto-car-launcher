package io.github.seijikohara.femto.ui.common

import androidx.compose.ui.graphics.vector.ImageVector
import com.composables.icons.lucide.Briefcase
import com.composables.icons.lucide.Coffee
import com.composables.icons.lucide.Heart
import com.composables.icons.lucide.House
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MapPin
import com.composables.icons.lucide.ShoppingBag
import com.composables.icons.lucide.Star
import io.github.seijikohara.femto.data.places.PlaceIcon

internal val PlaceIcon.imageVector: ImageVector
    get() = when (this) {
        PlaceIcon.MAP_PIN -> Lucide.MapPin
        PlaceIcon.HOME -> Lucide.House
        PlaceIcon.BRIEFCASE -> Lucide.Briefcase
        PlaceIcon.STAR -> Lucide.Star
        PlaceIcon.HEART -> Lucide.Heart
        PlaceIcon.SHOPPING_BAG -> Lucide.ShoppingBag
        PlaceIcon.COFFEE -> Lucide.Coffee
    }
