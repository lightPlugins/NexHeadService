package io.nexstudios.headservice.api;

import io.nexstudios.serviceregistry.di.Service;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public interface PlayerHeadService extends Service {

  CompletableFuture<ItemStack> getHeadByUuid(UUID uniqueId);

  CompletableFuture<ItemStack> getHeadByName(String playerName);

  Optional<ItemStack> findCachedByUuid(UUID uniqueId);

  Optional<ItemStack> findCachedByName(String playerName);

  CompletableFuture<Void> preloadByUuids(Collection<UUID> uniqueIds);

  CompletableFuture<Void> preloadByNames(Collection<String> playerNames);

  void cacheOnJoin(Player player);

  void invalidate(UUID uniqueId);

  void clear();
}

