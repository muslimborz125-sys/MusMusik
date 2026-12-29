package com.musmusik.app

import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.*

/**
 * Engraving swatches for the utility symbols. These are individual art directions,
 * not six template families. They are keyed by the saved finish (not the preset ID),
 * so the transport material and its utility ink can be remixed and exported.
 *
 * The larger objects behind the transport live in KeyPainter's 54 surface recipes.
 * Here decoration is restricted to the small symbol itself. This keeps a familiar
 * shuffle, repeat, heart and queue readable without surrounding each in another cap.
 */
private class Engraving(val angle: Float, vararg val colors: Int)

private val engravings = mapOf(
    "deco" to Engraving(24f,0xcb873c,0xffdc83,0xfff8cf,0xda9a48,0xffe6a0,0xb87531),
    "lathe" to Engraving(0f,0x8292a8,0xeaf0f6,0xaab7c8,0xffffff,0x8996a9),
    "velvet" to Engraving(-27f,0xf0af6c,0xffe6b8,0xe9948d,0xffc7a2),
    "malachite" to Engraving(-31f,0x78dea6,0xbff5b1,0x40b985,0xfce6a0,0x7fe2b0),
    "ivory" to Engraving(16f,0x916233,0x67421e,0x9b6b34,0x4c3019),
    "lamplight" to Engraving(9f,0xffd69a,0xffecbc,0xc97948,0xffc085),
    "seafoam" to Engraving(-9f,0xd4ffff,0xf8ffff,0x58c9ee,0xc8faff),
    "petals" to Engraving(18f,0xffbd30,0xffe6a1,0xf0a01e,0xffd052),
    "washi" to Engraving(4f,0xffc69c,0xffe1b4,0xffa270,0xffdab1),
    "swiss" to Engraving(0f,0x111111,0x111111),
    "matte" to Engraving(0f,0xf5f5f5,0xe2e2e2),
    "letterpress" to Engraving(0f,0x2a4667,0x213a59,0x37658d),
    "bauhaus" to Engraving(27f,0x123e74,0x123e74,0x99381e,0x99381e),
    "pebble" to Engraving(-13f,0x433d31,0x70604a,0x534a3b,0x29251f),
    "wood" to Engraving(33f,0xacdb9b,0xffe2b4,0xbdb27a,0x88d2a3),
    "bubble" to Engraving(13f,0xe3ffff,0x69ddff,0xd0ffff,0x7b98ed),
    "sakura" to Engraving(-29f,0x91334f,0xbd4764,0x6f193e,0xad4260),
    "sandstone" to Engraving(0f,0xf5ba76,0xffffba,0xd38c55,0xffdb9c),
    "leaf" to Engraving(-34f,0xd2f7a9,0x91cf65,0xeeffc2,0x75b66a),
    "plasma" to Engraving(36f,0xa6fdff,0xffa6f2,0xe2b7ff,0xff8181),
    "satellite" to Engraving(12f,0xabbad0,0xf7fbff,0x8eabd0,0xffbe7b),
    "starlight" to Engraving(-14f,0xf7ffff,0xc1defd,0xfdf6d4),
    "frost" to Engraving(35f,0xa1ffe6,0x69e9bd,0xe2fffa,0xb6b9ff),
    "impasto" to Engraving(-19f,0xeec47d,0xffedd5,0x91c5da,0xe5a553),
    "wash" to Engraving(21f,0x265475,0x197c89,0x4c547e,0x9a4569),
    "sumi" to Engraving(-6f,0x171413,0x454039,0x211916),
    "lead" to Engraving(-33f,0x72e7ec,0xffeb9c,0xf9a8b7,0xb6adff),
    "marble" to Engraving(26f,0x634622,0x9b702d,0x544335,0x806544),
    "cement" to Engraving(0f,0xc9cfcb,0xe2dfd2,0xbcbebd),
    "cad" to Engraving(0f,0xb2ecff,0xd2f8ff),
    "filigree" to Engraving(-21f,0xaba2cb,0xf1dfec,0xc9a8df,0xd4c0a3),
    "patina" to Engraving(29f,0xc98e44,0xffeaa4,0xb88541,0xe7bd7a,0xc4975b),
    "dash" to Engraving(36f,0x8ef8ff,0xdde8ff,0xff89fa,0xffcacc),
    "bakelite" to Engraving(0f,0xe6d4ae,0xffe7be,0xb4a78b),
    "pixel" to Engraving(0f,0xffe578,0xd9ff9b,0x99f8c3),
    "tunnel" to Engraving(31f,0x62e8ff,0xf3eeff,0xff9dec),
    "fiber" to Engraving(-35f,0xe8ffb4,0xb5f564,0xdfffe7,0x9fdf45),
    "uv" to Engraving(-13f,0xeec7fe,0xd388ec,0xf3e7ff,0xba94ff),
    "sign" to Engraving(20f,0xffd5e0,0xff7caa,0xb9fbff),
    "noir" to Engraving(0f,0xe8e5db,0xbab9b5,0xfdf9eb),
    "amber" to Engraving(-10f,0xffdf8f,0xfff3b4,0xe8a454,0xffc886),
    "pearl" to Engraving(24f,0xffd9f9,0xfffcf4,0xc3eeff,0xd8c6ff),
    "horizon" to Engraving(2f,0xe7fafb,0xc5e2e6,0x9bc4d1),
    "crystal" to Engraving(-37f,0xa7ddff,0xffffff,0x87c9ee,0xe3fbff),
    "prism" to Engraving(33f,0xffb6f9,0xa1dcff,0xfffefb,0xc2a8fc,0xfdc1ea),
    "toffee" to Engraving(-24f,0x8a1240,0xb33968,0x6d123a,0x9e2650),
    "pigment" to Engraving(28f,0xffbd4c,0xffbd4c,0x8fc7ff,0xff8e7c),
    "leather" to Engraving(12f,0xe7c28c,0xbd8b58,0xffdda1,0xc99e6e),
    "album" to Engraving(-7f,0xe8d5b6,0xba9d76,0xffefd0),
    "glaze" to Engraving(17f,0x264f9d,0x132b72,0x417bb4,0x1e4294),
    "cashmere" to Engraving(-26f,0x79503e,0x583625,0x90614c,0x4d3025),
    "mercury" to Engraving(38f,0x7489a3,0xffffff,0x9fafc5,0xf5faff,0x6e7c90,0xe3f6ff),
    "obsidian" to Engraving(-27f,0xff9a41,0xffe694,0xf87b34,0xffce73),
    "glitch" to Engraving(42f,0x8fe6eb,0xdfffff,0xff84ac,0xe5eaff)
)

