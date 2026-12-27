package me.smp.staff;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.BanEntry;
import org.bukkit.BanList;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.profile.PlayerProfile;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class Moderation implements Listener, CommandExecutor {

    private static final Set<String> CHAT_COMMANDS =
            Set.of("msg", "tell", "w", "me", "teammsg", "tm", "r", "reply");

    private final StaffPlugin plugin;
    // UUID -> time the mute ends. Thread-safe because chat runs off the main thread
    private final Map<UUID, Long> mutes = new ConcurrentHashMap<>();

    Moderation(StaffPlugin plugin) {
        this.plugin = plugin;

        ConfigurationSection saved = plugin.getConfig().getConfigurationSection("mutes");
        if (saved != null) {
            for (String key : saved.getKeys(false)) {
                mutes.put(UUID.fromString(key), saved.getLong(key));
            }
        }

        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        for (String name : List.of("mute", "unmute", "warn", "warnings", "checkban", "checkmute")) {
            plugin.getCommand(name).setExecutor(this);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("staff.helper")) return say(sender, "You can't do that.");
        if (args.length == 0) return false;

        OfflinePlayer target = Bukkit.getPlayerExact(args[0]);
        if (target == null) target = Bukkit.getOfflinePlayerIfCached(args[0]);
        if (target == null) return say(sender, "That player has never joined.");
        UUID id = target.getUniqueId();

        switch (command.getName()) {
            case "checkban" -> {
                BanList<PlayerProfile> bans = Bukkit.getBanList(BanList.Type.PROFILE);
                BanEntry<PlayerProfile> ban = bans.getBanEntry(target.getPlayerProfile());
                if (ban == null) return say(sender, args[0] + " is not banned.");
                say(sender, args[0] + " is banned.");
                say(sender, "Reason: " + (ban.getReason() == null ? "None given" : ban.getReason()));
                say(sender, "Banned by: " + ban.getSource());
                say(sender, "Expires: " + (ban.getExpiration() == null ? "Never" : ban.getExpiration()));
            }
            case "checkmute" -> {
                if (!isMuted(id)) return say(sender, args[0] + " is not muted.");
                long minutes = (mutes.get(id) - System.currentTimeMillis() + 59_999) / 60_000;
                say(sender, args[0] + " is muted.");
                say(sender, "Time left: " + minutes / 1440 + "d " + minutes % 1440 / 60 + "h " + minutes % 60 + "m");
                say(sender, "Reason: " + plugin.getConfig().getString("mute-info." + id, "Unknown"));
            }
            case "warnings" -> {
                List<String> warnings = plugin.getConfig().getStringList("warnings." + id);
                say(sender, args[0] + " has " + warnings.size() + " warning(s).");
                warnings.forEach(w -> say(sender, "- " + w));
            }
            case "unmute" -> {
                if (mutes.remove(id) == null) return say(sender, "They aren't muted.");
                plugin.getConfig().set("mutes." + id, null);
                plugin.getConfig().set("mute-info." + id, null);
                plugin.saveConfig();
                say(sender, "Unmuted " + args[0]);
            }
            case "warn" -> {
                if (args.length < 2) return false;
                if (!outranks(sender, id)) return say(sender, "You can't warn that person.");
                String reason = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
                List<String> warnings = new ArrayList<>(plugin.getConfig().getStringList("warnings." + id));
                warnings.add(reason + " (by " + sender.getName() + ")");
                plugin.getConfig().set("warnings." + id, warnings);
                plugin.saveConfig();
                if (target.getPlayer() != null) say(target.getPlayer(), "You have been warned: " + reason);
                say(sender, "Warned " + args[0]);
            }
            case "mute" -> {
                if (!outranks(sender, id)) return say(sender, "You can't mute that person.");
                long length = 3_600_000L; // 1 hour if no time is given
                int reasonStart = 1;
                if (args.length > 1 && args[1].matches("\\d{1,4}[mhd]")) {
                    long amount = Long.parseLong(args[1].substring(0, args[1].length() - 1));
                    char unit = args[1].charAt(args[1].length() - 1);
                    length = amount * (unit == 'm' ? 60_000L : unit == 'h' ? 3_600_000L : 86_400_000L);
                    reasonStart = 2;
                }
                long until = System.currentTimeMillis() + length;
                mutes.put(id, until);
                plugin.getConfig().set("mutes." + id, until);
                plugin.saveConfig();
                String reason = args.length > reasonStart
                        ? String.join(" ", Arrays.copyOfRange(args, reasonStart, args.length))
                        : "No reason given";
                plugin.getConfig().set("mute-info." + id, reason + " (by " + sender.getName() + ")");
                plugin.saveConfig();
                if (target.getPlayer() != null) say(target.getPlayer(), "You have been muted: " + reason);
                say(sender, "Muted " + args[0]);
            }
        }
        return true;
    }

    // Staff can only punish people below their own rank
    private boolean outranks(CommandSender sender, UUID target) {
        if (!(sender instanceof Player player)) return true;
        return level(player.getUniqueId()) > level(target);
    }

    private int level(UUID id) {
        StaffPlugin.Rank rank = plugin.rankOf(id);
        return rank == null ? -1 : rank.ordinal();
    }

    private boolean isMuted(UUID id) {
        Long until = mutes.get(id);
        return until != null && until > System.currentTimeMillis();
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onChat(AsyncChatEvent event) {
        if (!isMuted(event.getPlayer().getUniqueId())) return;
        event.setCancelled(true);
        say(event.getPlayer(), "You are muted.");
    }

    @EventHandler
    public void onChatCommand(PlayerCommandPreprocessEvent event) {
        if (!isMuted(event.getPlayer().getUniqueId())) return;
        String name = event.getMessage().substring(1).split(" ")[0].toLowerCase();
        name = name.substring(name.indexOf(':') + 1); // catches /minecraft:msg
        if (!CHAT_COMMANDS.contains(name)) return;
        event.setCancelled(true);
        say(event.getPlayer(), "You are muted.");
    }

    private boolean say(CommandSender to, String message) {
        to.sendMessage(Component.text(message, NamedTextColor.YELLOW));
        return true;
    }
}
