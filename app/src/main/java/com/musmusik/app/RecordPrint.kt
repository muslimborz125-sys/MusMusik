package com.musmusik.app

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import java.util.Random

/**
 * Small vector prints for untagged covers. Coordinates and shaders are shared by all
 * sizes, so a thumbnail and the player use the same picture even after a night-mode change.
 */
internal class RecordPrint(label: String) {
    private val random = Random(label.hashCode().toLong() * 2654435761L)
    private val colors = palettes[random.nextInt(palettes.size)]
    private val paper = colors[0]
    private val light = colors[1]
    private val mid = colors[2]
    private val ink = colors[3]
    private val layers = mutableListOf<Pair<Path, Paint>>()

    private fun layer(color: Int, shader: Shader? = null, path: Path.() -> Unit) {
        layers += Path().apply(path) to Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.shader = shader
        }
    }

    private fun fill(vararg stops: Int) = LinearGradient(
        12f, 0f, 82f, 100f, stops, null, Shader.TileMode.CLAMP
    )

    init {
        when (random.nextInt(4)) {
            0 -> { // Sun descending behind four ridgelines.
                layer(paper, fill(mid, light, paper, paper)) { addRect(0f, 0f, 100f, 100f, Path.Direction.CW) }
                val x = 25f + random.nextFloat() * 50
                layer(paper) { addCircle(x, 36f, 18f, Path.Direction.CW) }
                for (i in 0..4) {
                    val y = 42f + i * 11
                    val tint = ThemeUi.blend(mid, ink, i / 4f)
                    layer(tint) {
                        moveTo(0f, 100f)
                        for (step in 0..30) {
                            val slope = if (i % 2 == 0) step - 15 else 15 - step
                            lineTo(step * 100f / 30f, y + slope + random.nextFloat() * 3 +
                                kotlin.math.sin(step * .39f + i) * 4)
                        }
                        lineTo(100f, 100f)
                        close()
                    }
                }
            }
            1 -> { // Off-centre grooves with a glowing centre.
                layer(ink, fill(mid, ink, ink)) { addRect(0f, 0f, 100f, 100f, Path.Direction.CW) }
                val x = 26f + random.nextFloat() * 48
                val y = 30f + random.nextFloat() * 40
                val glow = RadialGradient(x, y, 80f, intArrayOf(paper, light, mid, ink), null, Shader.TileMode.CLAMP)
                layer(paper, glow) {
                    addCircle(x, y, 18f, Path.Direction.CW)
                    for (i in 0..14) {
                        addCircle(x, y, 24f + i * 4, Path.Direction.CW)
                        addCircle(x, y, 21.5f + i * 4 + .12f * i, Path.Direction.CCW)
                    }
                }
            }
            2 -> { // A folded ribbon crossing the sleeve.
                layer(ink, fill(ink, mid, light)) { addRect(0f, 0f, 100f, 100f, Path.Direction.CW) }
                val bend = 16f + random.nextFloat() * 44
                for (i in 0..6) {
                    val y = 12f * i
                    val ribbon = LinearGradient(0f, y, 100f, y + 23f,
                        intArrayOf(mid, paper, light, mid, ink), null, Shader.TileMode.CLAMP)
                    layer(paper, ribbon) {
                        moveTo(-2f, y + 43f)
                        cubicTo(bend, y - 45, 54f, y + 55, 102f, y - 23)
                        lineTo(102f, y - 13)
                        cubicTo(60f, y + 74, bend, y - 36, -2f, y + 51)
                        close()
                    }
                }
            }
            else -> { // Screen-printed overlap, like a set of coloured transparencies.
                layer(paper, fill(paper, light)) { addRect(0f, 0f, 100f, 100f, Path.Direction.CW) }
                val x = 23f + random.nextFloat() * 48
                layer(mid, fill(mid, ink)) { addCircle(x, 52f, 40f, Path.Direction.CW) }
                layer(light, fill(paper, light, mid)) { addCircle(90f - x, 20f, 29f, Path.Direction.CW) }
                layer(ink) {
                    for (i in 0..14) {
                        val y = 45f + 4f * i
                        addRect(0f, y, 100f, y + .5f + .2f * i, Path.Direction.CW)
                    }
                }
            }
        }
    }

    fun draw(canvas: Canvas, width: Float, height: Float, alpha: Int) {
        canvas.scale(width / 100, height / 100)
        for ((path, paint) in layers) {
            paint.alpha = alpha
            canvas.drawPath(path, paint)
        }
    }

    companion object {
        private fun palette(vararg colors: Int) = colors.map { it or (0xff shl 24) }
        private val palettes = listOf(
            palette(0xfff1d2, 0xffae80, 0xe25047, 0x32174a),
            palette(0xe4f9ff, 0x8fe6dc, 0x1870a0, 0x111035),
            palette(0xffebb5, 0xec94bc, 0x824aac, 0x1d1b51),
            palette(0xfaf5e2, 0xd7e762, 0x28856d, 0x0b2f3b),
            palette(0xffdaa8, 0xff982e, 0xd83145, 0x240e24),
            palette(0xf1edfc, 0xa39efd, 0x4644bb, 0x100d2b)
        )
    }
}
