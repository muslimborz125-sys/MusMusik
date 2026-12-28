package com.musmusik.app

import android.graphics.*
import kotlin.math.*

/** Reused for all frames of one gesture. Coordinates are relative to the pressed key. */
internal class TouchArt {
    companion object {
        fun lit(finish: String) = when(finish) {
            "deco","velvet","lathe","malachite","ivory","mercury","crystal","uv","fiber","marble","wash","toffee","sakura","petals","obsidian","seafoam","bubble","glaze" -> true
            else -> false
        }
        private val spectrum = intArrayOf(0xff7954,0xffd64b,0xa6ff58,0x52ffbf,0x48ceff,0x756fff,0xf985ff)
        private val mask=PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
    }

    private val p=Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap=Paint.Cap.ROUND; strokeJoin=Paint.Join.ROUND }
    private val path=Path()
    private var amount=1f

    private fun pen(rgb:Int,w:Float=0f,a:Float=1f) = p.apply {
        color=rgb or Color.BLACK
        style=if(w>0) Paint.Style.STROKE else Paint.Style.FILL
        strokeWidth=w
        alpha=(255f*amount*a).toInt().coerceIn(0,255)
    }

    /** This pass is clipped to the alpha of the actual action, including unmounted icons. */
    fun light(c:Canvas,t:AppTheme,u:Float,direction:Int) {
        amount=(sin(PI*u)*t.motionIntensity*.01).toFloat().coerceIn(0f,1f)
        if(amount<=0) return
        p.xfermode=mask
        if(direction<0) c.scale(-1f,1f)
        val x=134*u-67
        when(t.controlFinish) {
            "sakura","petals","glaze" -> {
                c.rotate(24f)
                c.drawArc(-63f,x-20,63f,x+20,5f,158f,false,pen(0xffefcf,5f,.66f))
            }
            "seafoam","bubble" -> {
                c.drawCircle(-7f,6f,u*61f,pen(0xe4ffff,4f,.81f))
                c.drawCircle(-7f,6f,u*42f,pen(0x78edff,2f,.68f))
            }
            "obsidian" -> for (i in -2..2) {
                c.drawLine(i*16f-9f,x+7,i*16f+6,x-6,pen(0xffad27,6f,.68f))
            }
            "deco" -> {
                c.rotate(-30f)
                c.drawRect(x-14,-78f,x+14,78f,pen(0xffcc66,0f,.26f))
                c.drawLine(x,-78f,x,78f,pen(0xfff8bd,3.8f,.83f))
                c.drawLine(x+9,-78f,x+9,78f,pen(0xffe98a,1.8f,.64f))
            }
            "lathe" -> {
                c.rotate(155*u-55)
                for(i in 0..1) {
                    c.drawArc(-50f,-50f,50f,50f,-12f,31f,true,pen(0xe4f6ff,0f,.48f))
                    c.drawArc(-50f,-50f,50f,50f,19f,9f,true,pen(0x263346,0f,.24f))
                    c.rotate(180f)
                }
            }
            "velvet" -> {
                // Short sweeping fibres form a moving nap with a dark trough.
                c.rotate(-17f)
                for(i in -22..22) {
                    val y=x+i*1.6f
                    c.drawLine(-55f,y,55f,y+4f,pen(if(i<0) 0xf98aa5 else 0x210116,2.1f,
                        .38f*(1-abs(i)/23f)))
                }
            }
            "malachite" -> {
                for(i in 0..4) {
                    val y=38f-96f*u+5*i
                    path.rewind()
                    path.moveTo(-55f,y+20)
                    path.cubicTo(-17f,y+29,20f,y-28,57f,y-18)
                    c.drawPath(path,pen(if(i==0) 0xffe99b else 0x81ffca,if(i==0) 2.2f else 4f,.76f-i*.13f))
                }
            }
            "ivory" -> {
                c.drawCircle(x,-18f,26f,pen(0xffbe76,0f,.24f))
                c.drawCircle(x-8,-21f,19f,pen(0xfffeec,0f,.79f))
                c.drawCircle(x-10,-20f,13f,pen(0xbde9ef,0f,.44f))
            }
            "crystal","toffee","wash" -> c.drawCircle(-11f,5f,u*73f,pen(t.accentSecondary,12f,.62f))
            else -> {
                c.rotate(32f)
                c.drawLine(x,-72f,x,72f,pen(0xffffff,12f,.44f))
                c.drawLine(x+9,-72f,x+9,72f,pen(t.accent,3f,.91f))
            }
        }
        p.xfermode=null
    }

    private fun gem(c:Canvas,x:Float,y:Float,s:Float,color:Int) {
        path.rewind()
        path.moveTo(x,y-s)
        path.lineTo(x+s*.63f,y)
        path.lineTo(x,y+s)
        path.lineTo(x-s*.63f,y)
        path.close()
        c.drawPath(path,pen(color))
    }

    fun paint(c:Canvas,t:AppTheme,u:Float,power:Float,drift:Float) {
        amount=power
        val v=1-(1-u)*(1-u)
        val key=t.controlFinish
        c.translate(drift*.39f,0f)
        when(key) {
            "deco" -> {
                // Art Deco wings unfold from two corners in stepped pairs.
                for(sign in -1..1 step 2) {
                    c.save()
                    c.scale(sign.toFloat(),1f)
                    for(i in 0..2) {
                        val span=(v-i*.11f).coerceAtLeast(0f)
                        val x=37f+6f*i
                        val y=-27f+10*i
                        path.rewind()
                        path.moveTo(x,y)
                        path.lineTo(x+span*13f,y)
                        path.lineTo(x+span*17,y-span*8)
                        path.lineTo(x+span*17,y-span*(26f-i*3))
                        c.drawPath(path,pen(if(i==0) 0xfff5c2 else 0xfed27d,2.5f-i*.36f))
                    }
                    c.restore()
                }
                gem(c,0f,-43f-10*v,3.8f*power,0xffe994)
            }
            "lathe" -> {
                // Each detent lights once, then the index settles on the dial.
                val cursor=10f*(1-(1-u).pow(3f))+1.2f*sin(PI.toFloat()*u*2)
                for(i in 0..10) {
                    val a=3.63f+i*.216f
                    val k=(1-abs(cursor-i)*.37f).coerceIn(0f,1f)
                    val r=54f+8*k
                    c.drawLine(49*cos(a),49*sin(a),r*cos(a),r*sin(a),
                        pen(if(k>.72f) 0xff8562 else 0xd7eaff,if(i%5==0) 2.6f else 1.65f,.34f+.66f*k))
                }
                val a=3.63f+cursor*.216f
                c.drawCircle(46*cos(a),46*sin(a),3f,pen(0xff663b))
            }
            "velvet" -> {
                // Displaced threads fold and spring back from opposite sides, staying below the icon.
                for(i in 0..4) {
                    val r=41f+13f*v+i*.94f
                    val lift=power*(4+i*2.2f)
                    path.rewind()
                    path.moveTo(-r,17f+i*2-lift)
                    path.cubicTo(-r*.37f,54f+lift, r*.62f,44f-lift,r,6f+lift*.48f+i*2)
                    c.drawPath(path,pen(when(i){0->0xffd18a;1,2->0xec5b82;else->0x980b3e},
                        if(i==0) 1.45f else 2f,1-i*.086f))
                }
            }
            "malachite" -> {
                // A single short golden seam follows the stone rather than bursting outward.
                c.save()
                c.rotate(-9f)
                var x=29f
                var y=-28f
                for(i in 0..5) {
                    val k=(v*6-i).coerceIn(0f,1f)
                    val nx=x+(if(i%2==0) 7 else 3)*k
                    val ny=y+(if(i%2==0) -3 else -7)*k
                    c.drawLine(x,y,nx,ny,pen(if(i%2==0) 0xffdb76 else 0xaaffd4,2.1f))
                    if(i%2==1) c.drawLine(nx,ny,nx-4*k,ny-7*k,pen(0x7bffc3,1.1f))
                    x=nx
                    y=ny
                }
                gem(c,x,y,3.8f*power,0xfff4b2)
                c.restore()
            }
            "ivory" -> {
                for(i in 0..2) {
                    val q=(u-i*.075f).coerceAtLeast(0f)
                    val x=15f-i*15+7f*sin(i*1.1f+q*3)
                    val y=-30f-57*q+17*q*q+4*(i%2)
                    val r=(3f+i%3*1.7f)*sin(PI*q).toFloat()
                    if (r<.4f) continue
                    c.drawCircle(x,y,r,pen(0xfffbeb,0f,.96f))
                    c.drawCircle(x,y,r,pen(0x935221,1.45f,.85f))
                    c.drawArc(x-r+1,y-r+1,x+r-1,y+r-1,18f,105f,false,pen(0xebaf68,2f))
                }
            }
            "plasma" -> for(i in 0..28) {
                val angle=2.4f*i+1.6f*v
                val reach=20+power*(24+i*7%38)
                val x=reach*cos(angle)
                val y=reach*sin(angle)*.8f
                val col=if(sin(angle)>.2f) 0xf98ca9 else 0x92c9ff
                c.drawCircle(x,y,10f+4f*sin(i.toFloat()),pen(col,0f,.135f))
                c.drawCircle(x,y,1f+i%3,pen(col,0f,.75f))
            }
            "satellite" -> {
                c.rotate(-26f)
                for(i in 0..2) {
                    val a=u*5.8f+i*2.0944f
                    val r=58f-14*u
                    c.drawArc(-r,-27f,r,27f,a*57.2958f-79,79f,false,pen(t.accent,1.35f,.86f))
                    c.drawCircle(cos(a)*r,sin(a)*27,3.8f-i*.6f,pen(if(i==0)t.accent else t.textPrimary))
                }
            }
            "starlight" -> {
                var x=-49f
                var y=-13f
                for(i in 0..5) {
                    val q=(u*9-i).coerceIn(0f,1f)
                    val nx=x+q*(14f+3*i)
                    val ny=y+q*(if(i%2==0) -27f else 17f)
                    c.drawLine(x,y,nx,ny,pen(t.accent,1.25f))
                    c.drawCircle(nx,ny,q*(1.9f+i%2),pen(0xffffff))
                    x=nx
                    y=ny
                }
                if(drift>0) c.drawLine(-76f+145*u,34f-54*u,-36f+145*u,19f-54*u,pen(0xcbefff,2.4f))
            }
            "frost" -> for(i in 0..38) {
                val x=3.1f*i-59
                val y=22*sin(u*5f+i*.133f)-31f
                val col=ThemeUi.blend(t.accent,t.accentSecondary,i/38f)
                c.drawLine(x,y,x+12f,y-18-19*v,pen(col,3.5f,.39f))
                c.drawLine(x,y,x+3f,y-6,pen(col,2f))
            }
            "impasto" -> {
                c.rotate(-32f)
                for (i in 0..10) {
                    val y=25f+1.63f*i
                    val x=-58f+(114-i%3*9)*v
                    c.drawLine(-55f+44*u+3*(i%4),y,x,y-6f,
                        pen(when(i%3){0->0xffdd94;1->0xe08628;else->0xab4222},3.5f))
                }
            }
            "wash" -> for(i in 0..12) {
                val x=cos(2.4f*i)*(24+19*v)
                val y=sin(2.4f*i)*(25+13*v)
                val r=(6+i%4*4)*v
                val pigment=if(i%3==0)t.accent else t.accentSecondary
                c.drawCircle(x,y,r,pen(pigment,0f,.25f))
                c.drawCircle(x,y,r,pen(pigment,.92f,.63f))
            }
            "sumi" -> {
                for(i in 0..5) c.drawArc(-51f+i,-49f+i,49f-i,48f-i,122f+i*6,
                    v*(287f-i*7),false,pen(0x261e1b,1.73f,1f-i*.15f))
                for(i in 0..7) c.drawCircle(30f+v*(i*13%34),24f+(i*29%51-24)*v,1.35f+i%3,
                    pen(if(i%4==0) 0xc52c18 else 0x251d19))
            }
            "lead" -> repeat(12) {
                c.rotate(30f)
                val r=35f+17f*v
                c.drawOval(-4.3f,-r-10,-.5f,-r+6,pen(when(it%3){ 0->0xffd675;1->0x56e1ee;else->0xf5718c },
                    0f,.63f+.34f*cos(it-9*u)))
                c.drawLine(1f,-r+8,1f,-r-7,pen(0xfaf0b4,1.2f))
            }
            "marble" -> {
                c.rotate(32f)
                val x=83f*v-56f
                for(i in 0..6) {
                    val dx=x-3*i
                    c.drawLine(dx,-55f+i*5,dx,44f-i*3,pen(if(i==0)0x976426 else 0xf9ebbb,2.4f,1f-i*.12f))
                }
                gem(c,x,-38f,6f,0xffffff)
            }
            "cement" -> {
                val offset=11f*power
                c.drawRect(-42f,42f,42f,42f+offset,pen(0x000000,0f,.84f))
                c.drawRect(-45f,37f,44f,38f+offset*.44f,pen(0xc1bdb7))
                for(i in 0..7) {
                    val x=(if(i%2==0)1 else -1)*(45f+v*(11+i))
                    val y=36-17*u+28*u*u-i%4*6
                    c.drawRect(x,y,x+3,y+3,pen(0xbcbab7))
                }
            }
            "cad" -> {
                val a=360f*v
                c.drawArc(-52f,-52f,52f,52f,0f,a,false,pen(0xc0eaff,1.6f))
                c.drawLine(0f,0f,52*cos(v*6.283f),52*sin(v*6.283f),pen(t.accent,1f))
                c.drawLine(-64f,-46f,64f,-46f,pen(t.accent,1f))
                for(i in -1..1 step 2) c.drawLine(i*46f,-58f,i*46f,-35f,pen(0xffffff,1.6f))
            }
            "filigree" -> {
                for(sign in -1..1 step 2) {
                    val x=sign*42f
                    val y=8f-33*v
                    val flame=sign*6*sin(u*13)
                    path.rewind()
                    path.moveTo(x,y)
                    path.quadTo(x-14,y-7,x+flame,y-24)
                    path.quadTo(x+11,y-6,x,y)
                    c.drawCircle(x,y-10,15f,pen(0xff9f39,0f,.19f))
                    c.drawPath(path,pen(0xffc465))
                    c.drawCircle(x,y-5,3f,pen(0xfffae3))
                }
            }
            "patina" -> {
                for(i in 0..3) {
                    val r=43f+i*3.1f
                    c.drawArc(-r,-r,r,r,-154+64*v,104f,false,pen(0xffdb9c,1.43f))
                }
                c.rotate(36f*power)
                c.drawLine(9f,-57f,46f,-15f,pen(0xdca566,3f))
                c.drawRect(41f,-20f,50f,-8f,pen(0xffe6a3))
            }
            "dash" -> {
                for(i in 0..5) {
                    val q=(u+i/6f)%1f
                    val y=26f+35*q*q
                    val r=18f+42*q
                    c.drawLine(-r,y,r,y,pen(if(i%2==0)t.accent else t.accentSecondary,1+2*q))
                }
                for(i in -2..2) c.drawLine(i*8f,26f,i*29f,62f,pen(0x64efff,1f))
            }
            "bakelite" -> {
                val y=37f+power*7
                c.drawRect(-37f,y,37f,y+4,pen(0xf99646))
                for(i in 0..5) c.drawRect(-32f+i*11,-43f,-24f+i*11,-38f,
                    pen(if(i<=u*6) 0xffae4c else 0x5e4435))
            }
            "pixel" -> repeat(8) { i ->
                val r=30f+floor(u*6)*7f
                val x=round(cos(i*.7854f)*r/6)*6
                val y=round(sin(i*.7854f)*r/6)*6
                val col=if(i%2==0) 0x59ffef else 0xff74bc
                c.drawRect(x-9,y-3,x+9,y+3,pen(col))
                c.drawRect(x-3,y-9,x+3,y+9,pen(col))
            }
            "tunnel" -> repeat(4) { i ->
                val x=(i-1.6f)*26f
                val q=(u*1.52f-.15f*i).coerceIn(0f,1f)
                val col=if(i%2==0)t.accent else t.accentSecondary
                if(q<.46f) {
                    val y=-65f+200*q
                    c.drawLine(x+5,y-18,x,y,pen(col,1.95f))
                } else {
                    val d=55f*(q-.46f)
                    c.drawOval(x-d,31f-d*.28f,x+d,31f+d*.28f,pen(col,1.62f))
                }
            }
            "fiber" -> for(i in 0..8) {
                val angle=3.55f+i*.29f
                val r=38f+36f*v
                val x=r*cos(angle)+sin(i*1.8f)*8
                val y=r*sin(angle)
                val col=if(i%2==0)t.accentSecondary else t.accent
                path.rewind()
                path.moveTo(0f,-25f)
                path.quadTo(x*.39f,y+14f,x,y)
                c.drawPath(path,pen(col,1.4f,.72f))
                c.drawCircle(x,y,2.1f,pen(0xe4ffab))
            }
            "uv" -> for(i in 0..3) {
                c.rotate(23f)
                val r=38f+i*8+9*power
                c.drawArc(-r,-r*.68f,r,r*.68f,u*155,177f,false,
                    pen(if(i%2==0)t.accent else 0xb099ff,3f-.44f*i))
            }
            "sign" -> for(i in 0..11) {
                val x=i*7-38f
                val y=27+4f*sin(i+u*5)
                val len=power*(6+i*19%26)
                val neon=if(i<6)0xfe4c59 else 0x71ebff
                c.drawLine(x,y,x-5,y+len,pen(neon,3f,.71f))
                c.drawLine(x-1,y,x-3,y+len*.49f,pen(0xfff0df,1f))
            }
            "noir" -> {
                val q=43f-26f*power
                for(i in -1..1 step 2) {
                    c.drawRect(-38f,q*i-1,38f,q*i+1,pen(0xfff5dc))
                    c.drawLine(-38f*i,q*i,-38f*i,(q-14)*i,pen(0xfff5dc,2f))
                }
                for(i in 0..26) c.drawCircle(-49f+i*3.8f,((13*i)%80)-42f+7*u,.87f,pen(0xffffff,0f,.59f))
            }
            "amber" -> repeat(9) { i ->
                val y=26f+i*3.2f
                val shift=sin(i*2f+u*4)*12
                val w=(i+1)*v*5f
                c.drawLine(shift-w,y,shift+w,y,pen(if(i%3==0)0xfff6d5 else 0xffb360,2.5f,1f-.067f*i))
            }
            "pearl" -> repeat(13) { i ->
                val x=i*8f-48f
                val y=-12-24*v+sin(i+u*5)*9
                val r=(12+i%4*3)*power
                c.drawCircle(x,y,r,pen(if(i%2==0)0xd7b6ff else 0xbbf6ff,0f,.14f))
                if(i%3==0) gem(c,x,y-11,4f,0xffffff)
            }
            "horizon" -> for(i in 0..3) {
                val x=70*u-58-9*i
                val y=23f+i*5
                path.rewind()
                path.moveTo(x,y)
                path.cubicTo(x+21,y+12,x+72,y-16,x+98,y)
                c.drawPath(path,pen(0xdfffff,6f-i,.26f))
            }
            "crystal" -> {
                c.rotate(-21f)
                for(i in 0..2) {
                    val r=25f+38*v-i*6
                    c.drawOval(-r,-r*.8f,r,r*.8f,pen(if(i==0) 0xf1ffff else t.accent,2.9f-i*.7f,.89f-i*.21f))
                }
            }
            "prism" -> {
                c.drawLine(-66f,14f,0f,0f,pen(0xfffafa,2f))
                for(i in -3..3) c.drawLine(0f,0f,69*v,i*13*v-12f,pen(spectrum[i+3],2.8f))
            }
            "toffee" -> repeat(9) { i ->
                val angle=i*.698f
                val r=43+19*v
                val x=r*cos(angle)
                val y=r*sin(angle)-55*u+84*u*u
                val s=3f+(i%3)*1.8f
                c.drawCircle(x,y,s,pen(if(i%2==0)0xef286a else 0xff9aba))
                c.drawCircle(x-s*.25f,y-s*.45f,s*.36f,pen(0xffffff))
            }
            "pigment" -> {
                c.rotate(v*64)
                for(i in -1..1 step 2) {
                    val q=14+v*22
                    c.drawRoundRect(q*i-19,-29f,q*i+19,30f,9f,9f,pen(if(i<0)t.accent else t.accentSecondary,0f,.45f))
                }
            }
            "leather" -> {
                val width=48f*abs(cos(u*PI.toFloat()))
                val edge=if(u<.5f) width else -width
                path.rewind()
                path.moveTo(0f,-39f)
                path.quadTo(edge*.5f,-51f,edge,-42f)
                path.lineTo(edge,26f)
                path.quadTo(edge*.45f,18f,0f,34f)
                c.drawPath(path,pen(0xe9c384,0f,.33f))
                c.drawPath(path,pen(0xffdb94,1.35f))
                for(i in 0..6) c.drawCircle(-29f+11*i,-22f-u*(33+i*7),1.6f,pen(0xffebc6))
            }
            "album" -> {
                c.rotate(-9f+10f*v)
                val y=-36f+70f*v
                c.drawRect(-38f,-37f,38f,y,pen(0xffdaa4,0f,.18f))
                c.drawLine(-37f,y,37f,y,pen(0xffedce,2.7f))
                c.drawRect(-41f,-40f,41f,46f,pen(0xe8c69b,1.4f))
            }
            "glaze" -> for(i in 0..2) {
                val r=(41f+36*v-i*10)
                c.drawCircle(0f,0f,r,pen(if(i==1)0xffffff else 0x215795,1.7f,.9f-.24f*i))
            }
            "cashmere" -> for(i in 0..15) {
                if(i>v*16) break
                val x=-49f+i*6
                val y=32f+7*sin(i*.55f-u*3)
                c.drawLine(x,y,x+5,y-5,pen(if(i%2==0)0xb44232 else 0x14376a,2.2f))
                if(i+1>v*16) c.drawLine(x+5,y-5,x+18,y-18,pen(0x656571,1.8f))
            }
            "mercury" -> {
                c.rotate(-30f)
                for(i in 0..5) {
                    val x=(28f+i*8)*power
                    val y=cos(u*5+i)*13f
                    val r=10f-i*1.34f
                    c.drawCircle(x,y,r,pen(0x75849d))
                    c.drawArc(x-r,y-r,x+r,y+r,142f,166f,false,pen(0xffffff,2.4f))
                }
            }
            "obsidian" -> for(i in 0..22) {
                val x=sin(i*2.39f)*(22f+57f*u)+6f*sin(8*u+i)
                val y=7-(64f+i*17%106)*u+28*u*u
                val l=3f+i%4*2
                c.drawLine(x,y,x+2,y-l,pen(0xff5414,3.8f,.59f))
                c.drawLine(x,y,x+1,y-l*.72f,pen(if(i%3==0)0xffffff else 0xffdc62,1.6f))
            }
            "glitch" -> for(i in 0..12) {
                val x=(if(i%2==0)1 else -1)*power*(10f+i*17%42)
                val y=6f*i-34
                c.drawRect(x-13,y,x+11,y+2,pen(if(i%3==0) 0xff525c else 0x60edff,0f,.8f))
            }
        }
    }
}
