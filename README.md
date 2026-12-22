# Lyd Meals

A native Android kitchen inventory, recipe book and AI meal assistant using Kotlin and Jetpack Compose (Android 8.0+).

## Features

- Manage ingredients in **Fridge**, **Freezer** and **Pantry**. Quantity and unit are optional. Edit, move, search or delete an ingredient.
- Write, edit and save recipes locally; search and sort by how well the current inventory covers each recipe.
- Scale ingredient quantities from 1–100 servings, including substitute quantities, without modifying the original recipe. Use the cooking checklist.
- Tap an ingredient to add, edit, remove or swap substitutes with their own amounts and preparation notes. The original ingredient remains available as a reverse swap. Review cooking instructions after a swap.
- Configure individual Gemini, Claude and OpenAI API keys and model IDs. Ask the assistant for meals, discuss changes, get alternatives directly from the ingredient dialog, or review and import generated recipe drafts.
- Inventory is refreshed for each request; AI suggestions are ranked by the estimated percentage of covered ingredients. Missing items are allowed and highlighted. Unknown quantities count as potential matches and are labeled for checking.
- Inventory and recipes persist in app-private atomic JSON storage. API keys are encrypted using Android Keystore; Android backup is disabled. Chat history and unsaved drafts are session-only. No backend is required.

Availability is an estimate, not an allocation system; it uses normalized names/plurals, known units and stock quantities and does not deduct ingredients or evaluate food safety. Volume conversions use US customary cups/spoons. Check quantities for ingredients with unknown amounts, differently named ingredients, recipe instructions and allergies. A swap changes the ingredient and records a preparation note; it does not automatically rewrite the directions. Scaling changes ingredient amounts, not cooking times or numeric text in instructions.

## Build

Open this project in Android Studio with JDK 17, Android SDK 35 and Gradle 8.11.1 (installed Gradle is used; there is no checked-in wrapper).

```sh
gradle :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

GitHub Actions builds a debug APK on pushes and pull requests. Debug app ID: `com.lydiaperspective.meals.debug`. Use the signed release for normal installation and future updates (app ID `com.lydiaperspective.meals`).

## API providers

In the app, open **Settings**, select a provider, enter its API key and optionally change its model ID, then tap **Save and use**. Keys are never part of the release build or GitHub secrets. API access and costs are separate from chat subscriptions.

- Gemini: https://aistudio.google.com/app/apikey
- Claude: https://console.anthropic.com/settings/keys
- OpenAI: https://platform.openai.com/api-keys

Requests go directly to the chosen provider over HTTPS and include kitchen inventory and recent conversation (up to 24 turns), or the recipe for a direct substitution request. Switching providers can share conversation context with the new provider. The app sends requests only when you ask, and has no telemetry or advertising. Check provider billing, privacy policies and model access.

## Signed releases and Obtainium

Use your existing Android keystore if desired (the same signing configuration as Lyd Designer). **Never** upload the key file or passwords to the source repository. Open [Actions secrets](https://github.com/lydiaperspective/lyd-meals/settings/secrets/actions) and add these repository secrets:

| Secret | Value |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | Base64 of your existing JKS/PKCS12 keystore file (single line) |
| `ANDROID_KEYSTORE_PASSWORD` | Keystore password |
| `ANDROID_KEY_ALIAS` | Signing key alias |
| `ANDROID_KEY_PASSWORD` | Key password (optional if same as keystore password) |

To encode an existing key on Linux: `base64 -w 0 path/to/your-keystore.jks`. Use the result as the value of the first secret. Keep a secure offline backup of the signing key and credentials; Android updates require the same signing certificate.

1. Open [Actions](https://github.com/lydiaperspective/lyd-meals/actions), select **Signed Android release**, then **Run workflow** on main with `v0.1.0`.
2. Tests and lint run before a signed universal APK is built. Signing is verified with apksigner and the SHA-256 checksum is published alongside the APK.
3. After the [release](https://github.com/lydiaperspective/lyd-meals/releases/latest) succeeds, add the source URL `https://github.com/lydiaperspective/lyd-meals` in Obtainium and install the universal APK.
4. For updates change `release-version.txt` on main to a new higher version (e.g. `v0.1.1`), run the workflow manually, or push the equivalent tag. The workflow derives an increasing integer version code from the semantic version. Always use the same signing key.

Signing credentials are required for the first release; CI does not fabricate or publish an unsigned production APK.
