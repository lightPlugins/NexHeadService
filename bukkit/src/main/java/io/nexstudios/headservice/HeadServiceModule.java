package io.nexstudios.headservice;

import io.nexstudios.headservice.api.PlayerHeadJoinListener;
import io.nexstudios.headservice.api.PlayerHeadService;
import io.nexstudios.headservice.internal.CachedPlayerHeadService;
import io.nexstudios.headservice.internal.DefaultPlayerHeadJoinListener;
import io.nexstudios.serviceregistry.di.ServiceAccessor;
import io.nexstudios.serviceregistry.di.ServiceModule;
import org.bukkit.plugin.java.JavaPlugin;

public class HeadServiceModule implements ServiceModule {
  
  private final JavaPlugin plugin;
  
  public HeadServiceModule(JavaPlugin plugin) {
    this.plugin = plugin;
  }

  @Override
  public void install(ServiceAccessor serviceAccessor) {
    PlayerHeadService playerHeadService = new CachedPlayerHeadService();
    DefaultPlayerHeadJoinListener joinListener = new DefaultPlayerHeadJoinListener(playerHeadService);

    serviceAccessor.register(PlayerHeadService.class, playerHeadService);
    serviceAccessor.register(PlayerHeadJoinListener.class, joinListener);

    plugin.getServer().getPluginManager().registerEvents(joinListener, plugin);
  }
}
