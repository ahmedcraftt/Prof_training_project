package amm.cssurvival.game.minigame.laptop

import amm.cssurvival.game.minigame.MinigameResult
import kotlin.math.ceil
import kotlin.random.Random

/** A single thing that is broken in the project. Each subclass is one little challenge. */
sealed class Problem(val title: String, val file: String) {
    /** Click the line that is missing its semicolon. */
    class MissingSemicolon(val lines: List<String>, val badIndex: Int) :
        Problem("Missing semicolon", "Main.java")

    /** Keep either the HEAD side (options[0]) or the incoming side (options[1]). */
    class MergeConflict(val comment: String, val options: List<String>, val correct: Int) :
        Problem("Merge conflict", "Cssurvival.java")

    /** Pick the library that fixes the error. */
    class Dependency(val error: String, val options: List<String>, val correct: Int) :
        Problem("Unresolved dependency", "build.gradle")
}

enum class Outcome { BUILD_PASSED, DEADLINE_MISSED, WORKS_ON_MY_MACHINE }

/** All the balancing numbers in one place. */
object LaptopTuning {
    const val DEADLINE_SECONDS = 90f
    const val WRONG_PICK_PENALTY_SECONDS = 4f
    const val REGRESSION_CHANCE = 0.35f      // fixing one problem sometimes breaks something else
    const val MAX_REGRESSIONS = 2
    const val QUALITY_PER_FIX = 7
    const val QUALITY_BUILD_BONUS = 8
    const val REAL_SECONDS_PER_GAME_MINUTE = 3f
}

/** Pure game logic for the laptop minigame. No jME in here. */
class LaptopSession(private val rng: Random = Random.Default) {

    val problems: MutableList<Problem> = mutableListOf(
        ProblemFactory.missingSemicolon(rng),
        ProblemFactory.mergeConflict(rng),
        ProblemFactory.dependency(rng)
    ).also { it.shuffle(rng) }

    var timeLeft: Float = LaptopTuning.DEADLINE_SECONDS
        private set
    var elapsed: Float = 0f
        private set
    var fixedCount: Int = 0
        private set
    var outcome: Outcome? = null
        private set

    private var regressions = 0

    val finished: Boolean get() = outcome != null

    fun tick(dt: Float) {
        if (finished) return
        elapsed += dt
        timeLeft -= dt
        checkDeadline()
    }

    fun penalize(seconds: Float = LaptopTuning.WRONG_PICK_PENALTY_SECONDS) {
        if (finished) return
        timeLeft -= seconds
        checkDeadline()
    }

    /** Marks a problem as fixed and returns the flavour text to show. */
    fun markFixed(problem: Problem): String {
        problems.remove(problem)
        fixedCount++
        if (regressions < LaptopTuning.MAX_REGRESSIONS && rng.nextFloat() < LaptopTuning.REGRESSION_CHANCE) {
            regressions++
            val fresh = ProblemFactory.any(rng)
            problems.add(fresh)
            return "Fixed! ...and that somehow broke: ${fresh.title}. Classic."
        }
        if (problems.isEmpty()) {
            outcome = Outcome.BUILD_PASSED
            return "BUILD SUCCESSFUL. Nobody trusts it, but it is green."
        }
        return "Fixed! ${problems.size} to go."
    }

    /** The button that must always be available, even while the build is failing. */
    fun giveUp() {
        if (!finished) outcome = Outcome.WORKS_ON_MY_MACHINE
    }

    /** One line of the fake build log, driven by how much of the deadline is gone. */
    fun buildLog(): String {
        when (outcome) {
            Outcome.BUILD_PASSED -> return "[100%] BUILD SUCCESSFUL"
            Outcome.DEADLINE_MISSED -> return "BUILD FAILED  -  Error: Cannot find symbol"
            Outcome.WORKS_ON_MY_MACHINE -> return "[ ??%] Build status: works on my machine"
            null -> Unit
        }
        val used = 1f - timeLeft / LaptopTuning.DEADLINE_SECONDS
        return when {
            used < 0.15f -> "[  0%] Starting build..."
            used < 0.35f -> "[ 15%] Resolving dependencies..."
            used < 0.55f -> "[ 35%] Compiling..."
            used < 0.72f -> "[ 55%] Compiling..."
            used < 0.89f -> "[ 72%] Warning: 47 warnings detected."
            used < 0.99f -> "[ 89%] Packaging..."
            else -> "[ 99%] ..."
        }
    }

