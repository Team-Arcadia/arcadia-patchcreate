# Arcadia Patch Create

`arcadia-patch-create` is a focused NeoForge performance patch mod for Arcadia's Minecraft 1.21.1 server stack.

It removes redundant work from Create and a few of its addons without changing how any machine behaves. Every
optimization of a Create class can be toggled at runtime, is validated against an exact bytecode fingerprint, and falls
back to the original logic whenever anything is unexpected.

Project links:

- Repository: `https://github.com/Team-Arcadia/arcadia-patchcreate`
- Issues: `https://github.com/Team-Arcadia/arcadia-patchcreate/issues`

## Supported environment

| | |
|---|---|
| Minecraft | `1.21.1` |
| NeoForge | `21.1.221` |
| Create | `6.0.10` |
| Java | `21` |
| Mod version | `1.5.3` |

The optimizations run on a dedicated server only, and players do not need the mod to join: the admin panel uses a vanilla
menu type. Installed on a client, the mod only brings its collision crash guard, and the panel says so.

## Patch set

### Performance

| Patch | What it removes |
|---|---|
| CreateHeatJS metadata cache | A full recipe-list scan on every basin heat check |
| Item Drain lookup reuse | The duplicate recipe lookup inside a single processing call |
| Spout recipe index | The scan of every filling recipe, each tick, for an item waiting under a spout |
| Fluid pipe idle fast-path | The tick of pipes with no pressure and no flow |
| Fluid pipe connection map | Hash-table iteration over a six-entry map, four times per pipe per tick |
| Belt empty fast-path | The tick of belts holding no items |
| Hose Pulley search | The list shuffle and the repeated chunk lookups of every searched block |
| Hose Pulley check replay | The walk of a bottomless body in which no fluid moved since the last check |
| Crafter signal cache | The redstone read of each mechanical crafter, until a neighbour changes |
| Redstone Link notifications | Neighbour updates sent when neither the signal nor the block changed |
| Factory Gauge throttle | Checks of stable gauges while the global throttle is engaged (off by default) |
| Create: Food clicks | The search through every crafting recipe when a deployer or a player clicks a block that Create: Food never converts |
| Create: Food recipe index | The same search on a food block, when no crafting recipe fits the two items |

### Stability

- Reject unreadable or corrupted contraption NBT before Create dereferences it.
- Guard invalid continuous OBB collision manifolds where Create can expose a null axis.
- Guard fluid networks against a capability cache that NeoForge closed for good, then rebuild the source.
- Discard invalid contraption entities on load instead of crashing the server tick.
- Keep a stress gauge alive when its speed changes while it has no network.

### Optional

- Faster despawn for items thrown on the ground by Create machines, off by default. Items dropped by a player or a mob,
  including one killed by a machine, keep their normal lifetime.

## Safety model

Every module answers three separate questions, all visible in the admin panel:

- **configured** - is the switch on?
- **available** - is the target the exact version this patch was written for?
- **applied** - did Mixin really accept the patch? Checked once at server start; a rejected patch is logged as an error.

A module runs only when all three are true and the master switch is on. Each module that changes a Create or addon class
requires an exact SHA-256 match, so a missing addon, a Create update or any unknown bytecode leaves the original logic
untouched. The mod still starts normally. The contraption and collision crash guards, and Create Drops, which only changes
a vanilla class, are not fingerprinted.

An optimization that fails while the server runs hands the call back to the original code, stops until the next start
and says so once in the log. The panel and the startup log give the state of every module: on, off, addon not
installed, unknown version or stopped after an error. An error of Create or of an addon is never hidden.

Recipe metadata and the recipe indexes are keyed per
`RecipeManager`, rebuilt on datapack reload and dropped when the server stops. The indexes only narrow down which recipes
to test: every answer is still computed by the recipes themselves. Per-call frames are cleared in a `finally` block and reset when reopened.

The Hose Pulley also remembers across ticks. A pulley on a body over Create's block threshold
checks every 16 seconds that the body is still that large. The patch records which chunk sections that check read
and counts, per section, the block changes that replace a fluid. While no count moved and every section is still
loaded, the next check waits its usual number of ticks and ends as Create's would, without walking the body.

