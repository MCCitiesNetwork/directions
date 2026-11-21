package com.minecraftcitiesnetwork.directions.navigation;

import com.minecraftcitiesnetwork.directions.DirectionsPlugin;
import com.minecraftcitiesnetwork.directions.i18n.LangService;
import com.minecraftcitiesnetwork.directions.walk.Goal;
import com.minecraftcitiesnetwork.directions.walk.bukkit.TrailRenderer;
import com.minecraftcitiesnetwork.directions.walk.bukkit.TrailStyle;
import com.minecraftcitiesnetwork.directions.walk.bukkit.WalkGoals;
import com.minecraftcitiesnetwork.directions.walk.bukkit.WalkGuide;
import com.minecraftcitiesnetwork.directions.walk.bukkit.WalkSearchService;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;

public class NavigationService implements Listener {
    private static final long NAVIGATION_TICK_INTERVAL = 1L;
    private static final int ARROW_TURN_TICKS = 3;
    /** How long a Bedrock player's client slides the arrow to each new position. */
    private static final int ARROW_FOLLOW_TICKS = 2;
    private static final Color ARROW_GLOW = Color.fromRGB(0x4FD8FF);
    /**
     * The arrow only rides the player on their own client; on the server it is moved back beside them
     * once it falls this far behind, so it stays loaded and tracked.
     */
    private static final double ARROW_LEASH_DISTANCE = 8.0;
    /** Beyond this the arrow is rebuilt beside the player rather than moved there, as after a teleport. */
    private static final double ARROW_REBUILD_DISTANCE = 32.0;

    private final DirectionsPlugin plugin;
    private final LangService lang;
    private final Map<UUID, Session> sessions = new HashMap<>();
    private final ArrowMount arrowMount = new ArrowMount();
    private Predicate<UUID> bedrockPlayers = id -> false;
    private BukkitTask task;
    private long tickCounter;
    private TrailRenderer trailRenderer;
    private WalkSearchService trailRendererService;

    public NavigationService(DirectionsPlugin plugin) {
        this.plugin = plugin;
        this.lang = plugin.getLang();
    }

