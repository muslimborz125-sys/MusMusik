package com.musmusik.app

import kotlin.math.*

/** One damped impact, not a pitched sequence. Attack, body and release are local to the key. */
internal enum class Voice {
    WATER, EMBER, BRASS, STEEL, GLASS, PORCELAIN, ROCK, WOOD, PAPER, CLOTH, CHIP, RUBBER, LATCH, STATIC;

    fun pcm(hz: Int, strong: Boolean): ShortArray {
        val duration = when (this) {
            GLASS, WATER, BRASS -> 92
            PORCELAIN, EMBER, CLOTH -> 78
            LATCH, WOOD, RUBBER, PAPER -> 58
            else -> 42
        }
        val count = (duration * if (strong) 24 else 19)
        val rng = java.util.Random(hz.toLong())
        val omega = 2*PI*hz*if (strong) .79 else 1.0
        var body = 0.0
        return ShortArray(count) { i ->
            val t = i/24000.0
            val x = omega*t
            val phase = i.toDouble()/count
            val noise = rng.nextDouble()*2-1
            body += .28*(noise-body)
            val fizz = noise-body
            val tap = fizz*exp(-690*t)
            val latch = t - (if (strong) .018 else .009)
            val bounce = if (latch<0) 0.0 else exp(-350*latch)*(noise+.42*sin(latch*omega))
            val v = when (this) {
                WATER -> .74*sin(x*(.59+phase*1.6))*exp(-phase*5)+.19*body*exp(-phase*12)
                EMBER -> fizz*(.68*exp(-410*t)+.57*exp(-690*abs(t-.014))+
                    .65*exp(-950*abs(t-.027-.000012*hz)))+.47*body*exp(-80*t)+.22*sin(x)*exp(-160*t)
                BRASS -> .52*tap+.34*bounce+(.41*sin(x)+.23*sin(2.83*x))*exp(-87*t)
                STEEL -> .58*tap+.58*bounce+(.34*sin(x)+.19*sin(4.27*x))*exp(-235*t)
                GLASS -> .18*tap+(.38*sin(x)+.22*sin(x*1.53)+.13*sin(x*2.39))*exp(-51*t)
                PORCELAIN -> .22*tap+(.52*sin(x)+.14*sin(x*2.68))*exp(-92*t)
                ROCK -> .26*tap+(body+.45*sin(x)+.2*sin(1.34*x))*exp(-190*t)
                WOOD -> (.52*sin(x)+.27*sin(2.17*x)+.45*body)*exp(-120*t)
                PAPER -> fizz*(.22+.25*abs(sin(x*.35)))*exp(-55*t)+.17*bounce
                CLOTH -> body*(.54+.33*sin(x*.32))*exp(-43*t)*min(1.0,t*244)
                CHIP -> (.54*sin(x*(1+phase*.78))+.14*sin(x*2))*exp(-152*t)
                RUBBER -> (.52*sin(x*(1.34-phase))+.27*body)*exp(-96*t)
                LATCH -> (.61*body+.48*sin(x))*exp(-285*t)+.65*bounce
                STATIC -> (.53*fizz+.32*sin(x))*exp(-133*t)*if (i*hz/48000%3==0) .14 else 1.0
            }
            val fade = min(1.0,min(i/9.0,(count-1-i)/72.0))
            (v.coerceIn(-1.0,1.0)*fade*21000).roundToInt().toShort()
        }
    }
}
