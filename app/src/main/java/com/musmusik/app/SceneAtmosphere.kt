package com.musmusik.app

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.*

/**
 * Decorative foreground accents belonging to the pictured background, not to
 * a button finish. No audio data here: real signal is drawn by VisualizerView.
 * Coordinates are the original 400-wide scene space. Keep the centre/lyrics
 * quiet, use local light and objects instead of a blanket floating-particle layer.
 */
internal class SceneAtmosphere {
    companion object {
        val scenes = setOf(
            "scene_a0","scene_a1","scene_a2","scene_b0","scene_b1","scene_b2",
            "scene_c0","scene_c1","scene_c2","scene_d0","scene_d1","scene_d2","scene_d3",
            "scene_d4","scene_d5","scene_d6","scene_d7","scene_e0","scene_e1","scene_e2",
            "scene_e3","scene_e4","scene_e5","scene_e6","scene_e7","scene_f0","scene_f1",
            "scene_f2","scene_f3","scene_f4","scene_f5","scene_f6","scene_f7","scene_g0",
            "scene_g1","scene_g2","scene_g3","scene_g4","scene_g5","scene_g6","scene_g7",
            "vaults", "holo", "geometric", "blueprint","ceramic","zen"
        )
        fun owns(key: String) = key in scenes
    }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val path = Path()
    private val glows = HashMap<Int, Shader>()
    private var intensity = 1f
    private fun seed(i: Int) = ((i * 173 + 71) % 307) / 307f
    private fun phase(t: Float, i: Int, speed: Float) = (t * speed + seed(i)) % 1f
    private fun fade(u: Float) = sin(PI.toFloat() * u).coerceAtLeast(0f)
    private fun rgb(color: Int) = color or Color.BLACK
    private fun ink(color: Int, alpha: Float, width: Float = 0f) = p.apply {
        shader = null
        this.color = rgb(color)
        this.alpha = (alpha * intensity).toInt().coerceIn(0,255)
        style = if (width > 0) Paint.Style.STROKE else Paint.Style.FILL
        strokeWidth = width
    }
    private fun glow(c: Canvas,x: Float,y: Float,rx: Float,ry: Float,color: Int,alpha: Float,angle: Float = 0f) {
        if (glows.size > 24) glows.clear()
        val shader = glows.getOrPut(color) {
            RadialGradient(0f,0f,1f,intArrayOf(rgb(color),
                (color and 0xffffff) or 0x45000000, color and 0xffffff),
                floatArrayOf(0f,.40f,1f), Shader.TileMode.CLAMP)
        }
        c.save()
        c.translate(x,y)
        c.rotate(angle)
        c.scale(rx.coerceAtLeast(1f),ry.coerceAtLeast(1f))
        c.drawCircle(0f,0f,1f,ink(color,alpha).apply { this.shader=shader })
        c.restore()
    }
    private fun spark(c: Canvas,x:Float,y:Float,r:Float,color:Int,a:Float) {
        if(a <= 0f) return
        c.drawLine(x-r,y,x+r,y,ink(color,a,.58f))
        c.drawLine(x,y-r*.8f,x,y+r*.8f,p)
        c.drawCircle(x,y,.8f,ink(color,a))
    }
    private fun stroke(c:Canvas,x:Float,y:Float,len:Float,bend:Float,color:Int,a:Float,w:Float) {
        path.rewind()
        path.moveTo(x,y)
        path.cubicTo(x+len*.34f,y+bend,x+len*.66f,y-bend,x+len,y)
        c.drawPath(path,ink(color,a,w))
    }
    private fun leaf(c:Canvas,x:Float,y:Float,r:Float,angle:Float,color:Int,a:Float,petal:Boolean=false) {
        c.save()
        c.translate(x,y); c.rotate(angle); c.scale(r,r)
        path.rewind()
        path.moveTo(0f,-1f)
        if (petal) {
            path.cubicTo(.4f,-.5f,.95f,-.8f,.82f,.02f)
            path.cubicTo(.70f,.74f,.25f,.9f,0f,1f)
            path.cubicTo(-.95f,.6f,-.88f,-.7f,0f,-1f)
        } else {
            path.quadTo(1f,-.12f,0f,1f)
            path.quadTo(-1f,.12f,0f,-1f)
        }
        c.drawPath(path,ink(color,a))
        if(!petal) c.drawLine(0f,-.8f,0f,.75f,ink(0xffdf8d,a*.75f,.08f))
        c.restore()
    }
    private fun droplets(c: Canvas,h: Float,t: Float,x0: Float,x1: Float,color: Int,slow:Boolean) {
        for(i in 0 until 24) {
            val u=phase(t,i,if(slow) .024f+.018f*seed(i+4) else .08f+.065f*seed(i+4))
            val x=x0+(x1-x0)*seed(i+47)+(if(slow) sin(PI.toFloat()*u)*2 else -18*u)
            val y=h*(.08f+.48f*u)
            val r=if(i%5==0) 2.4f else .7f+.7f*seed(i+28)
            val a=fade(u)*(if(slow) 128f else 104f)
            c.drawOval(x-r,y-r*1.6f,x+r,y+r*.9f,ink(color,a,if(slow) .72f else .48f))
            c.drawOval(x-r*.68f,y-r*1.1f,x-r*.08f,y-r*.59f,ink(0xffffff,a*.95f))
            if(i%5==0) c.drawLine(x,y-r*5f,x,y-r,ink(color,a*.46f,.65f))
        }
    }

