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

/**
 * Designed acoustic material signatures for the actual catalog, not pitch variants
 * of a common sound. A press produces one impact: a little contact noise, the
 * simultaneous resonances of that material, and at most one settling contact.
 * No melody, sampled media, microphone, audio focus, or playback processing.
 *
 * The saved finish key is the identity rather than a theme id: a custom theme
 * using another material gets the corresponding sound automatically.
 */
internal object MaterialSound {
    const val SAMPLE_RATE = 24000

    private data class Mode(val hz: Int, val level: Double, val decayMs: Double)
    private data class Noise(
        val low: Int, val high: Int, val level: Double, val decayMs: Double,
        val textureHz: Double
    )
    private data class Contact(val atMs: Double, val level: Double)
    private data class Acoustic(
        val millis: Int, val peak: Int, val modes: List<Mode>, val noise: Noise,
        val pitchBend: Double = 0.0, val settle: Contact? = null,
        val riseMs: Double = 1.0
    )

    private fun m(hz: Int, level: Double, decayMs: Int) = Mode(hz, level, decayMs.toDouble())
    private fun n(low: Int, high: Int, level: Double, decayMs: Int, textureHz: Int = 0) =
        Noise(low, high, level, decayMs.toDouble(), textureHz.toDouble())
    private fun c(atMs: Int, level: Double) = Contact(atMs.toDouble(), level)
    private fun a(
        millis: Int, peak: Int, noise: Noise, vararg modes: Mode,
        bend: Double = 0.0, settle: Contact? = null, rise: Double = 1.0
    ) = Acoustic(millis, peak, modes.toList(), noise, bend, settle, rise)

