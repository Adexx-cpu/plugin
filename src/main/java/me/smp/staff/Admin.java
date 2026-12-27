package me.smp.staff;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;

import java.util.ArrayList;

final class Admin implements CommandExecutor, Listener {

    private final StaffPlugin plugin;

    Admin(StaffPlugin plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        plugin.getCommand("invsee").setExecutor(this);
        plugin.getCommand("ecsee").setExecutor(this);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player) || !player.hasPermission("staff.admin")) {
            sender.sendMessage("You can't do that.");
            return true;
        }
        if (args.length != 1) return false;

        Player target = plugin.getServer().getPlayerExact(args[0]);
        if (target == null) {
            player.sendMessage("That player isn't online.");
            return true;
        }

        // Staff can only look at people below their own rank
        StaffPlugin.Rank mine = plugin.rankOf(player.getUniqueId());
        StaffPlugin.Rank theirs = plugin.rankOf(target.getUniqueId());
        if (theirs != null && (mine == null || mine.ordinal() <= theirs.ordinal())) {
            player.sendMessage("You can't do that to them.");
            return true;
        }

        player.openInventory(command.getName().equals("invsee")
                ? target.getInventory()
                : target.getEnderChest());
        return true;
    }

    // Closes the view if they leave, so items can't be duplicated
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        close(event.getPlayer().getInventory());
        close(event.getPlayer().getEnderChest());
    }

    private void close(Inventory inventory) {
        for (HumanEntity viewer : new ArrayList<>(inventory.getViewers())) {
            viewer.closeInventory();
        }
    }
}
