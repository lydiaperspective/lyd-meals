package com.lydiaperspective.meals

import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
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

@Composable
fun InventoryScreen(vm: KitchenViewModel, modifier: Modifier = Modifier) {
    var locationName by rememberSaveable { mutableStateOf(Location.FRIDGE.name) }
    val location = Location.valueOf(locationName)
    var query by rememberSaveable { mutableStateOf("") }
    var edit by remember { mutableStateOf<Stock?>(null) }
    val rows = vm.stock.filter { it.location == location && it.name.contains(query.trim(), ignoreCase = true) }.sortedBy { it.name.lowercase() }
    LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("What's in your kitchen?", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    Text("${vm.stock.size} ingredients across your fridge, freezer and pantry.")
                    Button(onClick = { edit = Stock(location = location) }) {
                        Icon(Icons.Default.Add, null)
                        Spacer(Modifier.width(8.dp)); Text("Add ingredient")
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Location.entries.forEach { place ->
                    FilterChip(
                        selected = location == place, onClick = { locationName = place.name },
                        label = { Text("${place.label} ${vm.stock.count { it.location == place }}", maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        item {
            OutlinedTextField(query, { query = it }, label = { Text("Search ${location.label.lowercase()}") },
                leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        if (rows.isEmpty()) item {
            EmptyState(if(query.isBlank()) "Your ${location.label.lowercase()} is empty" else "No matches",
                if(query.isBlank()) "Add what you have on hand. Quantities are optional." else "Try another ingredient name.",
                if(query.isBlank()) "Add ingredient" else null, { edit = Stock(location = location) })
        }
        items(rows, key = { it.id }) { stock ->
            ElevatedCard(onClick = { edit = stock }, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stock.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                        Text(if(stock.amount == null) "Quantity not tracked" else amountText(stock.amount, stock.unit),
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Default.Edit, "Edit ${stock.name}")
                }
            }
        }
    }
    edit?.let { stock ->
        StockDialog(stock, onDismiss = { edit = null },
            onSave = { updated ->
                if (vm.saveStock(updated)) { locationName = updated.location.name; query = ""; edit = null }
            },
            onDelete = if (vm.stock.any { it.id == stock.id }) { { if (vm.deleteStock(stock.id)) edit = null } } else null)
    }
}

@Composable
private fun StockDialog(stock: Stock, onDismiss: () -> Unit, onSave: (Stock) -> Unit, onDelete: (() -> Unit)?) {
    var name by remember(stock.id) { mutableStateOf(stock.name) }
    var amount by remember(stock.id) { mutableStateOf(stock.amount?.toString().orEmpty()) }
    var unit by remember(stock.id) { mutableStateOf(stock.unit) }
    var location by remember(stock.id) { mutableStateOf(stock.location) }
    var confirm by remember { mutableStateOf(false) }
    val valid = name.isNotBlank() && (amount.isBlank() || quantity(amount) != null)
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if(onDelete == null) "Add ingredient" else "Edit ingredient") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Ingredient name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                AmountFields(amount, { amount = it }, unit, { unit = it })
                Text("Storage", style = MaterialTheme.typography.labelLarge)
                Location.entries.forEach { option ->
                    Row(Modifier.fillMaxWidth().clickable { location = option }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = location == option, onClick = { location = option })
                        Text(option.label)
                    }
                }
                if(onDelete != null) TextButton(onClick = { confirm = true }) { Text("Delete ingredient", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { Button(enabled = valid, onClick = { onSave(stock.copy(name = name.trim(), amount = quantity(amount), unit = unit.trim(), location = location)) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
    if (confirm && onDelete != null) ConfirmDelete(stock.name, { confirm = false }, onDelete)
}

@Composable
internal fun AmountFields(amount: String, onAmount: (String) -> Unit, unit: String, onUnit: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(amount, onAmount, label = { Text("Amount") }, placeholder = { Text("1/2") },
            singleLine = true, isError = amount.isNotBlank() && quantity(amount) == null, modifier = Modifier.weight(1f),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text))
        OutlinedTextField(unit, onUnit, label = { Text("Unit") }, placeholder = { Text("cup") }, singleLine = true, modifier = Modifier.weight(1f))
    }
}