## Administration

```
/arcadiapatchcreate panel                    open the admin panel
/arcadiapatchcreate status                   state of every module, one per line
/arcadiapatchcreate debug dump               every setting and counter
/arcadiapatchcreate <module> enabled <bool>  toggle a single module
/arcadiapatchcreate <module> status          state and counters of a single module
/arcadiapatchcreate createDrops seconds <n>  despawn delay, does not turn the module on
/arcadiapatchcreate throttle mode <mode>     off | static <interval> | adaptive
/arcadiadiag                                 give the block analysis tool
```

Modules: `belt`, `fluid`, `itemDrain`, `spout`, `hosePulley`, `crafter`, `factoryGauge`, `heatJs`, `redstoneLink`,
`capabilityGuard`, `stressGauge`, `createFood`, `createFoodRecipes`, `createDrops`. `master enabled <bool>` suspends all of them and keeps their settings; the contraption
and collision guards stay on.

The panel and the analysis tool are shown in French or English, following each player's own game language.

`/arcadiadiag` is open to operators and to groups holding `arcadia.patchcreate.diagnose` in LuckPerms. Left-click a Create
machine with the tool to compare its cost with the other machines of its type.

State is persisted to `config/arcadia-patch-create.properties` and reapplied on startup.

The global throttle spaces out the checks of stable Factory Gauges when the server is under load. In `adaptive` mode the interval
follows the measured MSPT at the 35 / 45 / 55 ms steps; `static` uses a fixed interval regardless of load.

## Build

```
./gradlew clean build          (gradlew.bat on Windows)
```

The compiled jar is generated in `build/libs/`.

A development server with the full Create stack is available for validating patches against a real environment:

```
./gradlew runServer
```

Started with `-Darcadia_patch_create.verifyHosePulley=true`, the server runs Create's own fluid search next to the
patched one on the same input and reports any difference in the log and in `debug dump`. It is slower than no
patch at all: keep it for test servers.

Before a release, check that every compatible patch is really applied. The build fails when one is not:

```
./gradlew runSelfCheck
```

Then run the in-game tests. They start a server without a window, build real Create machines, run each one with its
patch on and off, and compare the result. The build fails when a test does:

```
./gradlew runGameTest
```

To run them alongside other mods, put the jars in `run/game-test/mods`. The Create: Food tests run when its jar is there;
it needs a newer NeoForge, so add `-Pneo_version=21.1.268`.

## Repository layout

- `src/main/java/.../bootstrap` - fingerprint validation, decides which mixins apply and records which ones did
- `src/main/java/.../mixin` - the patches themselves
- `src/main/java/.../bridge` - direct accessors to state added by the patches
- `src/main/java/.../runtime` - patch state, counters, configuration persistence
- `src/main/java/.../command`, `.../menu`, `.../debug` - administration surface
- `src/gametest` - in-game tests, never packaged in the released jar

Test procedures, benchmarks and server analysis reports are kept internally and are not published with the mod.

## Validation policy

A patch is merged only when it meets all of the following:

- `runSelfCheck` and `runGameTest` pass
- clean server startup with and without every optional addon
- no gameplay regression: no machine slowed, no reaction delayed, no event missed
- a measured improvement on the targeted hotspot, verified by an A/B profile on the same server
  with the module toggled off and on, corrected against unpatched block types as a baseline
- a narrow blast radius and a documented fallback to the original behaviour

---

# Arcadia Patch Create (français)

`arcadia-patch-create` est un mod NeoForge de correctifs de performance pour les serveurs Minecraft 1.21.1 d'Arcadia.

Il retire du travail inutile à Create et à quelques-uns de ses addons, sans changer le comportement d'aucune machine.
Chaque optimisation s'active et se désactive en jeu, n'est appliquée que sur une empreinte de bytecode exacte, et
laisse la logique d'origine en place au moindre doute.

- Dépôt : `https://github.com/Team-Arcadia/arcadia-patchcreate`
- Tickets : `https://github.com/Team-Arcadia/arcadia-patchcreate/issues`

## Environnement pris en charge

