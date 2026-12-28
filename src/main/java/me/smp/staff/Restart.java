package me.smp.staff;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

final class Restart implements CommandExecutor {

    private final StaffPlugin plugin;
    private boolean restarting;

    Restart(StaffPlugin plugin) {
        this.plugin = plugin;
        plugin.getCommand("restart").setExecutor(this);
        // The server has its own /restart, so point the name at ours instead
        Bukkit.getCommandMap().getKnownCommands().put("restart", plugin.getCommand("restart"));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("staff.owner")) {
            sender.sendMessage(Component.text("You can't do that.", NamedTextColor.RED));
            return true;
        }
        if (restarting) {
            sender.sendMessage(Component.text("A restart is already coming.", NamedTextColor.RED));
            return true;
        }
        restarting = true;

        String reason = args.length > 0 ? String.join(" ", args) : "No reason given";
        Bukkit.broadcast(Component.text("Server restarting in 10 seconds: " + reason, NamedTextColor.RED));
        plugin.getLogger().info(sender.getName() + " restarted the server: " + reason);

        // 200 ticks = 10 seconds
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Bukkit.getOnlinePlayers().forEach(p ->
                    p.kick(Component.text("Server restarting: " + reason)));
            Bukkit.spigot().restart();
        }, 200L);
        return true;
    }
}
