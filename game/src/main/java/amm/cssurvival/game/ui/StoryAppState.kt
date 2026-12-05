package amm.cssurvival.game.ui

import amm.cssurvival.game.state.PlayerStats
import amm.cssurvival.game.story.NodeType
import amm.cssurvival.game.story.Story
import amm.cssurvival.game.story.StoryNode
import amm.cssurvival.game.story.StoryRunner
import com.jme3.app.Application
import com.jme3.app.SimpleApplication
import com.jme3.app.state.BaseAppState
import com.jme3.input.KeyInput
import com.jme3.input.MouseInput
import com.jme3.input.controls.ActionListener
import com.jme3.input.controls.KeyTrigger
import com.jme3.input.controls.MouseButtonTrigger

class StoryAppState(
    private val story: Story,
    private val stats: PlayerStats,
    private val onLaunchMinigame: (minigameId: String) -> Unit
) : BaseAppState() {

    private lateinit var app: SimpleApplication
    private lateinit var dialogView: DialogView
    private lateinit var runner: StoryRunner
    private var lastWidth = -1
    private var lastHeight = -1

    private val actionListener = ActionListener { name, isPressed, _ ->
        if (!isPressed || !isEnabled) return@ActionListener
        when (name) {
            "ui_click" -> dialogView.click(app.inputManager.cursorPosition)
            "key_1" -> dialogView.pick(0)
            "key_2" -> dialogView.pick(1)
            "key_3" -> dialogView.pick(2)
        }
    }

    override fun onEnable() {
        if (::dialogView.isInitialized) {
            dialogView.setVisible(true)
        }
    }

    override fun onDisable() {
        if (::dialogView.isInitialized) {
            dialogView.setVisible(false)
        }
    }

    override fun initialize(application: Application) {
        app = application as SimpleApplication
        app.flyByCamera?.isEnabled = false
        app.inputManager.isCursorVisible = true

        val font = app.assetManager.loadFont("Interface/Fonts/Default.fnt")
        dialogView = DialogView(app.guiNode, app.assetManager, font, app.camera)

        runner = StoryRunner(story) { node -> renderNode(node) }
        setupInput()
        runner.start()
        dialogView.setVisible(isEnabled)
    }

    fun jumpTo(nodeId: String) {
        runner.jumpTo(nodeId)
    }

    private fun renderNode(node: StoryNode) {
        node.bg?.let { app.viewPort.backgroundColor = hexColor(it) }

        val header = "[${stats.formattedTime()} | Composure ${stats.composure}% | Quality ${stats.projectQuality}%]\n${node.title}"

        val options = when (node.type) {
            NodeType.CHOICE, NodeType.ENDING -> node.choices.map { it.label }
            NodeType.MINIGAME -> listOf("Continue")
            NodeType.WAIT -> emptyList()
        }

        val onPick: (Int) -> Unit = { idx ->
            when (node.type) {
                NodeType.CHOICE -> pickChoice(node, idx)
                NodeType.ENDING -> {
                    stats.reset()
                    runner.restart()
                }
                NodeType.MINIGAME -> onLaunchMinigame(node.minigame ?: "bedroom_roam")
                NodeType.WAIT -> Unit
            }
        }

        dialogView.show(header, node.text, options, onPick)
        if (node.type == NodeType.WAIT) {
            dialogView.setFooter("Snoozing... %.1fs left".format(runner.secondsLeft))
        }
    }

    private fun pickChoice(node: StoryNode, index: Int) {
        val choice = node.choices.getOrNull(index) ?: return
        stats.applyDelta(choice.minutes, choice.composure, choice.quality)
        val launch = choice.launch
        if (launch != null) onLaunchMinigame(launch) else runner.choose(index)
    }

    /** One-button message screen, used to show minigame results. */
    fun showMessage(title: String, body: String, buttonLabel: String, onContinue: () -> Unit) {
        val header = "[${stats.formattedTime()} | Composure ${stats.composure}% | Quality ${stats.projectQuality}%]\n$title"
        dialogView.show(header, body, listOf(buttonLabel)) { onContinue() }
    }

    private fun setupInput() {
        val input = app.inputManager
        input.addMapping("ui_click", MouseButtonTrigger(MouseInput.BUTTON_LEFT))
        input.addMapping("key_1", KeyTrigger(KeyInput.KEY_1))
        input.addMapping("key_2", KeyTrigger(KeyInput.KEY_2))
        input.addMapping("key_3", KeyTrigger(KeyInput.KEY_3))
        input.addListener(actionListener, "ui_click", "key_1", "key_2", "key_3")
    }

    override fun update(tpf: Float) {
        val w = app.camera.width
        val h = app.camera.height
        if (w != lastWidth || h != lastHeight) {
            lastWidth = w
            lastHeight = h
            dialogView.relayout()
        }

        if (isEnabled) {
            dialogView.hover(app.inputManager.cursorPosition)
        }

        runner.update(tpf)
        if (runner.current.type == NodeType.WAIT) {
            dialogView.setFooter("Snoozing... %.1fs left".format(runner.secondsLeft.coerceAtLeast(0f)))
        }
    }

    override fun cleanup(application: Application) {
        app.inputManager.removeListener(actionListener)
        app.inputManager.deleteMapping("ui_click")
        app.inputManager.deleteMapping("key_1")
        app.inputManager.deleteMapping("key_2")
        app.inputManager.deleteMapping("key_3")
    }
}