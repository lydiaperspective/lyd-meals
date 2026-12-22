package com.lydiaperspective.meals

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    private val vm: KitchenViewModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val dark = isSystemInDarkTheme()
            val colors = if (dark) darkColorScheme(
                primary = Color(0xFFA9D4B4), onPrimary = Color(0xFF113C27),
                primaryContainer = Color(0xFF2C5139), onPrimaryContainer = Color(0xFFCEEDD4),
                secondary = Color(0xFFE4BD79), background = Color(0xFF141A15), surface = Color(0xFF1B231D),
                surfaceVariant = Color(0xFF323C33), onSurfaceVariant = Color(0xFFC5CFC3)
            ) else lightColorScheme(
                primary = Color(0xFF2C6145), onPrimary = Color.White,
                primaryContainer = Color(0xFFD7EDD9), onPrimaryContainer = Color(0xFF143C26),
                secondary = Color(0xFF805B25), secondaryContainer = Color(0xFFFFE3AE),
                background = Color(0xFFF5F7EF), surface = Color(0xFFFFFDF7),
                surfaceVariant = Color(0xFFE5EBE1), onSurfaceVariant = Color(0xFF425047)
            )
            MaterialTheme(colorScheme = colors) { MealsApp(vm) }
        }
    }
}

private enum class Tab(val label: String, val icon: ImageVector) {
    INVENTORY("Kitchen", Icons.Default.Home),
    RECIPES("Recipes", Icons.Default.Favorite),
    AI("Meal assistant", Icons.Default.Email),
    SETTINGS("Settings", Icons.Default.Settings)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MealsApp(vm: KitchenViewModel) {
    var tab by rememberSaveable { mutableStateOf(Tab.INVENTORY.name) }
    var opened by remember { mutableStateOf<Recipe?>(null) }
    var editing by remember { mutableStateOf<Recipe?>(null) }
    val activeTab = Tab.valueOf(tab)
    val current = opened?.let { draft -> vm.recipes.firstOrNull { it.id == draft.id } ?: draft }
    val isSaved = current != null && vm.recipes.any { it.id == current.id }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm.error) {
        vm.error?.let { snackbar.showSnackbar(it, duration = SnackbarDuration.Long); vm.clearError() }
    }
    BackHandler(editing != null || opened != null) {
        if (editing != null) editing = null else opened = null
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = {
                    Text(when {
                        editing != null -> if (editing!!.title.isBlank()) "New recipe" else "Edit recipe"
                        current != null -> "Recipe"
                        else -> when(activeTab) {
                            Tab.INVENTORY -> "My kitchen"
                            Tab.RECIPES -> "My recipes"
                            Tab.AI -> "Meal assistant"
                            Tab.SETTINGS -> "Settings"
                        }
                    }, fontWeight = FontWeight.SemiBold)
                },
                navigationIcon = {
                    if (editing != null || current != null) IconButton(onClick = {
                        if (editing != null) editing = null else opened = null
                    }) { Icon(Icons.Default.ArrowBack, "Go back") }
                }
            )
        },
        bottomBar = {
            if (editing == null && current == null) NavigationBar {
                Tab.entries.forEach { item ->
                    NavigationBarItem(
                        selected = activeTab == item, onClick = { tab = item.name },
                        icon = { Icon(item.icon, contentDescription = null) },
                        label = { Text(item.label, maxLines = 1) }
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            val content = Modifier.widthIn(max = 900.dp).fillMaxSize()
            when {
                editing != null -> RecipeEditor(editing!!, content, onCancel = { editing = null }, onSave = { recipe ->
                    if (current != null && !isSaved) { vm.updateDraft(recipe); opened = recipe; editing = null }
                    else if (vm.saveRecipe(recipe)) { opened = recipe; editing = null; tab = Tab.RECIPES.name }
                })
                current != null -> RecipeDetail(
                    recipe = current, stock = vm.stock, saved = isSaved, modifier = content, vm = vm,
                    onEdit = { editing = current },
                    onChange = { changed ->
                        if (isSaved) vm.saveRecipe(changed) else { vm.updateDraft(changed); opened = changed; true }
                    },
                    onSave = { if (vm.saveRecipe(current)) { tab = Tab.RECIPES.name; vm.notify("Recipe saved") } },
                    onDelete = { if(vm.deleteRecipe(current.id)) opened = null }
                )
                activeTab == Tab.INVENTORY -> InventoryScreen(vm, content)
                activeTab == Tab.RECIPES -> RecipesScreen(vm, content, { editing = Recipe() }, { opened = it })
                activeTab == Tab.AI -> ChatScreen(vm, content, { tab = Tab.SETTINGS.name }, { opened = it })
                activeTab == Tab.SETTINGS -> SettingsScreen(vm, content)
            }
        }
    }
}

@Composable
internal fun Headline(text: String, supporting: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        supporting?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
@Composable
internal fun EmptyState(title: String, text: String, action: String? = null, onClick: () -> Unit = {}) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            if (action != null) Button(onClick = onClick) { Text(action) }
        }
    }
}
@Composable
internal fun Section(title: String, body: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        body()
    }
}
@Composable
internal fun ConfirmDelete(name: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Delete $name?") },
        text = { Text("This removes it from your saved data.") },
        confirmButton = { TextButton(onClick = onConfirm, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Delete") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
