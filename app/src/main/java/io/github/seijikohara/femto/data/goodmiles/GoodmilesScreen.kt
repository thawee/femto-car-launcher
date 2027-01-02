package io.github.seijikohara.femto.data.goodmiles

/** Values accepted by Goodmiles MainActivity on both launch and onNewIntent. */
internal enum class GoodmilesScreen(
    val route: String,
) {
    ENGINE("Engine"),
    FUEL("Fuel"),
    MAINTENANCE("Maint"),
    CONNECTION("Connection"),
    SETTINGS("Settings"),
}