    public void start() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        arrowMount.register();
        bedrockPlayers = BedrockPlayers.detect();
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, NAVIGATION_TICK_INTERVAL);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        for (Session session : new ArrayList<>(sessions.values())) {
            destroySession(session);
        }
        sessions.clear();
        arrowMount.unregister();
    }

    public void startNavigation(Player player, List<Leg> legs) {
        startNavigation(player, legs, false);
    }

    /** Direct navigation (/gps, /compass, fallbacks): one walking leg to the destination. */
    public void startGpsNavigation(Player player, Waypoint destination) {
        startNavigation(player, List.of(Leg.walk(destination)), true);
    }

    private void startNavigation(Player player, List<Leg> legs, boolean gps) {
        stopNavigation(player);
        if (legs.isEmpty()) {
            return;
        }

        BossBar bossBar = Bukkit.createBossBar("Directions", BarColor.BLUE, BarStyle.SEGMENTED_10);
        bossBar.addPlayer(player);

        List<ItemDisplay> arrowBlocks = new ArrayList<>();
        Session session = new Session(plugin, player.getUniqueId(), legs, 0, arrowBlocks, bossBar, gps);
        sessions.put(player.getUniqueId(), session);
    }

    public boolean stopNavigation(Player player) {
        Session existing = sessions.remove(player.getUniqueId());
        if (existing != null) {
            destroySession(existing);
            return true;
        }
        return false;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        stopNavigation(event.getPlayer());
    }

    private void tick() {
        tickCounter++;
        for (Session session : new ArrayList<>(sessions.values())) {
            Player player = Bukkit.getPlayer(session.playerId());
            if (player == null || !player.isOnline()) {
                sessions.remove(session.playerId());
                destroySession(session);
                continue;
            }

            RegionManager regionManager = WorldGuard.getInstance().getPlatform().getRegionContainer()
                    .get(BukkitAdapter.adapt(player.getWorld()));
            if (regionManager == null) {
                continue;
            }

            Waypoint currentTarget = session.currentWaypoint();
            if (currentTarget == null) {
                lang.send(player, "navigation.arrived",
                        lang.placeholderRaw("prefix", lang.raw("prefix")),
                        arrivedDestination(session));
                sessions.remove(session.playerId());
                destroySession(session);
                continue;
            }

            boolean isConfiguredStop = switch (currentTarget) {
                case Waypoint.Region regionWaypoint ->
                        plugin.getLoadedData().stopsById().containsKey(regionWaypoint.id());
                case Waypoint.Coordinates __ -> false;
            };
            if (ArrivalPolicy.shouldAdvanceAtWaypoint(
                    session,
                    player,
                    regionManager,
                    currentTarget,
                    isConfiguredStop,
                    plugin.getLoadedData().stopArrivalBuffer(),
                    plugin.getLoadedData().coordinateArrivalRadius(),
                    plugin.getLoadedData().departureClearanceRadius()
            )) {
                session.advance();
                session.resetLegProgress();
                currentTarget = session.currentWaypoint();
                if (currentTarget == null) {
                    lang.send(player, "navigation.arrived",
                            lang.placeholderRaw("prefix", lang.raw("prefix")),
                            arrivedDestination(session));
                    sessions.remove(session.playerId());
                    destroySession(session);
                    continue;
                }
                sendNextStopNotification(player, currentTarget);
            }

            Location targetLoc = targetLocation(player, regionManager, currentTarget);
            if (targetLoc == null) {
                continue;
            }
            WalkGuide guide = updateWalkGuide(session, player, regionManager);
            Location arrowTarget = targetLoc;
            double walkRemaining = -1;
            boolean approximate = false;
            if (guide != null && guide.visibleRoute() != null) {
                arrowTarget = guide.arrowTarget(player);
                walkRemaining = guide.remaining(player);
                approximate = guide.approximate();
            }
            maybeSendUpcomingStopHint(player, session, regionManager, currentTarget, targetLoc);
            updateArrow(player, session, arrowTarget);
            updateBossbar(session, currentTarget, player.getLocation(), targetLoc, walkRemaining, approximate);
        }
    }

    private static Location targetLocation(Player player, RegionManager regionManager, Waypoint waypoint) {
        Location playerLoc = player.getLocation();
        return switch (waypoint) {
            case Waypoint.Coordinates coords -> {
                double y = coords.includeY() ? coords.y() : playerLoc.getY();
                yield new Location(playerLoc.getWorld(), coords.x(), y, coords.z());
            }
            case Waypoint.Region region -> {
                ProtectedRegion protectedRegion = regionManager.getRegion(region.id());
                if (protectedRegion == null) {
                    yield null;
                }
                var min = protectedRegion.getMinimumPoint();
                var max = protectedRegion.getMaximumPoint();
                var world = playerLoc.getWorld();
                double tx = (min.x() + max.x()) / 2.0;
                double tz = (min.z() + max.z()) / 2.0;
                // Full-height regions have no meaningful Y, so keep the arrow flat (player's Y).
                // Bounded sub-regions point toward their actual centre height.
                boolean fullHeight = min.y() <= world.getMinHeight() && max.y() >= world.getMaxHeight() - 1;
                double ty = fullHeight ? playerLoc.getY() : (min.y() + max.y()) / 2.0;
                yield new Location(world, tx, ty, tz);
            }
        };
    }

    /** Keeps a walking guide on WALK legs (and none on RIDE legs), ticks it, and draws its trail. */
    private @Nullable WalkGuide updateWalkGuide(Session session, Player player, RegionManager regionManager) {
        WalkSearchService service = plugin.getWalkService();
        Leg leg = session.currentLeg();
        if (service == null || leg == null || leg.kind() != LegKind.WALK) {
            session.clearGuide();
            return null;
        }
        if (session.guide() == null || session.guideLeg() != session.index()) {
            Goal goal = WalkGoals.forWaypoint(leg.target(), regionManager, plugin.getLoadedData());
            if (goal == null) {
                session.clearGuide();
                return null;
            }
            session.setGuide(new WalkGuide(service, player.getWorld(), goal), session.index());
        }
        WalkGuide guide = session.guide();
        guide.tick(player);
        if (guide.takeNoRouteMessage()) {
            lang.send(player, "walk.no-route", lang.placeholderRaw("prefix", lang.raw("prefix")));
        }
        trailRenderer(service).render(player, guide, tickCounter);
        return guide;
    }

    private TrailRenderer trailRenderer(WalkSearchService service) {
        if (trailRendererService != service) {
            trailRenderer = new TrailRenderer(TrailStyle.from(service.settings(), plugin.getLogger()), service.settings());
            trailRendererService = service;
        }
        return trailRenderer;
    }

    /** Forgets every walking guide; used when the search service is replaced by a reload. */
    public void dropGuides() {
        for (Session session : sessions.values()) {
            session.clearGuide();
        }
    }

    private void updateArrow(Player player, Session session, Location target) {
        Location playerLoc = player.getLocation();
        Vector toTarget = target.toVector().subtract(playerLoc.toVector());
        if (toTarget.lengthSquared() < 1.0E-8) {
            return;
        }
        Vector pointing = session.arrowPointing() == null
                ? toTarget.normalize()
                : ArrowShape.turnToward(session.arrowPointing(), toTarget);
        session.setArrowPointing(pointing);
        // Bedrock clients pose a rider themselves, which pulls the arrow aside, so for Bedrock players
        // the arrow is placed in the world instead: its entities sit at its centre, in front of the
        // player's eyes, and its transformation only holds its shape. Moving the entities is what
        // Bedrock clients follow closely; the shape then only changes as the arrow turns.
        boolean rides = !bedrockPlayers.test(player.getUniqueId());
        List<Transformation> parts = rides
                ? ArrowShape.parts(pointing, playerLoc.getDirection())
                : ArrowShape.partsAroundCentre(pointing);
        List<ItemDisplay> displays = session.arrowBlocks();
        Location anchor = playerLoc.clone();
        if (!rides) {
            Vector3f centre = ArrowShape.centre(playerLoc.getDirection());
            anchor.add(centre.x, player.getHeight() + centre.y, centre.z);
        }
        // Rotation is cleared: a passenger's own yaw and pitch would turn the whole arrow.
        anchor.setYaw(0F);
        anchor.setPitch(0F);

        // Parts are rebuilt rather than repaired when they are gone, in another world, far behind, or
        // no longer shown to the owner: Paper forgets showEntity once an entity stops being tracked.
        displays.removeIf(display -> {
            boolean stale = !display.isValid()
                    || display.getWorld() != player.getWorld()
                    || display.getLocation().distanceSquared(anchor) > ARROW_REBUILD_DISTANCE * ARROW_REBUILD_DISTANCE
                    || !player.canSee(display);
            if (stale) {
                removeArrowPart(session, display);
            }
            return stale;
        });
        while (displays.size() < parts.size()) {
            displays.add(spawnArrowPart(player, anchor, parts.get(displays.size()), rides));
        }
        for (int i = 0; i < parts.size(); i++) {
            ItemDisplay display = displays.get(i);
            if (rides
                    ? display.getLocation().distanceSquared(anchor) > ARROW_LEASH_DISTANCE * ARROW_LEASH_DISTANCE
                    : !display.getLocation().equals(anchor)) {
                display.teleport(anchor);
            }
            if (!display.getTransformation().equals(parts.get(i))) {
                display.setInterpolationDelay(0);
                display.setTransformation(parts.get(i));
            }
        }
    }

    private void updateBossbar(Session session, Waypoint waypoint, Location from, Location target,
                               double walkRemaining, boolean approximate) {
        double remaining = walkRemaining >= 0 ? walkRemaining : switch (waypoint) {
            case Waypoint.Coordinates coords -> ArrivalPolicy.distanceToCoordinate(from, coords);
            case Waypoint.Region region -> {
                RegionManager regionManager = WorldGuard.getInstance().getPlatform().getRegionContainer()
                        .get(BukkitAdapter.adapt(from.getWorld()));
                if (regionManager == null) {
                    yield 0.0;
                }
                ProtectedRegion protectedRegion = regionManager.getRegion(region.id());
                if (protectedRegion == null) {
                    yield 0.0;
                }
                yield ArrivalPolicy.distanceToRegion(from, protectedRegion, false);
            }
        };
        if (session.legStartDistance() < 0 || remaining > session.legStartDistance()) {
            session.setLegStartDistance(remaining);
        }
        double start = session.legStartDistance();
        double progress = start <= 0.0001 ? 1.0 : 1.0 - Math.min(remaining / start, 1.0);
        session.bossBar().setProgress(Math.max(0.0, Math.min(1.0, progress)));
        String format = session.gps()
                ? session.plugin().getLoadedData().gpsBossbarFormat()
                : session.plugin().getLoadedData().bossbarFormat();
        session.bossBar().setTitle(LegacyComponentSerializer.legacySection().serialize(lang.deserialize(format,
                lang.waypointLabel("stop", session.plugin().getLoadedData(), waypoint),
                Placeholder.unparsed("approx", approximate ? "~" : ""),
                Placeholder.unparsed("remaining", String.valueOf(Math.round(remaining))))));
    }

    private void sendNextStopNotification(Player player, Waypoint currentTarget) {
        Session session = sessions.get(player.getUniqueId());
        boolean isFinalWaypoint = session == null || session.nextWaypoint() == null;
        var loadedData = plugin.getLoadedData();
        if (isFinalWaypoint) {
            lang.send(player, "navigation.next-destination",
                    lang.placeholderRaw("prefix", lang.raw("prefix")),
                    lang.waypointLabel("stop", loadedData, currentTarget));
            return;
        }
        String lineText = currentLegLineText(player, currentTarget);
        if (lineText == null) {
            lang.send(player, "navigation.next-stop",
                    lang.placeholderRaw("prefix", lang.raw("prefix")),
                    lang.waypointLabel("stop", loadedData, currentTarget));
            return;
        }
        lang.send(player, "navigation.next-stop-with-line",
                lang.placeholderRaw("prefix", lang.raw("prefix")),
                lang.waypointLabel("stop", loadedData, currentTarget),
                lang.lineNames("line", lineText));
    }

    private void maybeSendUpcomingStopHint(
            Player player,
            Session session,
            RegionManager regionManager,
            Waypoint currentTarget,
            Location currentTargetLoc
    ) {
        Waypoint next = session.nextWaypoint();
        if (next == null || session.upcomingHintSentForIndex() == session.index()) {
            return;
        }
        double remaining = distanceToCurrentLeg(player.getLocation(), regionManager, currentTarget, currentTargetLoc);
        if (remaining <= plugin.getLoadedData().nextStopNotifyDistance()) {
            Waypoint current = session.currentWaypoint();
            String lineText = (current == null) ? null : lineTextBetween(current, next);
            var loadedData = plugin.getLoadedData();
            if (session.nextWaypointAfterNext() == null) {
                lang.send(player, "navigation.upcoming-destination",
                        lang.placeholderRaw("prefix", lang.raw("prefix")),
                        lang.waypointLabel("stop", loadedData, next));
            } else if (lineText == null) {
                lang.send(player, "navigation.upcoming-next-stop",
                        lang.placeholderRaw("prefix", lang.raw("prefix")),
                        lang.waypointLabel("stop", loadedData, next));
            } else {
                lang.send(player, "navigation.upcoming-next-stop-with-line",
                        lang.placeholderRaw("prefix", lang.raw("prefix")),
                        lang.waypointLabel("stop", loadedData, next),
                        lang.lineNames("line", lineText));
            }
            session.setUpcomingHintSentForIndex(session.index());
        }
    }

    private static double distanceToCurrentLeg(
            Location from,
            RegionManager regionManager,
            Waypoint currentTarget,
            Location currentTargetLoc
    ) {
        return switch (currentTarget) {
            case Waypoint.Coordinates coords -> ArrivalPolicy.distanceToCoordinate(from, coords);
            case Waypoint.Region region -> {
                ProtectedRegion protectedRegion = regionManager.getRegion(region.id());
                if (protectedRegion == null) {
                    yield from.distance(currentTargetLoc);
                }
                yield ArrivalPolicy.distanceToRegion(from, protectedRegion, false);
            }
        };
    }

    private String currentLegLineText(Player player, Waypoint currentTarget) {
        Session session = sessions.get(player.getUniqueId());
        if (session == null) {
            return null;
        }
        Waypoint previous = session.previousWaypoint();
        if (previous == null) {
            return null;
        }
        return lineTextBetween(previous, currentTarget);
    }

    private String lineTextBetween(Waypoint from, Waypoint to) {
        return switch (from) {
            case Waypoint.Region fromRegion -> switch (to) {
                case Waypoint.Region toRegion -> lineTextBetweenStops(fromRegion.id(), toRegion.id());
                case Waypoint.Coordinates __ -> null;
            };
            case Waypoint.Coordinates __ -> null;
        };
    }

    private String lineTextBetweenStops(String fromStop, String toStop) {
        Set<String> ids = plugin.getTransitGraph().transitLineNames(fromStop, toStop);
        if (ids.isEmpty()) {
            return null;
        }
        return ids.stream()
                .map(plugin.getLoadedData()::displayLine)
                .sorted()
                .collect(Collectors.joining(", "));
    }

    private TagResolver arrivedDestination(Session session) {
        Waypoint destination = session.previousWaypoint();
        if (destination == null) {
            return lang.placeholder("destination", "destination");
        }
        return lang.waypointLabel("destination", plugin.getLoadedData(), destination);
    }

    private void destroySession(Session session) {
        for (ItemDisplay display : session.arrowBlocks()) {
            removeArrowPart(session, display);
        }
        session.arrowBlocks().clear();
        if (session.bossBar() != null) {
            session.bossBar().removeAll();
        }
    }

    /**
     * Spawns one bar of the arrow, shown only to the navigating player and, when {@code rides},
     * riding them on their screen.
     */
    private ItemDisplay spawnArrowPart(Player player, Location anchor, Transformation part, boolean rides) {
        ItemDisplay spawned = player.getWorld().spawn(anchor, ItemDisplay.class, display -> {
            display.setItemStack(new ItemStack(Material.SMOOTH_QUARTZ));
            display.setTransformation(part);
            display.setBillboard(Display.Billboard.FIXED);
            display.setBrightness(new Display.Brightness(15, 15));
            display.setInterpolationDuration(ARROW_TURN_TICKS);
            display.setTeleportDuration(rides ? 0 : ARROW_FOLLOW_TICKS);
            display.setGlowing(true);
            display.setGlowColorOverride(ARROW_GLOW);
            display.setPersistent(false);
            display.setVisibleByDefault(false);
        });
        if (rides) {
            // Recorded before the player is sent the entity, so the mount sees it arrive.
            arrowMount.add(player, spawned);
        }
        player.showEntity(plugin, spawned);
        return spawned;
    }

    private void removeArrowPart(Session session, ItemDisplay display) {
        arrowMount.remove(session.playerId(), display);
        display.remove();
    }
}
