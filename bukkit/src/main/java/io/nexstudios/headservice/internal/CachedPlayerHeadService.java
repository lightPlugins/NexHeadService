package io.nexstudios.headservice.internal;

import com.destroystokyo.paper.profile.PlayerProfile;
import io.nexstudios.headservice.api.PlayerHeadService;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

public final class CachedPlayerHeadService implements PlayerHeadService {

  private static final Duration DEFAULT_TTL = Duration.ofHours(6);
  private static final int DEFAULT_MAX_CACHE_ENTRIES = 10_000;

  private final ConcurrentMap<UUID, CachedHead> headsByUuid;
  private final ConcurrentMap<String, CachedHead> headsByName;
  private final ConcurrentMap<String, UUID> namesToUuid;
  private final ConcurrentMap<UUID, CompletableFuture<ItemStack>> inFlightByUuid;
  private final ConcurrentMap<String, CompletableFuture<ItemStack>> inFlightByName;
  private final ExecutorService executor;

  private final long ttlMillis;
  private final int maxCacheEntries;

  public CachedPlayerHeadService() {
    this(DEFAULT_TTL, DEFAULT_MAX_CACHE_ENTRIES);
  }

  public CachedPlayerHeadService(Duration ttl, int maxCacheEntries) {
    this.headsByUuid = new ConcurrentHashMap<>();
    this.headsByName = new ConcurrentHashMap<>();
    this.namesToUuid = new ConcurrentHashMap<>();
    this.inFlightByUuid = new ConcurrentHashMap<>();
    this.inFlightByName = new ConcurrentHashMap<>();
    this.ttlMillis = Math.max(60_000L, Objects.requireNonNull(ttl, "ttl").toMillis());
    this.maxCacheEntries = Math.max(100, maxCacheEntries);

    ThreadFactory threadFactory = runnable -> {
      Thread thread = new Thread(runnable, "nex-headservice-worker");
      thread.setDaemon(true);
      return thread;
    };
    this.executor = Executors.newFixedThreadPool(2, threadFactory);
  }

  @Override
  public CompletableFuture<ItemStack> getHeadByUuid(UUID uniqueId) {
    UUID safeUniqueId = Objects.requireNonNull(uniqueId, "uniqueId");

    Optional<ItemStack> cached = findCachedByUuid(safeUniqueId);
    if (cached.isPresent()) {
      return CompletableFuture.completedFuture(cached.get());
    }

    return inFlightByUuid.computeIfAbsent(safeUniqueId, this::createUuidLookupFuture);
  }

  @Override
  public CompletableFuture<ItemStack> getHeadByName(String playerName) {
    String normalizedName = normalizeName(playerName);

    Optional<ItemStack> cached = findCachedByName(normalizedName);
    if (cached.isPresent()) {
      return CompletableFuture.completedFuture(cached.get());
    }

    UUID knownUniqueId = namesToUuid.get(normalizedName);
    if (knownUniqueId != null) {
      return getHeadByUuid(knownUniqueId);
    }

    return inFlightByName.computeIfAbsent(normalizedName, this::createNameLookupFuture);
  }

  @Override
  public Optional<ItemStack> findCachedByUuid(UUID uniqueId) {
    UUID safeUniqueId = Objects.requireNonNull(uniqueId, "uniqueId");
    CachedHead cachedHead = headsByUuid.get(safeUniqueId);

    if (cachedHead == null) {
      return Optional.empty();
    }

    if (cachedHead.isExpired()) {
      headsByUuid.remove(safeUniqueId, cachedHead);
      if (cachedHead.normalizedName() != null) {
        headsByName.remove(cachedHead.normalizedName(), cachedHead);
        namesToUuid.remove(cachedHead.normalizedName(), safeUniqueId);
      }
      return Optional.empty();
    }

    return Optional.of(cachedHead.cloneHead());
  }

  @Override
  public Optional<ItemStack> findCachedByName(String playerName) {
    String normalizedName = normalizeName(playerName);
    CachedHead cachedHead = headsByName.get(normalizedName);

    if (cachedHead == null) {
      return Optional.empty();
    }

    if (cachedHead.isExpired()) {
      headsByName.remove(normalizedName, cachedHead);
      if (cachedHead.uniqueId() != null) {
        headsByUuid.remove(cachedHead.uniqueId(), cachedHead);
        namesToUuid.remove(normalizedName, cachedHead.uniqueId());
      }
      return Optional.empty();
    }

    return Optional.of(cachedHead.cloneHead());
  }

  @Override
  public CompletableFuture<Void> preloadByUuids(Collection<UUID> uniqueIds) {
    Objects.requireNonNull(uniqueIds, "uniqueIds");

    List<CompletableFuture<ItemStack>> lookups = new ArrayList<>();
    for (UUID uniqueId : uniqueIds) {
      if (uniqueId != null) {
        lookups.add(getHeadByUuid(uniqueId));
      }
    }

    return CompletableFuture.allOf(lookups.toArray(CompletableFuture[]::new));
  }

