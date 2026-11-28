# ajParkour 3

Náhodně generovaný parkur pro lobby. Přepis pluginu [ajParkour](https://www.spigotmc.org/resources/ajparkour.60909/) od ajgeiss0702 (se svolením autora, GPL-3.0) pro potřeby Pokelandu.

Cílí jen na Spigot API 1.21.1 a Javu 21 (běží na Arclightu), ukládá do SQLite a nemá žádné přibalené knihovny. PlaceholderAPI a WorldEdit jsou volitelné.

## Sestavení

```
./gradlew build
```

Jar vznikne v `build/libs/`. Součástí sestavení jsou testy: hranice období, řazení žebříčků, generátor skoků, parsování placeholderů a statistiky nad skutečnou SQLite včetně restartu.

Postup nasazení na server je v [deploy/NASAZENI.md](deploy/NASAZENI.md).

## Placeholdery

`<p>` je `daily`, `weekly` nebo `monthly`, `N` je pořadí od 1.

| Placeholder | Hodnota |
|---|---|
| `%ajpk_<p>_top_name_N%`, `%ajpk_<p>_top_score_N%`, `%ajpk_<p>_top_time_N%` | žebříček nejlepších běhů za období |
| `%ajpk_<p>_highscore%` | nejlepší běh hráče za období |
| `%ajpk_stats_top_name_N%`, `%ajpk_stats_top_score_N%`, `%ajpk_stats_top_time_N%` | žebříček všech dob; s `_<aréna>` na konci jen pro jednu arénu |
| `%ajpk_stats_highscore%`, `%ajpk_stats_highscore_<aréna>%` | rekord hráče |
| `%ajpk_stats_gamesplayed%` | počet her hráče |
| `%ajpk_current%` | skóre v právě běžící hře |
| `%ajpk_jumping%`, `%ajpk_jumping_<aréna>%` | počet hráčů, kteří právě skáčou |

Všechny se čtou z paměti, takže je lze vyhodnocovat z libovolného vlákna a i pro offline hráče.

## Jak je to uvnitř

- `storage/Database` – jeden soubor `parkour.db`, jedno spojení, zápisy ve frontě na vlastním vlákně.
- `stats/StatsService` – všechny statistiky v paměti, načtené při startu; `PeriodBoard` drží nejlepší běh každého hráče za den, týden a měsíc. Zdrojem pravdy je tabulka `runs`, takže žebříčky přežijí restart.
- `game/GameManager` – průběh hry. `JumpGenerator` vybírá další blok a nemá žádnou závislost na serveru, proto jde testovat.
- Položené bloky se zapisují do tabulky `active_blocks` a inventáře hráčů do `pending-inventories/`. Po pádu serveru se podle nich při startu uklidí bloky a hráčům se po připojení vrátí inventář.

## Co proti verzi 2.x chybí

MySQL úložiště, podpora MC 1.8–1.20, automatický updater, bStats, napojení na InfiniteJump, bloky s hlavami hráčů a migrace ze starých formátů dat.
