package com.minecraftcitiesnetwork.directions.navigation;

import com.minecraftcitiesnetwork.directions.drive.TurnKind;
import com.minecraftcitiesnetwork.directions.drive.Turn;
import com.minecraftcitiesnetwork.directions.drive.DriveCues;
import com.minecraftcitiesnetwork.directions.drive.Distances;
import com.minecraftcitiesnetwork.directions.drive.Bearing;
import com.minecraftcitiesnetwork.directions.config.DirectionsSettings;
import com.minecraftcitiesnetwork.directions.DirectionsData;
import com.minecraftcitiesnetwork.directions.drive.DriveReadout;
import com.minecraftcitiesnetwork.directions.drive.HeightHint;
import com.minecraftcitiesnetwork.directions.drive.LandVehicles;
import com.minecraftcitiesnetwork.directions.drive.TravelMode;
import com.minecraftcitiesnetwork.directions.drive.AutopilotRequest;
import com.minecraftcitiesnetwork.directions.drive.DriveAutopilot;
import com.minecraftcitiesnetwork.directions.drive.bukkit.Autopilots;
import com.minecraftcitiesnetwork.directions.drive.bukkit.DriveGuide;
import com.minecraftcitiesnetwork.directions.drive.bukkit.DriveLabel;
import com.minecraftcitiesnetwork.directions.drive.bukkit.RoadNetworks;
import com.minecraftcitiesnetwork.directions.i18n.MessageKeys;
import com.minecraftcitiesnetwork.directions.i18n.Replies;
import com.minecraftcitiesnetwork.directions.i18n.StatLine;
import com.minecraftcitiesnetwork.directions.walk.Goal;
import com.minecraftcitiesnetwork.directions.walk.bukkit.TrailRenderer;
import com.minecraftcitiesnetwork.directions.walk.bukkit.TrailStyle;
import com.minecraftcitiesnetwork.directions.walk.bukkit.WalkGoals;
import com.minecraftcitiesnetwork.directions.walk.bukkit.WalkGuide;
import com.minecraftcitiesnetwork.directions.walk.bukkit.WalkSearchService;
import com.minecraftcitiesnetwork.directions.resolver.Regions;
import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Input;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Predicate;

public final class NavigationService implements Listener {
    /** Lets a player use autopilot, with /gps or /compass. */
    public static final String AUTOPILOT_PERMISSION = "directions.command.gps.auto";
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
    private static final Transformation UNCHANGED = new Transformation(
            new Vector3f(), new Quaternionf(), new Vector3f(1, 1, 1), new Quaternionf());

    /** Where the arrow points, and the text under it. */
    private record Guidance(@NotNull Location arrowTarget, @NotNull Component label) {
    }

    /** Everything the label shows, so that it is only written when one of them changes. */
    private record LabelKey(@NotNull Waypoint target, DriveReadout.@Nullable Kind kind, @Nullable TurnKind turn,
            int exit,
                            @Nullable Bearing bearing, Distances.@NotNull Rounded distance, Distances.@Nullable Rounded left, int height, boolean approximate) {
    }

    private final JavaPlugin plugin;
    private final AtomicReference<DirectionsData> data;
    /** Holds null while walking paths are off. A reload replaces it. */
    private final AtomicReference<WalkSearchService> walkSearch;
    /** Null without the Vehicles plugin. */
    private final @Nullable LandVehicles<Player> landVehicles;
    /** Null without the Vehicles plugin, or with a version that has no autopilots. */
    private final @Nullable Autopilots vehicleAutopilots;
    private final MessageContainer messages;
    private final DriveLabel driveLabel;
    private final Map<UUID, Session> sessions = new HashMap<>();
    private final ArrowMount arrowMount = new ArrowMount();
    private Predicate<UUID> bedrockPlayers = id -> false;
    private BukkitTask task;
    private long tickCounter;
    private final TickTimes guideTimes = new TickTimes();
    private final TickTimes arrowTimes = new TickTimes();
    private final TickTimes autopilotTimes = new TickTimes();
    /** By driver. One can outlast its session: it brakes to a stop after the destination is reached. */
    private final Map<UUID, Autopilots.Drive> autopilots = new HashMap<>();
    /** Spent on arrows and labels so far this tick. */
    private long arrowNanos;
    private TrailRenderer walkRenderer;
    private TrailRenderer driveRenderer;
    private DirectionsSettings renderedData;