  @Override
  public CompletableFuture<Void> preloadByNames(Collection<String> playerNames) {
    Objects.requireNonNull(playerNames, "playerNames");

    List<CompletableFuture<ItemStack>> lookups = new ArrayList<>();
    for (String playerName : playerNames) {
      if (playerName != null && !playerName.isBlank()) {
        lookups.add(getHeadByName(playerName));
      }
    }

    return CompletableFuture.allOf(lookups.toArray(CompletableFuture[]::new));
  }

  @Override
  public void cacheOnJoin(Player player) {
    Objects.requireNonNull(player, "player");
    cacheProfileHead(player.getPlayerProfile());
  }

  @Override
  public void invalidate(UUID uniqueId) {
    UUID safeUniqueId = Objects.requireNonNull(uniqueId, "uniqueId");
    CachedHead cachedHead = headsByUuid.remove(safeUniqueId);

    if (cachedHead == null || cachedHead.normalizedName() == null) {
      return;
    }

    headsByName.remove(cachedHead.normalizedName(), cachedHead);
    namesToUuid.remove(cachedHead.normalizedName(), safeUniqueId);
  }

  @Override
  public void clear() {
    headsByUuid.clear();
    headsByName.clear();
    namesToUuid.clear();
    inFlightByUuid.clear();
    inFlightByName.clear();
  }

  private CompletableFuture<ItemStack> createUuidLookupFuture(UUID uniqueId) {
    return CompletableFuture.supplyAsync(() -> Bukkit.createProfile(uniqueId), executor)
        .thenCompose(PlayerProfile::update)
        .thenApply(this::cacheProfileHead)
        .whenComplete((head, throwable) -> inFlightByUuid.remove(uniqueId));
  }

  private CompletableFuture<ItemStack> createNameLookupFuture(String normalizedName) {
    return CompletableFuture.supplyAsync(() -> Bukkit.createProfile(normalizedName), executor)
        .thenCompose(PlayerProfile::update)
        .thenApply(this::cacheProfileHead)
        .whenComplete((head, throwable) -> inFlightByName.remove(normalizedName));
  }

  private ItemStack cacheProfileHead(PlayerProfile profile) {
    ItemStack head = createHead(profile);

    String normalizedName = profile.getName() == null ? null : normalizeName(profile.getName());
    UUID uniqueId = profile.getId();
    CachedHead cachedHead = new CachedHead(head.clone(), uniqueId, normalizedName, System.currentTimeMillis() + ttlMillis);

    if (uniqueId != null) {
      headsByUuid.put(uniqueId, cachedHead);
    }

    if (normalizedName != null) {
      headsByName.put(normalizedName, cachedHead);
      if (uniqueId != null) {
        namesToUuid.put(normalizedName, uniqueId);
      }
    }

    trimCacheIfNeeded();
    return head;
  }

  private void trimCacheIfNeeded() {
    int totalEntries = headsByUuid.size() + headsByName.size();
    if (totalEntries <= maxCacheEntries) {
      return;
    }

    long now = System.currentTimeMillis();

    headsByUuid.entrySet().removeIf(entry -> entry.getValue().expiresAtMillis() <= now);
    headsByName.entrySet().removeIf(entry -> entry.getValue().expiresAtMillis() <= now);

    if (headsByUuid.size() + headsByName.size() <= maxCacheEntries) {
      return;
    }

    List<UUID> uuidKeys = new ArrayList<>(headsByUuid.keySet());
    int removeCount = Math.max(1, uuidKeys.size() / 10);
    for (int i = 0; i < removeCount && i < uuidKeys.size(); i++) {
      invalidate(uuidKeys.get(i));
    }
  }

  private ItemStack createHead(PlayerProfile profile) {
    ItemStack itemStack = new ItemStack(Material.PLAYER_HEAD);
    SkullMeta skullMeta = (SkullMeta) itemStack.getItemMeta();
    skullMeta.setPlayerProfile(profile);
    itemStack.setItemMeta(skullMeta);
    return itemStack;
  }

  private String normalizeName(String playerName) {
    String safePlayerName = Objects.requireNonNull(playerName, "playerName").trim();
    if (safePlayerName.isEmpty()) {
      throw new IllegalArgumentException("playerName must not be empty");
    }
    return safePlayerName.toLowerCase(Locale.ROOT);
  }

  private record CachedHead(ItemStack head, UUID uniqueId, String normalizedName, long expiresAtMillis) {

    private boolean isExpired() {
      return System.currentTimeMillis() >= expiresAtMillis;
    }

    private ItemStack cloneHead() {
      return head.clone();
    }
  }
}

