package `in`.goldenskaraoke.sankalp.brain

/** Values are multipliers into one shared base unit per dimension. */
internal object UnitConversions {
    private data class UnitSpec(val label: String, val dimension: String, val scale: Double)
    private val units = buildMap<String, UnitSpec> {
        fun add(dimension: String, scale: Double, label: String, vararg aliases: String) {
            val spec = UnitSpec(label, dimension, scale)
            put(label.lowercase(), spec)
            for (alias in aliases) put(alias, spec)
        }
        add("length", 1000.0, "km", "kms", "kilometer", "kilometers", "kilometre", "kilometres")
        add("length", 1609.344, "mi", "mile", "miles")
        add("length", 1.0, "m", "meter", "meters", "metre", "metres")
        add("length", 0.01, "cm", "centimeter", "centimeters", "centimetre", "centimetres")
        add("length", 0.0254, "in", "inch", "inches")
        add("length", 0.3048, "ft", "feet", "foot")
        add("mass", 1.0, "kg", "kgs", "kilogram", "kilograms")
        add("mass", 0.45359237, "lb", "lbs", "pound", "pounds")
        add("mass", 0.001, "g", "gram", "grams")
        add("mass", 0.028349523125, "oz", "ounce", "ounces")
        add("volume", 1.0, "L", "liter", "liters", "litre", "litres")
        add("volume", 3.785411784, "US gal", "gal", "gallon", "gallons")
        add("volume", 0.0295735295625, "US fl oz", "fl oz", "fluid ounces", "fluid ounce")
        add("temperature", 1.0, "°C", "c", "celsius")
        add("temperature", 1.0, "°F", "f", "fahrenheit")
        add("area", 0.09290304, "sq ft", "sqft", "square feet", "square foot", "ft²", "ft2")
        add("area", 1.0, "sq m", "sqm", "m²", "m2", "sq meter", "sq meters", "sq metre", "sq metres",
            "square meter", "square meters", "square metre", "square metres")
        add("area", 4046.8564224, "acres", "acre")
        add("area", 10000.0, "ha", "hectare", "hectares")
        add("speed", 1.0, "km/h", "kph", "kmph", "km per hour", "kilometers per hour", "kilometres per hour")
        add("speed", 1.609344, "mph", "miles per hour")
        add("bytes", 1_000_000.0, "MB", "megabyte", "megabytes")
        add("bytes", 1_000_000_000.0, "GB", "gigabyte", "gigabytes")
        add("bytes", 1_048_576.0, "MiB")
        add("bytes", 1_073_741_824.0, "GiB")

        // Preserve the app's original illustrative examples. Never describe them as live quotations.
        add("example", 84.5, "USD", "dollar", "dollars")
        add("example", 91.8, "EUR", "euro", "euros")
        add("example", 107.2, "GBP")
        add("rupee", 1.0, "INR", "rupee", "rupees")
        // Central Bank of the UAE, 25 Dec 2026. AED per unit divided by AED per INR.
        add("reference", 1.0 / 0.039534, "AED", "dirham", "dirhams")
        add("reference", 2.82674 / 0.039534, "SGD", "singapore dollar", "singapore dollars")
        add("reference", 0.022687 / 0.039534, "JPY", "yen")
        add("reference", 2.395786 / 0.039534, "AUD", "australian dollar", "australian dollars")
        add("reference", 2.560661 / 0.039534, "CAD", "canadian dollar", "canadian dollars")
    }
    private val conversion = Regex("""(?:convert )?(-?[0-9]{1,14}(?:\.[0-9]{1,9})?) *([a-z0-9²°/ ]{1,24}) (?:to|in|into) ([a-z0-9²°/ ]{1,24})""")

    fun evaluate(q: String): String? {
        val (raw, source, target) = conversion.matchEntire(q)?.destructured ?: return null
        val amount = raw.toDouble()
        var from = units[source] ?: return null
        var to = units[target] ?: return null
        if (from.label == "oz" && to.dimension == "volume") from = units.getValue("fl oz")
        if (to.label == "oz" && from.dimension == "volume") to = units.getValue("fl oz")
        val note = when {
            from == to -> return null
            from.dimension == "rupee" || to.dimension == "rupee" -> when {
                from.dimension == "reference" || to.dimension == "reference" -> " (estimate · 25 Dec 2026)"
                from.dimension == "example" || to.dimension == "example" -> " (example rate, offline)"
                else -> return null
            }
            from.dimension != to.dimension || from.dimension == "example" || from.dimension == "reference" -> return null
            else -> ""
        }
        val result = when (from.label) {
            "°C" -> amount * 9 / 5 + 32
            "°F" -> (amount - 32) * 5 / 9
            else -> amount * from.scale / to.scale
        }
        return "${fmt(amount)} ${from.label} = ${fmt(result)} ${to.label}$note"
    }
}
