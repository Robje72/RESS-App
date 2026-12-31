package com.victronapp.victron

/**
 * Accu met JK BMS uit de Victron-gegevens (N/<portal>/battery/<instance>/…), dezelfde keuze en velden als de pagina JK-BMS
 * van het RESS-dashboard (Node-RED tabblad 8.0). Alleen lezen. Velden die de driver niet doorgeeft zijn null.
 */
class JkBms private constructor(val instance: String, private val w: Map<String, Any?>) {
    data class Cell(val nr: Int, val volt: Double, val balancing: Boolean)
    data class Alarm(val label: String, /** 0 = OK, 1 = waarschuwing, 2 = alarm */ val level: Int)

    fun num(key: String): Double? = when (val v = w[key]) {
        is Number -> v.toDouble()
        is String -> v.trim().toDoubleOrNull()
        else -> null
    }

    fun text(key: String): String? = w[key]?.toString()?.trim()?.ifEmpty { null }
    private fun on(key: String): Boolean? = num(key)?.let { it == 1.0 }

    val name = text("CustomName") ?: text("ProductName") ?: "JK BMS"

    val cells: List<Cell> = buildList {
        for (i in 1..32) add(Cell(i, num("Voltages/Cell$i") ?: break, num("Balances/Cell$i") == 1.0))
    }
    val minCell: Cell? = cells.minByOrNull { it.volt }
    val maxCell: Cell? = cells.maxByOrNull { it.volt }
    val minVolt = minCell?.volt ?: num("System/MinCellVoltage")
    val maxVolt = maxCell?.volt ?: num("System/MaxCellVoltage")
    val minCellName = minCell?.let { "cel ${it.nr}" } ?: cellName(text("System/MinVoltageCellId"))
    val maxCellName = maxCell?.let { "cel ${it.nr}" } ?: cellName(text("System/MaxVoltageCellId"))
    val diff = num("Voltages/Diff") ?: if (minVolt != null && maxVolt != null) maxVolt - minVolt else null
    val cellCount = cells.size.takeIf { it > 0 } ?: num("System/NrOfCellsPerBattery")?.toInt()

    val soc = num("Soc")
    val volt = num("Dc/0/Voltage")
    val current = num("Dc/0/Current")
    val power = num("Dc/0/Power") ?: if (volt != null && current != null) volt * current else null
    val installed = num("InstalledCapacity")
    val remaining = num("Capacity") ?: num("ConsumedAmphours")?.let { c -> installed?.minus(c) }
    val timeToGo = num("TimeToGo")
    val status = when {
        current == null -> null
        current > 0.5 -> "Laden"
        current < -0.5 -> "Ontladen"
        else -> "Rust"
    }

    val chargeAllowed = on("Io/AllowToCharge")
    val dischargeAllowed = on("Io/AllowToDischarge")
    val balanceAllowed = on("Io/AllowToBalance")
    val balancing = on("Balancing") ?: if (cells.any { it.balancing }) true else null
    val heating = on("Heating")

    /** Laadmodus van de driver (bijv. "Bulk", "Float Transition"); alleen het eerste woord. */
    val chargeMode = text("Info/ChargeMode")?.substringBefore(' ')
    val cvl = num("Info/MaxChargeVoltage")
    val ccl = num("Info/MaxChargeCurrent")
    val dcl = num("Info/MaxDischargeCurrent")

    /** De laadspanning geldt nu als "accu vol bij": in bulk of absorptie. In float zakt hij en telt hij niet. */
    val cvlIsFull = cvl != null && cvl > 0 && (chargeMode == null || Regex("bulk|absor", RegexOption.IGNORE_CASE).containsMatchIn(text("Info/ChargeMode").orEmpty()))

    val alarms: List<Alarm> = ALARMS.mapNotNull { (key, label) -> num("Alarms/$key")?.let { Alarm(label, it.toInt().coerceIn(0, 2)) } }

    companion object {
        private const val PREFIX = "battery/"

        /** Kiest de accu met "JK" in de naam, anders die met losse celspanningen, anders de laagste instance. null = geen accu. */
        fun from(values: Map<String, Any?>): JkBms? {
            val all = HashMap<String, HashMap<String, Any?>>()
            values.forEach { (k, v) ->
                if (!k.startsWith(PREFIX)) return@forEach
                val slash = k.indexOf('/', PREFIX.length)
                if (slash > 0) all.getOrPut(k.substring(PREFIX.length, slash)) { HashMap() }[k.substring(slash + 1)] = v
            }
            val list = all.toList().sortedBy { it.first.toIntOrNull() ?: Int.MAX_VALUE }
            fun title(m: Map<String, Any?>) = (m["CustomName"]?.toString().orEmpty().ifBlank { m["ProductName"]?.toString().orEmpty() })
            val pick = list.firstOrNull { title(it.second).contains("jk", ignoreCase = true) }
                ?: list.firstOrNull { it.second["Voltages/Cell1"] != null }
                ?: list.firstOrNull() ?: return null
            return JkBms(pick.first, pick.second)
        }

        /** Cel-id van de driver: "C5", of bij meerdere pakketten (CAN-bus) "00::09" = pakket 1, cel 9. */
        fun cellName(id: String?): String? {
            if (id.isNullOrBlank()) return null
            Regex("^(\\d+)::(\\d+)$").find(id)?.let { m -> return "pakket ${m.groupValues[1].toInt() + 1}, cel ${m.groupValues[2].toInt()}" }
            return "cel " + id.removePrefix("C").removePrefix("c")
        }

        private val ALARMS = listOf(
            "LowVoltage" to "Lage spanning", "HighVoltage" to "Hoge spanning", "LowCellVoltage" to "Lage celspanning",
            "HighCellVoltage" to "Hoge celspanning", "LowSoc" to "Lage SoC", "CellImbalance" to "Celonbalans",
            "HighChargeCurrent" to "Hoge laadstroom", "HighDischargeCurrent" to "Hoge ontlaadstroom", "HighCurrent" to "Hoge stroom",
            "HighChargeTemperature" to "Hoge laadtemp.", "LowChargeTemperature" to "Lage laadtemp.",
            "HighTemperature" to "Hoge temperatuur", "LowTemperature" to "Lage temperatuur",
            "HighInternalTemperature" to "Hoge interne temp.", "FuseBlown" to "Zekering", "BmsCable" to "BMS-kabel",
            "InternalFailure" to "Interne fout",
        )
    }
}
