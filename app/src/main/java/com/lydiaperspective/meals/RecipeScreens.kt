package com.lydiaperspective.meals

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun RecipesScreen(vm: KitchenViewModel, modifier: Modifier, onNew: () -> Unit, onOpen: (Recipe) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var byMatch by rememberSaveable { mutableStateOf(true) }
    val shown = vm.recipes.filter { it.title.contains(query.trim(), true) || it.ingredients.any { i -> i.name.contains(query.trim(), true) } }
        .let { recipes ->
            if (byMatch) recipes.sortedWith(compareByDescending<Recipe> { matchScore(it, vm.stock) }
                .thenBy { it.title.lowercase() }) else recipes.sortedBy { it.title.lowercase() }
        }
    LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Headline("Recipe book", "${vm.recipes.size} saved recipes")
                }
                Button(onClick = onNew) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("New recipe") }
            }
        }
        item {
            OutlinedTextField(query, { query = it }, label = { Text("Search recipes") },
                leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(byMatch, { byMatch = true }, { Text("Best match") })
                FilterChip(!byMatch, { byMatch = false }, { Text("Name") })
            }
        }
        if (shown.isEmpty()) item { EmptyState(
            if (vm.recipes.isEmpty()) "Start your recipe book" else "No matching recipes",
            if (vm.recipes.isEmpty()) "Write your own recipes or import a draft from the meal assistant." else "Try a different search.",
            if (vm.recipes.isEmpty()) "Create recipe" else null, onNew
        ) }
        items(shown, key = { it.id }) { recipe -> RecipeCard(recipe, vm.stock, onClick = { onOpen(recipe) }) }
    }
}

@Composable
internal fun RecipeCard(recipe: Recipe, stock: List<Stock>, draft: Boolean = false, onClick: () -> Unit) {
    val count = matchCount(recipe, stock)
    val total = recipe.ingredients.size
    ElevatedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(recipe.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text("${recipe.servings} servings" + if (recipe.minutes > 0) " · ${recipe.minutes} min" else "", color = MaterialTheme.colorScheme.onSurfaceVariant)
            LinearProgressIndicator(progress = { if (total == 0) 0f else count.toFloat() / total }, modifier = Modifier.fillMaxWidth())
            Text("$count of $total ingredients match (including possible swaps)", style = MaterialTheme.typography.labelMedium)
            if (draft) Text("Review recipe", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
fun RecipeDetail(recipe: Recipe, stock: List<Stock>, saved: Boolean, modifier: Modifier, vm: KitchenViewModel,
                 onEdit: () -> Unit, onChange: (Recipe) -> Boolean, onSave: () -> Unit, onDelete: () -> Unit) {
    var servings by rememberSaveable(recipe.id, recipe.servings) { mutableIntStateOf(recipe.servings) }
    val factor = servings.toDouble() / recipe.servings
    var ingredientId by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf(false) }
    val checked = remember(recipe.id, servings) { mutableStateMapOf<String, Boolean>() }
    LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(recipe.title, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.SemiBold)
                if (recipe.minutes > 0) Text("${recipe.minutes} min total", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!saved) Button(onClick = onSave) { Text("Save recipe") }
                    OutlinedButton(onClick = onEdit) { Icon(Icons.Default.Edit, null); Spacer(Modifier.width(6.dp)); Text("Edit") }
                    if (saved) TextButton(onClick = { deleting = true }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Servings", style = MaterialTheme.typography.titleMedium)
                        Text("Original: ${recipe.servings}", style = MaterialTheme.typography.bodySmall)
                    }
                    FilledTonalButton(onClick = { servings-- }, enabled = servings > 1, contentPadding = PaddingValues(10.dp)) { Text("−", style = MaterialTheme.typography.titleLarge) }
                    Text(servings.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    FilledTonalButton(onClick = { servings++ }, enabled = servings < 100, contentPadding = PaddingValues(10.dp)) { Text("+", style = MaterialTheme.typography.titleLarge) }
                }
            }
        }
        item {
            val covered = matchCount(recipe, stock, factor)
            Headline("Ingredients", "$covered of ${recipe.ingredients.size} match · Tap an ingredient for substitutions")
        }
        items(recipe.ingredients, key = { it.id }) { ingredient ->
            val status = availability(ingredient, stock, factor)
            OutlinedCard(modifier = Modifier.fillMaxWidth(), onClick = { ingredientId = ingredient.id }) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked[ingredient.id] ?: false, { checked[ingredient.id] = it })
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(ingredient.name, style = MaterialTheme.typography.titleMedium)
                        Text(amountText(ingredient.amount, ingredient.unit, factor), style = MaterialTheme.typography.bodyLarge)
                        Text(status.label, color = when (status) {
                            Availability.AVAILABLE, Availability.SUBSTITUTE -> MaterialTheme.colorScheme.primary
                            Availability.CHECK, Availability.SUBSTITUTE_CHECK -> MaterialTheme.colorScheme.secondary
                            else -> MaterialTheme.colorScheme.error
                        },
                            style = MaterialTheme.typography.labelMedium)
                    }
                    Text(if (ingredient.substitutes.isEmpty()) "Swap" else "${ingredient.substitutes.size} swaps", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        item { Headline("Instructions", if (factor == 1.0) null else "Ingredient amounts are scaled; review times and measurements mentioned in steps.") }
        items(recipe.steps.size) { index ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.medium) {
                    Text((index + 1).toString(), Modifier.padding(horizontal = 12.dp, vertical = 8.dp), fontWeight = FontWeight.SemiBold)
                }
                Text(recipe.steps[index], Modifier.weight(1f).padding(top = 5.dp), style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (recipe.notes.isNotBlank()) item { Section("Notes") { Text(recipe.notes) } }
    }
    if (deleting) ConfirmDelete(recipe.title, { deleting = false }, { onDelete(); deleting = false })
    val index = recipe.ingredients.indexOfFirst { it.id == ingredientId }
    if (index >= 0) {
        val ingredient = recipe.ingredients[index]
        SubstitutesDialog(recipe, ingredient, stock, factor, vm, { ingredientId = null },
            onUpdate = { newSubs ->
                onChange(recipe.copy(ingredients = recipe.ingredients.mapIndexed { i, original -> if (i == index) original.copy(substitutes = newSubs) else original }))
            },
            onSwap = { sub -> if(onChange(recipe.swap(index, sub))) ingredientId = null })
    }
}