| | |
|---|---|
| Minecraft | `1.21.1` |
| NeoForge | `21.1.221` |
| Create | `6.0.10` |
| Java | `21` |
| Version du mod | `1.5.3` |

Les optimisations tournent sur serveur dédié uniquement, et les joueurs n'ont pas besoin du mod : le panneau
d'administration utilise un type de menu vanilla. Installé sur un client, le mod n'apporte que sa protection contre
les crashs de collision, et le panneau le dit.

## Correctifs

### Performance

| Correctif | Ce qu'il retire |
|---|---|
| Cache des métadonnées CreateHeatJS | Un parcours complet des recettes à chaque test de chaleur d'un bassin |
| Item Drain | La seconde recherche de recette dans un même appel de traitement |
| Index des recettes du Spout | Le parcours de toutes les recettes de remplissage, à chaque tick, pour un objet qui attend sous un Spout |
| Tuyaux au repos | Le tick des tuyaux sans pression ni flux |
| Carte des connexions de tuyau | Le parcours d'une table de hachage pour six entrées, quatre fois par tuyau et par tick |
| Tapis vides | Le tick des tapis qui ne portent rien |
| Factory Gauge | Les contrôles des jauges stables quand le bridage global est actif (désactivé par défaut) |
| Recherche des Hose Pulley | Le décalage de liste et les recherches de chunk répétées pour chaque bloc exploré |
| Rejeu des contrôles de Hose Pulley | Le parcours d'un corps sans fond où aucun fluide n'a bougé depuis le dernier contrôle |
| Signal des Mechanical Crafter | La lecture de redstone des six voisins de chaque crafter à chaque tick |
| Notifications des Redstone Link | Les mises à jour de voisins des liens dont le signal n'a pas changé |
| Clics Create: Food | La recherche dans toutes les recettes d'artisanat quand un déployeur ou un joueur clique sur un bloc que Create: Food ne convertit jamais |
| Index des recettes Create: Food | La même recherche sur un bloc de nourriture, quand aucune recette ne va avec les deux objets |

### Stabilité

- Refuse un NBT de contraption illisible ou corrompu avant que Create ne le lise.
- Protège les collisions OBB continues quand Create expose un axe nul.
- Écarte les entités de contraption invalides au chargement au lieu de planter le tick serveur.
- Survit à un cache de capacité Create périmé au lieu de planter le tick serveur.
- Garde en vie une jauge de stress dont la vitesse change alors qu'elle n'a pas de réseau.

### En option

- Disparition plus rapide des objets jetés au sol par les machines Create, désactivée par défaut. Les objets lâchés par
  un joueur ou un mob, même tué par une machine, gardent leur durée normale.

## Modèle de sécurité

Chaque correctif répond à trois questions, toutes visibles dans le panneau d'administration :

- **configured** : l'interrupteur est-il sur marche ?
- **available** : le bytecode visé correspond-il à son empreinte ?
- **applied** : Mixin a-t-il vraiment accepté le correctif ? Vérifié une fois au démarrage ; un refus est signalé en erreur.

Un correctif qui change une classe de Create ou d'un addon ne s'applique que si elle a exactement le SHA-256 attendu.
Un addon absent, une mise à jour de Create ou un bytecode inconnu laissent la logique d'origine intacte, et le mod
démarre quand même normalement. Les protections contre les crashs de contraption et de collision, et Create Drops qui
ne change qu'une classe vanilla, n'ont pas d'empreinte.

Une optimisation qui échoue pendant que le serveur tourne rend l'appel au code d'origine, s'arrête jusqu'au prochain
démarrage et le dit une fois dans le journal. Le panneau et le journal de démarrage donnent l'état de chaque module :
actif, éteint, addon absent, version inconnue ou arrêté après une erreur. Une erreur de Create ou d'un addon n'est
jamais cachée.

Les métadonnées et les index de recettes sont rangés par `RecipeManager`, reconstruits au rechargement des datapacks et
vidés à l'arrêt du serveur. Les index ne font que réduire les recettes à tester : chaque réponse est toujours calculée
par les recettes elles-mêmes. Les cadres par appel sont vidés dans un bloc `finally` et remis à zéro à la réouverture.