    /**
     * @param walkSearch        holds null while walking paths are off
     * @param landVehicles      null without the Vehicles plugin
     * @param vehicleAutopilots null without the Vehicles plugin, or with a version that has no autopilots
     */
    public NavigationService(@NotNull JavaPlugin plugin, @NotNull AtomicReference<DirectionsData> data,
            @NotNull AtomicReference<WalkSearchService> walkSearch, @Nullable LandVehicles<Player> landVehicles,
            @Nullable Autopilots vehicleAutopilots, @NotNull MessageContainer messages) {
        this.plugin = plugin;
        this.data = data;
        this.walkSearch = walkSearch;
        this.landVehicles = landVehicles;
        this.vehicleAutopilots = vehicleAutopilots;
        this.messages = messages;
        this.driveLabel = new DriveLabel(messages);
    }

    private @NotNull DirectionsSettings settings() {
        return data.get().settings();
    }

    private void send(@NotNull Player player, @NotNull String key, @NotNull TagResolver... resolvers) {
        player.sendMessage(messages.messageFor(key, resolvers));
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
        releaseAutopilots();
        for (Session session : new ArrayList<>(sessions.values())) {
            hideArrow(session);
        }
        sessions.clear();
        arrowMount.unregister();
    }

    public void startNavigation(@NotNull Player player, @NotNull List<Leg> legs) {
        startNavigation(player, legs, false);
    }

    /** Direct navigation (/gps, /compass, fallbacks): one walking leg to the destination. */
    public void startGpsNavigation(@NotNull Player player, @NotNull Waypoint destination) {
        startNavigation(player, List.of(Leg.walk(destination)), true);
    }

    private void startNavigation(@NotNull Player player, @NotNull List<Leg> legs, boolean gps) {
        if (autopilots.containsKey(player.getUniqueId())) {
            send(player, MessageKeys.DRIVING_AUTOPILOT_ENDED);
        }
        stopNavigation(player);
        if (legs.isEmpty()) {
            return;
        }

        List<ItemDisplay> arrowBlocks = new ArrayList<>();
        Session session = new Session(player.getUniqueId(), legs, 0, arrowBlocks, gps);
        sessions.put(player.getUniqueId(), session);
    }

    public boolean stopNavigation(@NotNull Player player) {
        Autopilots.Drive drive = autopilots.get(player.getUniqueId());
        if (drive != null) {
            drive.release();
        }
        Session existing = sessions.remove(player.getUniqueId());
        if (existing != null) {
            hideArrow(existing);
            return true;
        }
        return false;
    }

    @EventHandler
    public void onQuit(@NotNull PlayerQuitEvent event) {
        stopNavigation(event.getPlayer());
    }

    /** Lines for {@code /directions debug walk}. */
    public @NotNull List<StatLine> describe() {
        return List.of(guideTimes.describe(MessageKeys.DEBUG_TICK_GUIDING, sessions.size()), arrowTimes.describe(MessageKeys.DEBUG_TICK_ARROW, sessions.size()),
                autopilotTimes.describe(MessageKeys.DEBUG_TICK_AUTOPILOT, autopilots.size()));
    }

    /** Turns autopilot on for a player, or off if it is on or waiting to be. */
    public void toggleAutopilot(@NotNull Player player) {
        Session session = sessions.get(player.getUniqueId());
        Autopilots.Drive driving = autopilots.get(player.getUniqueId());
        if (driving != null) {
            driving.release();
            send(player, MessageKeys.DRIVING_AUTOPILOT_ENDED);
        } else if (session != null && session.autopilotRequest() != null) {
            session.setAutopilotRequest(null);
            send(player, MessageKeys.DRIVING_AUTOPILOT_CANCELLED);
        } else {
            requestAutopilot(player);
        }
    }

    /** Turns autopilot on for a player, now or once they are on the route. Nothing if it already is. */
    public void requestAutopilot(@NotNull Player player) {
        Session session = sessions.get(player.getUniqueId());
        if (autopilots.containsKey(player.getUniqueId()) || (session != null && session.autopilotRequest() != null)) {
            return;
        }
        DriveAutopilot.Refusal refusal = refusal(player, session);
        if (refusal != null) {
            send(player, Replies.refused(refusal));
            return;
        }
        session.setAutopilotRequest(new AutopilotRequest());
        if (session.driveGuide() != null) {
            tickAutopilotRequest(session, player, session.driveGuide());
        }
    }

