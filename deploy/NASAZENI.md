# Nasazení ajParkour 3.0.0 na Pokeland lobby

Čistá instalace: starý plugin, jeho nastavení i všechna hráčská data se smažou, žebříčky začínají od nuly.
Cesty jsou relativní ke kořeni lobby serveru. Celé to trvá pár minut a hodí se to spojit s ranním restartem.

## Co je v balíčku

Složka `plugins/` vedle tohoto souboru se nahrává do kořene serveru tak, jak je:

| Soubor | K čemu |
|---|---|
| `plugins/ajParkour-3.0.0.jar` | nový plugin |
| `plugins/ajParkour/positions.yml` | aréna `parkour`, proti dosavadní rozšířená na západ (x −121 až −56 místo −88 až −56) a s limitem 50 hráčů místo 20 |
| `plugins/DecentHolograms/holograms/parkourleaderboard.yml` | hologram přepnutý na placeholdery `ajpk_*` |

Ostatní soubory (`config.yml`, `messages.yml`, `blocks.yml`, `jumps.yml`, `rewards.yml`, `parkour.db`) si plugin při prvním startu vytvoří sám. Výchozí hodnoty odpovídají tomu, co na lobby běželo 28. 11. 2026, texty jsou česky.

## Postup

1. **Smazat starý board v ajLeaderboards**, dokud server ještě běží. V konzoli dvakrát po sobě do 15 sekund:

   ```
   ajlb remove ajpk_stats_highscore
   ```

   Druhé zadání je potvrzení. Smaže tabulku se starými rekordy v MySQL; jinak by v ní zůstaly hodnoty, které v novém ajParkouru už neexistují. Hologram ji po výměně nepotřebuje.

2. **Zastavit lobby** příkazem `stop` (ne `reload`). Při čistém vypnutí starý ajParkour ukončí běžící hry a vrátí hráčům inventáře.

3. **Smazat starý plugin a všechna jeho data:**
   - `plugins/ajParkour-2.12.11.jar`
   - celou složku `plugins/ajParkour/` (nastavení, `scores.db`, `storage.yml` a 1 653 souborů v `inventories/`)
   - volitelně staré snapshoty žebříčků: `plugins/ajLeaderboards/past-resets/*/ajpk_stats_highscore_*` (402 souborů)

4. **Nahrát obsah složky `plugins/`** z tohoto balíčku do `plugins/` na serveru. Hologram `parkourleaderboard.yml` se přepíše.

5. **Spustit server** a v logu zkontrolovat tyto řádky:

   ```
   [ajParkour]: Enabling ajParkour v3.0.0
   [PlaceholderAPI]: Successfully registered internal expansion: ajpk [3.0.0]
   [ajParkour]: Loaded 1 area(s), 0 player record(s).
   ```

   Ve složce `plugins/ajParkour/` mají být `blocks.yml`, `config.yml`, `jumps.yml`, `messages.yml`, `rewards.yml`, `positions.yml` a `parkour.db`.

6. **Ověřit z konzole:**

   ```
   ajpk areas
   papi parse --null %ajpk_daily_top_name_1%
   ```

   První příkaz vypíše arénu `parkour` s obtížností `BALANCED`, druhý vrátí `---`, dokud nikdo neskákal.

7. **Ověřit ve hře:** `/ajpk start`, pár skoků, spadnout. Na hologramu se má do pár sekund objevit tvé jméno na stránkách Denní, Týdenní i Celkové. Totéž ukáže `/ajpk top daily`. Po dalším restartu serveru tam záznam musí zůstat.

## Co se změnilo pro hráče a adminy

- Denní žebříček se nuluje o půlnoci, týdenní v pondělí, měsíční prvního. Počítá se nejlepší běh hráče v daném období, ne zlepšení rekordu.
- Při shodě skóre vyhrává kratší čas, pak dřívější dosažení.
- AFK hráč je po 60 sekundách ze hry vyřazen (dřív to kvůli chybě nefungovalo).
- Bod se počítá jen při doskoku na blok nebo nad něj, ne při průletu pod ním.
- Aréna je dvakrát širší (66 × 35 × 75 bloků) a pustí najednou 50 hráčů místo 20. Bloky se nepokládají do dráhy cizího ani vlastního skoku.
- Nové placeholdery, `<p>` je `daily`, `weekly` nebo `monthly`:
  `%ajpk_<p>_top_name_N%`, `%ajpk_<p>_top_score_N%`, `%ajpk_<p>_top_time_N%`, `%ajpk_<p>_highscore%`.
  Původní `%ajpk_stats_*%`, `%ajpk_current%` a `%ajpk_jumping%` fungují dál.
- Nový příkaz `/ajpk top daily|weekly|monthly`. `/ajpk reset <hráč>` maže hráče ze všech žebříčků a jde spustit z konzole nebo s oprávněním `ajparkour.reset`.
- Zrušeno: `/ajpk update` (stahoval jar z webu původního autora), MySQL úložiště, podpora MC starších než 1.21.

## Návrat ke staré verzi

Kdo chce pojistku, zkopíruje si před krokem 3 `plugins/ajParkour/`, `plugins/ajParkour-2.12.11.jar` a `plugins/DecentHolograms/holograms/parkourleaderboard.yml` někam mimo složku `plugins/`.

Návrat: zastavit server, smazat `plugins/ajParkour-3.0.0.jar` a `plugins/ajParkour/`, vrátit zálohu, spustit a v konzoli zadat `ajlb add ajpk_stats_highscore`. Smazaný board v ajLeaderboards se tím neobnoví; naplní se znovu, až se hráči připojí.

## Upgrade ajLeaderboards na 2.11.0

S tímto nasazením nesouvisí a může proběhnout kdykoli zvlášť. Nový ajParkour byl s verzí 2.11.0-b339 otestován. Při prvním startu si 2.11.0 upraví tabulky `ajlb_*` v MySQL (nový sloupec `last_updated`), takže je předtím zálohuj. Pokud stejnou databázi a prefix používá i ajLeaderboards na hlavním serveru, upgraduj oba najednou.
