package io.groovebox.live.fx

import io.groovebox.live.param.Computable
import io.groovebox.live.param.ParamMap
import io.groovebox.live.param.Value
import io.groovebox.live.param.emptyParamMap
import io.groovebox.live.param.toValues

/** An effect by name, with its params: `lpf` with a cutoff, `dist` with a drive. */
data class FX(
    val name: String,
    val params: ParamMap = emptyParamMap()
) {
    constructor(name: String, vararg params: Pair<String, Value>) : this(name, ParamMap(*params))
    fun withParams(vararg params: Pair<String, Value>) = this.copy(params = this.params.withParams(*params))
}

/** A note's or a track's effects by name, one of each. */
data class FXMap(
    val fxMap: Map<String, FX> = emptyMap()
) : Map<String, FX> by fxMap {
    constructor(vararg fxs: Pair<String, FX>) : this(fxs.toMap())
    fun withFX(name: String, vararg params: Pair<String, Value>) =
        FXMap(fxMap + (name to fxMap.getOrDefault(name, FX(name)).withParams(*params)))
}

/** Something that carries effects and makes a copy with one more, or one changed. */
interface WithFX<T : WithFX<T>> {
    val fxs: FXMap

    fun addFxN(name: String, vararg params: Pair<String, Number>): T = addFx(name, *params.toValues())
    fun addFxC(name: String, vararg params: Pair<String, Computable>): T = addFx(name, *params.toValues())
    fun addFx(name: String, vararg params: Pair<String, Value>): T
}

fun emptyFXMap() = FXMap(emptyMap())
