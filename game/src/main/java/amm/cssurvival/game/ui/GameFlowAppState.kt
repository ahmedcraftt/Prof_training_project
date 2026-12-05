package amm.cssurvival.game.ui

import amm.cssurvival.game.Cssurvival
import amm.cssurvival.game.city.CityRideAppState
import amm.cssurvival.game.minigame.MinigameResult
import amm.cssurvival.game.minigame.laptop.LaptopMinigameState
import amm.cssurvival.game.minigame.microbus.MicrobusMinigameState
import amm.cssurvival.game.state.PlayerStats
import amm.cssurvival.game.story.Story
import com.jme3.app.Application
import com.jme3.app.state.BaseAppState

/**
 * Owns the flow between the story screens, the bedroom hub and the minigames.
 * Exactly one of those states is enabled at a time.
 */
class GameFlowAppState(private val story: Story) : BaseAppState() {

    val stats = PlayerStats()
    private lateinit var game: Cssurvival
    private lateinit var storyState: StoryAppState
    private lateinit var bedroomState: BedroomRoamAppState
    private lateinit var laptopState: LaptopMinigameState
    private lateinit var microbusState: MicrobusMinigameState
    private lateinit var cityRideState: CityRideAppState

    override fun initialize(app: Application) {
        game = app as Cssurvival
        game.setRoamingEnabled(false)

        storyState = StoryAppState(story, stats) { minigameId -> launch(minigameId) }
        bedroomState = BedroomRoamAppState(stats) { poi -> handleBedroomPoi(poi) }

        // After the laptop you are back in the bedroom; after the microbus the story moves on to scene 3.
        laptopState = LaptopMinigameState { result ->
            finishMinigame(laptopState, result) { enterBedroom() }
        }
        // Microbus -> ride through the city (if it has been generated) -> scene 3.
        microbusState = MicrobusMinigameState { result ->
            finishMinigame(microbusState, result) { startCityRide() }
        }
        cityRideState = CityRideAppState { result ->
            finishMinigame(cityRideState, result) { storyState.jumpTo("scene3_campus") }
        }

        app.stateManager.attach(storyState)
        app.stateManager.attach(bedroomState)
        app.stateManager.attach(laptopState)
        app.stateManager.attach(microbusState)
        app.stateManager.attach(cityRideState)
        bedroomState.isEnabled = false
        laptopState.isEnabled = false
        microbusState.isEnabled = false
        cityRideState.isEnabled = false
    }

    private fun launch(minigameId: String) {
        when (minigameId) {
            "bedroom_roam" -> enterBedroom()
            "laptop" -> beginMinigame { laptopState.begin() }
            "microbus" -> beginMinigame { microbusState.begin() }
            "city_ride" -> startCityRide()
            // Later: "wardrobe", "campus", "discussion"
            else -> println("Unknown minigame id '$minigameId'")
        }
    }

    /** The ride needs the generated city (./gradlew :mapgen:run). Without it, go straight on. */
    private fun startCityRide() {
        if (!cityRideState.isAvailable()) {
            storyState.jumpTo("scene3_campus")
            return
        }
        beginMinigame {
            if (!cityRideState.begin()) {
                println("City ride: no route from 'home' to 'campus' - check the places in mapgen/config")
                storyState.isEnabled = true
                storyState.jumpTo("scene3_campus")
            }
        }
    }

    private fun beginMinigame(start: () -> Unit) {
        storyState.isEnabled = false
        bedroomState.isEnabled = false
        game.setRoamingEnabled(false)
        start()
    }

    private fun finishMinigame(state: BaseAppState, result: MinigameResult, next: () -> Unit) {
        state.isEnabled = false
        stats.applyDelta(result.minutes, result.composure, result.quality)
        storyState.isEnabled = true
        storyState.showMessage(result.headline, result.summary(), "Continue", next)
    }

    private fun enterBedroom() {
        game.setSleeperVisible(false)      // you are up: the camera is your eyes now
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
        app.stateManager.detach(laptopState)
        app.stateManager.detach(microbusState)
        app.stateManager.detach(cityRideState)
    }

    override fun onEnable() {}
    override fun onDisable() {}
}
