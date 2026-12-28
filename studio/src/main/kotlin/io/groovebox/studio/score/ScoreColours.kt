package io.groovebox.studio.score

import io.groovebox.ui.Look
import javafx.scene.effect.BlendMode
import javafx.scene.paint.Color

/**
 * What the score is painted with, the bands of notes, the ruler over them and the knobs beside the
 * code: the box's screen with the code on it, or its cream and ink when the code is on paper.
 */
class ScoreColours private constructor(
    val ruler: Color, val bar: Color, val text: Color,
    val band: Color, val bandOther: Color,
    val note: Color, val soft: Color, val lit: Color, val playhead: Color,
    val track: Color, val dial: Color, val pointer: Color,
    /** The light over new code, and how it is laid on: the letters are to stay clear of it on both. */
    val flash: Color, val flashed: BlendMode,
) {
    companion object {
        /** The box's screen. */
        val SCREEN = ScoreColours(
            ruler = Color.web("#111814"), bar = Look.CELL_NOW, text = Color.web("#a9bab1"),
            band = Color.web("#2a3831"), bandOther = Color.web("#243029"),
            note = Look.CELL_ON, soft = Color.web("#3d8a70"), lit = Color.web(Look.PAD_HIT), playhead = Look.PLAYHEAD,
            track = Color.web("#33413a"), dial = Look.BODY, pointer = Look.INK,
            flash = Color.web(Look.PAD_HIT), flashed = BlendMode.SCREEN,
        )

        /** Paper, for a bright room. */
        val PAPER = ScoreColours(
            ruler = Color.web("#dedacd"), bar = Color.web("#fbe3b4"), text = Color.web("#5c5b55"),
            band = Color.web("#e4e0d4"), bandOther = Color.web("#ebe8de"),
            note = Color.web("#17805f"), soft = Color.web("#6fb39b"), lit = Color.web(Look.PLAY), playhead = Color.web(Look.PLAY),
            track = Look.CHIP_OFF.let(Color::web), dial = Look.INK, pointer = Look.BODY,
            flash = Color.web(Look.PAD_STRONG), flashed = BlendMode.MULTIPLY,
        )
    }
}
