package amm.cssurvival.game.story

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What kind of screen a story node produces. */
@Serializable
enum class NodeType {
    @SerialName("choice") CHOICE,      // shows text + buttons
    @SerialName("wait") WAIT,          // shows text, auto-advances to `next` after `seconds`
    @SerialName("minigame") MINIGAME,  // hands over to a mini-game (placeholder screen for now)
    @SerialName("ending") ENDING       // end of a route, offers restart
}

@Serializable
data class Choice(
    val label: String,
    val goto: String = "",             // next node (leave empty when using `launch`)
    val launch: String? = null,        // id of a minigame to start instead of going to a node
    val minutes: Int = 0,              // effects applied to PlayerStats when picked
    val composure: Int = 0,
    val quality: Int = 0
)

@Serializable
data class StoryNode(
    val type: NodeType = NodeType.CHOICE,
    val title: String = "",
    val text: String = "",
    val bg: String? = null,            // background colour, "#RRGGBB"
    val choices: List<Choice> = emptyList(),
    val seconds: Float = 0f,           // WAIT only
    val next: String? = null,          // WAIT only
    val minigame: String? = null       // MINIGAME only: id of the mini-game to launch later
)

@Serializable
data class Story(val start: String, val nodes: Map<String, StoryNode>)
