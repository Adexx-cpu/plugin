package me.smp.staff;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class StaffMode implements Listener, CommandExecutor {

    private final StaffPlugin plugin;
    private final NamespacedKey toolKey;
    private final Map<UUID, PermissionAttachment> active = new HashMap<>();
    private final Set<UUID> vanished = new HashSet<>();

    StaffMode(StaffPlugin plugin) {
        this.plugin = plugin;
        this.toolKey = new NamespacedKey(plugin, "vanish_tool");
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        plugin.getCommand("staffmode").setExecutor(this);
    }

    // Saved to disk so items survive a crash
    private File file(Player player) {
        return new File(plugin.getDataFolder(), "staffmode/" + player.getUniqueId() + ".yml");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) return say(sender, "Players only.");
        if (active.containsKey(player.getUniqueId())) {
            disable(player);
        } else if (!player.hasPermission("staff.mod")) {
            say(player, "You can't do that.");
        } else {
            enable(player);
        }
        return true;
    }

    private void enable(Player player) {
        player.closeInventory();

        File file = file(player);
        if (file.exists()) {
            say(player, "You still have saved items. Rejoin to get them back first.");
            return;
        }
        YamlConfiguration data = new YamlConfiguration();
        data.set("gamemode", player.getGameMode().name());
        data.set("items", Arrays.asList(player.getInventory().getContents()));
        try {
            data.save(file);
        } catch (IOException e) {
            say(player, "Couldn't save your inventory, so staff mode wasn't turned on.");
            return;
        }

        player.getInventory().clear();
        player.getInventory().setItem(8, tool());
        player.setGameMode(GameMode.CREATIVE);

        PermissionAttachment attachment = player.addAttachment(plugin);
        attachment.setPermission("worldedit.*", true);
        active.put(player.getUniqueId(), attachment);
        player.updateCommands();
        say(player, "Staff mode ON");
    }

    @SuppressWarnings("unchecked")
    private void restore(Player player) {
        File file = file(player);
        if (!file.exists()) return;

        YamlConfiguration data = YamlConfiguration.loadConfiguration(file);
        List<ItemStack> items = (List<ItemStack>) data.getList("items");
        if (items == null) {
            plugin.getLogger().warning("Could not read " + file.getName());
            return;
        }
        player.setItemOnCursor(null);
        player.getInventory().setContents(items.toArray(new ItemStack[0]));
        player.setGameMode(GameMode.valueOf(data.getString("gamemode", "SURVIVAL")));
        player.setFallDistance(0);
        file.delete();
    }

    private void disable(Player player) {
        player.closeInventory();
        if (vanished.contains(player.getUniqueId())) toggleVanish(player);
        PermissionAttachment attachment = active.remove(player.getUniqueId());
        if (attachment != null) player.removeAttachment(attachment);
        restore(player);
        player.updateCommands();
        say(player, "Staff mode OFF");
    }

    private ItemStack tool() {
        ItemStack item = new ItemStack(Material.BARRIER);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("Toggle Vanish", NamedTextColor.AQUA));
        meta.getPersistentDataContainer().set(toolKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    private boolean isTool(ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(toolKey, PersistentDataType.BYTE);
    }

    private boolean inStaffMode(Player player) {
        return active.containsKey(player.getUniqueId());
    }

    private void toggleVanish(Player player) {
        boolean hide = vanished.add(player.getUniqueId());
        if (!hide) vanished.remove(player.getUniqueId());

        for (Player other : Bukkit.getOnlinePlayers()) {
            if (other.equals(player)) continue;
            if (!hide) other.showPlayer(plugin, player);
            else if (!other.hasPermission("staff.mod")) other.hidePlayer(plugin, player);
        }
        say(player, hide ? "You are now vanished." : "You are visible again.");
    }

    @EventHandler
    public void onUse(PlayerInteractEvent event) {
        if (!isTool(event.getItem())) return;
        event.setCancelled(true);
        Action action = event.getAction();
        boolean rightClick = action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK;
        if (rightClick && event.getHand() == EquipmentSlot.HAND && inStaffMode(event.getPlayer())) {
            toggleVanish(event.getPlayer());
        }
    }

    // The next few stop the barrier moving, and stop creative items leaving staff mode
    @EventHandler
    public void onPlace(BlockPlaceEvent event) {
        if (isTool(event.getItemInHand())) event.setCancelled(true);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !inStaffMode(player)) return;
        if (isTool(event.getCurrentItem()) || isTool(event.getCursor()) || event.getHotbarButton() == 8) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent event) {
        if (isTool(event.getMainHandItem()) || isTool(event.getOffHandItem())) event.setCancelled(true);
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        if (inStaffMode(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player && inStaffMode(player)) event.setCancelled(true);
    }

    @EventHandler
    public void onOpen(InventoryOpenEvent event) {
        if (event.getPlayer() instanceof Player player && inStaffMode(player)) event.setCancelled(true);
    }

    @EventHandler
    public void onEntity(PlayerInteractEntityEvent event) {
        if (inStaffMode(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler
    public void onArmorStand(PlayerArmorStandManipulateEvent event) {
        if (inStaffMode(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        if (!inStaffMode(event.getEntity())) return;
        event.setKeepInventory(true);
        event.getDrops().clear();
    }

    @EventHandler
    public void onTarget(EntityTargetEvent event) {
        if (event.getTarget() != null && vanished.contains(event.getTarget().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    // HIGH so ranks have been applied first
    @EventHandler(priority = EventPriority.HIGH)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        restore(player);
        if (player.hasPermission("staff.mod")) return;
        for (UUID id : vanished) {
            Player hidden = Bukkit.getPlayer(id);
            if (hidden != null) player.hidePlayer(plugin, hidden);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        if (vanished.contains(player.getUniqueId())) event.quitMessage(null);
        if (inStaffMode(player)) disable(player);
    }

    // Gives everyone their items back on shutdown or reload
    @EventHandler
    public void onPluginDisable(PluginDisableEvent event) {
        if (event.getPlugin() != plugin) return;
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (inStaffMode(player)) disable(player);
        }
    }

    private boolean say(CommandSender to, String message) {
        to.sendMessage(Component.text(message, NamedTextColor.YELLOW));
        return true;
    }
}