    fun result(): MinigameResult {
        val minutes = ceil(elapsed / LaptopTuning.REAL_SECONDS_PER_GAME_MINUTE).toInt().coerceAtLeast(1)
        val fixes = fixedCount * LaptopTuning.QUALITY_PER_FIX
        return when (outcome) {
            Outcome.BUILD_PASSED -> MinigameResult(
                minutes, 5, fixes + LaptopTuning.QUALITY_BUILD_BONUS,
                "BUILD SUCCESSFUL",
                "Every problem fixed with time to spare. You do not question how."
            )
            Outcome.WORKS_ON_MY_MACHINE -> MinigameResult(
                minutes, 3, fixes - 2,
                "IT WORKS ON MY MACHINE",
                "You close the laptop with the confidence of a man who has never run the tests."
            )
            else -> MinigameResult(
                minutes, -8, fixes,
                "BUILD FAILED",
                "Error: Cannot find symbol\nLocation: Somewhere you definitely did not touch"
            )
        }
    }

    private fun checkDeadline() {
        if (timeLeft <= 0f) {
            timeLeft = 0f
            outcome = Outcome.DEADLINE_MISSED
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Content. Plain ASCII on purpose: the default jME font has no fancy glyphs.
// ---------------------------------------------------------------------------------------------

private class MergeCase(val comment: String, val good: String, val bad: String)

private class DepCase(val error: String, val good: String, val bad: List<String>)

private val SNIPPETS: List<List<String>> = listOf(
    listOf(
        "int total = 0;",
        "for (int i = 0; i < items.length; i++) {",
        "    total += items[i].price;",
        "}",
        "System.out.println(total);",
        "return total;"
    ),
    listOf(
        "String name = student.getName();",
        "if (name.isEmpty()) {",
        "    throw new IllegalStateException(\"no name\");",
        "}",
        "log.info(\"hello \" + name);",
        "return name.trim();"
    ),
    listOf(
        "List<String> tas = new ArrayList<>();",
        "tas.add(\"Karim\");",
        "tas.add(\"Mona\");",
        "Collections.shuffle(tas);",
        "String grader = tas.get(0);"
    )
)

private val MERGE_CASES = listOf(
    MergeCase("// returns the sum of a and b", "return a + b;", "return a - b;"),
    MergeCase(
        "// attendance must never go below zero",
        "attendance = Math.max(0, attendance - 1);",
        "attendance = attendance - 1;"
    ),
    MergeCase(
        "// loop over every student exactly once",
        "for (int i = 0; i < n; i++) {",
        "for (int i = 0; i <= n; i++) {"
    ),
    MergeCase(
        "// never force-push to main the night before the deadline",
        "git push origin feature/final",
        "git push --force origin main"
    )
)

private val DEP_CASES = listOf(
    DepCase(
        "java.lang.NoClassDefFoundError: com/google/gson/Gson",
        "com.google.code.gson:gson",
        listOf("org.apache.logging.log4j:log4j-core", "junit:junit")
    ),
    DepCase(
        "java.lang.ClassNotFoundException: org.apache.logging.log4j.LogManager",
        "org.apache.logging.log4j:log4j-api",
        listOf("com.google.code.gson:gson", "org.jmonkeyengine:jme3-core")
    ),
    DepCase(
        "java.lang.NoClassDefFoundError: com/jme3/app/SimpleApplication",
        "org.jmonkeyengine:jme3-core",
        listOf("org.lwjgl:lwjgl", "junit:junit")
    ),
    DepCase(
        "error: unresolved reference: kotlinx.serialization.json.Json",
        "org.jetbrains.kotlinx:kotlinx-serialization-json",
        listOf("com.google.code.gson:gson", "org.apache.logging.log4j:log4j-api")
    )
)

internal object ProblemFactory {

    fun missingSemicolon(rng: Random): Problem.MissingSemicolon {
        val lines = SNIPPETS.random(rng)
        val candidates = lines.indices.filter { lines[it].endsWith(";") }
        val bad = candidates.random(rng)
        val shown = lines.mapIndexed { i, line -> if (i == bad) line.removeSuffix(";") else line }
        return Problem.MissingSemicolon(shown, bad)
    }

    fun mergeConflict(rng: Random): Problem.MergeConflict {
        val case = MERGE_CASES.random(rng)
        val goodFirst = rng.nextBoolean()
        val options = if (goodFirst) listOf(case.good, case.bad) else listOf(case.bad, case.good)
        return Problem.MergeConflict(case.comment, options, if (goodFirst) 0 else 1)
    }

    fun dependency(rng: Random): Problem.Dependency {
        val case = DEP_CASES.random(rng)
        val options = (listOf(case.good) + case.bad).shuffled(rng)
        return Problem.Dependency(case.error, options, options.indexOf(case.good))
    }

    fun any(rng: Random): Problem = when (rng.nextInt(3)) {
        0 -> missingSemicolon(rng)
        1 -> mergeConflict(rng)
        else -> dependency(rng)
    }
}