/** Retain each pigment's whole range, not a flat tint; map only those stops that
 * would disappear against a user's chosen scene to the nearest readable shade. */
internal fun KeyPainter.craftedPalette(fallback: IntArray, selected: Boolean): IntArray {
    val source=engravings[t.controlFinish]?.colors ?: fallback
    val isActive=selected || res==R.drawable.heart_filled
    if(t.controlFinish=="swiss" && isActive) {
        val accent=ThemeUi.readable(t.accent,t.background,4.5)
        return intArrayOf(accent,accent)
    }
    if(t.controlFinish=="sumi" && isActive) {
        return intArrayOf(ThemeUi.readable(0xff93241d.toInt(),t.background,4.5),
            ThemeUi.readable(0xffbb2920.toInt(),t.background,4.5))
    }
    return source.map { pigment ->
        val color=pigment or Color.BLACK
        val desired=if(isActive) ThemeUi.blend(color,t.accent,.16f) else color
        ThemeUi.readable(desired,t.background,4.5)
    }.toIntArray()
}

internal fun KeyPainter.craftedInk(colors: IntArray): Paint =
    ramp(*colors,from=23f,to=77f,tilt=engravings[t.controlFinish]?.angle ?: 12f)

internal fun KeyPainter.transportInk(colors: IntArray): Paint =
    ramp(*colors,from=26f,to=74f,tilt=engravings[t.controlFinish]?.angle ?: 12f)

