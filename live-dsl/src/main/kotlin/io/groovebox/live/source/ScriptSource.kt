package io.groovebox.live.source

/**
 * The text of the script that is running, so the DSL can say where in it a pattern is written.
 *
 * A string does not know where it came from, but a compiled script knows its lines: the DSL
 * function that is handed the string, or a number, looks up the stack for the script's own frame, and the
 * string is the literal with that text in the statement on that line. A pattern handed on by a
 * function of the script is found a frame further out. One put together while the script runs, from
 * a template or by code, is no literal and has no place, which costs it only its light.
 *
 * The script host sets the source with [reading] around a run, on the thread the script runs on;
 * anywhere else there is none, and the same DSL works without places.
 */
class ScriptSource(private val text: String, private val fileName: String) {
    private val statements = Statements.of(text)

    // how often a literal or a call was asked for by its line, to tell apart two alike on one line
    private val asked = mutableMapOf<Pair<Int, Any>, Int>()

    /** Where the text of the string literal [content] begins that the script is now giving the DSL, or null. */
    fun literal(content: String): Int? =
        find(content, { statement -> statement.literals.filter { it.content == content } }, Literal::line)?.start

    /**
     * Where the script writes each of the [values] it is now giving the DSL's [function], one to an
     * argument, or null if no call there is like that.
     */
    internal fun arguments(function: String, values: List<Any>): List<Written>? {
        // how many of the values stand in the call as numbers, or null if it cannot be the one
        fun sure(call: Call): Int? {
            if (call.function != function || call.arguments.size != values.size) return null
            return call.arguments.zip(values).sumOf { (place, value) ->
                when (isWritten(text.substring(place.start, place.end), value)) {
                    true -> 1
                    null -> 0
                    false -> return null
                }
            }
        }
        // a call with the number itself goes before one with a name, which may be of anything
        fun alike(statement: Statement): List<Call> {
            val possible = statement.calls.mapNotNull { call -> sure(call)?.let { call to it } }
            val surest = possible.maxOfOrNull { it.second }
            return possible.filter { it.second == surest }.map { it.first }
        }
        return find(function to values, ::alike, Call::line)?.arguments?.map { Written(listOf(it)) }
    }

    // whether [argument] is [value]: a number written out is or is not, and of a name there is no saying
    private fun isWritten(argument: String, value: Any): Boolean? {
        if (argument.startsWith("*")) return false
        val number = argument.replace("_", "").removeSuffix("L").toDoubleOrNull() ?: return null
        return value is Number && (number == value.toDouble() || number.toFloat() == value.toFloat())
    }

    private fun <T> find(asking: Any, alike: (Statement) -> List<T>, lineOf: (T) -> Int): T? {
        for (line in lines()) {
            val same = alike(statements.at(line) ?: continue)
            // a call of a chain has a line of its own, so what it is given is there or below
            val nearest = same.firstOrNull { lineOf(it) >= line } ?: continue
            val beside = same.filter { lineOf(it) == lineOf(nearest) }
            // two of them on a line are given in the order they stand, over and over in a loop
            val turn = asked.merge(line to asking, 1, Int::plus)!! - 1
            return beside[turn % beside.size]
        }
        return null
    }

    /** The statement the script is now running, or null. */
    fun statement(): Statement? = lines().firstNotNullOfOrNull(statements::at)

    // the script's lines on the stack, the innermost first
    private fun lines(): List<Int> = StackWalker.getInstance().walk { frames ->
        frames.filter { it.fileName == fileName && it.lineNumber > 0 }.map { it.lineNumber }.toList()
    }

    companion object {
        private val running = ThreadLocal<ScriptSource?>()

        /** The script running on this thread, or null when the DSL is used outside one. */
        fun current(): ScriptSource? = running.get()

        /** Runs [body], in which the script compiled from [text] as [fileName] runs. */
        fun <T> reading(text: String, fileName: String, body: () -> T): T {
            val before = running.get()
            running.set(ScriptSource(text, fileName))
            try {
                return body()
            } finally {
                running.set(before)
            }
        }
    }
}
