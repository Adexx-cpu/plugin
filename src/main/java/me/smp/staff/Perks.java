package me.smp.staff;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;

final class Perks implements CommandExecutor {

    Perks(StaffPlugin plugin) {
        for (String name : List.of("ec", "anvil", "craft", "grindstone", "enchant")) {
            plugin.getCommand(name).setExecutor(this);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player) || !player.hasPermission("staff.helper")) {
            sender.sendMessage("You can't do that.");
            return true;
        }

        switch (command.getName()) {
            case "ec" -> player.openInventory(player.getEnderChest());
            case "anvil" -> player.openAnvil(null, true);
            case "craft" -> player.openWorkbench(null, true);
            case "grindstone" -> player.openGrindstone(null, true);
            case "enchant" -> player.openEnchanting(null, true);
        }
        return true;
    }
}
