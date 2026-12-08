# Changelog

All notable changes to Arcadia Patch Create are documented here.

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

- **Dispatch des behaviours** — Mixin refusait le correctif au démarrage, il n'a donc jamais tourné. Il s'applique maintenant et l'avertissement a disparu.

### Performance

- **Hose Pulley** — Une seule sur un grand lac coûtait environ 80 µs par tick : elle reparcourait 10 000 blocs toutes les 16 s. Mêmes blocs, même ordre, même débit, maintenant 2 à 7 µs. Interrupteur : `hosePulley`.
- **Lacs tranquilles** — Un lac sans fond n'est reparcouru que si un fluide y a vraiment bougé.
- **Télémétrie** — Compteurs allégés sur les chemins pris à chaque tick, et plus de ligne de log toutes les 262 144 passes de tuyau au repos.

### Ajouts

- **Autocontrôle** — `-Darcadia_patch_create.verifyHosePulley=true` compare chaque recherche de Hose Pulley à celle de Create, pour les serveurs de test.

### Modifications

- **Compilation** — Le mod compile contre Create et Ponder, et le `gradlew` Unix est dans le dépôt.

---
