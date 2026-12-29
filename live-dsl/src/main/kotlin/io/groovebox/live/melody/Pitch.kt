package io.groovebox.live.melody

// Pitches as MIDI note numbers, from middle C: `C.sharp()` is C# above it, `A.low()` the A
// below. Plain Ints, so a script can add to them and a scale can count from them.

val C = 60
val D = 62
val E = 64
val F = 65
val G = 67
val A = 69
val B = 71

fun Int.sharp() = inc()
fun Int.flat() = dec()

/** The pitch an octave down. */
fun Int.low() = this - 12

/** The pitch an octave up. */
fun Int.high() = this + 12
