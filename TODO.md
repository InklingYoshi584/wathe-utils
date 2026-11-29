## Todo

## Doing

## Done

- [x] idle cooldown seconds doesn't werk — measured on the dev server: `COOLDOWN secondsLeft` ran 9→0 with `idleCooldownSeconds: 10`, and 37→25 after setting 40 and `/wathe_utils reload`. The value works; the old wiki said the config was re-read every tick, so editing it without a reload looked like the key doing nothing. Docs now say the file is read at startup and on reload.

- [x] Can't upload images for icon and background despite correct path

- [x] don't give players map effect items on warmup — the ready item is withheld from anyone on the roster from the paste until the round ends, so the spectate action cannot be used during the start window

- [x] REDESIGN: map voting #p1 — result card and 5 s wait done; the ballot itself is unchanged

- [x] URGENT: steel doors were closed immediately #p1 — the jam ran right after the paste, so the doors were shut while players were still boarding; the lock now applies when Wathe really starts the round, and the per-second refresh no longer closes a door somebody opened

- [x] Don't affect players who won't be in game when game starts #p2 — a lobby resident is reported as not playing, so Wathe neither pulls, spectator-kicks nor kills them; the client drops the train fog, snow and scenery for anyone outside the play area plus 100 blocks

- [x] back to lobby during spectate #p2 need to disable map effect for players outside of game/not spectating

- [x] URGENT: players can use spectate item when round starts and before the item gets removed #p1

- [x] URGENT: game tps players on round start and also plays win_piano sound #p1

- [x] SPECTATE cca and custom cca fade with wathe black screen(when game starts) #p1

- [x] WARMUP: spread from center w same dist #p1

- [x] SPECTATE: cca component below timer #p1

- [x] FIX: Players get TPed again on round start #p1 #urgent

- [x] FIX: outside train noise while inside the carriage (Wathe re-set speed 130 at start) #urgent

- [x] Auto Ready #p1 — per-player toggle, off by default; stays queued every round while on, tooltip + /wathe_utils ready
