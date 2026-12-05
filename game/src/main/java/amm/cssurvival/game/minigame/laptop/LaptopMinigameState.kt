package amm.cssurvival.game.minigame.laptop

import amm.cssurvival.game.minigame.MinigameResult
import amm.cssurvival.game.ui.MiniScreen
import com.jme3.app.Application
import com.jme3.app.SimpleApplication
import com.jme3.app.state.BaseAppState
import com.jme3.font.BitmapText
import com.jme3.input.KeyInput
import com.jme3.input.MouseInput
import com.jme3.input.controls.ActionListener
import com.jme3.input.controls.KeyTrigger
import com.jme3.input.controls.MouseButtonTrigger
import com.jme3.math.ColorRGBA
import kotlin.math.ceil

private const val CLICK = "laptop_click"
private val KEY_NAMES = (1..5).map { "laptop_k$it" }
private val KEY_CODES = intArrayOf(KeyInput.KEY_1, KeyInput.KEY_2, KeyInput.KEY_3, KeyInput.KEY_4, KeyInput.KEY_5)

private val BG = ColorRGBA(0.07f, 0.08f, 0.11f, 1f)
private val BAR = ColorRGBA(0.14f, 0.15f, 0.20f, 1f)
private val WHITE = ColorRGBA(0.93f, 0.94f, 0.97f, 1f)
private val CYAN = ColorRGBA(0.45f, 0.85f, 0.95f, 1f)
private val ORANGE = ColorRGBA(1f, 0.72f, 0.32f, 1f)
private val RED = ColorRGBA(1f, 0.35f, 0.35f, 1f)
private val YELLOW = ColorRGBA(1f, 0.85f, 0.35f, 1f)

/**
 * The laptop minigame: a fake build dashboard with a 90 second deadline.
 * Call [begin] to start a run; [onFinished] fires once with the result.
 */
