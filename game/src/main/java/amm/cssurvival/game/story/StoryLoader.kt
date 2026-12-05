package amm.cssurvival.game.story

import com.jme3.asset.AssetKey
import com.jme3.asset.AssetManager
import kotlinx.serialization.json.Json

object StoryLoader {
    private val json = Json { ignoreUnknownKeys = true }

    /** Loads a story JSON through jME's AssetManager so it also works on Android later. */
    fun load(assets: AssetManager, path: String): Story {
        val info = assets.locateAsset(AssetKey<Any>(path)) ?: error("Story file not found: $path")
        val raw = info.openStream().bufferedReader(Charsets.UTF_8).use { it.readText() }
        val story = json.decodeFromString(Story.serializer(), raw)
        validate(story)
        return story
    }

    /** Fails fast with a readable message instead of crashing mid-game on a typo in the JSON. */
    private fun validate(story: Story) {
        require(story.start in story.nodes) { "Start node '${story.start}' does not exist" }
        story.nodes.forEach { (id, node) ->
            node.choices.forEach {
                require(it.launch != null || it.goto in story.nodes) {
                    "Node '$id': choice '${it.label}' points to missing node '${it.goto}'"
                }
            }
            if (node.type == NodeType.WAIT) {
                val next = node.next
                require(next != null && next in story.nodes) { "Wait node '$id' needs a valid 'next'" }
            }
        }
    }
}
