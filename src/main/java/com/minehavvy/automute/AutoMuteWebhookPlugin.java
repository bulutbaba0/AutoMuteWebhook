package com.minehavvy.automute;

import org.bukkit.plugin.java.JavaPlugin;

public class AutoMuteWebhookPlugin extends JavaPlugin {

    @Override
    public void onEnable() {
        if (getServer().getPluginManager().isPluginEnabled("LiteBans")) {
            new AutoMuteWebhookListener().register();
            getLogger().info("Console otomatik mute webhook dinleyicisi aktif edildi.");
        } else {
            getLogger().warning("LiteBans bulunamadi, eklenti devre disi!");
        }
    }
}
