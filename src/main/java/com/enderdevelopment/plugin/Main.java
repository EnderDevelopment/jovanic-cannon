package com.enderdevelopment.plugin;

import org.bukkit.plugin.java.JavaPlugin;

public final class Main extends JavaPlugin {

    private OrbitCannonListener cannon;

    @Override
    public void onEnable() {
        this.cannon = new OrbitCannonListener(this);
        getServer().getPluginManager().registerEvents(this.cannon, this);
        if (getCommand("orbitcannon") != null) {
            getCommand("orbitcannon").setExecutor(new OrbitCannonCommand(this.cannon));
        }
        getLogger().info("Orbit Strike Cannon enabled. Left-click with a fishing rod to arm, right-click to fire.");
    }

    @Override
    public void onDisable() {
        if (this.cannon != null) {
            this.cannon.clearAll();
        }
    }
}
