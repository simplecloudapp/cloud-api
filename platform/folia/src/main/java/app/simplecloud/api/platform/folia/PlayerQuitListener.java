package app.simplecloud.api.platform.folia;

import app.simplecloud.api.internal.integration.adventure.AdventureActionRunner;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

final class PlayerQuitListener implements Listener {

    private final AdventureActionRunner actionRunner;

    PlayerQuitListener(AdventureActionRunner actionRunner) {
        this.actionRunner = actionRunner;
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        actionRunner.forgetPlayer(event.getPlayer().getUniqueId());
    }
}
