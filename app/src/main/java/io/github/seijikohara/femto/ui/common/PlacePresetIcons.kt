package io.github.seijikohara.femto.ui.common

import androidx.compose.ui.graphics.vector.ImageVector
import com.composables.icons.lucide.Briefcase
import com.composables.icons.lucide.Coffee
import com.composables.icons.lucide.Droplets
import com.composables.icons.lucide.Flame
import com.composables.icons.lucide.Heart
import com.composables.icons.lucide.House
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MapPin
import com.composables.icons.lucide.Moon
import com.composables.icons.lucide.PersonStanding
import com.composables.icons.lucide.Recycle
import com.composables.icons.lucide.ShoppingBag
import com.composables.icons.lucide.Star
import com.composables.icons.lucide.Tent
import com.composables.icons.lucide.WashingMachine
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
        PlaceIcon.TENT -> Lucide.Tent
        PlaceIcon.MOON -> Lucide.Moon
        PlaceIcon.DROPLETS -> Lucide.Droplets
        PlaceIcon.PERSON -> Lucide.PersonStanding
        PlaceIcon.RECYCLE -> Lucide.Recycle
        PlaceIcon.FLAME -> Lucide.Flame
        PlaceIcon.WASHING_MACHINE -> Lucide.WashingMachine
    }