    /** What stops a player having autopilot that driving on would not change, or null. */
    private DriveAutopilot.@Nullable Refusal refusal(@NotNull Player player, @Nullable Session session) {
        if (!player.hasPermission(AUTOPILOT_PERMISSION)) {
            return DriveAutopilot.Refusal.NO_PERMISSION;
        }
        if (vehicleAutopilots == null) {
            return DriveAutopilot.Refusal.UNAVAILABLE;
        }
        if (session == null) {
            return DriveAutopilot.Refusal.NO_DESTINATION;
        }
        return switch (session.mode()) {
            case DRIVING -> null;
            case OTHER -> DriveAutopilot.Refusal.NOT_ALLOWED;
            case ON_FOOT -> player.isInsideVehicle() ? DriveAutopilot.Refusal.NO_ROUTE : DriveAutopilot.Refusal.NOT_DRIVING;
        };
    }

    private void tickAutopilotRequest(@NotNull Session session, @NotNull Player player, @NotNull DriveGuide guide) {
        AutopilotRequest request = session.autopilotRequest();
        if (request == null) {
            return;
        }
        Autopilots vehicles = vehicleAutopilots;
        Input keys = player.getCurrentInput();
        switch (request.next(vehicles.refusal(player, guide),
                keys.isForward() || keys.isBackward() || keys.isLeft() || keys.isRight())) {
            case AutopilotRequest.Step.Wait __ -> {
            }
            case AutopilotRequest.Step.Say say -> send(player, Replies.waiting(say.what()));
            case AutopilotRequest.Step.Refuse refuse -> {
                session.setAutopilotRequest(null);
                send(player, Replies.refused(refuse.why()));
            }
            case AutopilotRequest.Step.Start __ -> {
                session.setAutopilotRequest(null);
                Autopilots.Drive drive = vehicles.start(player, guide, why -> autopilotEnded(player, why));
                if (drive == null) {
                    send(player, Replies.refused(DriveAutopilot.Refusal.NOT_ALLOWED));
                } else {
                    autopilots.put(player.getUniqueId(), drive);
                    send(player, MessageKeys.DRIVING_AUTOPILOT_STARTED);
                }
            }
        }
    }

    private void autopilotEnded(@NotNull Player player, DriveAutopilot.@Nullable Stop why) {
        autopilots.remove(player.getUniqueId());
        if (why == null) {
            return;
        }
        Component message = messages.messageFor(Replies.stopped(why));
        player.sendMessage(why.resumes() && sessions.containsKey(player.getUniqueId())
                ? message.append(autopilotButton(MessageKeys.DRIVING_AUTOPILOT_BUTTON_RESUME)) : message);
    }

    /** Whether to offer a player autopilot: they can have it, and it is not on or asked for. */
    private boolean offersAutopilot(@NotNull Player player, @NotNull Session session) {
        return session.autopilotRequest() == null && !autopilots.containsKey(player.getUniqueId())
                && refusal(player, session) == null && vehicleAutopilots.allowed(player);
    }

    /** A button in chat that turns autopilot on, and never off, however old it is. */
    private @NotNull Component autopilotButton(@NotNull String key) {
        return Component.space().append(messages.messageFor(key)
                .clickEvent(ClickEvent.runCommand("/gps auto on"))
                .hoverEvent(HoverEvent.showText(messages.messageFor(MessageKeys.DRIVING_AUTOPILOT_BUTTON_HOVER))));
    }

    /** The destination is reached: the vehicle brakes to a stop by itself. */
    private void finishAutopilot(@NotNull UUID player) {
        Autopilots.Drive drive = autopilots.get(player);
        if (drive != null) {
            drive.finish(DriveAutopilot.Stop.ARRIVED);
        }
    }

    private void releaseAutopilots() {
        for (Autopilots.Drive drive : List.copyOf(autopilots.values())) {
            drive.release();
        }
    }