    fun draw(c:Canvas,key:String,h:Float,t:Float,theme:AppTheme): Boolean {
        if(!owns(key)) return false
        intensity = theme.motionIntensity.coerceIn(0,100)*.01f
        val accent=theme.accent
        when(key) {
            // Waterfall: thin bright vertical water at the existing fall, its mist at the foot.
            "scene_a0" -> {
                for(i in 0..15) {
                    val u=phase(t,i,.33f+.28f*seed(i+6))
                    val x=267f+(seed(i+31)-.5f)*33f
                    val y=h*(.17f+u*.36f)
                    c.drawLine(x,y,x-5f*u,y+12f+24f*seed(i),ink(0xe4f6ff,fade(u)*110f,1f+seed(i+4)))
                }
                for(i in 0..4) glow(c,258f+cos(i+t*.42f)*45,h*(.50f+.015f*sin(i+t)),45f+8*i,14f+5*i,
                    0xe9f9e1,20f+13f*sin(t*.4f+i))
            }
            // Tokyo window is bounded to the right, with slow, beaded glass.
            "scene_a1" -> droplets(c,h,t,163f,390f,0x9bcced,true)
            // Electric tunnel reflections converge toward the existing car instead of rain on the UI.
            "scene_a2" -> for(i in 0..6) {
                val u=phase(t,i,.11f)
                val y=h*(.36f+u*.25f)
                val distance=22+u*u*171
                val color=if(i%2==0) 0xf12a9b else 0x32d4fa
                glow(c,200-distance,y,10f+u*31f,2.4f+u*5f,color,fade(u)*110,-18f)
                glow(c,200+distance,y,10f+u*31f,2.4f+u*5f,color,fade(u)*110,18f)
            }
            // Saturn: sparse, differently paced small satellites following the ring inclination.
            "scene_b0" -> {
                c.save(); c.translate(185f,h*.31f); c.rotate(-31f)
                for(i in 0..2) {
                    val a=t*(.035f+i*.014f)+i*2.08f
                    val x=cos(a)*(130+i*19f); val y=sin(a)*(29+i*6f)
                    c.drawOval(-130-i*19f,-29-i*6f,130+i*19f,29+i*6f,ink(0xe9bc89,21f,.54f))
                    glow(c,x,y,7f,7f,0xffddb4,95f)
                    c.drawCircle(x,y,1.3f,ink(Color.WHITE,185f))
                }
                c.restore()
            }
            // Sakura: distinct pale and pink petal silhouettes over the blossom branches.
            "scene_b1" -> for(i in 0..17) {
                val u=phase(t,i,.034f+.021f*seed(i+9))
                val x=seed(i+17)*380f+13*sin(t*.6f+i)+u*34f
                leaf(c,x,h*(.075f+.49f*u),2.1f+3.1f*seed(i),i*49f+t*(32+i%3*19),
                    if(i%3==0) 0xfffee7 else 0xde729b,fade(u)*170f,true)
            }
            // Or Noir: tiny four-point reflections on the architecture, no floating light bulbs.
            "scene_b2" -> for(i in 0..6) {
                val angle=(-.96f+i*.32f)
                val u=phase(t,i,.11f)
                val x=200f+sin(angle)*145f
                val y=h*(.30f-.13f*cos(angle))
                spark(c,x,y,1.3f+2.7f*fade(u),0xffe6a8,fade(u)*155)
            }
            // Deep sea: refracted narrow caustics overhead, and rising small bubbles, not surface ripples.
            "scene_c0" -> {
                for(i in 0..7) {
                    val x=82+i*37f+25*sin(t*.24f+i)
                    glow(c,x,h*.21f,9f,93f,0xb5f7ea,22f+13f*cos(t*.76f+i),-19f+i*5)
                }
                for(i in 0..12) {
                    val u=phase(t,i,.031f+.053f*seed(i+7))
                    val r=1.1f+2.4f*seed(i)
                    val x=40f+318f*seed(i+21)+8*sin(t*.8f+i)
                    val y=h*(.56f-u*.40f)
                    c.drawCircle(x,y,r,ink(0xbafff0,fade(u)*140f,.7f))
                    c.drawArc(x-r,y-r,x+r,y+r,204f,80f,false,ink(0xffffff,fade(u)*172f,.7f))
                }
            }
            // Nebula: slow overlapping violet/rust gas halos, no generic star snow.
            "scene_c1" -> {
                glow(c,70+28*sin(t*.13f),h*.26f,122f,65f,0xff632d,34f,32f)
                glow(c,326+19*cos(t*.14f),h*.34f,128f,80f,0x5e86ef,38f,-30f)
                glow(c,230f,h*.17f+17*sin(t*.11f),82f,54f,0xd66bf9,26f)
            }
            // Northern lights: translucent, curved ribbons, layering fine green light.
            "scene_c2" -> for(j in 0..3) {
                path.rewind()
                for(i in 0..32) {
                    val x=i*12.5f
                    val y=h*(.18f+j*.018f+.07f*sin(i*.18f+t*.47f+j*.14f))
                    if(i==0) path.moveTo(x,y) else path.lineTo(x,y)
                }
                c.drawPath(path,ink(if(j<2)0xa1ffe4 else 0x29b977,35f,7f-j))
            }
            // Oil painting: glaze flickers within the painted sunset and white wave crests.
            "scene_d0" -> {
                glow(c,332f,h*.38f,67f,48f,0xffad39,33f+16f*sin(t*.46f))
                for(i in 0..8) {
                    val u=phase(t,i,.08f)
                    stroke(c,seed(i+15)*310f,h*(.47f+.06f*seed(i)),26f+35f*seed(i),5f*sin(t+i),0xffde9d,fade(u)*65f,1.8f)
                }
            }
            // Watercolour: diffuse wet pigment bloom at the outer poppies only.
            "scene_d1" -> for(i in 0..4) {
                val u=phase(t,i,.032f)
                glow(c,if(i%2==0) 32f+i*9 else 362f-i*7,h*(.19f+.075f*i),
                    12+u*37f,15+u*33f,if(i%2==0)0xe57775 else 0x9aa7cf,fade(u)*36f)
            }
            // Ink scroll: breath of mist in valleys. Uncoloured, restrained.
            "scene_d2" -> for(i in 0..2) {
                val u=phase(t,i,.021f)
                glow(c,40f+u*330f,h*(.34f+i*.048f),130f,13+i*5f,0xfff9ea,fade(u)*62f,-6f)
            }
            // Stained glass: coloured illumination follows broad panes in the upper rosette.
            "scene_d3" -> {
                for(i in 0..5) {
                    val a=i*PI.toFloat()/3
                    val u=phase(t,i,.087f)
                    glow(c,200f+105*cos(a),h*.23f+74*sin(a),14f,42f,
                        when(i%3){0->0xffab47;1->0x70dcca;else->0xd34867},fade(u)*76f,i*60f)
                }
            }
            // Sand drifts horizontally with heat haze near the dune ridges.
            "scene_d4" -> for(i in 0..11) {
                val u=phase(t,i,.064f+.036f*seed(i+8))
                stroke(c,-35f+u*410f,h*(.37f+seed(i+27)*.11f),18f+seed(i)*49f,
                    -3f+4f*sin(t*.65f+i),0xffb665,fade(u)*64f,.9f)
            }
            // Botanical: a few long leaves sway at the sides, never a petal shower.
            "scene_d5" -> for(i in 0..5) {
                val u=phase(t,i,.018f)
                leaf(c,if(i%2==0) 10+u*23f else 390-u*28f,h*(.16f+.065f*i),5f+3*seed(i),
                    -26f+19f*sin(t*.57f+i),0x6da878,fade(u)*106f)
            }
            // Old library: dust drifts only across the window's warm cone.
            "scene_d6" -> for(i in 0..19) {
                val u=phase(t,i,.027f)
                val x=340f-u*181f+seed(i+31)*22f
                val y=h*(.17f+.31f*u+.047f*seed(i))
                c.drawCircle(x,y,.55f+seed(i)*1.25f,ink(0xffda99,fade(u)*125f))
            }
            // Liquid glass: pearlescent caustic arcs with slow highlights on the folds.
            "scene_d7" -> for(i in 0..3) {
                val u=phase(t,i,.044f)
                val x=50f+u*312f
                val y=h*(.19f+.22f*u+.025f*sin(t+i))
                glow(c,x,y,22f,48f,if(i%2==0)0xc1faff else 0x9c92ff,fade(u)*75f,58f)
                c.drawArc(x-9,y-18,x+11,y+20,212f,62f,false,ink(0xffffff,fade(u)*98f,.7f))
            }
            // Synthwave: scanning road and horizon lights; subtle, never flashing the art.
            "scene_e0" -> for(i in 0..6) {
                val u=phase(t,i,.066f)
                val y=h*(.43f+u*u*.16f)
                val len=30f+166f*u*u
                c.drawLine(200-len,y,200+len,y,ink(0xff549e,fade(u)*70f,1.1f))
            }
            // Arcade: pixel rain, matching the printed pixel scene.
            "scene_e1" -> for(i in 0..18) {
                val u=phase(t,i,.08f+.07f*seed(i))
                val x=(seed(i+21)*95).toInt()*4f
                val y=(h*(.09f+.45f*u)/3).toInt()*3f
                c.drawRect(x,y,x+1.5f,y+4f,ink(if(i%4==0)0xff9ad5 else 0xa2b4ff,fade(u)*96f))
            }
            // Night Tokyo: cool rain travels across puddles, with red lantern glow at the left.
            "scene_e2" -> {
                droplets(c,h,t,98f,398f,0x89bff0,false)
                glow(c,49f,h*.17f,40f,52f,0xff6a30,25+12*sin(t*.73f))
                glow(c,81f,h*.26f,34f,40f,0xff8144,30+10*cos(t*.61f))
            }
            // Coast: reflected clouds and surface foam travel sideways in the sea strip.
            "scene_e3" -> {
                for(i in 0..9) {
                    val u=phase(t,i,.054f+.023f*seed(i))
                    stroke(c,-55f+u*435f,h*(.35f+.105f*seed(i+31)),19f+seed(i)*45f,
                        2f+1.3f*sin(t*.98f+i),0xf0faff,fade(u)*113,1.15f)
                }
                glow(c,168+90*sin(t*.08f),h*.12f,127f,18f,0xffffff,23f)
            }
            // Film noir's lamp, fog and otherwise still frame (visualizer remains off).
            "scene_e4" -> {
                glow(c,200f,h*.105f,69f,89f,0xfff6df,21f+8f*sin(t*.24f))
                glow(c,227f+56*cos(t*.12f),h*.35f,118f,29f,0xffffff,24f,-26f)
            }
            // Golden hour: a sun reflection on the distant sea, never a second big sun.
            "scene_e5" -> {
                for(i in 0..10) {
                    val u=phase(t,i,.075f)
                    val y=h*(.39f+.1f*u); val width=5f+17f*u*seed(i)
                    val x=314f+19f*cos(t*.54f+i)
                    c.drawLine(x-width,y,x+width,y,ink(0xffc05c,fade(u)*130f,1.4f))
                }
            }
            // Dreamscape: gentle clouds around the sides of the floating castle.
            "scene_e6" -> for(i in 0..3) {
                val u=phase(t,i,.019f)
                val x=if(i%2==0) 22+u*108f else 392-u*105f
                glow(c,x,h*(.33f+.07f*i),95f,26f+7*i,0xf5cfff,fade(u)*52f)
            }
            // Panorama: cold mountain valley fog, narrow layers receding with depth.
            "scene_e7" -> for(i in 0..3) {
                val u=phase(t,i,.021f+i*.003f)
                glow(c,-80+u*560f,h*(.39f+i*.027f),150f,12f+i*5f,0xc0e2ff,fade(u)*61f,-3f)
            }
            // Velvet: very low-angle fold sheen, not a flashlight sweeping over the cover.
            "scene_f0" -> {
                glow(c,115+35*cos(t*.19f),h*.205f,112f,10f,0xd8849c,46f,-26f)
                glow(c,280+31*sin(t*.23f),h*.425f,105f,8f,0xffaabd,37f,-31f)
            }
            // Malachite: a polished curved mineral vein catches moving golden highlights.
            "scene_f1" -> for(i in 0..5) {
                val u=phase(t,i,.063f)
                val x=45+u*330f; val y=h*(.29f-.1f*sin(u*PI.toFloat()))
                glow(c,x,y,9f,3.8f,0xffd68e,fade(u)*91f,-29f)
                if(i==0) spark(c,x,y,2.6f,0xffe4aa,fade(u)*102f)
            }
            // Marble: soft broad reflected light, compatible with the ivory text backdrop.
            "scene_f2" -> {
                glow(c,296f+38*cos(t*.11f),h*.28f,57f,101f,Color.WHITE,37f,9f)
                glow(c,168f,h*.50f+9*sin(t*.2f),105f,8f,0xffe4b7,28f)
            }
            // Concrete: diffuse skylight moves almost imperceptibly. Nothing sparkly.
            "scene_f3" -> glow(c,249+24*sin(t*.15f),h*.31f,88f,79f,0xd6e0e1,25f,31f)
            // Chrome: thin, cool specular glints on long curved surfaces.
            "scene_f4" -> for(i in 0..3) {
                val u=phase(t,i,.069f)
                glow(c,32+u*330f,h*(.18f+.36f*u),30f,3f,0xe6f3ff,fade(u)*82f,34f)
            }
            // Glazed porcelain: only soft opalescent reflections on curved ridges.
            "scene_f5" -> for(i in 0..2) {
                val u=phase(t,i,.034f)
                glow(c,90f+u*140f,h*(.20f+i*.115f),37f,8f,Color.WHITE,fade(u)*75f,-26f)
            }
            // Textile: grazing highlights across two woven diagonals; thread isn't light emitting.
            "scene_f6" -> for(i in 0..4) {
                val u=phase(t,i,.031f)
                glow(c,130f+u*160f,h*(.18f+.07f*i),45f,5f,0xffedcd,fade(u)*43f,43f)
            }
            // Fire: warm irregular sparks rise from the existing log fire.
            "scene_f7" -> {
                glow(c,229+11*sin(t*1.4f),h*.365f,62f,95f,0xff7c1d,40f+18f*sin(t*1.6f))
                for(i in 0..19) {
                    val u=phase(t,i,.105f+.11f*seed(i+14))
                    val x=106+seed(i+28)*189+u*34f*sin(i+t*.85f)
                    val y=h*(.53f-.41f*u)
                    val a=fade(u)*190f
                    c.drawLine(x,y,x-1.6f,y+3f+4f*seed(i),ink(0xffa129,a,.9f+seed(i)))
                    if(i%5==0) glow(c,x,y,3.5f,5f,0xff9025,a*.5f)
                }
            }
            // Record club: slow light reflections on the room and turntable, no pretend FFT.
            "scene_g0" -> for(i in 0..4) {
                val u=phase(t,i,.11f)
                glow(c,30f+84f*i,h*.126f,8f+4f*seed(i),6f,0xffb150,fade(u)*71f)
            }
            // Tape deck: moving light in the printed tape's upper corner (no fake waveform).
            "scene_g1" -> for(i in 0..2) {
                val u=phase(t,i,.054f)
                glow(c,55+u*290f,h*(.13f+.10f*i),26f,4f,0xffb557,fade(u)*74f,-19f)
            }
            // Optical fibre: tiny travelling impulses on different curved, rising routes.
            "scene_g2" -> for(i in 0..11) {
                val u=phase(t,i,.13f+.075f*seed(i+17))
                val bend=sin(u*2.1f+i*.37f)
                val x=200f+u*190f*bend
                val y=h*(.47f-.36f*u)
                glow(c,x,y,3f,3.5f,0xd5ff7c,fade(u)*153f)
                c.drawPoint(x,y,ink(0xe5ff9b,fade(u)*200f,1f))
            }
            // Violet window: individual droplets stick until their weight releases them.
            "scene_g3" -> droplets(c,h,t,10f,392f,0xd49bff,true)
            // Starfield: twinkles and just one rare, short meteor.
            "scene_g4" -> {
                for(i in 0..17) {
                    val u=phase(t,i,.058f+.02f*seed(i+8))
                    val x=20+360*seed(i+19); val y=h*(.10f+.39f*seed(i+47))
                    if(i%6==0) spark(c,x,y,1.3f+fade(u)*1.9f,0xcfecff,fade(u)*136f)
                    else c.drawCircle(x,y,.6f+.45f*seed(i),ink(0xfaf4ff,fade(u)*136f))
                }
                val u=t%14f
                if(u<1.6f) {
                    val f=u/1.6f
                    val x=328-215*f; val y=h*(.11f+.20f*f)
                    c.drawLine(x,y,x+46f,y-22f,ink(0xdff4ff,fade(f)*196f,1.2f))
                }
            }
            // Candy cherries: tiny, bright curved syrup reflections localized on the sweets.
            "scene_g5" -> {
                for(i in 0..5) {
                    val u=phase(t,i,.092f)
                    val x=if(i<3) 104+u*50f else 257+u*48f
                    val y=h*(.26f+.08f*seed(i))
                    c.drawArc(x-3f,y-6f,x+4f,y+5f,200f,95f,false,ink(0xfff9fa,fade(u)*114f,1.15f))
                }
            }
            // Summer: warm tiny pollen and distant cloud shadow, not more sunflower buttons.
            "scene_g6" -> for(i in 0..10) {
                val u=phase(t,i,.046f)
                val x=10f+u*390f
                val y=h*(.38f+.11f*seed(i)+.025f*sin(t+i))
                c.drawOval(x-1f,y-2.1f,x+1f,y+2.1f,ink(0xffd35e,fade(u)*121f))
            }
            // Festival: separate, small lantern illumination; fireworks are signal driven elsewhere.
            "scene_g7" -> {
                glow(c,21f,h*.185f,34f,58f,0xff642e,42f+12f*sin(t*.51f))
                glow(c,381f,h*.27f,37f,57f,0xff7d3a,45f+13f*cos(t*.48f))
                for(i in 0..5) {
                    val u=phase(t,i,.04f)
                    c.drawCircle(seed(i+9)*392f,h*(.24f+.29f*u),.8f,ink(0xffc291,fade(u)*97f))
                }
            }
            "vaults" -> for(i in 0..2) {
                val u=phase(t,i,.034f)
                glow(c,76f+124f*i,h*.25f+u*78f,15f,53f,0xb29aff,fade(u)*30f)
            }
            "holo" -> {
                glow(c,125+111*sin(t*.26f),h*.25f,113f,5f,0xd1b7ff,39f,43f)
                glow(c,269+92*cos(t*.23f),h*.36f,109f,5f,0x77edff,29f,-33f)
            }
            // Geometric art: deliberate small typographic accents, never an ambient particle cloud.
            "geometric" -> {
                val u=(t*.087f)%1f
                c.drawRect(20f,h*.28f,20f+38f*u,h*.28f+1.8f,ink(accent,fade(u)*96f))
            }
            "blueprint" -> {
                val u=(t*.07f)%1f
                val y=h*(.15f+.40f*u)
                c.drawLine(16f,y,384f,y,ink(0xb2deff,fade(u)*45f,.85f))
                c.drawLine(22f,y-4f,22f,y+4f,ink(0xd1e8ff,fade(u)*110f,1f))
                c.drawLine(378f,y-4f,378f,y+4f,p)
            }
            "ceramic" -> glow(c,180+90*sin(t*.12f),h*.26f,68f,11f,Color.WHITE,28f,-27f)
            "zen" -> {
                val u=(t*.018f)%1f
                c.drawOval(200-70*u,h*.29f-22*u,200+70*u,h*.29f+22*u,ink(0x9b8e73,fade(u)*36f,.6f))
            }
        }
        return true
    }
}
