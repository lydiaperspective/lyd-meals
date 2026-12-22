package com.lydiaperspective.meals

import org.junit.Assert.*
import org.junit.Test

class ModelsTest {
    @Test fun quantitiesAndScaling() {
        assertEquals(1.5, quantity("1 1/2")!!, 0.0001)
        assertEquals(0.25, quantity("1/4")!!, 0.0001)
        assertNull(quantity("NaN"))
        assertNull(quantity("1/0"))
        assertNull(quantity("-1"))
        assertEquals("3 cup", amountText(1.5, "cup", 2.0))
    }
    @Test fun stockAndSwaps() {
        val stock = listOf(Stock(name = "Tomatoes", amount = 500.0, unit = "g"),
            Stock(name = "Yogurt", amount = 2.0, unit = "cup"))
        val tomatoes = Ingredient(name = "Tomato", amount = 0.4, unit = "kg")
        assertEquals(Availability.AVAILABLE, availability(tomatoes, stock))
        assertEquals(Availability.LOW, availability(tomatoes, stock, 2.0))
        val cream = Ingredient(name = "Cream", amount = 1.0, unit = "cup", substitutes = listOf(Substitute("Yogurt", 1.25, "cup")))
        assertEquals(Availability.SUBSTITUTE, availability(cream, stock))
        assertEquals(Availability.MISSING, availability(cream, stock, 2.0))
        val recipe = Recipe(title = "Test", ingredients = listOf(cream), steps = listOf("Mix."))
        val swapped = recipe.swap(0, cream.substitutes.first())
        assertEquals("Yogurt", swapped.ingredients.first().name)
        assertEquals("2.5 cup", amountText(swapped.ingredients.first().amount, "cup", 2.0))
        assertEquals("Cream", swapped.ingredients.first().substitutes.first().name)
    }
    @Test fun unknownAmountAndMismatch() {
        val i = Ingredient(name = "Milk", amount = 1.0, unit = "cup")
        assertEquals(Availability.CHECK, availability(i, listOf(Stock(name = "Milk"))))
        assertEquals(Availability.CHECK, availability(i, listOf(Stock(name = "Milk", amount = 50.0, unit = "g"))))
        val stock = listOf(Stock(name = "Milk"))
        val recipe = Recipe(title = "Milk", ingredients = listOf(i), steps = listOf("Pour."))
        assertEquals(1, matchCount(recipe, stock))
        assertTrue(matchScore(recipe, stock) > matchScore(recipe, emptyList()))
        val withSwap = Ingredient(name = "Cream", amount = 1.0, unit = "cup", substitutes = listOf(Substitute("Milk", 1.0, "cup")))
        assertEquals(Availability.SUBSTITUTE_CHECK, availability(withSwap, stock))
    }
    @Test fun aiRecipeParsingAndRoundTrip() {
        val reply = parseReply("""{"message":"Try this.","recipes":[{"title":"Toast","servings":2,"ingredients":[{"name":"Bread","amount":2,"unit":"slices","substitutes":[{"name":"Bun","amount":1,"unit":"each","note":"Toast both halves"}]}],"steps":["Toast bread."]}],"substitutes":[]}""")
        assertEquals("Try this.", reply.message)
        val recipe = reply.recipes.single()
        assertEquals("Toast", recipe.title)
        assertEquals(1.0, recipe.ingredients.single().substitutes.single().amount!!, 0.0)
        assertEquals(recipe, recipeFromJson(recipeJson(recipe)))
        assertTrue(parseReply("not JSON").recipes.isEmpty())
        assertTrue(parseReply("""{"message":"oops","recipes":[{"title":"invalid","servings":0}]}""").recipes.isEmpty())
    }
    @Test fun inventoryPromptIncludesAllLocations() {
        val prompt = systemPrompt(Location.entries.map { Stock(name = "Test ${it.label}", location = it) })
        assertTrue(prompt.contains("Test Fridge"))
        assertTrue(prompt.contains("Test Freezer"))
        assertTrue(prompt.contains("Test Pantry"))
    }
}
