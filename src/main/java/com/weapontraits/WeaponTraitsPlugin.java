package com.weapontraits;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;
import java.util.stream.Collectors;

public final class WeaponTraitsPlugin extends JavaPlugin implements Listener, TabExecutor {
    private final Random random = new Random();
    private NamespacedKey weaponKey;
    private NamespacedKey levelKey;
    private NamespacedKey damageKey;

    private enum Weapon {
        SWORD("Sword", Material.DIAMOND_SWORD),
        AXE("Axe", Material.DIAMOND_AXE),
        SPEAR("Spear", Material.DIAMOND_SPEAR),
        // Vanilla has no diamond mace or diamond trident item variants.
        MACE("Mace", Material.MACE),
        TRIDENT("Trident", Material.TRIDENT);

        final String display;
        final Material baseMaterial;
        Weapon(String display, Material baseMaterial) {
            this.display = display;
            this.baseMaterial = baseMaterial;
        }

        static Weapon parse(String input) {
            return valueOf(input.toUpperCase(Locale.ROOT));
        }
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        weaponKey = new NamespacedKey(this, "weapon");
        levelKey = new NamespacedKey(this, "weapon_level");
        damageKey = new NamespacedKey(this, "trait_damage");
        getServer().getPluginManager().registerEvents(this, this);

        Objects.requireNonNull(getCommand("about")).setExecutor((sender, command, label, args) -> {
            sender.sendMessage("§8§m--------------------------------");
            sender.sendMessage("§6§lWeaponTraitsSMP");
            sender.sendMessage("§7This mod was made by §e§lJestire§7.");
            sender.sendMessage("§8§m--------------------------------");
            return true;
        });

        Objects.requireNonNull(getCommand("weapontraitssmp")).setExecutor(this);
        Objects.requireNonNull(getCommand("weapontraitssmp")).setTabCompleter(this);

        for (Player player : Bukkit.getOnlinePlayers()) ensureAssigned(player);

