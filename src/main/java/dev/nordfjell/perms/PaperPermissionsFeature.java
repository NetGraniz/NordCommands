package dev.nordfjell.perms;

import io.papermc.paper.connection.PlayerConfigurationConnection;
import io.papermc.paper.connection.PlayerLoginConnection;
import io.papermc.paper.event.connection.PlayerConnectionValidateLoginEvent;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.permissions.Permission;
import org.bukkit.plugin.java.JavaPlugin;

public final class PaperPermissionsFeature implements Listener {
    private final JavaPlugin host;
    private final PermissionEngine engine = new PermissionEngine();
    private final Injector injector = new Injector();
    private final PolicyLoader loader = new PolicyLoader();
    private final AtomicBoolean loading = new AtomicBoolean();
    private final AtomicBoolean closing = new AtomicBoolean();
    private volatile Policy source;
    private volatile Map<String, Permission> registry = Map.of();
    private ExecutorService io;
    private volatile boolean started;
    private Path policyPath;

    public PaperPermissionsFeature(JavaPlugin host) {
        this.host = host;
    }

    public void enable() {
        io =
                Executors.newSingleThreadExecutor(
                        Thread.ofPlatform()
                                .name("NordCommands-permissions")
                                .daemon(true)
                                .factory());
        Bukkit.getPluginManager().registerEvents(this, host);
        policyPath = host.getDataFolder().toPath().resolve("permissions.yml");
        if (!Files.exists(policyPath)) host.saveResource("permissions.yml", false);
        try {
            injector.validatePlatform();
            updateRegistry();
            engine.trustedVelocityIdentity =
                    VelocityIdentityTrust.load(Path.of("config", "paper-global.yml"));
            source = loader.load(policyPath);
            engine.policy.set(PermissionEngine.expand(source, registry));
            started = true;
            if (!engine.trustedVelocityIdentity)
                host.getLogger()
                        .warning(
                                "Velocity Modern Forwarding is not configured for online-mode identities; moderator permissions remain denied");
            host.getLogger()
                    .info(
                            "Integrated permissions ready; "
                                    + source.members().size()
                                    + " moderator UUIDs.");
        } catch (Exception error) {
            host.getLogger()
                    .severe(
                            "Permission provider startup refused: "
                                    + error.getClass().getSimpleName()
                                    + ". Check permissions.yml and provider compatibility.");
            engine.policy.set(null);
        }
        if (!Bukkit.getOnlinePlayers().isEmpty())
            fatal("Live permission-provider loading is unsupported; use a full restart");
    }

    public void disable() {
        closing.set(true);
        engine.policy.set(null);
        if (io != null) io.shutdownNow();
        if (started && !Bukkit.isStopping()) Bukkit.shutdown();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void login(PlayerConnectionValidateLoginEvent event) {
        var connection = event.getConnection();
        var profile =
                connection instanceof PlayerLoginConnection login
                        ? login.getUnsafeProfile()
                        : connection instanceof PlayerConfigurationConnection configuration
                                ? configuration.getProfile()
                                : null;
        var id = profile == null ? null : profile.getId();
        boolean operator =
                id != null
                        && Bukkit.getOperators().stream()
                                .anyMatch(op -> id.equals(op.getUniqueId()));
        if (engine.policy.get() == null || operator)
            event.kickMessage(
                    Component.text(
                            "Permission provider unavailable or OP account unsupported. Contact the administrator."));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void join(PlayerJoinEvent event) {
        if (event.getPlayer().isOp() || engine.policy.get() == null) {
            event.getPlayer()
                    .kick(
                            Component.text(
                                    "Permission provider unavailable or OP account unsupported."));
            return;
        }
        try {
            injector.install(event.getPlayer(), engine);
            injector.verify(event.getPlayer());
            event.getPlayer().updateCommands();
        } catch (Exception error) {
            fatal("Cannot install or verify permissible on join");
        }
    }

    @EventHandler
    public void enabled(PluginEnableEvent event) {
        if (closing.get()) return;
        try {
            updateRegistry();
            if (source != null) engine.policy.set(PermissionEngine.expand(source, registry));
        } catch (Exception error) {
            fatal("Cannot expand registered permission children");
        }
    }

    private void updateRegistry() {
        Map<String, Permission> copy = new HashMap<>();
        Bukkit.getPluginManager()
                .getPermissions()
                .forEach(
                        permission -> copy.put(Policy.normalize(permission.getName()), permission));
        registry = Map.copyOf(copy);
    }

    private void fatal(String message) {
        closing.set(true);
        engine.policy.set(null);
        host.getLogger()
                .severe(message + "; stopping the server rather than granting fallback rights");
        Bukkit.shutdown();
    }

    public boolean command(CommandSender sender, String[] args) {
        if (!(sender instanceof ConsoleCommandSender)) {
            sender.sendMessage("Permission management is available only from the server console.");
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("status")) {
            Policy active = engine.policy.get();
            sender.sendMessage(
                    "NordCommands permissions: "
                            + (active == null
                                    ? "UNAVAILABLE"
                                    : "ready; moderator UUIDs=" + active.members().size())
                            + "; Velocity online identity="
                            + engine.trustedVelocityIdentity);
            return true;
        }
        if (args.length != 1 || !args[0].equalsIgnoreCase("reload")) return false;
        if (closing.get() || Bukkit.isStopping()) {
            sender.sendMessage("Refused: server is stopping.");
            return true;
        }
        if (!loading.compareAndSet(false, true)) {
            sender.sendMessage("Permission reload already in progress.");
            return true;
        }
        try {
            io.execute(this::readPolicy);
        } catch (RejectedExecutionException rejected) {
            loading.set(false);
            sender.sendMessage("Permission reload unavailable.");
        }
        return true;
    }

    private void readPolicy() {
        try {
            Policy candidate = loader.load(policyPath);
            Bukkit.getGlobalRegionScheduler().execute(host, () -> applyPolicy(candidate));
        } catch (Exception error) {
            loading.set(false);
            logRejected(error);
        }
    }

    private void applyPolicy(Policy candidate) {
        boolean applied = false;
        try {
            if (closing.get() || !host.isEnabled() || Bukkit.isStopping()) return;
            updateRegistry();
            Policy expanded = PermissionEngine.expand(candidate, registry);
            source = candidate;
            engine.policy.set(expanded);
            started = true;
            applied = true;
            host.getLogger()
                    .info("Permissions reloaded; moderator UUIDs=" + candidate.members().size());
            Bukkit.getOnlinePlayers()
                    .forEach(
                            player ->
                                    player.getScheduler()
                                            .run(host, ignored -> player.updateCommands(), null));
        } catch (Exception error) {
            if (applied) {
                host.getLogger()
                        .warning(
                                "Permissions applied but command refresh failed: "
                                        + error.getClass().getSimpleName());
            } else {
                logRejected(error);
            }
        } finally {
            loading.set(false);
        }
    }

    private void logRejected(Exception error) {
        host.getLogger()
                .warning(
                        "Permission reload rejected; previous policy retained: "
                                + error.getClass().getSimpleName());
    }

    public List<String> tab(CommandSender sender, String[] args) {
        return sender instanceof ConsoleCommandSender && args.length == 1
                ? List.of("reload", "status")
                : List.of();
    }
}
