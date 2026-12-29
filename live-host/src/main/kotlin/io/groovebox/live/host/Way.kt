package io.groovebox.live.host

/**
 * One of the things a call takes: its [name], its [type], whether it may be left out, being
 * [optional], and whether there may be [many] of it.
 */
data class Parameter(val name: String, val type: String, val optional: Boolean = false, val many: Boolean = false)

/** A way to call a function: `sample` has one that takes a drum and one that takes a name. */
data class Way(val parameters: List<Parameter>) {
    /**
     * Puts the ways to call a function together from what the compiler tells of it. Inside the
     * brackets it names the parameters of every way in one list, with nothing between the ways;
     * before them it gives each way a signature, with the types and no names, cut off after some forty letters.
     */
    companion object {
        /** The ways whose parameters are [named], one way after another, and whose [signatures] are these, in any order. */
        fun of(named: List<Parameter>, signatures: List<String>): List<Way> {
            val read = signatures.map(::read)
            val starts = HashMap<Int, Signature>()
            // the longest first: a short one may begin as a long one does
            for (signature in read.sortedByDescending { it.types.size }) {
                if (signature.types.isEmpty()) continue
                val at = named.indices.firstOrNull { it !in starts && signature.fits(named, it) } ?: return byName(named)
                starts[at] = signature
            }
            // a constructor has no signature to go by
            if (starts.isEmpty()) return byName(named)
            return starts.entries.sortedBy { it.key }.map { (at, signature) ->
                val next = starts.keys.filter { it > at }.minOrNull() ?: named.size
                val whole = named.subList(at, next)
                val length = if (signature.whole) signature.types.size else repeated(whole) ?: whole.size
                Way(whole.take(length).mapIndexed { i, parameter ->
                    // what is cut off comes after what is not, and what may be left out comes last
                    val type = signature.types.getOrNull(i) ?: signature.types.last().copy(many = false)
                    parameter.copy(type = if (type.many) type.name else parameter.type, optional = type.optional, many = type.many)
                })
            }
        }

        private class Type(val name: String, val optional: Boolean, val many: Boolean) {
            fun copy(many: Boolean) = Type(name, optional, many)
        }

        /** The types of one way, as many as were not cut off, and whether that is the [whole] of them. */
        private class Signature(val types: List<Type>, val whole: Boolean) {
            fun fits(named: List<Parameter>, at: Int) = at + types.size <= named.size &&
                types.indices.all { types[it].many && "Array" in named[at + it].type || types[it].name == named[at + it].type }
        }

        private fun read(signature: String): Signature {
            val whole = signature.endsWith(")")
            val inside = signature.removePrefix("(").let { if (whole) it.dropLast(1) else it }
            val parts = mutableListOf("")
            var deep = 0
            inside.forEachIndexed { i, c ->
                when (c) {
                    '<', '(' -> deep++
                    ')' -> deep--
                    // but not the arrow of a function's type
                    '>' -> if (inside.getOrNull(i - 1) != '-') deep--
                }
                if (c == ',' && deep == 0) parts += "" else parts[parts.lastIndex] += c
            }
            val types = parts.map { it.trim() }.filter { it.isNotEmpty() }.map {
                Type(it.removePrefix("vararg ").removeSuffix(" = ..."), it.endsWith(" = ..."), it.startsWith("vararg "))
            }
            return Signature(if (whole) types else types.dropLast(1), whole)
        }

        // no way has two parameters of one name, so where a name comes again another way has begun: as far
        // before it as it stood from the beginning of the last one
        private fun byName(named: List<Parameter>): List<Way> {
            val ways = mutableListOf<Way>()
            var rest = named
            while (rest.isNotEmpty()) {
                val again = repeated(rest)
                val length = again?.let { it - rest.indexOfFirst { first -> first.name == rest[it].name } }?.coerceAtLeast(1) ?: rest.size
                ways += Way(rest.take(length))
                rest = rest.drop(length)
            }
            return ways
        }

        /** Where in [named] a name comes for the second time. */
        private fun repeated(named: List<Parameter>): Int? =
            named.indices.firstOrNull { i -> named.take(i).any { it.name == named[i].name } }
    }
}