    private void tick() {
        tickCounter++;
        if (!autopilots.isEmpty()) {
            autopilotTimes.record(autopilots.values().stream().mapToLong(Autopilots.Drive::takeNanos).sum());
        }
        if (sessions.isEmpty()) {
            return;
        }
        long started = System.nanoTime();
        arrowNanos = 0;
        refreshRenderers();
        tickSessions();
        guideTimes.record(System.nanoTime() - started - arrowNanos);
        arrowTimes.record(arrowNanos);
    }

    private void tickSessions() {
        for (Session session : new ArrayList<>(sessions.values())) {
            Player player = Bukkit.getPlayer(session.playerId());
            if (player == null || !player.isOnline()) {
                sessions.remove(session.playerId());
                hideArrow(session);
                continue;
            }

            RegionManager regionManager = Regions.in(player.getWorld());
            if (regionManager == null) {
                continue;
            }

            Waypoint currentTarget = session.currentWaypoint();
            if (currentTarget == null) {
                send(player, MessageKeys.NAVIGATION_ARRIVED,
                        arrivedDestination(session));
                finishAutopilot(session.playerId());
                sessions.remove(session.playerId());
                hideArrow(session);
                continue;
            }

            boolean isConfiguredStop = switch (currentTarget) {
                case Waypoint.Region regionWaypoint ->
                        settings().stopsById().containsKey(regionWaypoint.id());
                case Waypoint.Coordinates __ -> false;
            };
            if (ArrivalPolicy.shouldAdvanceAtWaypoint(
                    session,
                    player,
                    regionManager,
                    currentTarget,
                    isConfiguredStop,
                    settings().stopArrivalBuffer(),
                    settings().coordinateArrivalRadius(),
                    settings().departureClearanceRadius()
            )) {
                session.advance();
                currentTarget = session.currentWaypoint();
                if (currentTarget == null) {
                    send(player, MessageKeys.NAVIGATION_ARRIVED,
                            arrivedDestination(session));
                    finishAutopilot(session.playerId());
                    sessions.remove(session.playerId());
                    hideArrow(session);
                    continue;
                }
                sendNextStopNotification(player, currentTarget);
            }

            Location targetLoc = targetLocation(player, regionManager, currentTarget);
            if (targetLoc == null) {
                continue;
            }
            maybeSendUpcomingStopHint(player, session, regionManager, currentTarget, targetLoc);
            Guidance guidance = guidance(session, player, regionManager, currentTarget, targetLoc);
            long arrowStarted = System.nanoTime();
            if (autopilots.containsKey(player.getUniqueId())) {
                hideArrow(session);
            } else {
                updateArrow(player, session, guidance.arrowTarget(), guidance.label());
            }
            arrowNanos += System.nanoTime() - arrowStarted;
        }
    }

    /** Guides the player the way they are travelling: along a walking route, by road, or straight there. */
    private @NotNull Guidance guidance(@NotNull Session session, @NotNull Player player,
            @NotNull RegionManager regionManager, @NotNull Waypoint target,
                              @NotNull Location targetLoc) {
        RoadNetworks.Roads roads = roadsFor(session, player);
        session.setMode(roads == null ? TravelMode.ON_FOOT
                : TravelMode.of(player.isInsideVehicle(), landVehicles.carries(player)));
        return switch (session.mode()) {
            case DRIVING -> {
                DriveGuide guide = updateDriveGuide(session, player, regionManager, target, roads);
                yield guide == null ? straight(session, player, regionManager, target, targetLoc)
                        : byRoad(guide, session, player, regionManager, target, targetLoc);
            }
            case ON_FOOT -> {
                WalkGuide guide = updateWalkGuide(session, player, regionManager);
                yield guide == null || guide.visibleRoute() == null
                        ? straight(session, player, regionManager, target, targetLoc)
                        : new Guidance(guide.arrowTarget(player),
                                plainLabel(session, target, guide.remaining(player), guide.approximate(), 0));
            }
            case OTHER -> straight(session, player, regionManager, target, targetLoc);
        };
    }

