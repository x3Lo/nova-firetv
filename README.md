# Nova : écran d'accueil léger pour Fire TV

Launcher (écran d'accueil) natif pour les **vieux Fire TV** (testé sur le Fire TV Stick 2e génération, `tank`, Fire OS 5.2.9.5 / Android 5.1), au design épuré inspiré de l'Apple TV.

- **Ultra léger** : APK d'environ 65 Ko, environ 30 Mo en mémoire (l'accueil Amazon en prend plus de 110).
- **Sans dépendance** : Java + framework Android uniquement, sans AndroidX, sans Flutter, sans Gradle.
- **Design façon tvOS** : palette noire et grise d'Apple, fond qui reprend en flou les couleurs de l'appli sélectionnée, grandes tuiles arrondies avec les bannières officielles, et au focus un agrandissement doux, une ombre, un reflet et le nom de l'appli. L'animation est pilotée image par image : elle reste fluide même avec les animations système à 0.
- **Statistiques** du Fire TV en petites pastilles « verre », en haut à droite : température du processeur, charge et fréquence du processeur, RAM libre, stockage libre, Wi-Fi, durée d'allumage. Rafraîchies toutes les 3 s, et seulement quand l'accueil est affiché.
- **Favoris** (rangée du haut), un **dossier Applications** façon tvOS pour toutes les autres applis, et tuile **Réglages** en bas, qui ouvre un écran Réglages façon Apple TV : grande icône et description à gauche, liste à droite, sous-menus, Retour pour remonter. Il contient les réglages du Fire TV (Vidéo et audio, Réseau, Télécommandes, Applications, Préférences, Système) et ceux de Nova (statistiques, fond coloré, sons, applis masquées).
- **Économiseur d'écran Nova** : écran noir, heure et date discrètes qui changent de place chaque minute. Dans Réglages › Économiseur d'écran, on choisit entre l'horloge Nova, aucun économiseur ou les photos Amazon (le changement passe par root).
- **Bonjour personnalisé** : « Bonjour / Bonsoir + prénom » en haut de l'accueil, prénom modifiable dans Réglages › Écran d'accueil › Prénom (laisser vide pour un simple « Bonjour »).
- **Météo** sous l'heure (Open-Meteo, gratuit, sans compte) : selon la position déduite de la connexion (ip-api.com, le Fire TV n'a pas de GPS) ou pour une ville choisie, dans Réglages › Écran d'accueil › Météo.
- **Couleur du fond** au choix : Graphite, Bleu nuit, Aurore, Prune, Ambre.
- **Garde-fou** : si Nova plante 2 fois en 10 minutes, il démarre sur un écran de secours qui propose de réactiver l'accueil Amazon (rien n'est fait sans confirmation).
- **Navigation** : défilement doux et petit clic discret à chaque déplacement, à la place du son système de Fire OS. Les sons, générés par `tools/sounds.py`, se coupent dans les Réglages.
- **Bouton ☰ Menu** (ou appui long sur OK) : ajouter ou retirer des favoris, les déplacer, masquer une appli, tout réafficher.

## Compiler

Il faut le SDK Android (build-tools 34, platform 34) et le JDK d'Android Studio. Le script vise Windows et Git Bash, mais s'adapte facilement :

```
sh build.sh   # -> build/nova.apk
```

## Installer comme écran d'accueil (Fire TV **rooté**)

Fire OS force son propre accueil. Avec le root, on désactive uniquement les deux écrans d'accueil Amazon, et non le paquet entier, car les Paramètres Fire TV vivent dans le même paquet :

```
adb install build/nova.apk
adb shell "su -c 'pm disable com.amazon.firehomestarter/.HomeStarterActivity'"
adb shell "su -c 'pm disable com.amazon.tv.launcher/.ui.HomeActivity_vNext'"
```

Pour revenir à l'accueil Amazon :

```
adb shell "su -c 'pm enable com.amazon.firehomestarter/.HomeStarterActivity'"
adb shell "su -c 'pm enable com.amazon.tv.launcher/.ui.HomeActivity_vNext'"
```

Les écrans « Vidéo et audio » et « Préférences » sont protégés par Amazon : Nova les ouvre via `su`. Il faut autoriser Nova dans Magisk.

> ⚠️ N'ouvrez pas `com.amazon.tv.launcher/.ui.MainSettingsActivity` directement : sur Fire OS 5.2.9.5, ça bloque le système jusqu'au redémarrage.

Sans root, Nova s'installe et fonctionne comme une appli normale, mais le bouton HOME ramène à l'accueil Amazon.
