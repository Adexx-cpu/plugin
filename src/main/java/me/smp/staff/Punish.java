package me.smp.staff;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.BanList;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.profile.PlayerProfile;

import java.util.Arrays;
import java.util.Date;
import java.util.UUID;

final class Punish implements CommandExecutor {

    private static final long MAX_BAN = 30 * 86_400_000L; // 30 days

    private final StaffPlugin plugin;

    Punish(StaffPlugin plugin) {
        this.plugin = plugin;
        plugin.getCommand("kick").setExecutor(this);
        plugin.getCommand("tempban").setExecutor(this);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("staff.mod")) return say(sender, "You can't do that.");
        boolean ban = command.getName().equals("tempban");
        if (args.length < (ban ? 2 : 1)) return false;

        OfflinePlayer target = Bukkit.getPlayerExact(args[0]);
        if (target == null) target = Bukkit.getOfflinePlayerIfCached(args[0]);
        if (target == null) return say(sender, "That player has never joined.");

        // Staff can only punish people below their own rank
        if (sender instanceof Player player && level(player.getUniqueId()) <= level(target.getUniqueId())) {
            return say(sender, "You can't do that to them.");
        }

        int reasonStart = ban ? 2 : 1;
        String reason = args.length > reasonStart
                ? String.join(" ", Arrays.copyOfRange(args, reasonStart, args.length))
                : "No reason given";
        Player online = target.getPlayer();

        if (!ban) {
            if (online == null) return say(sender, "They aren't online.");
            online.kick(Component.text("You were kicked: " + reason));
            return say(sender, "Kicked " + args[0]);
        }

        if (!args[1].matches("\\d{1,4}[mhd]")) return say(sender, "Use a time like 30m, 2h or 7d.");
        long amount = Long.parseLong(args[1].substring(0, args[1].length() - 1));
        char unit = args[1].charAt(args[1].length() - 1);
        long length = amount * (unit == 'm' ? 60_000L : unit == 'h' ? 3_600_000L : 86_400_000L);
        if (length <= 0 || length > MAX_BAN) return say(sender, "Bans can be up to 30 days.");

        BanList<PlayerProfile> bans = Bukkit.getBanList(BanList.Type.PROFILE);
        // Stops a temp ban replacing a longer or permanent one
        if (bans.getBanEntry(target.getPlayerProfile()) != null) {
            return say(sender, "They're already banned.");
        }
        Date expires = new Date(System.currentTimeMillis() + length);
        bans.addBan(target.getPlayerProfile(), reason, expires, sender.getName());
        if (online != null) online.kick(Component.text("You were banned for " + args[1] + ": " + reason));
        return say(sender, "Banned " + args[0] + " for " + args[1]);
    }

    private int level(UUID id) {
        StaffPlugin.Rank rank = plugin.rankOf(id);
        return rank == null ? -1 : rank.ordinal();
    }

    private boolean say(CommandSender to, String message) {
        to.sendMessage(Component.text(message, NamedTextColor.YELLOW));
        return true;
    }
}
