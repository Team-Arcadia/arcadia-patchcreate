# Changelog

All notable changes to Arcadia Patch Create are documented here.

---

## [1.5.3] - 2027-01-02

### Fixed

- **Deployers and Create: Food** — A deployer clicking any block made Create: Food search every crafting recipe, and enough of them froze the server. Blocks it never converts skip the search: 200 deployers on stone go from 62 to 0.5 ms per tick. Toggle: `createFood`.
- **Stress gauge** — A gauge whose speed changed while it had no network crashed the server. Toggle: `stressGauge`.

### Performance

- **Create: Food recipes** — On food blocks, an index tells right away when no recipe fits: 60 to 3.7 ms per tick for 200 deployers. Same conversions, and `/reload` is followed. Toggle: `createFoodRecipes`.

### Changed

- **Failing module** — An optimization that hits an error hands over to the original code and stops until the next start, with one line in the log.
- **Module states** — The startup log and the panel tell apart off, addon not installed, unknown version and stopped after an error.

### Correctifs

- **Déployeurs et Create: Food** — Un déployeur qui clique sur n'importe quel bloc faisait chercher Create: Food dans toutes les recettes d'artisanat, et à plusieurs ils gelaient le serveur. Les blocs qu'il ne convertit jamais sautent la recherche : 200 déployeurs sur de la pierre passent de 62 à 0,5 ms par tick. Interrupteur : `createFood`.
- **Jauge de stress** — Une jauge dont la vitesse changeait alors qu'elle n'avait pas de réseau faisait planter le serveur. Interrupteur : `stressGauge`.

### Performance

- **Recettes Create: Food** — Sur les blocs de nourriture, un index dit tout de suite qu'aucune recette ne convient : de 60 à 3,7 ms par tick pour 200 déployeurs. Mêmes conversions, et `/reload` est suivi. Interrupteur : `createFoodRecipes`.

### Modifications

- **Module en échec** — Une optimisation qui rencontre une erreur laisse la main au code d'origine et s'arrête jusqu'au prochain démarrage, avec une seule ligne dans le journal.
- **État des modules** — Le journal de démarrage et le panneau distinguent éteint, addon absent, version inconnue et arrêté après une erreur.

---

## [1.5.2] - 2026-12-24

### Performance

- **Spout** — An item waiting under a Spout that cannot fill it no longer scans every filling recipe each tick. Same results, same timing. Toggle: `spout`.
- **Factory Gauge** — No more reflection, and nothing to do at all while the throttle is off.

### Fixed

- **Rejected patches** — Every patch is now checked at server start. One refused by Mixin is reported instead of being shown as running.
- **Fluid networks** — After the crash guard steps in, the fluid source is rebuilt, so the transfer resumes instead of staying stuck.
- **Create Drops** — Only items thrown by machines despawn sooner. Loot from players and mobs keeps its normal lifetime.
- **Create Drops delay** — Changing the delay no longer turns the module on.
- **Settings** — A crash while saving can no longer leave a half-written file, and an unreadable one is kept as a copy.

### Changed

- **Admin panel** — Rebuilt: one page per module, live figures, French or English following each player's game language.
- **Commands** — Every module has the same `enabled` and `status` commands.

### Removed

- **Behaviour dispatch** — Measured on 9,300 Create block entities: no gain, so the module, its `dispatch` command and its panel page are gone. Old configs still load fine.

### Added

- **In-game tests** — 18 tests run real Create machines with each patch on and off and compare them tick by tick.

### Performance

- **Spout** — Un objet qui attend sous un Spout incapable de le remplir ne fait plus relire toutes les recettes à chaque tick. Mêmes résultats, même rythme. Interrupteur : `spout`.
- **Factory Gauge** — Plus de réflexion, et rien à faire quand le bridage est éteint.

### Correctifs

- **Correctifs refusés** — Chaque correctif est vérifié au démarrage du serveur. S'il est refusé par Mixin, c'est signalé au lieu d'être affiché comme actif.
- **Réseaux de fluides** — Après un crash évité, la source de fluide est reconstruite : le transfert reprend au lieu de rester bloqué.
- **Create Drops** — Seuls les objets jetés par les machines disparaissent plus tôt. Le butin des joueurs et des mobs garde sa durée normale.
- **Délai de Create Drops** — Changer le délai n'active plus le module.
- **Réglages** — Un crash pendant l'enregistrement ne laisse plus de fichier à moitié écrit, et un fichier illisible est conservé en copie.

### Modifications

- **Panneau d'administration** — Refait : une page par module, chiffres en direct, en français ou en anglais selon la langue du jeu de chaque joueur.
- **Commandes** — Chaque module a les mêmes commandes `enabled` et `status`.

### Retraits

- **Dispatch des behaviours** — Mesuré sur 9 300 block entities Create : aucun gain. Le module, sa commande `dispatch` et sa page du panneau s'en vont. Les anciennes configs se chargent sans souci.

### Ajouts

- **Tests en jeu** — 18 tests font tourner de vraies machines Create avec et sans chaque correctif, et les comparent tick par tick.

---

## [1.4.9] - 2026-12-08

### Fixed

- **Behaviour dispatch** — Mixin rejected the patch at startup, so it never ran. It applies now and the warning is gone.

### Performance

- **Hose Pulley** — One pulley on a big lake cost about 80 µs per tick: it walked 10,000 blocks again every 16 s. Same blocks, same order, same pumping speed, now 2 to 7 µs. Toggle: `hosePulley`.
- **Quiet lakes** — A bottomless lake is only walked again once a fluid really moved in it.
- **Telemetry** — Lighter counters on the per-tick paths, and no more log line every 262,144 idle pipes.

### Added

- **Self-check** — `-Darcadia_patch_create.verifyHosePulley=true` compares every pulley search with Create's own, for test servers.

### Changed

- **Build** — Compiles against Create and Ponder, and the Unix `gradlew` is in the repo.

### Correctifs

- **Dispatch des behaviours** — Mixin refusait ce correctif au démarrage : il n'a jamais tourné. Il s'applique, sans avertissement.

### Performance

- **Hose Pulley** — Une seule sur un grand lac coûtait 80 µs par tick : 10 000 blocs reparcourus toutes les 16 s. Mêmes blocs, même ordre, même débit, pour 2 à 7 µs. Interrupteur : `hosePulley`.
- **Lacs tranquilles** — Un lac sans fond n'est reparcouru que si un fluide y a bougé.
- **Télémétrie** — Compteurs allégés à chaque tick, plus de log toutes les 262 144 passes de tuyau.

### Ajouts

- **Autocontrôle** — `-Darcadia_patch_create.verifyHosePulley=true` compare chaque recherche à celle de Create, sur serveur de test.

### Modifications

- **Compilation** — Compile contre Create et Ponder, `gradlew` Unix dans le dépôt.

---