    private @NotNull Guidance byRoad(@NotNull DriveGuide guide, @NotNull Session session, @NotNull Player player,
            @NotNull RegionManager regionManager,
                            @NotNull Waypoint target, @NotNull Location targetLoc) {
        DriveReadout readout = guide.readout(player, targetLoc,
                distanceToCurrentLeg(player.getLocation(), regionManager, target, targetLoc));
        if (readout.kind() == DriveReadout.Kind.STRAIGHT) {
            return straight(session, player, regionManager, target, targetLoc);
        }
        if (settings().drive().chat()) {
            DriveCues.Cue cue = guide.cue(session.cues(), readout);
            if (cue != null) {
                Component said = driveLabel.chat(cue, Replies.place("stop", settings(), target));
                player.sendMessage(cue instanceof DriveCues.Cue.Route && offersAutopilot(player, session)
                        ? said.append(autopilotButton(MessageKeys.DRIVING_AUTOPILOT_BUTTON_START)) : said);
            }
        }
        int height = readout.kind() == DriveReadout.Kind.ARRIVING ? height(session, player, regionManager, target) : 0;
        Turn turn = readout.turn();
        LabelKey key = new LabelKey(target, readout.kind(), turn == null ? null : turn.kind(), turn == null ? 0 : turn.exit(),
                readout.bearing(), Distances.round(readout.distance()), Distances.round(readout.left()), height, false);
        return new Guidance(guide.arrowTarget(targetLoc), session.label(key, () ->
                driveLabel.text(readout, Replies.place("stop", settings(), target))
                        .append(driveLabel.height(height))));
    }

    /** The arrow straight at the destination, with how far above or below it is for /gps and /compass. */
    private @NotNull Guidance straight(@NotNull Session session, @NotNull Player player,
            @NotNull RegionManager regionManager, @NotNull Waypoint target,
                              @NotNull Location targetLoc) {
        int height = session.gps() ? height(session, player, regionManager, target) : 0;
        double remaining = distanceToCurrentLeg(player.getLocation(), regionManager, target, targetLoc);
        return new Guidance(targetLoc, plainLabel(session, target, remaining, false, height));
    }

    private int height(@NotNull Session session, @NotNull Player player, @NotNull RegionManager regionManager,
            @NotNull Waypoint target) {
        Goal goal = session.goal(() -> WalkGoals.forWaypoint(target, regionManager, settings()));
        return goal == null ? 0 : HeightHint.blocks(goal.bounds(), player.getLocation().getY());
    }

    /** The roads to guide this player by when they drive, or null when there is no road guidance for them. */
    private RoadNetworks.@Nullable Roads roadsFor(@NotNull Session session, @NotNull Player player) {
        LandVehicles<Player> vehicles = landVehicles;
        if (!session.gps() || !settings().drive().enabled() || vehicles == null || !vehicles.available()) {
            return null;
        }
        return data.get().roads().in(player.getWorld().getName());
    }

    /** Keeps a road guide for the world the player is in, ticks it, and draws its trail. */
    private @Nullable DriveGuide updateDriveGuide(@NotNull Session session, @NotNull Player player,
            @NotNull RegionManager regionManager,
                                                  @NotNull Waypoint target, RoadNetworks.@NotNull Roads roads) {
        DriveGuide guide = session.driveGuide();
        if (guide == null || !guide.world().equals(player.getWorld())) {
            Goal goal = WalkGoals.forWaypoint(target, regionManager, settings());
            if (goal == null) {
                session.clearGuide();
                return null;
            }
            guide = new DriveGuide(data.get().roads(), roads, player.getWorld(), goal,
                    settings().drive(), walkSearch.get());
            session.setDriveGuide(guide);
        }
        guide.tick(player);
        Autopilots.Drive autopilot = autopilots.get(player.getUniqueId());
        if (autopilot != null) {
            autopilot.follow(guide);
        }
        tickAutopilotRequest(session, player, guide);
        if (guide.takeNoRouteMessage()) {
            send(player, MessageKeys.DRIVING_NO_ROUTE);
        }
        if (!autopilots.containsKey(player.getUniqueId())) {
            driveRenderer.render(player, guide::trail, tickCounter);
        }
        return guide;
    }

