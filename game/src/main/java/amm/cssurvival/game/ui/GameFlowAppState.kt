package amm.cssurvival.game.ui

import amm.cssurvival.game.Cssurvival
import amm.cssurvival.game.state.PlayerStats
import amm.cssurvival.game.story.Story
import com.jme3.app.Application
import com.jme3.app.state.BaseAppState

class GameFlowAppState(private val story: Story) : BaseAppState() {

    val stats = PlayerStats()
    private lateinit var game: Cssurvival
    private lateinit var storyState: StoryAppState
    private lateinit var bedroomState: BedroomRoamAppState

    override fun initialize(app: Application) {
        game = app as Cssurvival
        game.setRoamingEnabled(false)
        storyState = StoryAppState(story, stats) { minigameId ->
            when (minigameId) {
                "bedroom_roam" -> enterBedroom()
                // Later: "minigame_laptop" -> enterLaptopPuzzle(), "minigame_wardrobe" -> enterWardrobe()
            }
        }

        bedroomState = BedroomRoamAppState(stats) { poi ->
            handleBedroomPoi(poi)
        }

        app.stateManager.attach(storyState)
        app.stateManager.attach(bedroomState)
        bedroomState.isEnabled = false
    }

    private fun enterBedroom() {
        storyState.isEnabled = false
        bedroomState.isEnabled = true
        game.setRoamingEnabled(true)
    }

    private fun openStoryNode(nodeId: String) {
        game.setRoamingEnabled(false)
        bedroomState.isEnabled = false
        storyState.isEnabled = true
        storyState.jumpTo(nodeId)
    }

    private fun handleBedroomPoi(poi: BedroomPoi) {
        when (poi) {
            BedroomPoi.LAPTOP -> openStoryNode("poi_laptop")
            BedroomPoi.CLOSET -> openStoryNode("poi_closet")
            BedroomPoi.NOTEBOOK -> openStoryNode("poi_notebook")
            BedroomPoi.DOOR -> openStoryNode("poi_door")
        }
    }

    override fun cleanup(app: Application) {
        app.stateManager.detach(storyState)
        app.stateManager.detach(bedroomState)
    }

    override fun onEnable() {}
    override fun onDisable() {}
}