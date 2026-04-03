package io.nexstudios.headservice.internal;

import io.nexstudios.headservice.api.PlayerHeadJoinListener;
import io.nexstudios.headservice.api.PlayerHeadService;
import java.util.Objects;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerJoinEvent;

public final class DefaultPlayerHeadJoinListener implements PlayerHeadJoinListener {

  private final PlayerHeadService playerHeadService;

  public DefaultPlayerHeadJoinListener(PlayerHeadService playerHeadService) {
    this.playerHeadService = Objects.requireNonNull(playerHeadService, "playerHeadService");
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onPlayerJoin(PlayerJoinEvent event) {
    playerHeadService.cacheOnJoin(event.getPlayer());
  }
}