/**
 * The caller clips to the heart, transport mark or vector resource alpha. A little
 * dimensional finish is visible at a utility's real 26–31dp; no new housing,
 * decoration outside the hitbox, or motion-loop work. Each scene gets its own
 * light/texture construction and minimalist scenes intentionally stay quiet.
 */
internal fun KeyPainter.craftedDetail() {
    fun line(x:Float,y:Float,x2:Float,y2:Float,inkColor:Int,w:Float=1.5f,a:Int=94) =
        c.drawLine(x,y,x2,y2,ink(inkColor,w,a))
    fun wave(y:Float,a:Float,color:Int,width:Float=1.6f,opacity:Int=112) {
        val path=Path().apply { moveTo(10f,y); cubicTo(28f,y+a,68f,y-a,91f,y) }
        c.drawPath(path,ink(color,width,opacity))
    }
    fun glint(x:Float,y:Float,color:Int,r:Float=1.8f) {
        c.drawCircle(x,y,r,solid(color,168))
    }
    fun specks(n:Int,color:Int,r:Float,alpha:Int) {
        val rand=java.util.Random(t.controlFinish.hashCode().toLong())
        repeat(n) {
            c.drawCircle(17+rand.nextFloat()*66,19+rand.nextFloat()*62,r*(.5f+rand.nextFloat()),solid(color,alpha))
        }
    }
    when(t.controlFinish) {
        "deco" -> {
            // Alternating facets are visible even on the tiny unboxed heart.
            c.drawPath(polygon(17f,22f,51f,22f,36f,82f,17f,82f),solid(0x9e6027,93))
            c.drawPath(polygon(51f,22f,79f,22f,62f,82f,36f,82f),solid(0xfff2c6,118))
            line(51f,22f,36f,82f,0xfff9df,1.35f,159)
        }
        "lathe" -> {
            for(i in 0..10) line(17f,26f+i*4.4f,83f,26f+i*4.4f,0x293d56,.75f,73)
            line(18f,35f,80f,35f,0xffffff,1.7f,155)
        }
        "velvet" -> {
            for(i in 0..10) line(20f+i*6f,23f,9f+i*6f,82f,0x650a30,1.15f,69)
            wave(35f,13f,0xffe5b4,1.7f,155)
        }
        "malachite" -> {
            for(i in 0..5) wave(24f+i*10f,20f,if(i==2) 0xf6d78e else 0x135b38,if(i==2) 2.4f else 1.4f,120)
        }
        "ivory" -> {
            c.drawOval(19f,23f,80f,46f,solid(0xffe1a3,82))
            wave(64f,-5f,0x6b391c,1.4f,87)
        }
        "lamplight" -> {
            c.drawRect(20f,18f,75f,78f,radial(33f,31f,44f,0xfff7ce,0xffba70,0xb35d39).apply { alpha=101 })
            glint(39f,34f,0xfff5dc,2f)
        }
        "seafoam" -> {
            wave(40f,21f,0xffffff,2.1f,151)
            wave(58f,-16f,0x008ec5,2.6f,109)
            glint(34f,63f,0xeaffff)
        }
        "petals" -> {
            wave(45f,-8f,0xfff5ac,2f,173)
            for(i in 0..3) line(23f+i*13f,52f,29f+i*13f,76f,0xb96e19,1f,93)
        }
        "washi" -> {
            for(i in 0..7) wave(25f+i*7f,4f,0xa43d2b,.85f,82)
            specks(20,0xfff0cc,.7f,110)
        }
        "swiss" -> Unit // the grid's flat ink has no fake relief
        "matte" -> line(25f,29f,72f,29f,0xffffff,1f,82)
        "letterpress" -> {
            line(21f,33f,80f,33f,0xe1e6e9,1.6f,100)
            line(24f,69f,79f,69f,0x102e4c,1.2f,99)
        }
        "bauhaus" -> {
            c.drawRect(20f,22f,40f,77f,solid(0xffbe38,114))
            c.drawRect(53f,54f,80f,79f,solid(0xa61e19,95))
        }
        "pebble" -> {
            specks(38,0xc8b89c,1f,88)
            wave(45f,-19f,0xe1dac6,1.4f,100)
        }
        "wood" -> {
            for(i in 0..4) c.drawOval(9f+i*8f,20f+i*7f,90f-i*8f,80f-i*7f,ink(0x765030,1.3f,96))
            wave(38f,19f,0xdcf5cb,1f,128)
        }
        "bubble" -> {
            c.drawOval(20f,18f,55f,36f,solid(0xf8ffff,120))
            wave(56f,-23f,0x08b4dc,2.4f,127)
            glint(67f,64f,0xf3ffff,2.3f)
        }
        "sakura" -> {
            c.drawOval(22f,23f,50f,40f,solid(0xffe6eb,115))
            wave(59f,15f,0xe86e96,1.6f,106)
        }
        "sandstone" -> {
            for(i in 0..5) wave(29f+i*8f,-9f,if(i%2==0) 0xa45528 else 0xffebbb,1.5f,113)
        }
        "leaf" -> {
            line(24f,73f,76f,25f,0xe4ffc2,2f,159)
            for(i in 0..2) {
                val x=32f+13f*i
                line(x,77f-x*.48f,x-9f,34f-i*2,0x507944,1.1f,120)
                line(x,77f-x*.48f,x+16f,73f-i*3,0x507944,1.1f,120)
            }
        }
        "plasma" -> {
            wave(36f,-28f,0x51e9ff,3f,142)
            wave(60f,25f,0xfc64d4,2.4f,127)
            glint(51f,41f,0xffffff,2.1f)
        }
        "satellite" -> {
            for(i in 0..3) line(31f+i*12f,26f,31f+i*12f,34f,0x303b55,1.8f,103)
            line(23f,64f,77f,64f,0xffb05e,2.2f,158)
        }
        "starlight" -> for((x,y) in listOf(32f to 32f,58f to 41f,65f to 65f,48f to 73f))
            glint(x,y,0xfff7cf,1.45f)
        "frost" -> {
            line(28f,69f,51f,37f,0xffffff,1.8f,164)
            line(51f,37f,75f,29f,0xd5ffff,1.2f,138)
            line(44f,47f,32f,34f,0x68d4ca,1.2f,100)
        }
        "impasto" -> for(i in 0..5)
            line(17f+i*10f,55f,39f+i*9f,27f+i%2*34,if(i%2==0) 0xffd193 else 0x1b6290,4f,104)
        "wash" -> {
            c.drawCircle(28f,36f,16f,solid(0x63adc8,94))
            c.drawCircle(65f,61f,19f,solid(0xd67ca1,89))
        }
        "sumi" -> {
            for(i in 0..6) line(28f+i*6f,23f,16f+i*9f,77f,0xc7b99f,.85f,116)
            specks(12,0x6b3b2b,.65f,110)
        }
        "lead" -> {
            c.drawPath(polygon(17f,18f,48f,48f,18f,71f),solid(0xffd871,106))
            c.drawPath(polygon(48f,48f,81f,23f,82f,80f),solid(0x7d77f1,113))
            line(17f,18f,48f,48f,0x201c33,2.2f,135)
            line(48f,48f,82f,80f,0x201c33,2.2f,135)
        }
        "marble" -> {
            val path=Path().apply { moveTo(18f,38f); lineTo(43f,44f); lineTo(46f,56f); lineTo(65f,60f); lineTo(79f,80f) }
            c.drawPath(path,ink(0xe4c79a,2.2f,126))
            c.drawPath(path,ink(0x513b28,.9f,117))
        }
        "cement" -> {
            specks(52,0x30393e,.85f,83)
            line(22f,67f,80f,67f,0xc16e46,2.6f,121)
        }
        "cad" -> {
            for(i in 0..4) {
                line(24f+i*13f,20f,24f+i*13f,80f,0x254972,.85f,109)
                line(20f,24f+i*13f,80f,24f+i*13f,0x254972,.85f,109)
            }
        }
        "filigree" -> {
            c.drawOval(17f,20f,61f,69f,ink(0x9a74b0,1.8f,112))
            c.drawOval(39f,35f,86f,83f,ink(0xffe2bc,1.5f,160))
            glint(51f,52f,0xf9ddfa)
        }
        "patina" -> {
            for(i in 0..6) c.drawCircle(50f,50f,10f+6f*i,ink(0x9d6943,.8f,115))
            specks(12,0x608367,.95f,104)
            line(21f,39f,80f,39f,0xffedb5,1.3f,139)
        }
        "dash" -> {
            c.drawPath(polygon(18f,20f,62f,20f,31f,80f,18f,80f),solid(0x75e7ff,111))
            line(22f,59f,79f,59f,0xff94e7,3.8f,129)
        }
        "bakelite" -> {
            for(i in 0..4) line(20f,48f+i*6f,81f,48f+i*6f,0x6b5740,1.4f,112)
            line(18f,27f,82f,27f,0xfff0c4,1.2f,139)
        }
        "pixel" -> {
            for(i in 0..5) c.drawRect(23f+i*8f,25f,29f+i*8f,31f,solid(0xffffff,107))
            for(i in 0..3) c.drawRect(44f+i*8f,67f,50f+i*8f,73f,solid(0xc3417d,134))
        }
        "tunnel" -> {
            for(i in 0..3) wave(69f-i*11f,11f,if(i%2==0) 0x65eaff else 0xf182de,1.8f,126)
        }
        "fiber" -> {
            for(i in 0..5) line(16f+i*8f,81f,39f+i*8f,20f,0x5eaa27,1.15f,109)
            line(33f,80f,59f,22f,0xe8ffcd,2.2f,154)
        }
        "uv" -> {
            wave(40f,22f,0xec6efc,2.6f,149)
            wave(58f,18f,0xa570e6,3f,107)
        }
        "sign" -> {
            line(21f,31f,77f,31f,0xfff1dc,1.8f,162)
            line(36f,68f,79f,68f,0x42dfff,2.3f,148)
        }
        "noir" -> {
            specks(30,0x333333,.75f,89)
            line(19f,29f,80f,29f,0xffffff,1.5f,158)
            line(19f,64f,80f,64f,0x2c2c2c,1.5f,93)
        }
        "amber" -> {
            c.drawOval(19f,21f,61f,36f,solid(0xfff3c1,118))
            wave(66f,7f,0x8f4e1f,2.1f,132)
        }
        "pearl" -> {
            c.drawOval(25f,22f,73f,46f,solid(0xfff8ff,115))
            c.drawArc(12f,17f,82f,82f,24f,94f,false,ink(0xb293e5,2f,129))
        }
        "horizon" -> {
            line(18f,47f,82f,47f,0xffffff,1.65f,150)
            line(19f,59f,81f,59f,0x609daf,1.3f,112)
        }
        "crystal" -> {
            c.drawPath(polygon(23f,24f,78f,19f,46f,68f),solid(0xffffff,113))
            line(78f,19f,46f,68f,0x318bd0,2f,112)
        }
        "prism" -> {
            c.drawPath(polygon(19f,23f,66f,20f,36f,78f),solid(0x92beff,104))
            c.drawPath(polygon(66f,20f,83f,78f,36f,78f),solid(0xff88cf,110))
            line(66f,20f,36f,78f,0xffffff,1.5f,155)
        }
        "toffee" -> {
            c.drawOval(20f,21f,57f,37f,solid(0xffd5e5,126))
            c.drawArc(13f,14f,86f,86f,32f,73f,false,ink(0xf977b0,2.7f,112))
        }
        "pigment" -> {
            c.drawRect(17f,20f,43f,79f,solid(0xe74c42,114))
            c.drawRect(53f,48f,82f,79f,solid(0x294dc5,104))
        }
        "leather" -> {
            specks(28,0x5e321d,.9f,102)
            val seam=ink(0xffebbc,1.4f,160).apply { pathEffect=DashPathEffect(floatArrayOf(2.5f,3.1f),0f) }
            c.drawLine(23f,28f,72f,76f,seam)
            seam.pathEffect=null
        }
        "album" -> {
            specks(31,0x7b5431,.68f,102)
            line(24f,32f,79f,32f,0xfff2db,1.4f,138)
            line(24f,68f,80f,68f,0x9c6a37,1.1f,93)
        }
        "glaze" -> {
            c.drawArc(21f,15f,76f,72f,190f,143f,false,ink(0xfff4e5,2.4f,129))
            wave(65f,-7f,0x0d275b,1.6f,131)
        }
        "cashmere" -> {
            for(i in 0..6) {
                line(20f+i*9f,23f,5f+i*9f,81f,0xe9d4af,1.15f,124)
                line(13f+i*9f,23f,40f+i*9f,81f,0x432819,.85f,103)
            }
        }
        "mercury" -> {
            c.drawOval(19f,21f,77f,37f,solid(0xffffff,160))
            wave(55f,-19f,0x33465a,2.2f,119)
            wave(62f,-18f,0xc9e7ff,1.3f,171)
        }
        "obsidian" -> {
            val crack=Path().apply {
                moveTo(25f,18f); lineTo(41f,37f); lineTo(35f,45f); lineTo(60f,62f); lineTo(56f,81f)
                moveTo(35f,45f); lineTo(65f,34f); lineTo(79f,44f)
            }
            c.drawPath(crack,ink(0x7d2615,3.5f,118))
            c.drawPath(crack,ink(0xfff1a2,1.35f,153))
        }
        "glitch" -> {
            c.drawRect(18f,30f,60f,33f,solid(0x00e3ff,163))
            c.drawRect(50f,47f,82f,51f,solid(0xff3f77,166))
            c.drawRect(22f,69f,65f,72f,solid(0x9bffaf,149))
        }
    }
}

