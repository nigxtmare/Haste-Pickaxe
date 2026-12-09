package com.nigxtmare.hastepickaxe;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class HastePickaxe extends JavaPlugin implements Listener {

    /** How long (ms) after the last mining action the player still counts as "using" the pickaxe. */
    private static final long ACTIVE_WINDOW_MS = 500;
    /** Haste II = amplifier 1. */
    private static final int HASTE_AMPLIFIER = 1;
    /** Short duration, refreshed constantly, so it vanishes right after you stop. */
    private static final int EFFECT_DURATION_TICKS = 12;

    private NamespacedKey pickaxeKey;
    private final Map<UUID, Long> lastMining = new HashMap<>();
    private final Set<UUID> hasted = new HashSet<>();

    @Override
    public void onEnable() {
        pickaxeKey = new NamespacedKey(this, "haste_pickaxe");
        Bukkit.getPluginManager().registerEvents(this, this);

        // Runs every 2 ticks: grants or removes haste depending on hand + mining state
        Bukkit.getScheduler().runTaskTimer(this, this::tick, 0L, 2L);
        getLogger().info("HastePickaxe enabled.");
    }

    @Override
    public void onDisable() {
        for (UUID id : hasted) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.removePotionEffect(PotionEffectType.HASTE);
        }
        hasted.clear();
        lastMining.clear();
    }

    // ---------------------------------------------------------------- item

    private ItemStack createPickaxe() {
        ItemStack item = new ItemStack(Material.NETHERITE_PICKAXE);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + "Haste Pickaxe");
        meta.setLore(Arrays.asList(
                ChatColor.GRAY + "Hold in your main hand and mine",
                ChatColor.GRAY + "to gain " + ChatColor.YELLOW + "Haste II" + ChatColor.GRAY + "."
        ));
        meta.setUnbreakable(true);
        meta.setEnchantmentGlintOverride(true);
        meta.getPersistentDataContainer().set(pickaxeKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    private boolean isHastePickaxe(ItemStack item) {
        if (item == null || item.getType() == Material.AIR || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(pickaxeKey, PersistentDataType.BYTE);
    }

    // ---------------------------------------------------------------- mining detection

    private void markMining(Player player) {
        lastMining.put(player.getUniqueId(), System.currentTimeMillis());
    }

    @EventHandler
    public void onBlockDamage(BlockDamageEvent event) {
        Player p = event.getPlayer();
        if (isHastePickaxe(p.getInventory().getItemInMainHand())) markMining(p);
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        Player p = event.getPlayer();
        if (isHastePickaxe(p.getInventory().getItemInMainHand())) markMining(p);
    }

    /** Fires repeatedly while holding left click on a block (arm swing). */
    @EventHandler
    public void onSwing(PlayerAnimationEvent event) {
        if (event.getAnimationType() != PlayerAnimationType.ARM_SWING) return;
        Player p = event.getPlayer();
        if (!isHastePickaxe(p.getInventory().getItemInMainHand())) return;
        if (p.getTargetBlockExact(6) == null) return; // must be swinging at a block
        markMining(p);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        lastMining.remove(id);
        hasted.remove(id);
    }

    // ---------------------------------------------------------------- effect handling

    private void tick() {
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            Long last = lastMining.get(id);
            boolean mining = last != null && (now - last) <= ACTIVE_WINDOW_MS;
            boolean eligible = mining && isHastePickaxe(p.getInventory().getItemInMainHand());

            if (eligible) {
                p.addPotionEffect(new PotionEffect(
                        PotionEffectType.HASTE, EFFECT_DURATION_TICKS, HASTE_AMPLIFIER,
                        false, false, true), true);
                hasted.add(id);
            } else if (hasted.remove(id)) {
                p.removePotionEffect(PotionEffectType.HASTE);
            }
        }
    }

    // ---------------------------------------------------------------- command

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("hastepickaxe")) return false;

        if (!sender.hasPermission("hastepickaxe.give")) {
            sender.sendMessage(ChatColor.RED + "You don't have permission to do that.");
            return true;
        }

        Player target;
        if (args.length >= 1) {
            target = Bukkit.getPlayerExact(args[0]);
            if (target == null) {
                sender.sendMessage(ChatColor.RED + "Player not found: " + args[0]);
                return true;
            }
        } else if (sender instanceof Player) {
            target = (Player) sender;
        } else {
            sender.sendMessage(ChatColor.RED + "Usage: /hastepickaxe <player>");
            return true;
        }

        Map<Integer, ItemStack> leftover = target.getInventory().addItem(createPickaxe());
        for (ItemStack extra : leftover.values()) {
            target.getWorld().dropItemNaturally(target.getLocation(), extra);
        }
        sender.sendMessage(ChatColor.GREEN + "Gave the Haste Pickaxe to " + target.getName() + ".");
        if (target != sender) {
            target.sendMessage(ChatColor.GOLD + "You received the Haste Pickaxe!");
        }
        return true;
    }
}
