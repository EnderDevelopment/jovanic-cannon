package com.enderdevelopment.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class OrbitCannonCommand implements CommandExecutor {

    private final OrbitCannonListener listener;

    public OrbitCannonCommand(OrbitCannonListener listener) {
        this.listener = listener;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Only players can use the orbit strike cannon.").color(NamedTextColor.RED));
            return true;
        }
        boolean now = listener.toggle(player);
        player.sendMessage(Component.text("Orbit Strike Cannon " + (now ? "armed" : "disarmed") + ".")
                .color(now ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
        return true;
    }
}