/** A recognizable favorite symbol, cut in the medium instead of wrapping a
 * generic white heart in a decorative square. Distinct natural curvature and
 * jewel/paper edges are paired with the engraving swatches. */
internal fun KeyPainter.craftedHeart(mark: Path) {
    when(t.controlFinish) {
        "deco" -> mark.set(polygon(50f,77f,22f,49f,22f,35f,32f,24f,42f,24f,50f,32f,
            58f,24f,68f,24f,78f,35f,78f,49f))
        "malachite" -> mark.set(polygon(50f,77f,25f,56f,19f,41f,23f,30f,37f,23f,50f,31f,
            63f,23f,77f,30f,81f,41f,75f,56f))
        "bauhaus" -> mark.set(polygon(50f,77f,20f,47f,20f,28f,43f,28f,50f,35f,
            57f,28f,80f,28f,80f,47f))
        "lead" -> mark.set(polygon(50f,77f,21f,50f,21f,34f,35f,22f,50f,32f,
            65f,22f,79f,34f,79f,50f))
        "prism" -> mark.set(polygon(50f,78f,20f,51f,24f,27f,43f,22f,50f,32f,
            70f,22f,81f,42f,70f,60f))
        "obsidian" -> mark.set(polygon(50f,78f,21f,51f,18f,36f,30f,23f,43f,27f,50f,34f,
            62f,23f,78f,29f,81f,43f,73f,55f))
        "glitch" -> mark.set(polygon(50f,77f,41f,66f,36f,66f,36f,60f,22f,48f,22f,29f,31f,29f,31f,24f,
            43f,24f,43f,31f,50f,34f,60f,25f,74f,25f,74f,32f,80f,32f,80f,48f,73f,48f,73f,57f,63f,64f))
        "leaf" -> mark.apply {
            moveTo(50f,77f); cubicTo(22f,64f,12f,39f,26f,24f); cubicTo(39f,23f,47f,34f,50f,35f)
            cubicTo(58f,19f,76f,16f,79f,31f); cubicTo(84f,47f,70f,63f,50f,77f)
        }
        "wood" -> mark.apply {
            moveTo(48f,77f); cubicTo(30f,69f,18f,57f,20f,40f); cubicTo(21f,21f,43f,19f,49f,35f)
            cubicTo(63f,18f,81f,27f,80f,44f); cubicTo(79f,62f,61f,70f,48f,77f)
        }
        "seafoam" -> mark.apply {
            moveTo(50f,79f); cubicTo(35f,61f,18f,54f,20f,38f); cubicTo(19f,21f,42f,16f,50f,29f)
            cubicTo(62f,12f,82f,24f,81f,41f); cubicTo(81f,55f,65f,63f,50f,79f)
        }
        "bubble" -> mark.apply {
            moveTo(50f,75f); cubicTo(37f,69f,18f,56f,18f,42f); cubicTo(18f,19f,44f,18f,50f,34f)
            cubicTo(56f,19f,82f,19f,82f,42f); cubicTo(82f,57f,64f,69f,50f,75f)
        }
        "sakura" -> mark.apply {
            moveTo(50f,78f); cubicTo(26f,65f,21f,51f,22f,38f)
            cubicTo(22f,20f,40f,25f,43f,20f); quadTo(48f,23f,50f,33f)
            quadTo(53f,23f,57f,20f); cubicTo(62f,24f,78f,19f,78f,38f)
            cubicTo(79f,53f,70f,65f,50f,78f)
        }
        "washi" -> mark.apply {
            moveTo(50f,78f); lineTo(23f,50f); quadTo(17f,29f,34f,24f)
            lineTo(43f,24f); lineTo(50f,34f); lineTo(57f,24f); lineTo(66f,24f)
            quadTo(83f,29f,77f,50f); lineTo(50f,78f)
        }
        "filigree" -> mark.apply {
            moveTo(50f,80f); cubicTo(45f,64f,22f,56f,22f,38f); cubicTo(23f,15f,47f,23f,50f,36f)
            cubicTo(53f,23f,77f,15f,78f,38f); cubicTo(78f,56f,55f,64f,50f,80f)
        }
        "mercury" -> mark.apply {
            moveTo(50f,76f); cubicTo(38f,67f,16f,56f,21f,37f); cubicTo(26f,16f,41f,20f,50f,34f)
            cubicTo(67f,12f,82f,22f,80f,43f); cubicTo(77f,56f,64f,66f,50f,76f)
        }
        "sumi" -> mark.apply {
            moveTo(49f,77f); cubicTo(34f,67f,18f,55f,22f,38f); cubicTo(20f,24f,39f,18f,50f,33f)
            cubicTo(65f,17f,83f,23f,79f,43f); cubicTo(75f,60f,61f,67f,49f,77f)
        }
        "cashmere" -> mark.apply {
            moveTo(50f,75f); cubicTo(37f,70f,21f,55f,21f,41f); cubicTo(19f,27f,37f,22f,50f,32f)
            cubicTo(63f,22f,81f,27f,79f,41f); cubicTo(79f,55f,63f,70f,50f,75f)
        }
        else -> mark.apply {
            moveTo(50f,77f); cubicTo(41f,69f,21f,55f,21f,41f)
            cubicTo(21f,23f,40f,17f,50f,32f); cubicTo(60f,17f,79f,23f,79f,41f)
            cubicTo(79f,54f,60f,69f,50f,77f)
        }
    }
    mark.close()
}
