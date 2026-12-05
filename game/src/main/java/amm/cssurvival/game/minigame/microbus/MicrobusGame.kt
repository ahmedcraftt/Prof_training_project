package amm.cssurvival.game.minigame.microbus

import amm.cssurvival.game.minigame.MinigameResult
import kotlin.math.abs
import kotlin.random.Random

/** A bus is hail-able while its progress is inside this window (0 = far right, 1 = far left). */
const val HAIL_START = 0.35f
const val HAIL_END = 0.65f

private const val MERCY_AFTER_BUSES = 14
private const val MERCY_AFTER_SECONDS = 75f
private val PHRASES = listOf("%s?", "You are going to %s?", "Are you getting off at %s?")

enum class Phase { WAITING, ASKING, BOARDING, DONE }

/**
 * Hand signs drawn as little rectangles (x, y, w, h on a 0..100 grid, y down), so there is no art yet.
 * PLACEHOLDER MAPPING: swap in the real Alexandria signs later - only [Destination] needs to change.
 */
enum class Gesture(val rects: List<FloatArray>) {
    POINT_UP(listOf(floatArrayOf(30f, 50f, 40f, 40f), floatArrayOf(45f, 8f, 10f, 44f))),
    POINT_DOWN(listOf(floatArrayOf(30f, 10f, 40f, 40f), floatArrayOf(45f, 48f, 10f, 44f))),
    TWO_FINGERS(
        listOf(
            floatArrayOf(30f, 52f, 40f, 38f),
            floatArrayOf(36f, 8f, 9f, 46f),
            floatArrayOf(55f, 8f, 9f, 46f)
        )
    ),
    FLAT_PALM(
        listOf(
            floatArrayOf(14f, 46f, 72f, 44f),
            floatArrayOf(16f, 16f, 11f, 32f),
            floatArrayOf(32f, 10f, 11f, 38f),
            floatArrayOf(48f, 10f, 11f, 38f),
            floatArrayOf(64f, 16f, 11f, 32f)
        )
    )
}

enum class Destination(val title: String, val gesture: Gesture) {
    ABU_QIR("Abu Qir", Gesture.POINT_UP),
    MANDARA("Mandara", Gesture.POINT_DOWN),
    ASAFRAH("Asafrah", Gesture.TWO_FINGERS),
    ANWAR_SADAT("Anwar Sadat St.", Gesture.FLAT_PALM)
}

/** Difficulty ramps up with the number of buses that have shown up. */
enum class Stage(
    val label: String,
    val windowSec: Float,      // how long a bus stays hail-able (generous early, tight late)
    val spacing: Float,        // seconds between buses
    val routeCount: Int,       // 2 = target + one decoy, 4 = every route
    val askChance: Float,      // chance the driver asks a question after stopping
    val misleadChance: Float,  // of those questions, how many are about the wrong place
    val thiefChance: Float,    // chance someone steals the seat at the door
    val pairs: Boolean,        // two buses at once
    val answerSec: Float,      // time to answer the driver
    val showLegend: Boolean    // on-screen sign cheat sheet
) {
    EARLY("Quiet street", 3.2f, 5.5f, 2, 0.30f, 0.0f, 0.0f, false, 4.0f, true),
    MIDDLE("Rush hour", 2.5f, 4.2f, 4, 0.50f, 0.2f, 0.12f, false, 3.2f, true),
    LATE("Total chaos", 2.1f, 3.4f, 4, 0.70f, 0.6f, 0.18f, false, 2.6f, false),
    FINAL("Everyone is late", 1.8f, 2.6f, 4, 0.80f, 0.5f, 0.30f, true, 2.4f, false)
}

class Bus(val id: Int, val route: Destination, val lane: Int, val stage: Stage) {
    var progress = 0f
    var handled = false
    val speed: Float = (HAIL_END - HAIL_START) / stage.windowSec
    val inWindow: Boolean get() = progress >= HAIL_START && progress <= HAIL_END
}

class DriverQuestion(val asked: Destination, val phrase: String, val correctAnswerIsYes: Boolean)

/** Pure game logic for the microbus minigame. No jME in here. */
class MicrobusGame(private val rng: Random = Random.Default) {

    val target: Destination = Destination.values().random(rng)
    private val decoy: Destination = Destination.values().filter { it != target }.random(rng)

    var phase: Phase = Phase.WAITING
        private set
    var stage: Stage = Stage.EARLY
        private set
    val buses = mutableListOf<Bus>()
    var message: String = "Stand by the road and wait for a microbus going your way."
        private set
    var question: DriverQuestion? = null
        private set
    var answerTimeLeft = 0f
        private set
    var answerTotal = 0f
        private set

    private var elapsed = 0f
    private var failures = 0
    private var composureLost = 0
    private var spawned = 0
    private var spawnTimer = 1f
    private var nextId = 0
    private var sinceTarget = 0
    private var thieves = 0
    private var lastWasThief = false
    private var thiefComing = false
    private var boardingTimer = 0f

    private val mercyActive: Boolean get() = spawned >= MERCY_AFTER_BUSES || elapsed >= MERCY_AFTER_SECONDS

    /** True while boarding if someone is about to steal the seat (lets the 3D view animate the thief). */
    val thiefIncoming: Boolean get() = phase == Phase.BOARDING && thiefComing

    /** Seconds left until the boarding attempt resolves. */
    val boardingTimeLeft: Float get() = if (phase == Phase.BOARDING) boardingTimer else 0f

