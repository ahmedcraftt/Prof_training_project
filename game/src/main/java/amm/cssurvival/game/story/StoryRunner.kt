package amm.cssurvival.game.story

/**
 * Pure game logic: knows the current node, handles choices and wait timers.
 * No jME in here, so it can be unit-tested and reused on every platform.
 */
class StoryRunner(
    private val story: Story,
    private val onEnter: (StoryNode) -> Unit
) {
    var current: StoryNode = story.nodes.getValue(story.start)
        private set

    var secondsLeft: Float = 0f
        private set

    fun start() = enter(story.start)

    fun restart() = enter(story.start)

    fun choose(index: Int) {
        current.choices.getOrNull(index)?.let { enter(it.goto) }
    }

    fun update(tpf: Float) {
        if (current.type != NodeType.WAIT) return
        secondsLeft -= tpf
        if (secondsLeft <= 0f) enter(checkNotNull(current.next))
    }

    fun jumpTo(id: String) {
        require(id in story.nodes) { "Unknown node '$id'" }
        enter(id)
    }

    private fun enter(id: String) {
        current = story.nodes.getValue(id)
        secondsLeft = current.seconds
        onEnter(current)
    }
}