class LaptopMinigameState(
    private val onFinished: (MinigameResult) -> Unit
) : BaseAppState() {

    private lateinit var app: SimpleApplication
    private lateinit var screen: MiniScreen

    private var session: LaptopSession? = null
    private var activeProblem: Problem? = null
    private var flash = ""
    private var done = false

    private var timerText: BitmapText? = null
    private var logText: BitmapText? = null
    private var timerShown = -1
    private var logShown = ""
    private var lastWidth = -1
    private var lastHeight = -1

    private val listener = ActionListener { name, pressed, _ ->
        if (pressed && isEnabled) {
            if (name == CLICK) {
                screen.click(app.inputManager.cursorPosition)
            } else if (name.startsWith("laptop_k")) {
                screen.pick(name.removePrefix("laptop_k").toInt() - 1)
            }
        }
    }

    override fun initialize(application: Application) {
        app = application as SimpleApplication
        val font = app.assetManager.loadFont("Interface/Fonts/Default.fnt")
        screen = MiniScreen(app.guiNode, app.assetManager, font, app.camera)
        screen.setVisible(false)

        val input = app.inputManager
        input.addMapping(CLICK, MouseButtonTrigger(MouseInput.BUTTON_LEFT))
        KEY_NAMES.forEachIndexed { i, name -> input.addMapping(name, KeyTrigger(KEY_CODES[i])) }
        input.addListener(listener, *(listOf(CLICK) + KEY_NAMES).toTypedArray())
    }

    /** Starts a fresh run. */
    fun begin() {
        session = LaptopSession()
        activeProblem = null
        flash = "Deadline in 90 seconds. Everything is on fire. Pick a problem."
        done = false
        screen.lockInput(0.3f)
        build()
        isEnabled = true
    }

    override fun update(tpf: Float) {
        val s = session ?: return
        screen.tick(tpf)

        if (app.camera.width != lastWidth || app.camera.height != lastHeight) {
            build()
        }
        screen.hover(app.inputManager.cursorPosition)
        if (done) return

        s.tick(tpf)
        refreshHeader(s)
        if (s.finished) {
            done = true
            onFinished(s.result())
        }
    }

    private fun build() {
        val s = session ?: return
        lastWidth = app.camera.width
        lastHeight = app.camera.height

        screen.clear()
        screen.backdrop(BG)
        screen.panel(0f, 0f, 1280f, 56f, BAR)
        screen.text("project-final-FINAL-v7  |  Build Dashboard", 24f, 14f, 26f, WHITE)
        timerText = screen.text("", 930f, 12f, 30f, YELLOW)
        logText = screen.text("", 24f, 68f, 24f, CYAN)
        screen.text(flash, 24f, 108f, 24f, ORANGE, wrap = 1230f)

        val p = activeProblem
        if (p == null) dashboard(s) else challenge(p)

        // Must always be available, even while the build is failing.
        screen.button("It works on my machine.", 24f, 640f, 520f, 56f, 26f, numbered = false) {
            session?.giveUp()
        }

        timerShown = -1
        logShown = ""
        refreshHeader(s)
    }

    private fun dashboard(s: LaptopSession) {
        screen.text("Problems (${s.problems.size}) - pick one:", 24f, 190f, 26f, WHITE)
        s.problems.forEachIndexed { i, p ->
            screen.button("${i + 1}. ${p.title}   [${p.file}]", 24f, 235f + i * 66f, 900f, 56f) {
                activeProblem = p
                flash = ""
                build()
            }
        }
    }

    private fun challenge(p: Problem) {
        screen.button("Back to dashboard", 960f, 235f, 296f, 48f, 22f, numbered = false) {
            activeProblem = null
            build()
        }
        when (p) {
            is Problem.MissingSemicolon -> {
                screen.text("${p.file}: one line is missing its semicolon. Click it.", 24f, 190f, 26f, WHITE)
                p.lines.forEachIndexed { i, line ->
                    screen.button("${i + 1}. $line", 24f, 235f + i * 56f, 900f, 48f) {
                        if (i == p.badIndex) solved(p) else wrong("That line was fine. Your IDE is judging you.")
                    }
                }
            }

            is Problem.MergeConflict -> {
                screen.text(
                    "${p.file} has a merge conflict.\nContext: ${p.comment}\nWhich side do you keep?",
                    24f, 190f, 26f, WHITE, wrap = 1230f
                )
                val labels = listOf("Keep HEAD:      ", "Keep INCOMING:  ")
                p.options.forEachIndexed { i, option ->
                    screen.button("${i + 1}. ${labels[i]}$option", 24f, 330f + i * 72f, 1100f, 60f) {
                        if (i == p.correct) solved(p) else wrong("Wrong side. Git remembers everything.")
                    }
                }
            }

            is Problem.Dependency -> {
                screen.text(p.error, 24f, 190f, 24f, RED, wrap = 1230f)
                screen.text("Which dependency fixes it?", 24f, 240f, 26f, WHITE)
                p.options.forEachIndexed { i, option ->
                    screen.button("${i + 1}. $option", 24f, 290f + i * 66f, 900f, 56f) {
                        if (i == p.correct) solved(p) else wrong("Nope. Now it fails in a new and exciting way.")
                    }
                }
            }
        }
    }

    private fun solved(p: Problem) {
        val s = session ?: return
        flash = s.markFixed(p)
        activeProblem = null
        build()
    }

    private fun wrong(message: String) {
        session?.penalize()
        flash = "$message (-${LaptopTuning.WRONG_PICK_PENALTY_SECONDS.toInt()}s)"
        build()
    }

    private fun refreshHeader(s: LaptopSession) {
        val secs = ceil(s.timeLeft).toInt()
        if (secs != timerShown) {
            timerShown = secs
            timerText?.text = "DEADLINE  %d:%02d".format(secs / 60, secs % 60)
            timerText?.color = if (secs <= 15) RED else YELLOW
        }
        val log = s.buildLog()
        if (log != logShown) {
            logShown = log
            logText?.text = log
        }
    }

    override fun cleanup(application: Application) {
        val input = app.inputManager
        input.removeListener(listener)
        (listOf(CLICK) + KEY_NAMES).forEach { if (input.hasMapping(it)) input.deleteMapping(it) }
        screen.dispose()
    }

    override fun onEnable() {
        if (::screen.isInitialized) screen.setVisible(true)
    }

    override fun onDisable() {
        if (::screen.isInitialized) screen.setVisible(false)
    }
}
