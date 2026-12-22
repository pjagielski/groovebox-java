package io.groovebox.studio

import javafx.scene.layout.Pane
import javafx.scene.layout.Region
import javafx.scene.transform.Scale

/**
 * A page drawn to a size of its own, [width] by [height], as the box's scope and engine page are:
 * whole in the middle where there is room, and made smaller to fit where there is not, so a low
 * window keeps some lines of the code above it. A page that can be wider says how in [stretch].
 */
class ScaledPage(
    private val content: Region,
    private val width: Double,
    private val height: Double,
    private val stretch: ((Double) -> Unit)? = null,
) : Pane(content) {
    private val scale = Scale(1.0, 1.0)

    init {
        content.transforms += scale
        minHeight = LOWEST
        prefHeight = height
        maxHeight = height
        minWidth = 0.0
    }

    override fun layoutChildren() {
        val by = minOf(1.0, getHeight() / height, getWidth() / width)
        val across = if (stretch == null) width else getWidth() / by
        stretch?.invoke(across)
        scale.x = by
        scale.y = by
        content.resizeRelocate(Math.round((getWidth() - across * by) / 2).toDouble(), 0.0, across, height)
    }

    private companion object {
        // as tall as the mixer, below which the page is not read any more
        const val LOWEST = MixerPanel.HEIGHT
    }
}