La Hose Pulley garde elle aussi une mémoire entre les ticks. Une Hose Pulley posée sur un corps
au-dessus du seuil de blocs de Create vérifie toutes les 16 secondes que le corps est toujours aussi grand. Le
correctif note quelles sections de chunk ce contrôle a lues et compte, par section, les changements de bloc qui
remplacent un fluide. Tant qu'aucun compteur n'a bougé et que chaque section est encore chargée, le contrôle suivant
attend son nombre de ticks habituel et se termine comme celui de Create, sans parcourir le corps.

## Administration

```
/arcadiapatchcreate panel                    ouvre le panneau d'administration
/arcadiapatchcreate status                   état de chaque module, un par ligne
/arcadiapatchcreate debug dump               rapport d'exécution détaillé
/arcadiapatchcreate <module> enabled <bool>  active ou désactive un module
/arcadiapatchcreate <module> status          état et compteurs d'un module
/arcadiapatchcreate throttle mode <mode>     off | static <intervalle> | adaptive
/arcadiadiag                                 donne l'outil d'analyse de bloc
```

Modules : `belt`, `fluid`, `itemDrain`, `spout`, `hosePulley`, `crafter`, `factoryGauge`, `heatJs`, `redstoneLink`,
`capabilityGuard`, `stressGauge`, `createFood`, `createFoodRecipes`, `createDrops`. `master enabled <bool>` les suspend tous en gardant leurs réglages.

Le panneau et l'outil d'analyse s'affichent en français ou en anglais, selon la langue du jeu de chaque joueur.

L'état est enregistré dans `config/arcadia-patch-create.properties` et réappliqué au démarrage.

Le bridage global espace les inspections passives quand le serveur est chargé. En mode `adaptive`, l'intervalle suit
le MSPT mesuré aux paliers 35 / 45 / 55 ms ; `static` utilise un intervalle fixe quelle que soit la charge.

## Compilation

```
./gradlew clean build          (gradlew.bat sous Windows)
```

Le jar compilé se trouve dans `build/libs/`.

Un serveur de développement avec tout Create permet de valider les correctifs dans un environnement réel :

```
./gradlew runServer
```

Lancé avec `-Darcadia_patch_create.verifyHosePulley=true`, le serveur fait tourner la recherche de fluide de Create
à côté de la version corrigée, sur les mêmes entrées, et signale tout écart dans le log et dans `debug dump`. C'est
plus lent que sans correctif : à garder pour les serveurs de test.

Avant une version, ces deux commandes vérifient que chaque correctif compatible est appliqué, puis comparent de vraies
machines Create avec et sans leur correctif :

```
./gradlew runSelfCheck
./gradlew runGameTest
```

Pour les lancer avec d'autres mods, mets les jars dans `run/game-test/mods`. Les tests Create: Food tournent quand son jar
y est ; il demande un NeoForge plus récent, ajoute donc `-Pneo_version=21.1.268`.

## Organisation du dépôt

- `src/main/java/.../bootstrap` : validation des empreintes, décide quels mixins s'appliquent
- `src/main/java/.../mixin` : les correctifs eux-mêmes
- `src/main/java/.../bridge` : accès directs à l'état de Create, à la place de la réflexion
- `src/main/java/.../runtime` : état des correctifs, compteurs, persistance de la configuration
- `src/main/java/.../command`, `.../menu`, `.../debug` : surface d'administration
- `src/gametest` : tests en jeu, jamais inclus dans le jar publié

Les procédures de test, les benchmarks et les rapports d'analyse de serveurs restent internes et ne sont pas publiés
avec le mod.

## Politique de validation

Un correctif n'est fusionné que s'il remplit toutes ces conditions :

- `runSelfCheck` et `runGameTest` réussissent
- démarrage propre du serveur avec et sans chaque addon optionnel
- aucune régression de gameplay : aucune machine ralentie, aucune réaction retardée, aucun événement manqué
- un gain mesuré sur le point chaud visé, vérifié par un profil A/B sur le même serveur, module désactivé puis activé,
  corrigé par rapport à des types de blocs non corrigés pris comme référence
- un périmètre étroit et un repli documenté vers le comportement d'origine