@Composable
private fun SubstitutesDialog(recipe: Recipe, ingredient: Ingredient, stock: List<Stock>, factor: Double, vm: KitchenViewModel,
                              onDismiss: () -> Unit, onUpdate: (List<Substitute>) -> Boolean, onSwap: (Substitute) -> Unit) {
    val scope = rememberCoroutineScope()
    var editIndex by remember { mutableStateOf<Int?>(null) }
    var pending by remember { mutableStateOf<List<Substitute>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.widthIn(max = 560.dp).fillMaxWidth(0.94f).heightIn(max = 680.dp), shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Substitutions", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                        Text("${amountText(ingredient.amount, ingredient.unit, factor)} ${ingredient.name}")
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close") }
                }
                Text("Amounts shown for the selected servings. Tap Swap to replace this ingredient. Review the directions after swapping.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                if (ingredient.substitutes.isEmpty()) Text("No substitutes saved yet.")
                ingredient.substitutes.forEachIndexed { i, sub ->
                    val status = availability(Ingredient(name = sub.name, amount = sub.amount, unit = sub.unit), stock, factor)
                    OutlinedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(sub.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                            Text("${amountText(sub.amount, sub.unit, factor)} · ${status.label}")
                            if(sub.note.isNotBlank()) Text(sub.note, style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Button(onClick = { onSwap(sub) }, contentPadding = PaddingValues(horizontal = 12.dp)) { Text("Swap") }
                                TextButton(onClick = { editIndex = i }) { Text("Edit") }
                                TextButton(onClick = { onUpdate(ingredient.substitutes.filterIndexed { j, _ -> i != j }) }) { Text("Remove") }
                            }
                        }
                    }
                }
                OutlinedButton(onClick = { editIndex = -1 }, modifier = Modifier.fillMaxWidth()) { Text("Add substitute") }
                FilledTonalButton(enabled = !busy, onClick = {
                    scope.launch {
                        busy = true; error = ""; pending = emptyList()
                        try {
                            pending = vm.suggest(recipe, ingredient)
                            if(pending.isEmpty()) error = "No usable suggestions returned."
                        } catch(e: CancellationException) { throw e }
                        catch(e: Exception) { error = vm.friendly(e) }
                        finally { busy = false }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Finding alternatives…" else "Ask ${vm.provider.label} for substitutes") }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                if (pending.isNotEmpty()) {
                    Text("AI suggestions", style = MaterialTheme.typography.titleMedium)
                    pending.forEach { sub ->
                        val status = availability(Ingredient(name = sub.name, amount = sub.amount, unit = sub.unit), stock, factor)
                        OutlinedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(sub.name, fontWeight = FontWeight.SemiBold)
                                Text("${amountText(sub.amount, sub.unit, factor)} · ${status.label}")
                                if(sub.note.isNotBlank()) Text(sub.note, style = MaterialTheme.typography.bodySmall)
                                Row {
                                    TextButton(onClick = {
                                        if(onUpdate((ingredient.substitutes + sub).distinct())) pending = pending - sub
                                    }) { Text("Keep") }
                                    TextButton(onClick = { onSwap(sub) }) { Text("Swap") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    editIndex?.let { i ->
        SubstituteEditor(
            if(i in ingredient.substitutes.indices) ingredient.substitutes[i] else Substitute(),
            recipe.servings,
            onDismiss = { editIndex = null },
            onSave = { sub ->
                val new = ingredient.substitutes.toMutableList()
                if(i in new.indices) new[i] = sub else new.add(sub)
                if(onUpdate(new.distinct())) editIndex = null
            }
        )
    }
}

@Composable
private fun SubstituteEditor(substitute: Substitute, baseServings: Int, onDismiss: () -> Unit, onSave: (Substitute) -> Unit) {
    var name by remember { mutableStateOf(substitute.name) }
    var amount by remember { mutableStateOf(substitute.amount?.toString().orEmpty()) }
    var unit by remember { mutableStateOf(substitute.unit) }
    var note by remember { mutableStateOf(substitute.note) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Substitute") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Enter the replacement amount for the original $baseServings servings.")
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                AmountFields(amount, { amount = it }, unit, { unit = it })
                OutlinedTextField(note, { note = it }, label = { Text("Preparation changes (optional)") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = { Button(enabled = name.isNotBlank() && (amount.isBlank() || quantity(amount) != null), onClick = { onSave(Substitute(name.trim(), quantity(amount), unit.trim(), note.trim())) }) { Text("Save") } })
}

private data class IngredientDraft(val ingredient: Ingredient, val amount: String = ingredient.amount?.toString().orEmpty())
@Composable
fun RecipeEditor(recipe: Recipe, modifier: Modifier, onCancel: () -> Unit, onSave: (Recipe) -> Unit) {
    var title by remember(recipe.id) { mutableStateOf(recipe.title) }
    var servings by remember(recipe.id) { mutableStateOf(recipe.servings.toString()) }
    var minutes by remember(recipe.id) { mutableStateOf(recipe.minutes.takeIf { it > 0 }?.toString().orEmpty()) }
    var rows by remember(recipe.id) { mutableStateOf(recipe.ingredients.ifEmpty { listOf(Ingredient()) }.map { IngredientDraft(it) }) }
    var steps by remember(recipe.id) { mutableStateOf(recipe.steps.joinToString("\n")) }
    var notes by remember(recipe.id) { mutableStateOf(recipe.notes) }
    val base = servings.toIntOrNull()
    val time = minutes.toIntOrNull()
    val instructions = steps.lines().map { it.trim() }.filter { it.isNotBlank() }
    val valid = title.isNotBlank() && base != null && base in 1..100 && (minutes.isBlank() || time != null && time in 0..10080) &&
        rows.isNotEmpty() && rows.all { it.ingredient.name.isNotBlank() && (it.amount.isBlank() || quantity(it.amount) != null) } && instructions.isNotEmpty()
    fun update(i: Int, value: IngredientDraft) { rows = rows.toMutableList().apply { set(i, value) } }
    LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            OutlinedTextField(title, { title = it }, label = { Text("Recipe name") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(servings, { servings = it }, label = { Text("Base servings") }, singleLine = true, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), isError = base == null || base !in 1..100)
                OutlinedTextField(minutes, { minutes = it }, label = { Text("Total minutes") }, singleLine = true, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), isError = minutes.isNotBlank() && (time == null || time !in 0..10080))
            }
        }
        item { Headline("Ingredients", "Enter quantities for the base servings. Leave amounts blank for as-needed ingredients. If you edit base amounts, also review existing substitutes.") }
        items(rows.size, key = { rows[it].ingredient.id }) { i ->
            val row = rows[i]
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(row.ingredient.name, { update(i, row.copy(ingredient = row.ingredient.copy(name = it))) },
                            label = { Text("Ingredient") }, singleLine = true, modifier = Modifier.weight(1f))
                        IconButton(onClick = { rows = rows.filterIndexed { j, _ -> i != j } }) { Icon(Icons.Default.Close, "Remove ingredient") }
                    }
                    AmountFields(row.amount, { update(i, row.copy(amount = it)) }, row.ingredient.unit, { update(i, row.copy(ingredient = row.ingredient.copy(unit = it))) })
                    if (row.ingredient.substitutes.isNotEmpty()) Text("${row.ingredient.substitutes.size} saved substitutes · Review in recipe view", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item { OutlinedButton(onClick = { rows += IngredientDraft(Ingredient()) }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Add ingredient") } }
        item {
            OutlinedTextField(steps, { steps = it }, label = { Text("Instructions (one step per line)") }, modifier = Modifier.fillMaxWidth(), minLines = 5)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(notes, { notes = it }, label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth(), minLines = 3)
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onCancel) { Text("Cancel") }
                Button(enabled = valid, onClick = {
                    val newBase = base!!
                    val ingredients = rows.map { row ->
                        val i = row.ingredient
                        // Keep explicitly entered replacement measures. Recheck them if you edit the base ingredient.
                        i.copy(name = i.name.trim(), amount = quantity(row.amount), unit = i.unit.trim())
                    }
                    onSave(recipe.copy(title = title.trim(), servings = newBase, minutes = time ?: 0, ingredients = ingredients, steps = instructions, notes = notes.trim()))
                }) { Text("Done") }
            }
            if (!valid) Text("Add a name, valid servings, ingredients and at least one instruction.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
