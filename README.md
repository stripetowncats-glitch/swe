# WeaponTraitsSMP

Paper 1.21.11 plugin. **Made by Jestire.**

## Weapon-specific abilities

- Trident: Impaling II from level 0. At level 3+, the owner sees a personal rain particle effect above their head; it is sent only to that player and does not change world weather.
- Mace: hit damage is capped at 14 health points (7 full hearts). At level 3 it gains Density II; at level 5 it gains Wind Burst I; at level 10 Density becomes IV while Wind Burst I remains.
- Enchantments are applied to the plugin's tagged weapon and refreshed as its level changes.

## Features
- First-time players are randomly assigned Sword, Axe, Spear, Mace, or Trident.
- A ring of vanilla item displays surrounds the player during the selection animation; a glowing highlight cycles through the weapons and slows before revealing the winner.
- Every player kill adds one level to the assigned weapon, up to `max-level`.
- Each level adds configurable bonus attack damage to the assigned weapon.
- The trait weapon is removed from death drops and restored on respawn; other inventory items drop normally.
- Sword, Axe, and Spear start as diamond-tier items. Sword and Axe upgrade to Netherite at level 5.
- Mace and Trident use their original vanilla item forms because vanilla Minecraft has no diamond Mace or diamond Trident variants.
- Weapon and level are saved per player.
- `/about` says the plugin was made by Jestire.

## Requirements
- Paper 1.21.11
- Java 21

## GitHub Actions build
1. Put the contents of this project at the root of your GitHub repository (`pom.xml`, `src/`, `.github/`, etc.).
2. Open **Actions** and select **Build Paper plugin**.
3. Run the workflow, or push a commit to `main`/`master`.
4. Download the `WeaponTraitsSMP` artifact from the completed run.
5. Put the JAR in the Paper server's `plugins` folder and restart.

## Commands
- `/weapontraitsSMP` — show your weapon and level.
- `/weapontraitsSMP reroll <player>` — randomly assign a new weapon and reset level to 0.
- `/weapontraitsSMP set weapon <player> <sword|axe|spear|mace|trident>` — assign a weapon while preserving level.
- `/weapontraitsSMP set level <player> <level>` — set level (clamped between 0 and max-level).
- `/weapontraitsSMP give <player>` — give their assigned weapon again.
- `/weapontraitsSMP give <player> <weapon>` — assign and give the specified weapon.
- `/weapontraitsSMP reload` — reload config.
- `/about` — creator credit.

All `/weapontraitsSMP` management commands (reroll, set, give, reload) require `weapontraits.admin`, which defaults to operators.

## Configuration
After first start, edit `plugins/WeaponTraitsSMP/config.yml`:
- `max-level`: maximum level (default 30)
- `damage-per-level`: extra attack damage per level (default 0.5)
- `roll-duration-ticks`: roll animation length (default 60 ticks)
- `restore-on-respawn`: restore trait weapon after death (default true)

Build locally with `mvn clean package`; the JAR is written to `target/`.
