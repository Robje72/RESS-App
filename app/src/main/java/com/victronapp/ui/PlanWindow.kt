package com.victronapp.ui

import java.time.Instant
import java.time.ZoneId

/**
 * Tijdvenster van de grafieken in de laadplanning en bij Statistieken van vandaag: de hele dag (24 uur, 00:00 tot 00:00) of 12 uur rond nu.
 * Het 12-uursvenster ligt vast vanaf het omzetten: 6 uur voor tot 6 uur na dat kwartier, dus "Nu" loopt daarna naar rechts.
 */
object PlanWindow {
    const val QUARTER = 900_000L
    const val HOUR = 3_600_000L
    const val HALF_DAY = 12 * 3_600_000L
    const val SLOTS_12 = 48
    const val SLOTS_24 = 96

    /** Begin van het 12-uursvenster. Vóór 06:00 begint het om 00:00: gisteren zit niet in de planning. */
    fun start12(now: Long, dayStart: Long): Long = maxOf(dayStart, now - now % QUARTER - HALF_DAY / 2)

    /** Hetzelfde venster op hele uren, voor de grafieken per uur: het dichtstbijzijnde hele uur staat in het midden. */
    fun start12Hours(now: Long, dayStart: Long): Long {
        val middle = now + HOUR / 2
        return maxOf(dayStart, middle - Math.floorMod(middle - dayStart, HOUR) - HALF_DAY / 2)
    }

    /** Geldt het venster nog? Niet meer als "Nu" rechts aankomt of als er een nieuwe dag begonnen is. */
    fun valid(start: Long, now: Long, dayStart: Long): Boolean = start >= dayStart && now < start + HALF_DAY

    /** Uren onder de grafiek: plaats (kwartier in het venster) en tekst, bij elk veelvoud van [stepHours]. */
    fun labels(start: Long, slots: Int, stepHours: Int, zone: ZoneId): Map<Int, String> = (0 until slots).mapNotNull { i ->
        val t = Instant.ofEpochMilli(start + i * QUARTER).atZone(zone)
        if (t.minute == 0 && t.hour % stepHours == 0) i to "%02d".format(t.hour) else null
    }.toMap()
}
