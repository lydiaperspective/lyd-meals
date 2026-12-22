package com.lydiaperspective.meals

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

@Composable
fun ChatScreen(vm: KitchenViewModel, modifier: Modifier, onSettings: () -> Unit, onOpen: (Recipe) -> Unit) {
    val config = remember(vm.provider, vm.configRevision) { vm.config() }
    val configured = config.key.isNotBlank()
    val listState = rememberLazyListState()
    var confirmReset by remember { mutableStateOf(false) }
    LaunchedEffect(vm.turns.size, vm.busy) {
        if(vm.turns.isNotEmpty()) listState.animateScrollToItem((vm.turns.size + if(vm.busy) 1 else 0) - 1)
    }
    Column(modifier.imePadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${vm.provider.label} · ${vm.stock.size} kitchen items", fontWeight = FontWeight.SemiBold)
                Text(if (configured) config.model else "API key needed", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = onSettings) { Text("Provider") }
            if (vm.turns.isNotEmpty()) TextButton(enabled = !vm.busy, onClick = { confirmReset = true }) { Text("New chat") }
        }
        if (!configured) {
            EmptyState("Connect your AI", "Add your Gemini, Claude or OpenAI API key in Settings. Your inventory and conversation are sent to the selected provider only when you ask for help.", "Set up AI", onSettings)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState, contentPadding = PaddingValues(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (vm.turns.isEmpty()) item {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Headline("What should we cook?", "I can use your fridge, freezer and pantry to find meals that make the most of what you already have.")
                    listOf(
                        "Suggest 3 dinners using my inventory. Prefer recipes with the fewest missing ingredients.",
                        "Help me cook a quick meal for 2 using ingredients I already have.",
                        "Find substitutes for anything I’m missing in a recipe."
                    ).forEach { prompt ->
                        OutlinedCard(onClick = { vm.draftMessage = prompt }, modifier = Modifier.fillMaxWidth()) {
                            Text(prompt, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            items(vm.turns) { turn ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = if (turn.user) Alignment.End else Alignment.Start, modifier = Modifier.fillMaxWidth()) {
                    Text(if(turn.user) "You" else "Assistant", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Surface(color = if(turn.user) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.large) {
                        Text(turn.text, Modifier.padding(14.dp), style = MaterialTheme.typography.bodyLarge)
                    }
                    turn.recipes.forEach { draft ->
                        val savedRecipe = vm.recipes.firstOrNull { it.id == draft.id }
                        RecipeCard(savedRecipe ?: draft, vm.stock, draft = savedRecipe == null, onClick = { onOpen(savedRecipe ?: draft) })
                    }
                    turn.substitutes.forEach { sub ->
                        OutlinedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(sub.name, fontWeight = FontWeight.SemiBold)
                                Text(amountText(sub.amount, sub.unit))
                                if(sub.note.isNotBlank()) Text(sub.note)
                            }
                        }
                    }
                }
            }
            if(vm.busy) item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                    Text("Checking your ingredients…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (configured && vm.turns.isEmpty()) Text("Sending shares inventory and chat with ${vm.provider.label}; API usage may incur charges.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            OutlinedTextField(vm.draftMessage, { vm.draftMessage = it }, modifier = Modifier.weight(1f), placeholder = { Text("Ask about meals or swaps") },
                maxLines = 4, enabled = !vm.busy)
            Button(onClick = { vm.send(vm.draftMessage) }, enabled = configured && !vm.busy && vm.draftMessage.isNotBlank(), modifier = Modifier.height(54.dp)) { Text("Send") }
        }
    }
    if (confirmReset) AlertDialog(onDismissRequest = { confirmReset = false },
        title = { Text("Start a new chat?") }, text = { Text("This clears the current conversation and unsaved recipe drafts. Saved recipes stay in your recipe book.") },
        confirmButton = { TextButton(onClick = { vm.resetChat(); confirmReset = false }) { Text("Start new chat") } },
        dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } })
}

@Composable
fun SettingsScreen(vm: KitchenViewModel, modifier: Modifier) {
    var providerName by rememberSaveable { mutableStateOf(vm.provider.name) }
    val provider = Provider.valueOf(providerName)
    val existing = remember(provider, vm.configRevision) { vm.config(provider) }
    // Don't use rememberSaveable for API keys; saved UI state must never contain plaintext credentials.
    var apiKey by remember(provider, vm.configRevision) { mutableStateOf(existing.key) }
    var model by remember(provider, vm.configRevision) { mutableStateOf(existing.model) }
    var showKey by remember(provider) { mutableStateOf(false) }
    var remove by remember { mutableStateOf(false) }
    val modelValid = model.trim().matches(Regex("[A-Za-z0-9_.:-]{1,120}"))
    Column(modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Headline("AI providers", "Bring your own API key. You can store a different key for each provider.")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Provider.entries.forEach { p ->
                FilterChip(provider == p, { providerName = p.name }, { Text(p.label) }, modifier = Modifier.weight(1f))
            }
        }
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(provider.label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(if (existing.key.isNotBlank()) "API key saved" else "Not connected", color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(apiKey, { apiKey = it }, label = { Text("API key") },
                    visualTransformation = if(showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = { TextButton(onClick = { showKey = !showKey }) { Text(if(showKey) "Hide" else "Show") } },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(model, { model = it }, label = { Text("Model ID") }, singleLine = true, modifier = Modifier.fillMaxWidth(), isError = !modelValid)
                TextButton(onClick = { model = provider.defaultModel }) { Text("Use default model") }
                Button(enabled = modelValid && apiKey.trim().isNotBlank(), onClick = {
                    if (vm.saveConfig(AiConfig(provider, apiKey.trim(), model.trim()))) {
                        vm.selectProvider(provider); vm.notify("${provider.label} selected and saved")
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Save and use ${provider.label}") }
                if(existing.key.isNotBlank()) TextButton(onClick = { remove = true }) { Text("Remove stored key", color = MaterialTheme.colorScheme.error) }
            }
        }
        Section("Privacy & storage") {
            Text("Inventory and saved recipes are stored on this device. API keys are encrypted with Android Keystore. Chat history stays in memory until you restart the app or start a new chat.")
            Text("AI requests include your current inventory and relevant conversation or recipe. Switching providers may send conversation history to the newly selected provider. API charges depend on your provider and model.")
            Text("Availability is an estimate based on ingredient names and compatible units. Check amounts, allergies, cooking instructions and AI substitutions before preparing meals.")
        }
    }
    if (remove) AlertDialog(onDismissRequest = { remove = false }, title = { Text("Remove ${provider.label} key?") },
        text = { Text("This only removes the local key. It does not revoke the key in your provider account.") },
        confirmButton = { TextButton(onClick = { if(vm.saveConfig(AiConfig(provider, "", provider.defaultModel))) remove = false }) { Text("Remove") } },
        dismissButton = { TextButton(onClick = { remove = false }) { Text("Cancel") } })
}
