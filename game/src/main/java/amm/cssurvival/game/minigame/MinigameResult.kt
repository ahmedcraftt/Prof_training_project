package amm.cssurvival.game.minigame

/** What a minigame hands back to the game flow. Deltas are applied to PlayerStats. */
data class MinigameResult(
    val minutes: Int,
    val composure: Int,
    val quality: Int,
    val headline: String,
    val body: String
) {
    fun summary(): String {
        fun signed(v: Int) = if (v >= 0) "+$v" else "$v"
        return "$body\n\nTime ${signed(minutes)}m  |  Composure ${signed(composure)}%  |  Quality ${signed(quality)}%"
    }
}
