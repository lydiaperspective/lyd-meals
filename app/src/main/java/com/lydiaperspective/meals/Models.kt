package com.lydiaperspective.meals

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import java.util.UUID

internal fun newId() = UUID.randomUUID().toString()
enum class Location(val label: String) { FRIDGE("Fridge"), FREEZER("Freezer"), PANTRY("Pantry") }
data class Stock(val id: String = newId(), val name: String = "", val amount: Double? = null, val unit: String = "", val location: Location = Location.PANTRY)
data class Substitute(val name: String = "", val amount: Double? = null, val unit: String = "", val note: String = "")
data class Ingredient(val id: String = newId(), val name: String = "", val amount: Double? = null, val unit: String = "", val substitutes: List<Substitute> = emptyList())
data class Recipe(val id: String = newId(), val title: String = "", val servings: Int = 2, val minutes: Int = 0, val ingredients: List<Ingredient> = emptyList(), val steps: List<String> = emptyList(), val notes: String = "") {
    fun swap(index: Int, sub: Substitute): Recipe {
        val original = ingredients[index]
        val alternatives = (listOf(Substitute(original.name, original.amount, original.unit, "Original ingredient")) +
            original.substitutes.filterNot { it == sub }).distinctBy { normalized(it.name) to it.unit }
        val replacement = original.copy(name = sub.name, amount = sub.amount, unit = sub.unit, substitutes = alternatives)
        val warning = "Swapped ${original.name} for ${sub.name}. Review instructions for preparation changes." + if (sub.note.isNotBlank()) " ${sub.note}" else ""
        return copy(ingredients = ingredients.toMutableList().apply { set(index, replacement) }, notes = listOf(notes, warning).filter { it.isNotBlank() }.joinToString("\n"))
    }
}
fun quantity(text: String): Double? {
    val value = text.trim()
    if (value.isEmpty()) return null
    fun fraction(raw: String): Double? {
        val parts = raw.split("/")
        if (parts.size != 2) return raw.toDoubleOrNull()
        val numerator = parts[0].toDoubleOrNull() ?: return null
        val denominator = parts[1].toDoubleOrNull() ?: return null
        if (denominator <= 0) return null
        return numerator / denominator
    }
    val pieces = value.split(Regex("\\s+"))
    val number = when (pieces.size) {
        1 -> fraction(pieces[0])
        2 -> (pieces[0].toDoubleOrNull() ?: return null) + (fraction(pieces[1]) ?: return null)
        else -> null
    }
    return number?.takeIf { it.isFinite() && it > 0 }
}
fun amountText(amount: Double?, unit: String, factor: Double = 1.0): String {
    val number = amount?.let { value ->
        val scaled = value * factor
        if (!scaled.isFinite()) "?" else BigDecimal.valueOf(scaled).setScale(3, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    }.orEmpty()
    return listOf(number, unit.trim()).filter { it.isNotBlank() }.joinToString(" ").ifEmpty { "As needed" }
}
private fun normalized(name: String): String = name.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
private fun namesMatch(a: String, b: String): Boolean {
    val left = normalized(a); val right = normalized(b)
    return left == right || left + "s" == right || right + "s" == left || left + "es" == right || right + "es" == left
}
private data class UnitValue(val family: String, val multiplier: Double)
private fun unitValue(unit: String): UnitValue {
    val raw = normalized(unit).removeSuffix(".")
    return when(raw) {
        "g", "gram", "grams" -> UnitValue("mass", 1.0)
        "kg", "kilogram", "kilograms" -> UnitValue("mass", 1000.0)
        "mg" -> UnitValue("mass", 0.001)
        "lb", "lbs", "pound", "pounds" -> UnitValue("mass", 453.59237)
        "oz", "ounce", "ounces" -> UnitValue("mass", 28.349523125)
        "ml", "milliliter", "milliliters", "millilitre", "millilitres" -> UnitValue("volume", 1.0)
        "l", "liter", "liters", "litre", "litres" -> UnitValue("volume", 1000.0)
        "tsp", "teaspoon", "teaspoons" -> UnitValue("volume", 4.92892159375)
        "tbsp", "tablespoon", "tablespoons" -> UnitValue("volume", 14.78676478125)
        "cup", "cups" -> UnitValue("volume", 236.5882365)
        "", "each", "piece", "pieces", "count" -> UnitValue("count", 1.0)
        else -> UnitValue(raw, 1.0)
    }
}
enum class Availability(val label: String) {
    AVAILABLE("In stock"), CHECK("Check amount"), LOW("Not enough"), SUBSTITUTE("Swap available"), SUBSTITUTE_CHECK("Swap · check amount"), MISSING("Missing")
}
private fun directAvailability(name: String, amount: Double?, unit: String, stock: List<Stock>, factor: Double): Availability {
    val matching = stock.filter { namesMatch(it.name, name) }
    if (matching.isEmpty()) return Availability.MISSING
    if (amount == null) return Availability.AVAILABLE
    val need = unitValue(unit)
    val compatible = matching.filter { unitValue(it.unit).family == need.family && it.amount != null }
    val total = compatible.sumOf { it.amount!! * unitValue(it.unit).multiplier }
    return when {
        total + 1e-9 >= amount * factor * need.multiplier -> Availability.AVAILABLE
        compatible.size != matching.size -> Availability.CHECK
        else -> Availability.LOW
    }
}
fun availability(ingredient: Ingredient, stock: List<Stock>, factor: Double = 1.0, alternatives: Boolean = true): Availability {
    val direct = directAvailability(ingredient.name, ingredient.amount, ingredient.unit, stock, factor)
    if (alternatives && direct != Availability.AVAILABLE) {
        val candidates = ingredient.substitutes.map { directAvailability(it.name, it.amount, it.unit, stock, factor) }
        if (Availability.AVAILABLE in candidates) return Availability.SUBSTITUTE
        if (direct != Availability.CHECK && Availability.CHECK in candidates) return Availability.SUBSTITUTE_CHECK
    }
    return direct
}
fun matchCount(recipe: Recipe, stock: List<Stock>, factor: Double = 1.0): Int =
    recipe.ingredients.count { availability(it, stock, factor) in listOf(Availability.AVAILABLE, Availability.SUBSTITUTE, Availability.CHECK, Availability.SUBSTITUTE_CHECK) }
fun matchScore(recipe: Recipe, stock: List<Stock>): Double =
    if (recipe.ingredients.isEmpty()) 0.0 else recipe.ingredients.map {
        when (availability(it, stock)) {
            Availability.AVAILABLE -> 1.0
            Availability.SUBSTITUTE -> 0.95
            Availability.CHECK -> 0.85
            Availability.SUBSTITUTE_CHECK -> 0.8
            Availability.LOW -> 0.25
            Availability.MISSING -> 0.0
        }
    }.average()

internal fun JSONObject.numberOrNull(key: String): Double? =
    if (isNull(key)) null else optDouble(key).takeIf { it.isFinite() && it > 0 }
internal fun JSONObject.string(key: String): String = if (isNull(key)) "" else optString(key).trim()
internal fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
internal fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).mapNotNull { i -> (opt(i) as? String)?.trim()?.takeIf { it.isNotBlank() } }
internal fun substituteJson(s: Substitute): JSONObject = JSONObject().put("name", s.name).put("amount", s.amount ?: JSONObject.NULL).put("unit", s.unit).put("note", s.note)
internal fun substituteFromJson(j: JSONObject): Substitute? = j.string("name").takeIf { it.isNotBlank() }?.let { Substitute(it, j.numberOrNull("amount"), j.string("unit"), j.string("note")) }
internal fun ingredientJson(i: Ingredient): JSONObject = JSONObject().put("id", i.id).put("name", i.name).put("amount", i.amount ?: JSONObject.NULL).put("unit", i.unit).put("substitutes", JSONArray(i.substitutes.map(::substituteJson)))
internal fun ingredientFromJson(j: JSONObject): Ingredient? = j.string("name").takeIf { it.isNotBlank() }?.let {
    Ingredient(j.string("id").ifBlank { newId() }, it, j.numberOrNull("amount"), j.string("unit"), j.optJSONArray("substitutes").objects().mapNotNull(::substituteFromJson))
}
internal fun recipeJson(r: Recipe): JSONObject = JSONObject().put("id", r.id).put("title", r.title).put("servings", r.servings).put("minutes", r.minutes).put("ingredients", JSONArray(r.ingredients.map(::ingredientJson))).put("steps", JSONArray(r.steps)).put("notes", r.notes)
internal fun recipeFromJson(j: JSONObject): Recipe? {
    val title = j.string("title")
    val servings = j.optInt("servings", 0)
    val minutes = j.optInt("minutes", 0)
    val ingredients = j.optJSONArray("ingredients").objects().mapNotNull(::ingredientFromJson)
    val steps = j.optJSONArray("steps").strings()
    if (title.isBlank() || servings !in 1..100 || ingredients.isEmpty() || steps.isEmpty()) return null
    return Recipe(j.string("id").ifBlank { newId() }, title, servings, minutes.coerceIn(0, 10080), ingredients, steps, j.string("notes"))
}
internal fun stockJson(s: Stock): JSONObject = JSONObject().put("id", s.id).put("name", s.name).put("amount", s.amount ?: JSONObject.NULL).put("unit", s.unit).put("location", s.location.name)
internal fun stockFromJson(j: JSONObject): Stock? = j.string("name").takeIf { it.isNotBlank() }?.let {
    Stock(j.string("id").ifBlank { newId() }, it, j.numberOrNull("amount"), j.string("unit"), runCatching { Location.valueOf(j.string("location")) }.getOrDefault(Location.PANTRY))
}
