package me.smp.staff;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class StaffPlugin extends JavaPlugin implements Listener {

    // Order matters: each rank inherits everything before it
    enum Rank {
        HELPER("HELPER", NamedTextColor.AQUA),
        MOD("MOD", NamedTextColor.GREEN),
        ADMIN("ADMIN", NamedTextColor.RED),
        DEVELOPER("DEV", NamedTextColor.GOLD),
        COOWNER("CO-OWNER", NamedTextColor.GOLD),
        OWNER("OWNER", NamedTextColor.DARK_RED);

        final String label;
        final NamedTextColor color;

        Rank(String label, NamedTextColor color) {
            this.label = label;
            this.color = color;
        }

        // Empty parent stops the rank colour spreading to the name and message
        Component prefix() {
            return Component.empty().append(tag());
        }

        private Component tag() {
            if (this == ADMIN) {
                return MiniMessage.miniMessage()
                        .deserialize("<gradient:#AA00FF:#00FFFF>[ADMIN]</gradient> ");
            }
            if (this == DEVELOPER) {
                return MiniMessage.miniMessage()
                        .deserialize("<gradient:#AA0000:#8F00FF:#FF5555>[DEV]</gradient> ");
            }
            if (this == OWNER) {
                return MiniMessage.miniMessage()
                        .deserialize("<gradient:#FFAA00:#FFFF55>[OWNER]</gradient> ");
            }
            if (this == COOWNER) {
                return MiniMessage.miniMessage()
                        .deserialize("<gradient:#0000AA:#8F00FF>[CO-OWNER]</gradient> ");
            }
            return Component.text("[" + label + "] ", color);
        }
    }

    private final Map<UUID, PermissionAttachment> attachments = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        new Moderation(this);
        new Logs(this);
        new Perks(this);
        new StaffMode(this);
        new Punish(this);
        new Admin(this);
        new Developer(this);
        new Restart(this);
        getServer().getPluginManager().registerEvents(this, this);
        Bukkit.getOnlinePlayers().forEach(this::apply);
        // Re-apply tags in case another plugin overwrites them
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                Rank rank = rankOf(p.getUniqueId());
                if (rank == null) continue;
                p.playerListName(rank.prefix().append(Component.text(p.getName())));
                nametag(p, rank);
            }
        }, 20L, 40L);
    }

    @Override
    public void onDisable() {
        Bukkit.getOnlinePlayers().forEach(this::clear);
    }

    Rank rankOf(UUID id) {
        String name = getConfig().getString("ranks." + id);
        if (name == null) return null;
        try {
            return Rank.valueOf(name);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private void clear(Player player) {
        PermissionAttachment old = attachments.remove(player.getUniqueId());
        if (old != null) player.removeAttachment(old);
    }

    void apply(Player player) {
        clear(player);
        Rank rank = rankOf(player.getUniqueId());
        Component name = Component.text(player.getName());

        if (rank != null) {
            PermissionAttachment attachment = player.addAttachment(this);
            for (Rank r : Rank.values()) {
                if (r.ordinal() <= rank.ordinal()) {
                    attachment.setPermission("staff." + r.name().toLowerCase(), true);
                }
            }
            // Developers and up can use WorldEdit outside staff mode
            if (rank.ordinal() >= Rank.DEVELOPER.ordinal()) {
                attachment.setPermission("worldedit.*", true);
            }
            attachments.put(player.getUniqueId(), attachment);
            name = rank.prefix().append(name);
        }

        player.playerListName(name);
        nametag(player, rank);
        player.updateCommands();
    }

    // Puts the rank above the player's head, using a scoreboard team
    private void nametag(Player player, Rank rank) {
        Scoreboard board = Bukkit.getScoreboardManager().getMainScoreboard();
        for (Rank r : Rank.values()) {
            String teamName = "staff_" + r.name().toLowerCase();
            Team team = board.getTeam(teamName);
            if (r == rank) {
                if (team == null) team = board.registerNewTeam(teamName);
                team.prefix(r.prefix());
                team.addEntry(player.getName());
            } else if (team != null) {
                team.removeEntry(player.getName());
            }
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        apply(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        clear(event.getPlayer());
    }

    @EventHandler
    public void onChat(AsyncChatEvent event) {
        Rank rank = rankOf(event.getPlayer().getUniqueId());
        if (rank == null) return;
        event.renderer((source, displayName, message, viewer) ->
                rank.prefix()
                        .append(displayName.colorIfAbsent(NamedTextColor.WHITE))
                        .append(Component.text(": ", NamedTextColor.GRAY))
                        .append(message));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("list")) {
            if (!sender.hasPermission("staff.helper") && !sender.isOp()) {
                return error(sender, "You can't do that.");
            }
            var section = getConfig().getConfigurationSection("ranks");
            if (section == null || section.getKeys(false).isEmpty()) {
                return error(sender, "No one has a rank yet.");
            }
            for (String key : section.getKeys(false)) {
                UUID id = UUID.fromString(key);
                Rank rank = rankOf(id);
                if (rank == null) continue;
                sender.sendMessage(rank.prefix().append(
                        Component.text(String.valueOf(Bukkit.getOfflinePlayer(id).getName()))));
            }
            return true;
        }

        boolean set = args.length == 3 && args[0].equalsIgnoreCase("set");
        boolean remove = args.length == 2 && args[0].equalsIgnoreCase("remove");
        if (!set && !remove) return false;

        // Only the console or an Owner can manage ranks
        boolean console = !(sender instanceof Player);
        if (!console && rankOf(((Player) sender).getUniqueId()) != Rank.OWNER) {
            return error(sender, "Only owners can manage ranks.");
        }

        OfflinePlayer target = Bukkit.getPlayerExact(args[1]);
        if (target == null) target = Bukkit.getOfflinePlayerIfCached(args[1]);
        if (target == null) return error(sender, "That player has never joined.");

        Rank newRank = null;
        if (set) {
            try {
                newRank = Rank.valueOf(args[2].toUpperCase());
            } catch (IllegalArgumentException e) {
                return error(sender, "Ranks: helper, mod, admin, developer, coowner, owner");
            }
        }

        // Owners can't demote each other; that needs the console
        if (!console && rankOf(target.getUniqueId()) == Rank.OWNER) {
            return error(sender, "Use the console to change an owner.");
        }

        getConfig().set("ranks." + target.getUniqueId(), newRank == null ? null : newRank.name());
        saveConfig();
        if (target.getPlayer() != null) apply(target.getPlayer());
        sender.sendMessage(Component.text("Rank updated for " + args[1], NamedTextColor.GREEN));
        return true;
    }

    private boolean error(CommandSender sender, String message) {
        sender.sendMessage(Component.text(message, NamedTextColor.RED));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1) {
            return List.of("set", "remove", "list").stream()
                    .filter(s -> s.startsWith(args[0].toLowerCase())).toList();
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("set")) {
            return List.of("helper", "mod", "admin", "developer", "coowner", "owner").stream()
                    .filter(s -> s.startsWith(args[2].toLowerCase())).toList();
        }
        return args.length == 2 ? null : List.of();
    }
}
