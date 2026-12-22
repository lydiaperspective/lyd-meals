package com.lydiaperspective.meals

import android.app.Application
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class KitchenStore(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "kitchen.json"))
    fun load(): Pair<List<Stock>, List<Recipe>> {
        val json = try { JSONObject(String(file.readFully(), Charsets.UTF_8)) } catch (_: FileNotFoundException) { return emptyList<Stock>() to emptyList() }
        return json.optJSONArray("inventory").objects().mapNotNull(::stockFromJson) to json.optJSONArray("recipes").objects().mapNotNull(::recipeFromJson)
    }
    fun save(stock: List<Stock>, recipes: List<Recipe>) {
        val json = JSONObject().put("schema", 1).put("inventory", JSONArray(stock.map(::stockJson))).put("recipes", JSONArray(recipes.map(::recipeJson)))
        val stream = file.startWrite()
        try { stream.write(json.toString().toByteArray(Charsets.UTF_8)); file.finishWrite(stream) }
        catch (error: Exception) { file.failWrite(stream); throw error }
    }
}

internal class KeyVault(context: Context) {
    private val prefs = context.getSharedPreferences("ai_settings", Context.MODE_PRIVATE)
    private val alias = "lyd_meals_ai_v1"
    private fun secret(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }
    fun selected(): Provider = runCatching { Provider.valueOf(prefs.getString("provider", "") ?: "") }.getOrDefault(Provider.GEMINI)
    fun select(p: Provider) { check(prefs.edit().putString("provider", p.name).commit()) }
    fun load(p: Provider): AiConfig {
        val encrypted = prefs.getString("${p.name}_key", null)
        val key = encrypted?.let { encoded ->
            val (iv, data) = encoded.split(":", limit = 2)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
            String(cipher.doFinal(Base64.decode(data, Base64.NO_WRAP)), Charsets.UTF_8)
        }.orEmpty()
        return AiConfig(p, key, prefs.getString("${p.name}_model", p.defaultModel) ?: p.defaultModel)
    }
    fun save(config: AiConfig) {
        val editor = prefs.edit().putString("${config.provider.name}_model", config.model)
        if (config.key.isBlank()) editor.remove("${config.provider.name}_key")
        else {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, secret()) }
            val encrypted = cipher.doFinal(config.key.toByteArray(Charsets.UTF_8))
            editor.putString("${config.provider.name}_key", Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(encrypted, Base64.NO_WRAP))
        }
        check(editor.commit()) { "Could not save settings." }
    }
}

class KitchenViewModel(application: Application) : AndroidViewModel(application) {
    private val store = KitchenStore(application)
    private val vault = KeyVault(application)
    var stock by mutableStateOf<List<Stock>>(emptyList())
        private set
    var recipes by mutableStateOf<List<Recipe>>(emptyList())
        private set
    var provider by mutableStateOf(vault.selected())
        private set
    var configRevision by mutableStateOf(0)
        private set
    var turns by mutableStateOf<List<Turn>>(emptyList())
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var storageBlocked by mutableStateOf(false)
        private set
    var draftMessage by mutableStateOf("")
    init {
        try { val (s, r) = store.load(); stock = s; recipes = r }
        catch (_: Exception) { storageBlocked = true; error = "Could not read local kitchen data. Changes are disabled to protect the saved file." }
    }
    fun clearError() { error = null }
    fun notify(message: String) { error = message }
    private fun update(s: List<Stock> = stock, r: List<Recipe> = recipes): Boolean {
        if (storageBlocked) { error = "Kitchen storage could not be read."; return false }
        return try { store.save(s, r); stock = s; recipes = r; true }
        catch (_: Exception) { error = "Could not save kitchen data. Your previous data was preserved."; false }
    }
    fun saveStock(item: Stock): Boolean = update(s = stock.filterNot { it.id == item.id } + item)
    fun deleteStock(id: String): Boolean = update(s = stock.filterNot { it.id == id })
    fun saveRecipe(recipe: Recipe): Boolean = update(r = recipes.filterNot { it.id == recipe.id } + recipe)
    fun deleteRecipe(id: String): Boolean = update(r = recipes.filterNot { it.id == id })
    fun selectProvider(p: Provider) {
        try { vault.select(p); provider = p; configRevision++ } catch (_: Exception) { error = "Could not select provider." }
    }
    fun config(p: Provider = provider): AiConfig = try { vault.load(p) } catch (_: Exception) { AiConfig(p, "", p.defaultModel) }
    fun saveConfig(config: AiConfig): Boolean {
        return try { vault.save(config); configRevision++; true } catch (_: Exception) { error = "Could not encrypt or store the API key."; false }
    }
    fun resetChat() { if (!busy) { turns = emptyList(); draftMessage = "" } }
    fun updateDraft(recipe: Recipe) {
        turns = turns.map { turn ->
            if (turn.recipes.none { it.id == recipe.id }) turn else {
                val drafts = turn.recipes.map { if (it.id == recipe.id) recipe else it }
                val raw = JSONObject().put("message", turn.text)
                    .put("recipes", JSONArray(drafts.map(::recipeJson)))
                    .put("substitutes", JSONArray(turn.substitutes.map(::substituteJson))).toString()
                turn.copy(recipes = drafts, raw = raw)
            }
        }
    }
    fun send(prompt: String) {
        if (busy || prompt.isBlank()) return
        val config = config()
        if (config.key.isBlank()) { error = "Add a ${provider.label} API key in Settings first."; return }
        val history = turns + Turn(true, prompt.trim())
        val inventory = stock
        turns = history; draftMessage = ""; busy = true
        viewModelScope.launch {
            try {
                val response = AiClient.ask(config, inventory, history)
                val ranked = response.recipes.sortedWith(compareByDescending<Recipe> { matchCount(it, inventory).toDouble() / it.ingredients.size }
                    .thenBy { it.ingredients.size - matchCount(it, inventory) })
                val json = JSONObject().put("message", response.message).put("recipes", JSONArray(ranked.map(::recipeJson))).put("substitutes", JSONArray(response.substitutes.map(::substituteJson)))
                turns = turns + Turn(false, response.message, ranked, response.substitutes, json.toString())
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                // Never display arbitrary exception content (it can include URLs, prompts, or keys).
                error = friendly(e)
                turns = turns.dropLast(1)
                draftMessage = prompt
            } finally { busy = false }
        }
    }
    suspend fun suggest(recipe: Recipe, ingredient: Ingredient): List<Substitute> {
        val config = config()
        check(config.key.isNotBlank()) { "Add an API key in Settings first." }
        val prompt = "Suggest up to five useful substitutes for ${ingredient.name}, base amount ${amountText(ingredient.amount, ingredient.unit)}, in this recipe for ${recipe.servings} servings. Return only top-level substitutes with absolute base amounts and preparation notes. Recipe: ${recipeJson(recipe)}"
        return AiClient.ask(config, stock, listOf(Turn(true, prompt))).substitutes
    }
    fun friendly(e: Exception): String = when (e) {
        is java.net.SocketTimeoutException -> "The request timed out. Try again."
        is java.io.IOException -> "Could not reach the provider. Check your connection."
        is IllegalStateException, is IllegalArgumentException -> e.message?.takeIf {
            it.startsWith("Add an API key") || it.startsWith("Enter a valid model") || it.startsWith("No text returned") ||
                it.startsWith("Provider response") || Provider.entries.any { p -> it.startsWith("${p.label} returned HTTP ") }
        } ?: "Could not complete the AI request."
        else -> "Could not complete the AI request. Check provider settings."
    }
}
