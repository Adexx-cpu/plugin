
package me.smp.staff;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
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

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class StaffPlugin extends JavaPlugin implements Listener {

    // Order matters: each rank inherits everything before it
    enum Rank {
        HELPER("Helper", NamedTextColor.GREEN),
        MOD("Mod", NamedTextColor.BLUE),
        ADMIN("Admin", NamedTextColor.RED),
        COOWNER("Co Owner", NamedTextColor.GOLD),
        OWNER("Owner", NamedTextColor.DARK_RED);

        final String label;
        final NamedTextColor color;

        Rank(String label, NamedTextColor color) {
            this.label = label;
            this.color = color;
        }

        Component prefix() {
            return Component.text("[" + label + "] ", color);
        }
    }

    private final Map<UUID, PermissionAttachment> attachments = new HashMap<>();

    @Override
    public void onEnable() {new Perks(this);
        saveDefaultConfig();
        new Moderation(this);
        new Logs(this);
        getServer().getPluginManager().registerEvents(this, this);
        Bukkit.getOnlinePlayers().forEach(this::apply);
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

    private void apply(Player player) {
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
            attachments.put(player.getUniqueId(), attachment);
            name = rank.prefix().append(name);
        }

        player.playerListName(name);
        player.updateCommands();
    }

    @EventHandler
    public void