    // Each entry has a specific physical gesture and its own modes, contact,
    // damping, noise bandwidth, and attack. Similar materials need not sound alike.
    private val catalog = mapOf(
        // Or Noir: heavy black-enamel key on a rich brass mechanism. Warm metal,
        // tiny brighter edge overtones, an understated mechanical seat.
        "deco" to a(87, 16100, n(1200, 9000, .35, 3),
            m(820, .48, 23), m(2110, .23, 19), m(4380, .11, 12), settle = c(15, .16)),
        // Platinum: precision brushed-aluminium switch, much quicker and brighter.
        "lathe" to a(51, 15400, n(2100, 10500, .7, 3),
            m(1590, .31, 10), m(4730, .20, 7), m(6350, .10, 4), settle = c(9, .26)),
        // Velvet Royale: padded felt/velvet deck, fabric drag softens the mechanism.
        "velvet" to a(70, 9750, n(90, 1550, .69, 13, 61),
            m(174, .54, 9), m(363, .15, 5), rise = 2.8),
        // Emerald Estate: polished malachite bead touches a stone inlay.
        "malachite" to a(67, 14400, n(620, 4800, .36, 4),
            m(587, .56, 16), m(1061, .30, 12), m(2840, .13, 5), settle = c(21, .10)),
        // Champagne: a delicate champagne flute clink, thin crystal rather than brass.
        "ivory" to a(94, 13200, n(3100, 10500, .16, 5),
            m(1690, .42, 27), m(3590, .25, 21), m(5880, .12, 14), rise = 1.4),
        // Tokyo Lo-Fi: intimate wooden desk switch with a soft padded seat.
        "lamplight" to a(59, 11300, n(190, 2700, .43, 7),
            m(412, .51, 10), m(921, .23, 6), settle = c(19, .16), rise = 1.8),
        // Coast: a surface droplet splashing; bright foamy spray after contact.
        "seafoam" to a(89, 14300, n(1400, 7900, .76, 19, 84),
            m(1060, .39, 20), m(1950, .16, 13), bend = -.36, rise = 1.8),
        // Summer: sunflower leaf and seed hull, a sun-dried papery snap.
        "petals" to a(57, 12300, n(700, 6200, .82, 12, 107),
            m(664, .29, 8), m(1745, .15, 5), settle = c(22, .09)),
        // Matsuri: folded lantern paper and wooden slat, with airy rustle.
        "washi" to a(72, 11500, n(350, 3900, .82, 18, 68),
            m(885, .28, 8), m(1450, .10, 6), rise = 2.4),
        // Swiss Grid: a crisp typographic print key; no lingering ornament.
        "swiss" to a(34, 11300, n(1900, 8100, .64, 3),
            m(1870, .29, 4), m(3220, .1, 3), rise = .7),
        // Monochrome: dense matte pushbutton, an isolated low mechanical click.
        "matte" to a(39, 13500, n(240, 2600, .49, 3),
            m(265, .62, 7), m(735, .14, 4), settle = c(8, .13)),
        // Paper White: short, clean paper fold, not an oscillating bell.
        "letterpress" to a(52, 10400, n(850, 10200, .90, 10, 151),
            m(2360, .09, 4), rise = 1.9),
        // Bauhaus: a compact painted timber block tapping another block.
        "bauhaus" to a(48, 13700, n(360, 3100, .33, 5),
            m(635, .52, 11), m(1450, .27, 8), m(2350, .10, 5)),
        // Zen Stone: rounded river pebbles, tiny second contact, no sparkle.
        "pebble" to a(60, 10600, n(130, 1950, .38, 7),
            m(310, .46, 13), m(781, .18, 8), settle = c(24, .12), rise = 2.0),
        // Forest Mist: damp wood cushioned by moss, grain rather than a ringing tap.
        "wood" to a(74, 10300, n(180, 1900, .73, 16, 38),
            m(240, .47, 10), m(692, .19, 6), rise = 3.2),
        // Ocean Deep: submerged expanding bubble under pressure, low-pass body;
        // intentionally unlike the bright surface splash in Coast.
        "bubble" to a(96, 14200, n(0, 790, .27, 26),
            m(318, .68, 27), m(642, .20, 17), bend = .55, rise = 3.7),
        // Sakura: delicately glazed lacquer, porcelain tap and soft petal sweep.
        "sakura" to a(76, 10900, n(1500, 6200, .40, 13, 74),
            m(2225, .37, 17), m(4358, .17, 8), m(5890, .06, 5), rise = 2.1),
        // Desert: fine dry grains sliding on sandstone; low worn contact.
        "sandstone" to a(81, 10700, n(680, 6200, .89, 24, 178),
            m(392, .16, 6), rise = 2.7),
        // Botanical: a green stem released amid a textured leaf brush.
        "leaf" to a(69, 11200, n(350, 4700, .71, 20, 92),
            m(537, .31, 11), m(1190, .1, 5), bend = -.13, rise = 3.1),
        // Nebula: fast ionized air swish around one soft pressure impulse.
        "plasma" to a(91, 12400, n(270, 5800, .54, 23, 117),
            m(528, .31, 23), m(1377, .14, 14), bend = -.52, rise = 4.2),
        // Orbit: magnetic module coupling into its socket, engineered metal weight.
        "satellite" to a(69, 15000, n(500, 5300, .53, 5),
            m(527, .47, 14), m(1702, .23, 11), m(3920, .10, 5), settle = c(19, .32)),
        // Starfield: pinpoint light glint, an extremely small high-frequency impact.
        "starlight" to a(61, 9300, n(4100, 10500, .22, 3),
            m(3463, .56, 11), m(5723, .19, 8), m(8497, .08, 4), rise = 1.4),
        // Aurora Borealis: ice-filament rustle with a suspended cold glint.
        "frost" to a(95, 11600, n(850, 4300, .70, 27, 42),
            m(1240, .21, 21), m(2870, .24, 16), bend = -.16, rise = 5.2),
        // Oil Masterpiece: soft palette-knife daub on thick canvas, viscous damping.
        "impasto" to a(75, 11000, n(110, 2200, .74, 19, 55),
            m(301, .39, 14), m(766, .12, 6), bend = .12, rise = 2.2),
        // Watercolor: wet paper receives a small pigment drop; absorbent finish.
        "wash" to a(82, 10600, n(490, 3400, .59, 16, 79),
            m(809, .45, 16), m(1556, .16, 8), bend = -.29, rise = 3.8),
        // Ink Wash: brush tip lands on fibrous washi, with dry bristle texture.
        "sumi" to a(56, 10700, n(470, 5700, .91, 12, 124),
            m(420, .18, 8), m(981, .08, 4), rise = 2.0),
        // Stained Glass: heavier leaded pane; several unequal glass modes.
        "lead" to a(92, 13900, n(1700, 8700, .22, 4),
            m(1182, .32, 24), m(2897, .32, 20), m(5211, .15, 11), settle = c(18, .07)),
        // Marble Hall: smooth polished slab contact, broad warm architectural body.
        "marble" to a(83, 14200, n(310, 4600, .38, 7),
            m(443, .56, 20), m(1057, .24, 14), m(2110, .11, 7), settle = c(27, .09)),
        // Brutalist: blunt cast-concrete thud with a short gritty top edge.
        "cement" to a(64, 15500, n(120, 4200, .68, 9, 116),
            m(156, .61, 12), m(468, .21, 7), rise = .9),
        // Blueprint: drafting compass closes precisely, needle tick on drawing stock.
        "cad" to a(41, 11800, n(1600, 9800, .64, 3),
            m(1931, .23, 6), m(4840, .14, 4), settle = c(13, .15)),
        // Monolith: dark heavy slab with one restrained blackened-metal resonance.
        "filigree" to a(69, 14900, n(190, 5000, .44, 4),
            m(196, .56, 16), m(876, .19, 11), m(2770, .15, 5), rise = .8),
        // Vinyl Club: record needle lever, old bronze hinge with a little surface grain.
        "patina" to a(67, 13700, n(500, 4600, .69, 8, 166),
            m(388, .44, 12), m(1345, .20, 7), settle = c(17, .30)),
        // Synthwave: retro illuminated control discharge, one analog impulse sweep.
        "dash" to a(74, 13000, n(240, 4200, .34, 13),
            m(610, .55, 17), m(1491, .17, 10), bend = .33, rise = 1.0),
        // Cassette: classic cassette deck key engaging a mechanical latch.
        "bakelite" to a(61, 15000, n(340, 6600, .72, 6),
            m(465, .37, 9), m(1075, .17, 5), settle = c(23, .42), rise = .7),
        // Arcade: pixel-like pulse made as an impact with staggered short overtones,
        // not a game melody.
        "pixel" to a(49, 13900, n(1800, 7800, .23, 6, 252),
            m(1130, .50, 8), m(3390, .21, 5), m(5650, .10, 3), bend = .18, rise = .7),
        // Neon Rain: a single lit sign flicks through bright rain spray.
        "tunnel" to a(84, 12100, n(1600, 9200, .68, 22, 145),
            m(1435, .23, 13), m(3280, .12, 9), bend = -.24, rise = 1.2),
        // Cyber Lime: nanofibre electrical crackle, sharply interrupted and dry.
        "fiber" to a(45, 12500, n(2300, 10500, .90, 7, 340),
            m(1202, .24, 4), m(4606, .10, 3), rise = .6),
        // Ultraviolet: viscous fluorescent charge bends sharply into the click.
        "uv" to a(77, 13400, n(430, 6700, .45, 15, 95),
            m(933, .53, 20), m(2587, .19, 9), bend = -.63, rise = 2.0),
        // Night Tokyo: mechanical sign relay, the coil stops with a quiet after-tick.
        "sign" to a(68, 12200, n(690, 8100, .63, 12, 104),
            m(755, .35, 11), m(2250, .22, 8), settle = c(26, .21)),
        // Film Noir: vintage camera shutter, blunt and distinctly mechanical.
        "noir" to a(56, 14800, n(930, 9200, .82, 4),
            m(538, .32, 7), m(1893, .18, 4), settle = c(19, .38), rise = .7),
        // Golden Hour: mellow amber-finished metal, soft sunlit resonances.
        "amber" to a(90, 12800, n(510, 4900, .35, 8),
            m(635, .50, 24), m(1475, .17, 17), m(3330, .08, 8), rise = 3.8),
        // Dreamscape: pearl-like cushioned pressure-release with a diffuse glimmer.
        "pearl" to a(96, 10300, n(180, 3500, .49, 28, 36),
            m(702, .36, 22), m(2125, .24, 17), bend = -.10, rise = 6.2),
        // Panorama: airy high-altitude wind against a thin mechanical location pin.
        "horizon" to a(80, 10700, n(260, 4400, .81, 25, 27),
            m(482, .14, 6), m(1230, .18, 9), rise = 5.0),
        // Liquid Glass: resilient transparent lens with a fluid resonant squeeze.
        "crystal" to a(93, 13800, n(760, 8200, .30, 12),
            m(1430, .48, 22), m(2850, .24, 18), m(4670, .12, 10), bend = .37, rise = 2.8),
        // Holo Prism: multiple inharmonic refractive glints rather than a liquid pop.
        "prism" to a(80, 12100, n(2900, 10800, .32, 8, 118),
            m(1943, .21, 15), m(3302, .34, 18), m(5420, .18, 13), m(8780, .07, 6), rise = 1.9),
        // Candy Pop: sticky elastic release, spring-like soft rounded sound.
        "toffee" to a(73, 14000, n(150, 3200, .31, 10),
            m(704, .65, 17), m(1511, .18, 10), bend = .91, rise = 1.7),
        // Color Field: a dry poster-print block, concise and warm, unlike Candy Pop.
        "pigment" to a(44, 13000, n(410, 3500, .53, 8),
            m(375, .49, 8), m(1507, .20, 5), rise = .9),
        // Old Library: leather book cover closes on wood, soft fibrous pressure.
        "leather" to a(74, 11900, n(90, 2450, .77, 19, 48),
            m(216, .38, 12), m(555, .24, 7), settle = c(24, .12), rise = 2.6),
        // Sepia Film: brittle archived cellulose fold with dry spooling chatter.
        "album" to a(65, 11000, n(650, 6500, .87, 15, 191),
            m(804, .14, 7), m(2570, .11, 4), settle = c(20, .09), rise = 1.7),
        // Ceramic: hollow hard glazed porcelain tap with unequal cavity partials.
        "glaze" to a(88, 14000, n(1800, 9000, .23, 6),
            m(1335, .43, 23), m(2676, .34, 16), m(4377, .16, 9), rise = 1.1),
        // Textile: cashmere thread rub and soft cloth snap; no harsh treble.
        "cashmere" to a(79, 9900, n(180, 2600, .92, 24, 73),
            m(443, .25, 8), m(870, .11, 6), rise = 4.5),
        // Chrome Dream: dense liquid chrome, deep reflection plus bright sliding edge.
        "mercury" to a(90, 15600, n(850, 9900, .53, 10),
            m(495, .39, 24), m(2230, .26, 19), m(6021, .15, 9), bend = .28, rise = 1.6),
        // Fire Spirit: an ember crackle, a dry little snap and a low warm puff.
        "obsidian" to a(84, 13900, n(480, 7300, .93, 20, 156),
            m(201, .38, 15), m(604, .11, 7), settle = c(29, .26), rise = .8),
        // Noise Static: fractured radio noise, intentionally tiny and irregular.
        "glitch" to a(57, 11300, n(950, 10600, .91, 13, 317),
            m(2750, .19, 6), m(6740, .08, 3), settle = c(17, .16), rise = .6)
    )

