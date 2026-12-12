# JARVIS — Assistant personnel (Android)

Application Android native (Kotlin, Jetpack Compose, Material 3) de l'assistant personnel intelligent **JARVIS**, créé par Bénédiction Charigufi.

## Fonctionnalités principales

- **Authentification Google** : Connexion sécurisée via Jetpack Credential Manager et Firebase Authentication.
- **Routage adaptatif Gemini (Firebase AI Logic + App Check)** :
  - **Mode Rapide** (`gemini-3.5-flash-lite`) pour des réponses directes et rapides.
  - **Mode Avancé** (`gemini-4-hydrogen`) avec recherche Google en temps réel et citations cliquables, plus bascule automatique vers un modèle de secours en cas d'erreur transitoire.
- **Analyse multimodale et documentaire** : Images, PDF, documents Word (`.docx` / `.doc`), archives `.zip` décompressées localement et fichiers texte/code (jusqu'à 5 pièces jointes, 10 Mo par fichier).
- **Mémoire personnelle** : Consignes permanentes synchronisées par utilisateur dans Cloud Firestore et injectées dans les instructions système de JARVIS.
- **Historique temps réel** : Liste des conversations, recherche, renommage et suppression synchronisés avec Firestore.
- **Voix & Export** : Dictée vocale (`SpeechRecognizer`), lecture audio en français (`TextToSpeech`), export Markdown (`.md`) et impression/export PDF.