        // Cosmetic rain is sent only to the player who owns a level 3+ Trident trait.
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (getWeapon(player) != Weapon.TRIDENT || getLevel(player) < 3) continue;
                Location aboveHead = player.getLocation().add(0, 2.0, 0);
                player.spawnParticle(Particle.FALLING_WATER, aboveHead, 18, 0.45, 0.65, 0.45, 0.01);
                player.spawnParticle(Particle.DRIPPING_WATER, aboveHead, 8, 0.4, 0.35, 0.4, 0.01);
            }
        }, 10L, 10L);

        getLogger().info("WeaponTraitsSMP enabled.");
    }

    @Override
    public void onDisable() {
        saveConfig();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        ensureAssigned(event.getPlayer());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        // Remove only this plugin's tagged weapon from the drops list.
        event.getDrops().removeIf(this::isTraitWeapon);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        if (!getConfig().getBoolean("restore-on-respawn", true)) return;
        Bukkit.getScheduler().runTask(this, () -> {
            Player player = event.getPlayer();
            Weapon weapon = getWeapon(player);
            if (weapon != null && !hasTraitWeapon(player)) {
                giveWeapon(player, weapon, getLevel(player));
            }
        });
    }

    @EventHandler
    public void capMaceDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player attacker)) return;
        ItemStack held = attacker.getInventory().getItemInMainHand();
        if (!isTraitWeapon(held)) return;
        String trait = held.getItemMeta().getPersistentDataContainer()
                .get(weaponKey, PersistentDataType.STRING);
        if (!"MACE".equals(trait)) return;

        // Bukkit damage is measured in health points: 14 points = 7 full hearts.
        if (event.getDamage() > 14.0) event.setDamage(14.0);
    }

    @EventHandler
    public void onKill(PlayerDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer == null || killer.equals(event.getEntity())) return;

        Weapon weapon = getWeapon(killer);
        if (weapon == null) return;

        int oldLevel = getLevel(killer);
        int maxLevel = Math.max(1, getConfig().getInt("max-level", 30));
        int newLevel = Math.min(maxLevel, oldLevel + 1);
        if (newLevel == oldLevel) {
            killer.sendMessage("§cYour " + weapon.display + " is already at max level " + maxLevel + "!");
            return;
        }

        setLevel(killer, newLevel);
        updateWeapon(killer, weapon, newLevel);
        killer.sendTitle("§6WEAPON LEVEL UP!", "§e" + weapon.display + " §7Level §a" + newLevel, 5, 35, 10);
        killer.playSound(killer.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.3f);
        killer.sendMessage("§aKill confirmed! Your " + weapon.display + " is now level §e" + newLevel + "§a.");

        if ((weapon == Weapon.SWORD || weapon == Weapon.AXE) && newLevel == 5) {
            killer.sendTitle("§d§lNETHERITE UPGRADE!", "§eYour " + weapon.display + " is now Netherite!", 5, 50, 15);
            killer.playSound(killer.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1.2f);
            killer.spawnParticle(Particle.TOTEM_OF_UNDYING, killer.getLocation().add(0, 1, 0), 30, 0.5, 0.8, 0.5, 0.1);
        }
    }

    private void ensureAssigned(Player player) {
        Weapon current = getWeapon(player);
        if (current != null) {
            if (!hasTraitWeapon(player)) giveWeapon(player, current, getLevel(player));
            return;
        }

        Weapon chosen = Weapon.values()[random.nextInt(Weapon.values().length)];
        setWeapon(player, chosen);
        setLevel(player, 0);
        rollAnimation(player, chosen);
    }

    private void rollAnimation(Player player, Weapon chosen) {
        Weapon[] options = Weapon.values();
        ItemDisplay[] displays = new ItemDisplay[options.length];

        for (int i = 0; i < options.length; i++) {
            final int slot = i;
            displays[i] = player.getWorld().spawn(ringLocation(player, i, options.length), ItemDisplay.class, display -> {
                display.setItemStack(new ItemStack(options[slot].baseMaterial));
                display.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
                display.setGlowing(false);
                display.setCustomName("§f" + options[slot].display);
                display.setCustomNameVisible(true);
                display.setPersistent(false);
            });
        }

        int duration = Math.max(20, getConfig().getInt("roll-duration-ticks", 60));
        new BukkitRunnable() {
            int elapsed = 0;
            int selected = 0;
            int wait = 0;
            int interval = 2;

            @Override
            public void run() {
                if (!player.isOnline() || elapsed >= duration) {
                    removeDisplays(displays);
                    if (player.isOnline()) {
                        player.sendTitle("§6§l" + chosen.display.toUpperCase(Locale.ROOT), "§aTHIS IS YOUR WEAPON!", 10, 60, 20);
                        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
                        player.spawnParticle(Particle.TOTEM_OF_UNDYING, player.getLocation().add(0, 1, 0), 35, 0.6, 0.8, 0.6, 0.15);
                        giveWeapon(player, chosen, 0);
                    }
                    cancel();
                    return;
                }

                for (int i = 0; i < displays.length; i++) {
                    ItemDisplay display = displays[i];
                    if (display == null || !display.isValid()) continue;
                    display.teleport(ringLocation(player, i, options.length));
                    display.setGlowing(i == selected);
                    display.setCustomName((i == selected ? "§e§l▶ " : "§7") + options[i].display);
                }

                wait += 2;
                if (wait >= interval) {
                    wait = 0;
                    selected = (selected + 1) % options.length;
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f,
                            0.8f + (float) elapsed / duration);
                    double progress = (double) elapsed / duration;
                    interval = progress < 0.55 ? 2 : progress < 0.78 ? 4 : progress < 0.92 ? 6 : 10;
                }
                elapsed += 2;
            }
        }.runTaskTimer(this, 0L, 2L);
    }

    private void removeDisplays(ItemDisplay[] displays) {
        for (ItemDisplay display : displays) {
            if (display != null && display.isValid()) display.remove();
        }
    }

    private Location ringLocation(Player player, int index, int count) {
        double angle = (Math.PI * 2.0 * index / count) - Math.PI / 2.0;
        double radius = 2.0;
        return player.getLocation().clone().add(Math.cos(angle) * radius, 1.25, Math.sin(angle) * radius);
    }

    private void giveWeapon(Player player, Weapon weapon, int level) {
        ItemStack item = createWeapon(weapon, level);
        HashMap<Integer, ItemStack> leftovers = player.getInventory().addItem(item);
        leftovers.values().forEach(leftover -> player.getWorld().dropItemNaturally(player.getLocation(), leftover));
    }

    private void removeTraitWeapons(Player player) {
        PlayerInventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack item = inventory.getItem(slot);
            if (isTraitWeapon(item)) inventory.setItem(slot, null);
        }
    }

    private void updateWeapon(Player player, Weapon weapon, int level) {
        PlayerInventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack item = inventory.getItem(slot);
            if (isTraitWeapon(item)) {
                inventory.setItem(slot, createWeapon(weapon, level));
                return;
            }
        }
        giveWeapon(player, weapon, level);
    }

    private Material materialFor(Weapon weapon, int level) {
        if (level >= 5 && weapon == Weapon.SWORD) return Material.NETHERITE_SWORD;
        if (level >= 5 && weapon == Weapon.AXE) return Material.NETHERITE_AXE;
        return weapon.baseMaterial;
    }

    private ItemStack createWeapon(Weapon weapon, int level) {
        ItemStack item = new ItemStack(materialFor(weapon, level));
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName("§6§l" + weapon.display + " §8[§eLevel " + level + "§8]");
        meta.getPersistentDataContainer().set(weaponKey, PersistentDataType.STRING, weapon.name());
        meta.getPersistentDataContainer().set(levelKey, PersistentDataType.INTEGER, level);

        double bonusDamage = level * getConfig().getDouble("damage-per-level", 0.5);
        meta.getPersistentDataContainer().set(damageKey, PersistentDataType.DOUBLE, bonusDamage);
        if (bonusDamage > 0) {
            AttributeModifier modifier = new AttributeModifier(
                    new NamespacedKey(this, "level_damage"), bonusDamage,
                    AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND);
            meta.addAttributeModifier(Attribute.ATTACK_DAMAGE, modifier);
        }

        // Trait-specific enchantments are reapplied whenever the weapon is updated.
        if (weapon == Weapon.TRIDENT) {
            meta.addEnchant(org.bukkit.enchantments.Enchantment.IMPALING, 2, true);
        }
        if (weapon == Weapon.MACE) {
            if (level >= 3) {
                meta.addEnchant(org.bukkit.enchantments.Enchantment.DENSITY,
                        level >= 10 ? 4 : 2, true);
            }
            if (level >= 5) {
                meta.addEnchant(org.bukkit.enchantments.Enchantment.WIND_BURST, 1, true);
            }
        }

        String tierNote = (level >= 5 && (weapon == Weapon.SWORD || weapon == Weapon.AXE))
                ? "§dNetherite tier unlocked!" : "§7Diamond tier";
        if (weapon == Weapon.MACE || weapon == Weapon.TRIDENT) tierNote = "§7Vanilla weapon";
        List<String> lore = new ArrayList<>();
        lore.add("§7Your assigned weapon.");
        lore.add("§7Kills: §e" + level);
        lore.add("§7Bonus damage: §c+" + String.format(Locale.US, "%.1f", bonusDamage));
        if (weapon == Weapon.TRIDENT) {
            lore.add("§bImpaling II");
            if (level >= 3) lore.add("§bPersonal rain effect active");
        }
        if (weapon == Weapon.MACE) {
            lore.add("§cMaximum hit damage: 7 hearts");
            if (level >= 3) lore.add("§bDensity " + (level >= 10 ? "IV" : "II"));
            if (level >= 5) lore.add("§bWind Burst I");
        }
        lore.add(tierNote);
        lore.add("§8Weapon Traits SMP");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private boolean isTraitWeapon(ItemStack item) {
        return item != null && !item.getType().isAir() && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(weaponKey, PersistentDataType.STRING);
    }

    private boolean hasTraitWeapon(Player player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (isTraitWeapon(item)) return true;
        }
        return false;
    }

    private Weapon getWeapon(Player player) {
        String name = getConfig().getString("players." + player.getUniqueId() + ".weapon");
        if (name == null) return null;
        try {
            return Weapon.valueOf(name);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private int getLevel(Player player) {
        return getConfig().getInt("players." + player.getUniqueId() + ".level", 0);
    }

    private void setWeapon(Player player, Weapon weapon) {
        getConfig().set("players." + player.getUniqueId() + ".weapon", weapon.name());
        saveConfig();
    }

    private void setLevel(Player player, int level) {
        getConfig().set("players." + player.getUniqueId() + ".level", level);
        saveConfig();
    }

    private Player findPlayer(CommandSender sender, String name) {
        Player target = Bukkit.getPlayerExact(name);
        if (target == null) sender.sendMessage("§cPlayer '" + name + "' must be online.");
        return target;
    }

    private boolean requireAdmin(CommandSender sender) {
        if (sender.hasPermission("weapontraits.admin")) return true;
        sender.sendMessage("§cYou need the weapontraits.admin permission.");
        return false;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player player) {
                Weapon weapon = getWeapon(player);
                sender.sendMessage("§6Your weapon: §e" + (weapon == null ? "Not assigned" : weapon.display)
                        + " §7| §6Level: §e" + getLevel(player));
            } else {
                sender.sendMessage("§eUsage: /weapontraitsSMP <reroll|set|give|reload>");
            }
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("reload")) {
            if (!requireAdmin(sender)) return true;
            reloadConfig();
            sender.sendMessage("§aWeaponTraitsSMP config reloaded.");
            return true;
        }

        if (!requireAdmin(sender)) return true;

        if (sub.equals("reroll")) {
            if (args.length != 2) return usage(sender);
            Player target = findPlayer(sender, args[1]);
            if (target == null) return true;
            Weapon chosen = Weapon.values()[random.nextInt(Weapon.values().length)];
            removeTraitWeapons(target);
            setWeapon(target, chosen);
            setLevel(target, 0);
            rollAnimation(target, chosen);
            sender.sendMessage("§aRerolled " + target.getName() + " to a random weapon.");
            return true;
        }

        if (sub.equals("set")) {
            if (args.length < 4) return usage(sender);
            String setting = args[1].toLowerCase(Locale.ROOT);
            Player target = findPlayer(sender, args[2]);
            if (target == null) return true;

            if (setting.equals("weapon")) {
                Weapon chosen;
                try {
                    chosen = Weapon.parse(args[3]);
                } catch (IllegalArgumentException exception) {
                    sender.sendMessage("§cWeapon must be sword, axe, spear, mace, or trident.");
                    return true;
                }
                removeTraitWeapons(target);
                setWeapon(target, chosen);
                giveWeapon(target, chosen, getLevel(target));
                sender.sendMessage("§aSet " + target.getName() + "'s weapon to " + chosen.display + ".");
                target.sendMessage("§aAn admin assigned you the " + chosen.display + " trait.");
                return true;
            }

            if (setting.equals("level")) {
                int requested;
                try {
                    requested = Integer.parseInt(args[3]);
                } catch (NumberFormatException exception) {
                    sender.sendMessage("§cLevel must be a whole number.");
                    return true;
                }
                int max = Math.max(1, getConfig().getInt("max-level", 30));
                int newLevel = Math.max(0, Math.min(max, requested));
                Weapon current = getWeapon(target);
                if (current == null) {
                    sender.sendMessage("§cThat player does not have a weapon trait yet.");
                    return true;
                }
                setLevel(target, newLevel);
                updateWeapon(target, current, newLevel);
                sender.sendMessage("§aSet " + target.getName() + "'s weapon level to " + newLevel + ".");
                target.sendMessage("§aYour weapon level was set to §e" + newLevel + "§a.");
                return true;
            }
            return usage(sender);
        }

        if (sub.equals("give")) {
            if (args.length != 2 && args.length != 3) return usage(sender);
            Player target = findPlayer(sender, args[1]);
            if (target == null) return true;
            Weapon weapon = getWeapon(target);
            if (args.length == 3) {
                try {
                    weapon = Weapon.parse(args[2]);
                } catch (IllegalArgumentException exception) {
                    sender.sendMessage("§cWeapon must be sword, axe, spear, mace, or trident.");
                    return true;
                }
                removeTraitWeapons(target);
                setWeapon(target, weapon);
            }
            if (weapon == null) {
                sender.sendMessage("§cThat player has no assigned weapon. Use /weapontraitsSMP give <player> <weapon>.");
                return true;
            }
            giveWeapon(target, weapon, getLevel(target));
            sender.sendMessage("§aGave " + weapon.display + " to " + target.getName() + ".");
            return true;
        }

        return usage(sender);
    }

    private boolean usage(CommandSender sender) {
        sender.sendMessage("§eWeaponTraitsSMP commands:");
        sender.sendMessage("§f/weapontraitsSMP reroll <player>");
        sender.sendMessage("§f/weapontraitsSMP set weapon <player> <sword|axe|spear|mace|trident>");
        sender.sendMessage("§f/weapontraitsSMP set level <player> <level>");
        sender.sendMessage("§f/weapontraitsSMP give <player> [weapon]");
        sender.sendMessage("§f/weapontraitsSMP reload");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) return partial(List.of("reroll", "set", "give", "reload"), args[0]);
        if (args.length == 2 && args[0].equalsIgnoreCase("set")) return partial(List.of("weapon", "level"), args[1]);
        if ((args.length == 2 && (args[0].equalsIgnoreCase("reroll") || args[0].equalsIgnoreCase("give")))
                || (args.length == 3 && args[0].equalsIgnoreCase("set"))) {
            return partial(Bukkit.getOnlinePlayers().stream().map(Player::getName).collect(Collectors.toList()), args[args.length - 1]);
        }
        if ((args.length == 3 && args[0].equalsIgnoreCase("give"))
                || (args.length == 4 && args[0].equalsIgnoreCase("set") && args[1].equalsIgnoreCase("weapon"))) {
            return partial(List.of("sword", "axe", "spear", "mace", "trident"), args[args.length - 1]);
        }
        return Collections.emptyList();
    }

    private List<String> partial(List<String> choices, String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        return choices.stream().filter(choice -> choice.toLowerCase(Locale.ROOT).startsWith(lower)).collect(Collectors.toList());
    }
}
