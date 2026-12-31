package com.victronapp.ui

/** Wat er van het laadblok versleept wordt: het hele blok, alleen de start of alleen de stop. */
enum class Grab { MOVE, START, STOP }

/** Rekenwerk voor het verschuiven van het laadblok in de prijsgrafiek, in kwartieren. Tijden in ms. */
object BlockDrag {
    const val Q = 15 * 60_000L
    /** De grafiek toont 8 uur; een langer blok wordt helemaal getoond. */
    const val SLOTS = 32

    fun floorQ(t: Long) = Math.floorDiv(t, Q) * Q
    fun ceilQ(t: Long) = -Math.floorDiv(-t, Q) * Q

    fun slots(from: Long, to: Long): Int = maxOf(SLOTS, ((ceilQ(to) - floorQ(from)) / Q).toInt())

    /** Begin van de grafiek met het blok in het midden, maar niet verder terug dan nu (of de start, als die eerder is). */
    fun centered(from: Long, to: Long, now: Long): Long {
        val s = floorQ(from); val e = ceilQ(to)
        val spare = (slots(from, to) - (e - s) / Q) / 2
        return maxOf(s - spare * Q, minOf(floorQ(now), s))
    }

    /** Grafiek zo min mogelijk opschuiven, zodat het hele blok zichtbaar is. */
    fun fit(win: Long, from: Long, to: Long): Long {
        val s = floorQ(from); val e = ceilQ(to)
        return win.coerceIn(e - slots(from, to) * Q, s)
    }

    /**
     * Nieuwe start en stop na [steps] kwartieren slepen vanaf [from]–[to]. Niet vóór het huidige kwartier, niet na [last],
     * minimaal één kwartier lang en de stop altijd na nu.
     */
    fun drag(grab: Grab, from: Long, to: Long, steps: Int, now: Long, last: Long): Pair<Long, Long> {
        val s = floorQ(from); val e = ceilQ(to); val first = minOf(floorQ(now), s); val end = maxOf(last, e)
        return when (grab) {
            Grab.MOVE -> {
                val d = (steps * Q).coerceIn(first - s, end - e)
                if (d == 0L) from to to else (s + d) to (e + d)
            }
            Grab.START -> {
                val n = (s + steps * Q).coerceIn(first, maxOf(first, e - Q))
                (if (n == s) from else n) to to
            }
            Grab.STOP -> {
                val min = maxOf(s, floorQ(now)) + Q
                val n = (e + steps * Q).coerceIn(min, maxOf(min, end))
                from to (if (n == e) to else n)
            }
        }
    }

    /**
     * Waar pakt de vinger het blok ([x], [left] en [right] in px)? Buitenste balkje (met [reach] px ernaast) = start of stop,
     * ertussen = hele blok, ernaast = null. Bij een kort blok blijft er altijd een middenstuk over.
     */
    fun grabAt(x: Float, left: Float, right: Float, slot: Float, reach: Float, stopOnly: Boolean): Grab? {
        if (x < left - reach || x > right + reach) return null
        if (stopOnly) return Grab.STOP
        val inner = minOf(maxOf(slot, reach * 0.75f), (right - left) / 3f)
        return when {
            x < left + inner -> Grab.START
            x > right - inner -> Grab.STOP
            else -> Grab.MOVE
        }
    }
}