    fun update(dt: Float) {
        if (phase == Phase.DONE) return
        elapsed += dt
        when (phase) {
            Phase.WAITING -> updateTraffic(dt)
            Phase.ASKING -> {
                answerTimeLeft -= dt
                if (answerTimeLeft <= 0f) {
                    loseRide("The driver waited, sighed, and drove off. Say something next time!", 6)
                }
            }
            Phase.BOARDING -> {
                boardingTimer -= dt
                if (boardingTimer <= 0f) resolveBoarding()
            }
            Phase.DONE -> Unit
        }
    }

    /** The player makes a hand sign at whichever bus is closest to the middle of the hail zone. */
    fun gesture(g: Gesture) {
        if (phase != Phase.WAITING) return
        val bus = buses.filter { it.inWindow && !it.handled }.minByOrNull { abs(it.progress - 0.5f) }
        if (bus == null) {
            message = "You wave at an empty road. Nobody is impressed."
            return
        }
        bus.handled = true
        if (bus.route != target) {
            composureLost += 2
            message = "That one was going to ${bus.route.title}. The driver ignores you. Awkward."
            return
        }
        if (g != target.gesture) {
            failures++
            composureLost += 2
            message = "Wrong sign. The driver looks straight through you."
            return
        }
        stopBus(bus)
    }

    /** The player answers the driver's question. */
    fun answer(yes: Boolean) {
        if (phase != Phase.ASKING) return
        val q = question ?: return
        if (yes == q.correctAnswerIsYes) {
            question = null
            message = if (yes) "You confirm. The driver nods." else "You shake your head. The driver grunts, satisfied."
            startBoarding(mercy = false)
        } else {
            loseRide("Wrong answer. The driver shrugs and speeds off.", 6)
        }
    }

    fun result(): MinigameResult {
        val minutes = (failures - 1).coerceAtLeast(0) * 5
        val composure = -composureLost + if (failures == 0) 3 else 0
        val body = when {
            failures == 0 -> "First try. You are basically a local legend."
            failures <= 2 -> "A couple of missed rides, but you made it on."
            else -> "It took $failures tries and a good chunk of your dignity."
        }
        return MinigameResult(minutes, composure, 0, "ON THE MICROBUS", body)
    }

    // ------------------------------------------------------------------ internals

    private fun updateTraffic(dt: Float) {
        val iter = buses.iterator()
        while (iter.hasNext()) {
            val bus = iter.next()
            bus.progress += bus.speed * dt
            if (bus.progress > 1.05f) {
                if (bus.route == target && !bus.handled) {
                    failures++
                    message = "Your microbus sailed past while you stood there. Classic."
                }
                iter.remove()
            }
        }

        if (mercyActive) {
            val gift = buses.firstOrNull { it.route == target && it.inWindow && !it.handled }
            if (gift != null) {
                gift.handled = true
                message = "A kind driver spots your tired face and pulls over."
                stopBus(gift)
                return
            }
        }

        spawnTimer -= dt
        if (spawnTimer <= 0f) {
            spawn()
            spawnTimer = stage.spacing * (0.8f + rng.nextFloat() * 0.5f)
        }
    }

    private fun spawn() {
        stage = stageFor(spawned)
        val count = if (stage.pairs && rng.nextFloat() < 0.6f) 2 else 1
        for (i in 0 until count) {
            val route = pickRoute()
            val bus = Bus(nextId++, route, spawned % 2, stage)
            bus.progress = -0.2f * i   // the second bus trails behind the first
            buses.add(bus)
            sinceTarget = if (route == target) 0 else sinceTarget + 1
            spawned++
        }
    }

    private fun stageFor(n: Int): Stage = when {
        n < 3 -> Stage.EARLY
        n < 6 -> Stage.MIDDLE
        n < 9 -> Stage.LATE
        else -> Stage.FINAL
    }

    private fun pickRoute(): Destination {
        // never let the player wait through more than two wrong buses in a row
        if (sinceTarget >= 2 || rng.nextFloat() < 0.4f) return target
        return if (stage.routeCount <= 2) decoy else Destination.values().filter { it != target }.random(rng)
    }

    private fun stopBus(bus: Bus) {
        buses.removeAll { it !== bus }
        val mercy = mercyActive
        if (!mercy && rng.nextFloat() < bus.stage.askChance) {
            val misleading = rng.nextFloat() < bus.stage.misleadChance
            val asked = if (misleading) Destination.values().filter { it != target }.random(rng) else target
            question = DriverQuestion(asked, PHRASES.random(rng).format(asked.title), !misleading)
            answerTotal = bus.stage.answerSec
            answerTimeLeft = answerTotal
            phase = Phase.ASKING
            message = "The driver stops and leans out of the window."
        } else {
            startBoarding(mercy)
        }
    }

    private fun startBoarding(mercy: Boolean) {
        val stageNow = buses.firstOrNull()?.stage ?: stage
        phase = Phase.BOARDING
        boardingTimer = 1.2f
        thiefComing = !mercy && !lastWasThief && thieves < 3 && rng.nextFloat() < stageNow.thiefChance
        message = "The door slides open. You step forward..."
    }

    private fun resolveBoarding() {
        if (thiefComing) {
            thieves++
            loseRide("Out of nowhere, someone elbowed past you and took the last seat!", 4, thief = true)
        } else {
            phase = Phase.DONE
            message = "You squeeze in between a stranger and a crate of tomatoes. Next stop: University."
        }
    }

    private fun loseRide(text: String, composure: Int, thief: Boolean = false) {
        failures++
        composureLost += composure
        lastWasThief = thief
        message = text
        question = null
        buses.clear()
        spawnTimer = 1.5f
        phase = Phase.WAITING
    }
}
