package amm.cssurvival.game.state

data class PlayerStats(
    var clockMinutes: Int = 8 * 60, // 08:00
    var composure: Int = 80,        // 0..100
    var projectQuality: Int = 65,   // 0..100
    var finishedSideAssignment: Boolean = false,
    var outfitPicked: Boolean = false
) {
    fun formattedTime(): String {
        val wrapped = ((clockMinutes % (24 * 60)) + (24 * 60)) % (24 * 60)
        val hours = wrapped / 60
        val mins = wrapped % 60
        return "%02d:%02d".format(hours, mins)
    }

    fun applyDelta(
        deltaMinutes: Int = 0,
        deltaComposure: Int = 0,
        deltaQuality: Int = 0
    ) {
        clockMinutes += deltaMinutes
        composure = (composure + deltaComposure).coerceIn(0, 100)
        projectQuality = (projectQuality + deltaQuality).coerceIn(0, 100)
    }

    fun reset() {
        clockMinutes = 8 * 60
        composure = 80
        projectQuality = 65
        finishedSideAssignment = false
        outfitPicked = false
    }
}