    fun hasFinish(finish: String): Boolean = finish in catalog

    /** PCM16 mono; all profiles are deterministic, short and smoothly tapered. */
    fun pcm(finish: String, strong: Boolean): ShortArray? {
        val p = catalog[finish] ?: return null
        val scale = if (strong) 1.0 else .86
        val count = (p.millis * scale * SAMPLE_RATE / 1000).roundToInt().coerceIn(2, 2400)
        val data = DoubleArray(count)
        val random = java.util.Random(319L) // one seed: differences come from the material itself
        val noise = p.noise
        fun alpha(hz: Int) = 1.0 - exp(-2 * PI * hz / SAMPLE_RATE)
        val highAlpha = alpha(noise.high)
        val lowAlpha = alpha(noise.low)
        val pitch = if (strong) .9 else 1.0
        val tau = .008
        var high = 0.0
        var low = 0.0
        var maxPeak = 0.0

        for (i in data.indices) {
            val t = i.toDouble() / SAMPLE_RATE
            val elapsed = t * 1000.0 / scale
            val white = random.nextDouble() * 2 - 1
            high += highAlpha * (white - high)
            low += lowAlpha * (white - low)
            val band = high - low
            val texture = if (noise.textureHz == 0.0) 1.0 else {
                // Grain variation with softened edges, not a series of separate notes.
                val grain = sin(PI * noise.textureHz * elapsed / 1000.0)
                .44 + .56 * grain * grain
            }

            val bentTime = t + p.pitchBend * tau * (1.0 - exp(-t / tau))
            var v = noise.level * band * texture * exp(-elapsed / noise.decayMs)
            for (mode in p.modes) {
                val x = 2 * PI * mode.hz * pitch * bentTime
                v += mode.level * sin(x) * exp(-elapsed / mode.decayMs)
            }
            p.settle?.let {
                val dt = elapsed - it.atMs
                if (dt >= 0.0) {
                    // A second contact is just a broadband mechanism settling, never a second note.
                    val contact = min(1.0, dt * 2.0) * exp(-dt / 3.0)
                    v += it.level * contact * (band + .22 * sin(2 * PI * 241 * dt / 1000.0))
                }
            }

            val qi = min(1.0, min(elapsed / p.riseMs, (count - 1 - i) / 96.0)).coerceAtLeast(0.0)
            val ramp = qi * qi * (3 - 2 * qi) // smooth switching at both endpoints
            data[i] = v * ramp
            maxPeak = max(maxPeak, abs(data[i]))
        }

        // Calibrate each material's own impact level; strong transport clicks remain
        // clearer but never louder than the hard maximum of the original engine.
        val ceiling = p.peak * if (strong) 1.14 else 1.0
        val gain = min(21000.0, ceiling) / max(maxPeak, .001)
        return ShortArray(count) { i -> (data[i] * gain).roundToInt().coerceIn(-21000, 21000).toShort() }
    }
}
