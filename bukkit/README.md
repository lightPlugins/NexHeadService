# NexHeadService (Bukkit/Paper)

Paper player-head service with async lookup, cache by UUID/name, and join-based warmup.

## What is provided

- `PlayerHeadService` DI service (`io.nexstudios.headservice.api.PlayerHeadService`)
- `PlayerHeadJoinListener` DI service (`io.nexstudios.headservice.api.PlayerHeadJoinListener`)
- `HeadServiceModule` to install both into your `ServiceAccessor`

## Integration

1. Install the module via your existing registry bootstrap.
2. Register the injected `PlayerHeadJoinListener` as Bukkit listener in your plugin.
3. Use `PlayerHeadService` for single lookup or batch preload.

```java
PlayerHeadService headService = accessor.getService(PlayerHeadService.class);

headService.getHeadByName("Notch").thenAccept(head -> {
  // use cloned ItemStack head here
});

headService.preloadByNames(List.of("Notch", "jeb_"));
headService.preloadByUuids(List.of(UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5")));
```

## Notes

- Cache is in-memory with TTL and in-flight request deduplication.
- `cacheOnJoin` stores the current joined player's profile immediately.
- Calls return cloned `ItemStack` instances to prevent shared mutation.

