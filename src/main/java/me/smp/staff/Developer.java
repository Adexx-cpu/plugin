package me.smp.staff;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class Developer implements CommandExecutor, Listener {

    private static final String LOG = "logs/latest.log";

    private final StaffPlugin plugin;
    // Players whose chat currently goes to the console
    private final Set<UUID> consoleMode = ConcurrentHashMap.newKeySet();

    Developer(StaffPlugin plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        for (String name : List.of("console", "gmc", "gms", "reloadstaff")) {
            plugin.getCommand(name).setExecutor(this);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("staff.developer")) return say(sender, "You can't do that.");

        if (command.getName().equals("reloadstaff")) {
            plugin.reloadConfig();
            Bukkit.getOnlinePlayers().forEach(plugin::apply);
            return say(sender, "Staff config reloaded.");
        }

        if (!(sender instanceof Player player)) return say(sender, "Players only.");

        switch (command.getName()) {
            case "gmc" -> player.setGameMode(GameMode.CREATIVE);
            case "gms" -> player.setGameMode(GameMode.SURVIVAL);
            case "console" -> {
                if (args.length > 0) {
                    run(player, String.join(" ", args));
                } else if (consoleMode.remove(player.getUniqueId())) {
                    say(player, "Console closed.");
                } else {
                    consoleMode.add(player.getUniqueId());
                    say(player, "Console open. Type commands in chat. Type exit to close.");
                }
            }
        }
        return true;
    }

    private void run(Player player, String line) {
        if (line.startsWith("/")) line = line.substring(1);
        long start = logLength();
        // Every console command is recorded with who ran it
        plugin.getLogger().info(player.getName() + " ran console command: " + line);
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), line);
        // Wait half a second, then show what the console printed
        Bukkit.getScheduler().runTaskLater(plugin, () -> showSince(player, start), 10L);
    }

    private long logLength() {
        return new java.io.File(LOG).length();
    }

    private void showSince(Player player, long start) {
        try (RandomAccessFile file = new RandomAccessFile(LOG, "r")) {
            long end = file.length();
            long from = Math.max(Math.min(start, end), end - 4000);
            byte[] bytes = new byte[(int) (end - from)];
            file.seek(from);
            file.readFully(bytes);
            for (String line : new String(bytes, StandardCharsets.UTF_8).split("\\R")) {
                if (!line.isBlank()) player.sendMessage(Component.text(line, NamedTextColor.GRAY));
            }
        } catch (IOException e) {
            say(player, "Command ran, but the log couldn't be read.");
        }
    }

    // LOWEST so console input never reaches public chat
    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        if (!consoleMode.contains(player.getUniqueId())) return;
        event.setCancelled(true);
        String line = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();

        // Chat runs off the main thread, commands must run on it
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (line.equalsIgnoreCase("exit") || !player.hasPermission("staff.developer")) {
                consoleMode.remove(player.getUniqueId());
                say(player, "Console closed.");
            } else {
                run(player, line);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        consoleMode.remove(event.getPlayer().getUniqueId());
    }

    private boolean say(CommandSender to, String message) {
        to.sendMessage(Component.text(message, NamedTextColor.YELLOW));
        return true;
    }
}