    private static @NotNull Location targetLocation(@NotNull Player player, @NotNull RegionManager regionManager,
            @NotNull Waypoint waypoint) {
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
    private @Nullable WalkGuide updateWalkGuide(@NotNull Session session, @NotNull Player player,
            @NotNull RegionManager regionManager) {
        WalkSearchService service = walkSearch.get();
        Leg leg = session.currentLeg();
        if (service == null || leg == null || leg.kind() != LegKind.WALK) {
            session.clearGuide();
            return null;
        }
        if (session.guide() == null || session.guideLeg() != session.index()) {
            Goal goal = WalkGoals.forWaypoint(leg.target(), regionManager, settings());
            if (goal == null) {
                session.clearGuide();
                return null;
            }
            session.setGuide(new WalkGuide(service, player.getWorld(), goal), session.index());
        }
        WalkGuide guide = session.guide();
        guide.tick(player);
        if (guide.takeNoRouteMessage()) {
            send(player, MessageKeys.WALK_NO_ROUTE);
        }
        walkRenderer.render(player, guide::trail, tickCounter);
        return guide;
    }

    /** Makes the renderers again after a reload. */
    private void refreshRenderers() {
        DirectionsSettings current = settings();
        if (renderedData != current) {
            walkRenderer = new TrailRenderer(TrailStyle.walking(current.walk(), plugin.getLogger()), current.walk());
            driveRenderer = new TrailRenderer(TrailStyle.driving(current.drive(), current.walk(), plugin.getLogger()), current.walk());
            renderedData = current;
        }
    }

    /** Forgets every guide; used when a reload replaces the search service and the roads. */
    public void dropGuides() {
        List<UUID> driven = List.copyOf(autopilots.keySet());
        releaseAutopilots();
        for (UUID id : driven) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) {
                Component message = messages.messageFor(MessageKeys.DRIVING_AUTOPILOT_ENDED);
                player.sendMessage(sessions.containsKey(id) ? message.append(autopilotButton(MessageKeys.DRIVING_AUTOPILOT_BUTTON_RESUME)) : message);
            }
        }
        for (Session session : sessions.values()) {
            session.clearGuide();
        }
    }

    private void updateArrow(@NotNull Player player, @NotNull Session session, @NotNull Location target,
            @NotNull Component labelText) {
        Location playerLoc = player.getLocation();
        Vector toTarget = target.toVector().subtract(playerLoc.toVector());
        if (toTarget.lengthSquared() < 1.0E-8) {
            return;
        }
        Vector turned = session.arrowPointing() == null
                ? toTarget.normalize()
                : ArrowShape.turnToward(session.arrowPointing(), toTarget);
        session.setArrowPointing(turned);
        Vector pointing = session.drawnPointing(turned);
        Vector looking = session.drawnLooking(playerLoc.getDirection());
        // Bedrock clients pose a rider themselves, which pulls the arrow aside, so for Bedrock players
        // the arrow is placed in the world instead: its entities sit at its centre, in front of the
        // player's eyes, and its transformation only holds its shape. Moving the entities is what
        // Bedrock clients follow closely; the shape then only changes as the arrow turns.
        boolean rides = !bedrockPlayers.test(player.getUniqueId());
        List<Transformation> parts = rides
                ? ArrowShape.parts(pointing, looking)
                : ArrowShape.partsAroundCentre(pointing);
        List<ItemDisplay> displays = session.arrowBlocks();
        Location anchor = playerLoc.clone();
        if (!rides) {
            Vector3f centre = ArrowShape.centre(looking);
            anchor.add(centre.x, player.getHeight() + centre.y, centre.z);
        }
        // Rotation is cleared: a passenger's own yaw and pitch would turn the whole arrow.
        anchor.setYaw(0F);
        anchor.setPitch(0F);

        displays.removeIf(display -> {
            boolean stale = isStale(player, display, anchor);
            if (stale) {
                removeArrowPart(session, display);
            }
            return stale;
        });
        while (displays.size() < parts.size()) {
            displays.add(spawnPart(player, anchor, ItemDisplay.class, parts.get(displays.size()), rides, display -> {
                display.setItemStack(new ItemStack(Material.SMOOTH_QUARTZ));
                display.setBillboard(Display.Billboard.FIXED);
                display.setGlowing(true);
                display.setGlowColorOverride(ARROW_GLOW);
            }));
        }
        for (int i = 0; i < parts.size(); i++) {
            place(displays.get(i), anchor, parts.get(i), rides);
        }
        updateLabel(player, session, anchor, pointing, looking, rides, labelText);
    }

    /** Keeps the distance label under the arrow, placed the same way as the arrow's bars. */
    private void updateLabel(@NotNull Player player, @NotNull Session session, @NotNull Location anchor,
            @NotNull Vector pointing, @NotNull Vector looking,
                             boolean rides, @NotNull Component text) {
        Location at;
        Transformation placed;
        if (rides) {
            at = anchor;
            placed = ArrowShape.label(pointing, looking);
        } else {
            // A Bedrock player's label is put under the arrow's centre and their client turns it to face them.
            at = anchor.clone().subtract(0, ArrowShape.labelDrop(pointing), 0);
            placed = UNCHANGED;
        }
        TextDisplay label = session.arrowLabel();
        if (label != null && isStale(player, label, at)) {
            removeArrowPart(session, label);
            label = null;
        }
        if (label == null) {
            label = spawnPart(player, at, TextDisplay.class, placed, rides, display -> {
                display.setBillboard(rides ? Display.Billboard.FIXED : Display.Billboard.CENTER);
                display.setAlignment(TextDisplay.TextAlignment.CENTER);
                display.setShadowed(true);
            });
            session.setArrowLabel(label);
        }
        place(label, at, placed, rides);
        if (session.showLabel(text)) {
            label.text(text);
        }
    }

    /**
     * Moves a part of the arrow to {@code at} and gives it {@code shape}. A riding part is only moved back
     * once it falls behind on the server; a Bedrock player's part goes exactly where it is put.
     */
    private static void place(@NotNull Display display, @NotNull Location at, @NotNull Transformation shape,
            boolean rides) {
        if (rides
                ? display.getLocation().distanceSquared(at) > ARROW_LEASH_DISTANCE * ARROW_LEASH_DISTANCE
                : !display.getLocation().equals(at)) {
            display.teleport(at);
        }
        if (!display.getTransformation().equals(shape)) {
            display.setInterpolationDelay(0);
            display.setTransformation(shape);
        }
    }

    /**
     * Whether a part of the arrow must be rebuilt rather than repaired: it is gone, in another world,
     * far behind, or no longer shown to the owner. Paper forgets showEntity once an entity stops being tracked.
     */
    private static boolean isStale(@NotNull Player player, @NotNull Display display, @NotNull Location anchor) {
        return !display.isValid()
                || display.getWorld() != player.getWorld()
                || display.getLocation().distanceSquared(anchor) > ARROW_REBUILD_DISTANCE * ARROW_REBUILD_DISTANCE
                || !player.canSee(display);
    }

    /** The destination and the distance to it, as messages.yml lays them out. */
    private @NotNull Component plainLabel(@NotNull Session session, @NotNull Waypoint waypoint, double remaining,
            boolean approximate, int height) {
        String blocks = String.valueOf(Math.round(remaining));
        LabelKey key = new LabelKey(waypoint, null, null, 0, null, new Distances.Rounded(blocks, false), null, height, approximate);
        return session.label(key, () -> {
            return messages.messageFor(
                    session.gps() ? MessageKeys.NAVIGATION_GPS_ARROW_LABEL : MessageKeys.NAVIGATION_ARROW_LABEL,
                    Replies.place("stop", settings(), waypoint),
                    MessageContainer.markup("approx", approximate
                            ? messages.messageFor(MessageKeys.NAVIGATION_APPROXIMATE) : Component.empty()),
                    MessageContainer.value("remaining", blocks)).append(driveLabel.height(height));
        });
    }

    private void sendNextStopNotification(@NotNull Player player, @NotNull Waypoint currentTarget) {
        Session session = sessions.get(player.getUniqueId());
        boolean isFinalWaypoint = session == null || session.nextWaypoint() == null;
        DirectionsSettings settings = settings();
        if (isFinalWaypoint) {
            send(player, MessageKeys.NAVIGATION_NEXT_DESTINATION,
                    Replies.place("stop", settings, currentTarget));
            return;
        }
        Set<String> lines = currentLegLines(player, currentTarget);
        if (lines.isEmpty()) {
            send(player, MessageKeys.NAVIGATION_NEXT_STOP,
                    Replies.place("stop", settings, currentTarget));
            return;
        }
        send(player, MessageKeys.NAVIGATION_NEXT_STOP_WITH_LINE,
                Replies.place("stop", settings, currentTarget),
                Replies.lines("line", settings, lines));
    }

    private void maybeSendUpcomingStopHint(
            @NotNull Player player,
            @NotNull Session session,
            @NotNull RegionManager regionManager,
            @NotNull Waypoint currentTarget,
            @NotNull Location currentTargetLoc
    ) {
        Waypoint next = session.nextWaypoint();
        if (next == null || session.upcomingHintSentForIndex() == session.index()) {
            return;
        }
        double remaining = distanceToCurrentLeg(player.getLocation(), regionManager, currentTarget, currentTargetLoc);
        if (remaining <= settings().nextStopNotifyDistance()) {
            Waypoint current = session.currentWaypoint();
            Set<String> lines = current == null ? Set.of() : linesBetween(current, next);
            DirectionsSettings settings = settings();
            if (session.nextWaypointAfterNext() == null) {
                send(player, MessageKeys.NAVIGATION_UPCOMING_DESTINATION,
                        Replies.place("stop", settings, next));
            } else if (lines.isEmpty()) {
                send(player, MessageKeys.NAVIGATION_UPCOMING_NEXT_STOP,
                        Replies.place("stop", settings, next));
            } else {
                send(player, MessageKeys.NAVIGATION_UPCOMING_NEXT_STOP_WITH_LINE,
                        Replies.place("stop", settings, next),
                        Replies.lines("line", settings, lines));
            }
            session.setUpcomingHintSentForIndex(session.index());
        }
    }

    private static double distanceToCurrentLeg(
            @NotNull Location from,
            @NotNull RegionManager regionManager,
            @NotNull Waypoint currentTarget,
            @NotNull Location currentTargetLoc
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

    private @NotNull Set<String> currentLegLines(@NotNull Player player, @NotNull Waypoint currentTarget) {
        Session session = sessions.get(player.getUniqueId());
        Waypoint previous = session == null ? null : session.previousWaypoint();
        return previous == null ? Set.of() : linesBetween(previous, currentTarget);
    }

    /** The ids of the lines from one stop to the next, or none when that part is walked. */
    private @NotNull Set<String> linesBetween(@NotNull Waypoint from, @NotNull Waypoint to) {
        return from instanceof Waypoint.Region start && to instanceof Waypoint.Region end
                ? data.get().graph().transitLineNames(start.id(), end.id()) : Set.of();
    }

    private @NotNull TagResolver arrivedDestination(@NotNull Session session) {
        // A trip has at least one leg, and it has arrived, so there is a leg before this one.
        Waypoint destination = Objects.requireNonNull(session.previousWaypoint());
        return Replies.place("destination", settings(), destination);
    }

    /** Takes the arrow and its label away. The next {@link #updateArrow} draws them again. */
    private void hideArrow(@NotNull Session session) {
        for (ItemDisplay display : session.arrowBlocks()) {
            removeArrowPart(session, display);
        }
        session.arrowBlocks().clear();
        if (session.arrowLabel() != null) {
            removeArrowPart(session, session.arrowLabel());
            session.setArrowLabel(null);
        }
    }

    /**
     * Spawns one part of the arrow, shown only to the navigating player and, when {@code rides},
     * riding them on their screen. {@code style} sets what is particular to the part.
     */
    private <T extends Display> @NotNull T spawnPart(@NotNull Player player, @NotNull Location at,
            @NotNull Class<T> type, @NotNull Transformation shape,
                                            boolean rides, @NotNull Consumer<T> style) {
        T spawned = player.getWorld().spawn(at, type, display -> {
            display.setTransformation(shape);
            display.setBrightness(new Display.Brightness(15, 15));
            display.setInterpolationDuration(ARROW_TURN_TICKS);
            display.setTeleportDuration(rides ? 0 : ARROW_FOLLOW_TICKS);
            display.setPersistent(false);
            display.setVisibleByDefault(false);
            style.accept(display);
        });
        if (rides) {
            // Recorded before the player is sent the entity, so the mount sees it arrive.
            arrowMount.add(player, spawned);
        }
        player.showEntity(plugin, spawned);
        return spawned;
    }

    private void removeArrowPart(@NotNull Session session, @NotNull Display display) {
        arrowMount.remove(session.playerId(), display);
        display.remove();
    }
}
