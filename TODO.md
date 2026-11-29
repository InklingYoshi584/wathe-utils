## Todo

- [ ] back to lobby during spectate #p2
- [ ] SPECTATE cca and custom cca fade with wathe black screen(when game starts) #p1

## Doing

## Done

- [x] don't give players map effect items on warmup — the ready item is withheld from anyone on the roster from the paste until the round ends, so the spectate action cannot be used during the start window

- [x] URGENT: steel doors were closed immediately #p1 — the jam ran right after the paste, so the doors were shut while players were still boarding; the lock now applies when Wathe really starts the round, and the per-second refresh no longer closes a door somebody opened
- [x] Don't affect players who won't be in game when game starts #p2 — a lobby resident is reported as not playing, so Wathe neither pulls, spectator-kicks nor kills them; the client drops the train fog, snow and scenery for anyone outside the play area plus 100 blocks
- [x] WARMUP: spread from center w same dist #p1
- [x] SPECTATE: cca component below timer #p1
- [x] FIX: Players get TPed again on round start #p1 #urgent
- [x] FIX: outside train noise while inside the carriage (Wathe re-set speed 130 at start) #urgent
- [x] Auto Ready #p1 — per-player toggle, off by default; stays queued every round while on, tooltip + /wathe_utils ready
