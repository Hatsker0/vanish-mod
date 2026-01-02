package ry.SADX2423.vanish_mod;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.*;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Type;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class GhostManager {
    private static final Logger LOGGER = LogManager.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String VANISH_DATA_FILE = "vanishmod.json";

    private final Set<UUID> vanishedPlayers = ConcurrentHashMap.newKeySet();
    private final Map<UUID, VanishData> vanishDataMap = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastTabCleanup = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastVisibilityCheck = new ConcurrentHashMap<>();
    private final Set<UUID> forceHiddenPlayers = ConcurrentHashMap.newKeySet();

    private File dataFile;
    private long lastGlobalCleanupTime = 0;
    private static final long TAB_CLEANUP_INTERVAL = 200; // 0.2 секунды
    private static final long GLOBAL_CLEANUP_INTERVAL = 500; // 0.5 секунды
    private static final long VISIBILITY_CHECK_INTERVAL = 1000; // 1 секунда

    // Безопасные методы для доступа к конфигурации
    private boolean isConfigEnabled() {
        try {
            return Config.isEnabled();
        } catch (Exception e) {
            return true;
        }
    }

    private boolean shouldPersistState() {
        try {
            return Config.shouldPersistVanishState();
        } catch (Exception e) {
            return true;
        }
    }

    private boolean shouldHideFromTabList() {
        try {
            return Config.shouldHideFromTabList();
        } catch (Exception e) {
            return true;
        }
    }

    private boolean shouldHideFromMobs() {
        try {
            return Config.shouldHideFromMobs();
        } catch (Exception e) {
            return true;
        }
    }

    private boolean shouldDisableCollisions() {
        try {
            return Config.shouldDisableCollisions();
        } catch (Exception e) {
            return true;
        }
    }

    private boolean isSilentMode() {
        try {
            return Config.isSilentMode();
        } catch (Exception e) {
            return true;
        }
    }

    private boolean isInvulnerable() {
        try {
            return Config.isInvulnerable();
        } catch (Exception e) {
            return true;
        }
    }

    private boolean isDebugMode() {
        try {
            return Config.isDebugMode();
        } catch (Exception e) {
            return false;
        }
    }

    private int getDefaultPermissionLevel() {
        try {
            return Config.getDefaultPermissionLevel();
        } catch (Exception e) {
            return 2;
        }
    }

    private boolean shouldBroadcastVanishState() {
        try {
            return Config.shouldBroadcastVanishState();
        } catch (Exception e) {
            return false;
        }
    }

    private String getVanishEnabledMessage() {
        try {
            return Config.getVanishEnabledMessage();
        } catch (Exception e) {
            return "§aVanish mode enabled. You are now completely invisible.";
        }
    }

    private String getVanishDisabledMessage() {
        try {
            return Config.getVanishDisabledMessage();
        } catch (Exception e) {
            return "§cVanish mode disabled. You are now visible.";
        }
    }

    private String getVanishEnabledByAdminMessage() {
        try {
            return Config.getVanishEnabledByAdminMessage();
        } catch (Exception e) {
            return "§aYou have been vanished by an administrator.";
        }
    }

    private String getVanishDisabledByAdminMessage() {
        try {
            return Config.getVanishDisabledByAdminMessage();
        } catch (Exception e) {
            return "§cYou have been unvanished by an administrator.";
        }
    }

    private boolean shouldRemoveEffects() {
        try {
            return Config.shouldRemoveEffects();
        } catch (Exception e) {
            return true;
        }
    }

    @SubscribeEvent
    public void onServerStarting(ServerStartingEvent event) {
        if (!isConfigEnabled()) {
            LOGGER.info("Vanish Mod is disabled in configuration");
            return;
        }

        File worldDir = event.getServer().getServerDirectory();
        dataFile = new File(worldDir, VANISH_DATA_FILE);
        loadVanishData();

        LOGGER.info("╔══════════════════════════════════════╗");
        LOGGER.info("║       Ghost Manager Started          ║");
        LOGGER.info("║      Loaded {} vanished players      ║", vanishedPlayers.size());
        LOGGER.info("╚══════════════════════════════════════╝");
    }

    @SubscribeEvent
    public void onServerStopping(ServerStoppingEvent event) {
        if (!isConfigEnabled()) return;

        saveAllVanishData();
        LOGGER.info("Ghost Manager stopped - Saved {} vanished players", vanishedPlayers.size());
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        if (!isConfigEnabled()) return;
        registerVanishCommand(event.getDispatcher());
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (!isConfigEnabled() || event.phase != TickEvent.Phase.START) return;

        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || server.isStopped()) return;

        long currentTime = System.currentTimeMillis();

        // Глобальная чистка каждые 0.5 секунды
        if (currentTime - lastGlobalCleanupTime > GLOBAL_CLEANUP_INTERVAL) {
            performGlobalCleanup();
            lastGlobalCleanupTime = currentTime;
        }

        // Индивидуальная чистка для каждого vanished игрока
        for (UUID playerId : vanishedPlayers) {
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (player != null) {
                maintainVanishState(player, currentTime);
                performVisibilityCheck(player, currentTime);

                // Принудительное скрытие из TAB
                if (shouldHideFromTabList()) {
                    hidePlayerFromTabAdvanced(player);
                }
            }
        }
    }

    private void performGlobalCleanup() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;

        // Принудительное скрытие всех vanished игроков
        for (UUID playerId : vanishedPlayers) {
            ServerPlayer vanishedPlayer = server.getPlayerList().getPlayer(playerId);
            if (vanishedPlayer != null && shouldHideFromTabList()) {
                hidePlayerFromTabAdvanced(vanishedPlayer);
            }
        }

        if (isDebugMode() && !vanishedPlayers.isEmpty()) {
            LOGGER.debug("Global cleanup performed for {} vanished players", vanishedPlayers.size());
        }
    }

    private void performVisibilityCheck(ServerPlayer player, long currentTime) {
        Long lastCheck = lastVisibilityCheck.get(player.getUUID());
        if (lastCheck == null || currentTime - lastCheck > VISIBILITY_CHECK_INTERVAL) {
            // Проверяем, действительно ли игрок скрыт
            if (!player.isInvisible()) {
                player.setInvisible(true);
                if (isDebugMode()) {
                    LOGGER.debug("Fixed visibility for: {}", player.getScoreboardName());
                }
            }

            // Проверяем и исправляем другие параметры
            if (shouldDisableCollisions() && !player.noPhysics) {
                player.noPhysics = true;
            }

            if (isInvulnerable() && !player.isInvulnerable()) {
                player.setInvulnerable(true);
            }

            lastVisibilityCheck.put(player.getUUID(), currentTime);
        }
    }

    private void maintainVanishState(ServerPlayer player, long currentTime) {
        if (!isVanished(player)) return;

        // 1. Постоянная невидимость
        if (!player.isInvisible()) {
            player.setInvisible(true);
            if (isDebugMode()) {
                LOGGER.debug("Forced invisibility for: {}", player.getScoreboardName());
            }
        }

        // 2. Постоянное скрытие из TAB (самое важное!)
        if (shouldHideFromTabList()) {
            Long lastCleanup = lastTabCleanup.get(player.getUUID());
            if (lastCleanup == null || currentTime - lastCleanup > TAB_CLEANUP_INTERVAL) {
                hidePlayerFromTabAdvanced(player);
                lastTabCleanup.put(player.getUUID(), currentTime);
            }
        }

        // 3. Удаление видимых эффектов
        if (shouldRemoveEffects()) {
            removeVisibleEffects(player);
        }

        // 4. Отключение звуков
        if (isSilentMode() && !player.isSilent()) {
            player.setSilent(true);
        }

        // 5. Отключение коллизий
        if (shouldDisableCollisions() && !player.noPhysics) {
            player.noPhysics = true;
        }

        // 6. Неуязвимость
        if (isInvulnerable() && !player.isInvulnerable()) {
            player.setInvulnerable(true);
        }

        // 7. Отключение имён
        if (player.isCustomNameVisible()) {
            player.setCustomNameVisible(false);
        }

        // 8. Очистка целей мобов
        if (shouldHideFromMobs()) {
            clearMobTargets(player);
        }

        // 9. Предотвращение посадки на транспорт
        preventMounting(player);
    }

    // АГРЕССИВНЫЙ метод для скрытия из TAB - работает через рефлексию
    public void hidePlayerFromTabAdvanced(ServerPlayer vanishedPlayer) {
        MinecraftServer server = vanishedPlayer.getServer();
        if (server == null || server.getPlayerList() == null) return;

        UUID playerId = vanishedPlayer.getUUID();

        try {
            // Метод 1: Удаляем из ServerPlayerList через рефлексию
            try {
                Field playersField = server.getPlayerList().getClass().getDeclaredField("players");
                playersField.setAccessible(true);
                List<ServerPlayer> playersList = (List<ServerPlayer>) playersField.get(server.getPlayerList());

                // Создаем временный список без vanished игрока
                List<ServerPlayer> filteredList = new ArrayList<>();
                for (ServerPlayer p : playersList) {
                    if (!p.getUUID().equals(playerId)) {
                        filteredList.add(p);
                    }
                }

                // Заменяем список через рефлексию
                playersField.set(server.getPlayerList(), filteredList);

                if (isDebugMode()) {
                    LOGGER.debug("Removed {} from players list via reflection", vanishedPlayer.getScoreboardName());
                }
            } catch (Exception e) {
                if (isDebugMode()) {
                    LOGGER.debug("Reflection method 1 failed: {}", e.getMessage());
                }
            }

            // Метод 2: Отправляем пакет удаления ВСЕМ игрокам
            ClientboundPlayerInfoRemovePacket removePacket =
                    new ClientboundPlayerInfoRemovePacket(List.of(playerId));

            for (ServerPlayer otherPlayer : server.getPlayerList().getPlayers()) {
                if (!otherPlayer.getUUID().equals(playerId) &&
                        otherPlayer.connection != null &&
                        !otherPlayer.hasDisconnected()) {
                    try {
                        otherPlayer.connection.send(removePacket);

                        // Отправляем дополнительный пустой пакет
                        ClientboundPlayerInfoUpdatePacket emptyPacket =
                                new ClientboundPlayerInfoUpdatePacket(EnumSet.noneOf(ClientboundPlayerInfoUpdatePacket.Action.class), List.of());
                        otherPlayer.connection.send(emptyPacket);

                    } catch (Exception e) {
                        if (isDebugMode()) {
                            LOGGER.debug("Failed to send packet to {}: {}", otherPlayer.getScoreboardName(), e.getMessage());
                        }
                    }
                }
            }

            // Метод 3: Для самого vanished игрока - отправляем пакет со всеми игроками кроме него
            if (vanishedPlayer.connection != null) {
                try {
                    List<ServerPlayer> otherPlayers = new ArrayList<>();
                    for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                        if (!p.getUUID().equals(playerId)) {
                            otherPlayers.add(p);
                        }
                    }

                    if (!otherPlayers.isEmpty()) {
                        ClientboundPlayerInfoUpdatePacket updatePacket =
                                new ClientboundPlayerInfoUpdatePacket(EnumSet.of(
                                        ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER,
                                        ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LISTED,
                                        ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LATENCY,
                                        ClientboundPlayerInfoUpdatePacket.Action.UPDATE_GAME_MODE
                                ), otherPlayers);
                        vanishedPlayer.connection.send(updatePacket);
                    }
                } catch (Exception e) {
                    if (isDebugMode()) {
                        LOGGER.debug("Failed to update own player list: {}", e.getMessage());
                    }
                }
            }

            // Метод 4: Используем более агрессивный подход
            forceHideFromAllPlayers(vanishedPlayer);

        } catch (Exception e) {
            LOGGER.error("Error in hidePlayerFromTabAdvanced: {}", e.getMessage(), e);
        }
    }

    // Метод для обратной совместимости с Vanish_mod.java
    public void hidePlayerFromTab(ServerPlayer vanishedPlayer) {
        if (shouldHideFromTabList()) {
            hidePlayerFromTabAdvanced(vanishedPlayer);
            if (isDebugMode()) {
                LOGGER.debug("hidePlayerFromTab (legacy) called for {}", vanishedPlayer.getScoreboardName());
            }
        }
    }

    private void forceHideFromAllPlayers(ServerPlayer vanishedPlayer) {
        MinecraftServer server = vanishedPlayer.getServer();
        if (server == null) return;

        UUID playerId = vanishedPlayer.getUUID();

        // Получаем доступ к PlayerList через рефлексию
        try {
            // Попробуем получить доступ к внутренним полям ServerGamePacketListenerImpl
            for (ServerPlayer otherPlayer : server.getPlayerList().getPlayers()) {
                if (!otherPlayer.getUUID().equals(playerId) && otherPlayer.connection != null) {
                    try {
                        // Получаем доступ к playerInfoMap
                        Field playerInfoField = ServerGamePacketListenerImpl.class.getDeclaredField("playerInfo");
                        playerInfoField.setAccessible(true);

                        Object playerInfo = playerInfoField.get(otherPlayer.connection);
                        if (playerInfo != null) {
                            // Пытаемся найти метод remove
                            try {
                                Method removeMethod = playerInfo.getClass().getMethod("remove", UUID.class);
                                removeMethod.invoke(playerInfo, playerId);
                            } catch (NoSuchMethodException e) {
                                try {
                                    Method removeMethod = playerInfo.getClass().getMethod("remove", Object.class);
                                    removeMethod.invoke(playerInfo, playerId);
                                } catch (NoSuchMethodException e2) {
                                    // Пропускаем если не нашли метод
                                }
                            }
                        }
                    } catch (Exception e) {
                        // Игнорируем ошибки рефлексииМ
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.debug("Reflection failed in forceHideFromAllPlayers: {}", e.getMessage());
        }
    }

    // Метод для показа игрока в TAB
    public void showPlayerInTab(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null || server.getPlayerList() == null) return;

        UUID playerId = player.getUUID();

        // Добавляем обратно в список через рефлексию
        try {
            Field playersField = server.getPlayerList().getClass().getDeclaredField("players");
            playersField.setAccessible(true);
            List<ServerPlayer> playersList = (List<ServerPlayer>) playersField.get(server.getPlayerList());

            // Проверяем, есть ли уже игрок в списке
            boolean found = false;
            for (ServerPlayer p : playersList) {
                if (p.getUUID().equals(playerId)) {
                    found = true;
                    break;
                }
            }

            if (!found) {
                playersList.add(player);
                playersField.set(server.getPlayerList(), playersList);
            }
        } catch (Exception e) {
            LOGGER.debug("Failed to add player back via reflection: {}", e.getMessage());
        }

        // Обновляем для всех игроков
        ClientboundPlayerInfoUpdatePacket addPacket =
                new ClientboundPlayerInfoUpdatePacket(EnumSet.of(
                        ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER,
                        ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LISTED,
                        ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LATENCY,
                        ClientboundPlayerInfoUpdatePacket.Action.UPDATE_GAME_MODE
                ), List.of(player));

        for (ServerPlayer otherPlayer : server.getPlayerList().getPlayers()) {
            if (!otherPlayer.getUUID().equals(playerId) &&
                    otherPlayer.connection != null &&
                    !otherPlayer.hasDisconnected()) {
                try {
                    otherPlayer.connection.send(addPacket);
                } catch (Exception e) {
                    if (isDebugMode()) {
                        LOGGER.debug("Failed to show player to {}: {}",
                                otherPlayer.getScoreboardName(), e.getMessage());
                    }
                }
            }
        }

        if (isDebugMode()) {
            LOGGER.debug("Successfully showed {} in TAB", player.getScoreboardName());
        }
    }

    private void removeVisibleEffects(ServerPlayer player) {
        // Удаляем все видимые эффекты
        List<MobEffect> effectsToRemove = new ArrayList<>();

        for (MobEffectInstance effectInstance : player.getActiveEffects()) {
            if (effectInstance.isVisible()) {
                effectsToRemove.add(effectInstance.getEffect());
            }
        }

        for (MobEffect effect : effectsToRemove) {
            player.removeEffect(effect);

            if (isDebugMode()) {
                LOGGER.debug("Removed visible effect {} from {}",
                        effect.getDescriptionId(), player.getScoreboardName());
            }
        }
    }

    private void clearMobTargets(ServerPlayer player) {
        if (player.level().isClientSide) return;

        AABB area = new AABB(player.blockPosition()).inflate(24);
        List<LivingEntity> entities = player.level().getEntitiesOfClass(LivingEntity.class, area);

        for (LivingEntity entity : entities) {
            if (entity instanceof Mob mob) {
                if (mob.getTarget() != null && mob.getTarget().getUUID().equals(player.getUUID())) {
                    mob.setTarget(null);
                    mob.setLastHurtByMob(null);

                    if (isDebugMode()) {
                        LOGGER.debug("Cleared target for mob near {}", player.getScoreboardName());
                    }
                }
            }
        }
    }

    private void preventMounting(ServerPlayer player) {
        if (player.isPassenger()) {
            Entity vehicle = player.getVehicle();
            if (vehicle != null) {
                player.stopRiding();

                // Отправляем пакет обновления для всех игроков
                if (player.getServer() != null) {
                    ClientboundSetPassengersPacket packet = new ClientboundSetPassengersPacket(vehicle);
                    for (ServerPlayer otherPlayer : player.getServer().getPlayerList().getPlayers()) {
                        if (!otherPlayer.equals(player)) {
                            otherPlayer.connection.send(packet);
                        }
                    }
                }

                if (isDebugMode()) {
                    LOGGER.debug("Prevented {} from mounting", player.getScoreboardName());
                }
            }
        }
    }

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (!isConfigEnabled() || event.phase != TickEvent.Phase.START) return;
        if (!(event.player instanceof ServerPlayer player)) return;

        if (isVanished(player)) {
            // Дополнительные проверки каждый тик
            maintainVanishState(player, System.currentTimeMillis());

            // Дополнительная очистка эффектов каждый тик
            if (shouldRemoveEffects()) {
                removeVisibleEffects(player);
            }
        }
    }

    @SubscribeEvent
    public void onLivingChangeTarget(LivingChangeTargetEvent event) {
        if (!isConfigEnabled() || !shouldHideFromMobs()) return;

        if (event.getNewTarget() instanceof ServerPlayer player && isVanished(player)) {
            if (event.getEntity() instanceof Mob mob) {
                event.setCanceled(true);
                mob.setTarget(null);

                if (isDebugMode()) {
                    LOGGER.debug("Prevented mob from targeting vanished player: {}", player.getScoreboardName());
                }
            }
        }
    }

    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!isConfigEnabled()) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;

        // Восстанавливаем vanish состояние с задержкой
        if (player.getServer() != null) {
            player.getServer().execute(() -> {
                try {
                    Thread.sleep(100); // Задержка для инициализации
                } catch (InterruptedException ignored) {}

                player.getServer().execute(() -> {
                    boolean shouldBeVanished = isVanished(player) || vanishedPlayers.contains(player.getUUID());

                    if (shouldBeVanished) {
                        // Принудительно включаем vanish
                        vanishedPlayers.add(player.getUUID());
                        applyFullVanishEffects(player);

                        // Дополнительная задержка для TAB
                        player.getServer().execute(() -> {
                            hidePlayerFromTabAdvanced(player);

                            // Скроем этого игрока от всех остальных
                            for (ServerPlayer otherPlayer : player.getServer().getPlayerList().getPlayers()) {
                                if (!otherPlayer.equals(player) && isVanished(otherPlayer)) {
                                    hidePlayerFromTabAdvanced(otherPlayer);
                                }
                            }
                        });

                        if (!isSilentMode()) {
                            player.sendSystemMessage(Component.literal("§aVanish mode restored from previous session"));
                        }

                        if (isDebugMode()) {
                            LOGGER.debug("Vanish restored on login for: {}", player.getScoreboardName());
                        }
                    }

                    // Для всех vanished игроков скрываем их от вошедшего игрока
                    for (UUID vanishedId : vanishedPlayers) {
                        ServerPlayer vanishedPlayer = player.getServer().getPlayerList().getPlayer(vanishedId);
                        if (vanishedPlayer != null && !vanishedPlayer.equals(player)) {
                            hidePlayerFromTabForSpecificPlayer(vanishedPlayer, player);
                        }
                    }
                });
            });
        }
    }

    // Скрыть vanished игрока только от конкретного игрока
    private void hidePlayerFromTabForSpecificPlayer(ServerPlayer vanishedPlayer, ServerPlayer targetPlayer) {
        if (vanishedPlayer.equals(targetPlayer)) return;

        if (targetPlayer.connection != null && !targetPlayer.hasDisconnected()) {
            try {
                ClientboundPlayerInfoRemovePacket removePacket =
                        new ClientboundPlayerInfoRemovePacket(List.of(vanishedPlayer.getUUID()));
                targetPlayer.connection.send(removePacket);

                // Дополнительно отправляем пустой update
                ClientboundPlayerInfoUpdatePacket emptyPacket =
                        new ClientboundPlayerInfoUpdatePacket(EnumSet.noneOf(ClientboundPlayerInfoUpdatePacket.Action.class), List.of());
                targetPlayer.connection.send(emptyPacket);

                if (isDebugMode()) {
                    LOGGER.debug("Hidden {} from {}'s TAB (specific)",
                            vanishedPlayer.getScoreboardName(), targetPlayer.getScoreboardName());
                }
            } catch (Exception e) {
                if (isDebugMode()) {
                    LOGGER.debug("Failed to hide specific player: {}", e.getMessage());
                }
            }
        }
    }

    @SubscribeEvent
    public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!isConfigEnabled()) return;
        if (event.getEntity() instanceof ServerPlayer player) {
            saveVanishState(player);
            lastTabCleanup.remove(player.getUUID());
            lastVisibilityCheck.remove(player.getUUID());
            forceHiddenPlayers.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!isConfigEnabled()) return;
        if (event.getEntity() instanceof ServerPlayer player) {
            if (isVanished(player)) {
                // Задержка для применения после respawn
                scheduleDelayedVanishRestore(player, 5);
            }
        }
    }

    @SubscribeEvent
    public void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!isConfigEnabled()) return;
        if (event.getEntity() instanceof ServerPlayer player) {
            if (isVanished(player)) {
                scheduleDelayedVanishRestore(player, 10);
            }
        }
    }

    private void scheduleDelayedVanishRestore(ServerPlayer player, int delayTicks) {
        if (player.level().isClientSide) return;

        MinecraftServer server = player.getServer();
        if (server != null) {
            for (int i = 0; i < delayTicks; i++) {
                int finalI = i;
                server.execute(() -> {
                    if (finalI == delayTicks - 1 && isVanished(player)) {
                        applyFullVanishEffects(player);
                        if (shouldHideFromTabList()) {
                            hidePlayerFromTabAdvanced(player);
                        }
                        if (shouldRemoveEffects()) {
                            removeVisibleEffects(player);
                        }
                    }
                });
            }
        }
    }

    private void registerVanishCommand(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("vanish")
                .requires(source -> source.hasPermission(getDefaultPermissionLevel()))
                .executes(context -> {
                    if (context.getSource().getPlayer() != null) {
                        return toggleSelfVanish(context, context.getSource().getPlayer());
                    } else {
                        context.getSource().sendFailure(Component.literal("This command can only be executed by players"));
                        return 0;
                    }
                })
                .then(Commands.literal("on")
                        .executes(context -> {
                            if (context.getSource().getPlayer() != null) {
                                return setVanishSelf(context, context.getSource().getPlayer(), true);
                            } else {
                                context.getSource().sendFailure(Component.literal("This command can only be executed by players"));
                                return 0;
                            }
                        })
                )
                .then(Commands.literal("off")
                        .executes(context -> {
                            if (context.getSource().getPlayer() != null) {
                                return setVanishSelf(context, context.getSource().getPlayer(), false);
                            } else {
                                context.getSource().sendFailure(Component.literal("This command can only be executed by players"));
                                return 0;
                            }
                        })
                )
                .then(Commands.argument("target", EntityArgument.players())
                        .executes(context -> toggleVanishOther(context, EntityArgument.getPlayers(context, "target")))
                        .then(Commands.literal("on")
                                .executes(context -> setVanishOther(context, EntityArgument.getPlayers(context, "target"), true))
                        )
                        .then(Commands.literal("off")
                                .executes(context -> setVanishOther(context, EntityArgument.getPlayers(context, "target"), false))
                        )
                        .then(Commands.argument("state", BoolArgumentType.bool())
                                .executes(context -> setVanishOther(context, EntityArgument.getPlayers(context, "target"), BoolArgumentType.getBool(context, "state")))
                        )
                )
                .then(Commands.literal("list")
                        .executes(this::listVanishedPlayers)
                )
                .then(Commands.literal("reload")
                        .requires(source -> source.hasPermission(4))
                        .executes(this::reloadConfig)
                )
                .then(Commands.literal("debug")
                        .requires(source -> source.hasPermission(4))
                        .executes(this::toggleDebugMode)
                )
                .then(Commands.literal("cleartab")
                        .requires(source -> source.hasPermission(4))
                        .executes(context -> forceTabCleanup(context))
                )
                .then(Commands.literal("nuclear")
                        .requires(source -> source.hasPermission(4))
                        .executes(context -> nuclearTabCleanup(context))
                )
                .then(Commands.literal("fix")
                        .executes(context -> fixVanishState(context))
                )
        );
    }

    private int nuclearTabCleanup(CommandContext<CommandSourceStack> context) {
        if (context.getSource().getServer() != null) {
            MinecraftServer server = context.getSource().getServer();

            for (UUID playerId : vanishedPlayers) {
                ServerPlayer vanishedPlayer = server.getPlayerList().getPlayer(playerId);
                if (vanishedPlayer != null) {
                    // Самый агрессивный метод
                    try {
                        // Получаем доступ к списку игроков через рефлексию
                        Field playersField = server.getPlayerList().getClass().getDeclaredField("players");
                        playersField.setAccessible(true);
                        List<ServerPlayer> playersList = (List<ServerPlayer>) playersField.get(server.getPlayerList());

                        // Удаляем vanished игрока из списка
                        playersList.removeIf(p -> p.getUUID().equals(playerId));

                        // Обновляем список
                        playersField.set(server.getPlayerList(), playersList);

                        // Отправляем пакеты удаления всем
                        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
                            if (other.connection != null) {
                                ClientboundPlayerInfoRemovePacket packet =
                                        new ClientboundPlayerInfoRemovePacket(List.of(playerId));
                                other.connection.send(packet);
                            }
                        }

                    } catch (Exception e) {
                        LOGGER.error("Nuclear cleanup failed: {}", e.getMessage());
                    }
                }
            }

            context.getSource().sendSuccess(() -> Component.literal("§aNuclear TAB cleanup completed!"), true);
            return 1;
        }
        return 0;
    }

    private int forceTabCleanup(CommandContext<CommandSourceStack> context) {
        if (context.getSource().getServer() != null) {
            for (UUID playerId : vanishedPlayers) {
                ServerPlayer vanishedPlayer = context.getSource().getServer().getPlayerList().getPlayer(playerId);
                if (vanishedPlayer != null) {
                    hidePlayerFromTabAdvanced(vanishedPlayer);
                }
            }
            context.getSource().sendSuccess(() -> Component.literal("§aForced TAB cleanup for all vanished players"), true);
            return 1;
        }
        return 0;
    }

    private int fixVanishState(CommandContext<CommandSourceStack> context) {
        if (context.getSource().getPlayer() != null) {
            ServerPlayer player = context.getSource().getPlayer();
            if (isVanished(player)) {
                applyFullVanishEffects(player);
                hidePlayerFromTabAdvanced(player);
                context.getSource().sendSuccess(() -> Component.literal("§aFixed vanish state"), true);
                return 1;
            } else {
                context.getSource().sendFailure(Component.literal("§cYou are not vanished"));
                return 0;
            }
        }
        return 0;
    }

    private int toggleSelfVanish(CommandContext<CommandSourceStack> context, ServerPlayer player) {
        boolean newState = toggleVanish(player);
        String message = newState ? getVanishEnabledMessage() : getVanishDisabledMessage();
        context.getSource().sendSuccess(() -> Component.literal(message), true);

        if (shouldBroadcastVanishState() && context.getSource().getServer() != null) {
            broadcastToAdmins(context.getSource().getServer(),
                    "§7[Vanish] §e" + player.getScoreboardName() + " " + (newState ? "§aenabled" : "§cdisabled") + " vanish mode");
        }
        return 1;
    }

    private int setVanishSelf(CommandContext<CommandSourceStack> context, ServerPlayer player, boolean state) {
        boolean currentState = isVanished(player);
        if (state == currentState) {
            String message = state ? "§cYou are already vanished!" : "§cYou are already visible!";
            context.getSource().sendSuccess(() -> Component.literal(message), true);
            return 0;
        }

        setVanish(player, state);
        String message = state ? getVanishEnabledMessage() : getVanishDisabledMessage();
        context.getSource().sendSuccess(() -> Component.literal(message), true);

        if (shouldBroadcastVanishState() && context.getSource().getServer() != null) {
            broadcastToAdmins(context.getSource().getServer(),
                    "§7[Vanish] §e" + player.getScoreboardName() + " " + (state ? "§aenabled" : "§cdisabled") + " vanish mode");
        }
        return 1;
    }

    private int toggleVanishOther(CommandContext<CommandSourceStack> context, Collection<ServerPlayer> targets) {
        for (ServerPlayer target : targets) {
            boolean newState = toggleVanish(target);
            String targetMessage = newState ? getVanishEnabledByAdminMessage() : getVanishDisabledByAdminMessage();
            target.sendSystemMessage(Component.literal(targetMessage));
        }

        if (targets.size() == 1) {
            ServerPlayer target = targets.iterator().next();
            boolean isVanished = isVanished(target);
            context.getSource().sendSuccess(() -> Component.literal(
                    isVanished ? "§aVanish enabled for " + target.getScoreboardName() :
                            "§cVanish disabled for " + target.getScoreboardName()
            ), true);
        } else {
            context.getSource().sendSuccess(() -> Component.literal(
                    "§aToggled vanish for " + targets.size() + " players"
            ), true);
        }
        return targets.size();
    }

    private int setVanishOther(CommandContext<CommandSourceStack> context, Collection<ServerPlayer> targets, boolean state) {
        for (ServerPlayer target : targets) {
            setVanish(target, state);
            String targetMessage = state ? getVanishEnabledByAdminMessage() : getVanishDisabledByAdminMessage();
            target.sendSystemMessage(Component.literal(targetMessage));
        }

        if (targets.size() == 1) {
            ServerPlayer target = targets.iterator().next();
            context.getSource().sendSuccess(() -> Component.literal(
                    state ? "§aVanish enabled for " + target.getScoreboardName() :
                            "§cVanish disabled for " + target.getScoreboardName()
            ), true);
        } else {
            context.getSource().sendSuccess(() -> Component.literal(
                    (state ? "§aEnabled" : "§cDisabled") + " vanish for " + targets.size() + " players"
            ), true);
        }
        return targets.size();
    }

    private int listVanishedPlayers(CommandContext<CommandSourceStack> context) {
        if (vanishedPlayers.isEmpty()) {
            context.getSource().sendSuccess(() -> Component.literal("§eNo players are currently vanished"), false);
            return 0;
        }

        context.getSource().sendSuccess(() -> Component.literal("§6Vanished players (" + vanishedPlayers.size() + "):"), false);
        MinecraftServer server = context.getSource().getServer();

        for (UUID playerId : vanishedPlayers) {
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (player != null) {
                context.getSource().sendSuccess(() -> Component.literal("§7- §a" + player.getScoreboardName() + " §7(online)"), false);
            } else {
                context.getSource().sendSuccess(() -> Component.literal("§7- §8" + playerId + " §7(offline)"), false);
            }
        }
        return 1;
    }

    private int reloadConfig(CommandContext<CommandSourceStack> context) {
        context.getSource().sendSuccess(() -> Component.literal("§aVanish Mod configuration will be reloaded on next server restart"), true);
        return 1;
    }

    private int toggleDebugMode(CommandContext<CommandSourceStack> context) {
        boolean currentDebug = isDebugMode();
        context.getSource().sendSuccess(() -> Component.literal(
                currentDebug ? "§cDebug mode disabled" : "§aDebug mode enabled"
        ), true);
        return 1;
    }

    private void broadcastToAdmins(MinecraftServer server, String message) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.hasPermissions(getDefaultPermissionLevel())) {
                player.sendSystemMessage(Component.literal(message));
            }
        }
    }

    public boolean toggleVanish(ServerPlayer player) {
        UUID playerId = player.getUUID();
        boolean newState = !vanishedPlayers.contains(playerId);

        if (newState) {
            enableVanish(player);
        } else {
            disableVanish(player);
        }

        saveVanishState(player);
        return newState;
    }

    public boolean setVanish(ServerPlayer player, boolean state) {
        UUID playerId = player.getUUID();
        boolean currentState = vanishedPlayers.contains(playerId);

        if (state && !currentState) {
            enableVanish(player);
            saveVanishState(player);
            return true;
        } else if (!state && currentState) {
            disableVanish(player);
            saveVanishState(player);
            return false;
        }
        return currentState;
    }

    private void enableVanish(ServerPlayer player) {
        UUID playerId = player.getUUID();

        // Сохраняем исходные данные
        VanishData data = new VanishData();
        data.invisible = player.isInvisible();
        data.silent = player.isSilent();
        data.collisions = !player.noPhysics;
        data.invulnerable = !player.isInvulnerable();
        data.nameVisible = player.isCustomNameVisible();
        data.activeEffects = new HashMap<>();

        // Сохраняем активные эффекты
        for (MobEffectInstance effectInstance : player.getActiveEffects()) {
            data.activeEffects.put(effectInstance.getEffect(),
                    new EffectData(effectInstance.getDuration(), effectInstance.getAmplifier()));
        }

        vanishDataMap.put(playerId, data);

        // Добавляем в список vanished
        vanishedPlayers.add(playerId);

        // НЕМЕДЛЕННО применяем все эффекты
        applyFullVanishEffects(player);

        // НЕМЕДЛЕННО скрываем из TAB
        if (shouldHideFromTabList()) {
            hidePlayerFromTabAdvanced(player);
        }

        // Удаляем видимые эффекты
        if (shouldRemoveEffects()) {
            removeVisibleEffects(player);
        }

        // Отправляем сообщение игроку
        if (!isSilentMode()) {
            player.sendSystemMessage(Component.literal(getVanishEnabledMessage()));
        }

        // Логирование
        if (isDebugMode()) {
            LOGGER.info("Vanish ENABLED for player: {}", player.getScoreboardName());
        }
    }

    // Изменяем модификатор доступа с private на public
    public void applyFullVanishEffects(ServerPlayer player) {
        // 1. Невидимость
        player.setInvisible(true);

        // 2. Отключение звуков
        if (isSilentMode()) {
            player.setSilent(true);
        }

        // 3. Отключение коллизий
        if (shouldDisableCollisions()) {
            player.noPhysics = true;
        }

        // 4. Неуязвимость
        if (isInvulnerable()) {
            player.setInvulnerable(true);
        }

        // 5. Скрытие имени
        player.setCustomNameVisible(false);

        // 6. Обновление состояния
        player.refreshDimensions();
        player.onUpdateAbilities();
        player.setShiftKeyDown(false);

        // 7. Принудительное обновление позиции
        if (player.getServer() != null) {
            ClientboundTeleportEntityPacket packet = new ClientboundTeleportEntityPacket(player);
            for (ServerPlayer otherPlayer : player.getServer().getPlayerList().getPlayers()) {
                if (!otherPlayer.equals(player)) {
                    otherPlayer.connection.send(packet);
                }
            }
        }
    }

    private void disableVanish(ServerPlayer player) {
        UUID playerId = player.getUUID();

        // Удаляем из списков
        vanishedPlayers.remove(playerId);
        lastTabCleanup.remove(playerId);
        lastVisibilityCheck.remove(playerId);
        forceHiddenPlayers.remove(playerId);

        // Восстанавливаем исходные данные
        VanishData data = vanishDataMap.remove(playerId);
        if (data != null) {
            player.setInvisible(data.invisible);
            player.setSilent(data.silent);
            player.noPhysics = !data.collisions;
            player.setInvulnerable(!data.invulnerable);
            player.setCustomNameVisible(data.nameVisible);

            // Восстанавливаем эффекты
            if (data.activeEffects != null) {
                for (Map.Entry<MobEffect, EffectData> entry : data.activeEffects.entrySet()) {
                    MobEffect effect = entry.getKey();
                    EffectData effectData = entry.getValue();
                    player.addEffect(new MobEffectInstance(effect, effectData.duration, effectData.amplifier));
                }
            }
        } else {
            // Значения по умолчанию если данных нет
            player.setInvisible(false);
            player.setSilent(false);
            player.noPhysics = false;
            player.setInvulnerable(false);
            player.setCustomNameVisible(true);
        }

        // Показываем в TAB
        if (shouldHideFromTabList()) {
            showPlayerInTab(player);
        }

        // Обновляем состояние
        player.refreshDimensions();
        player.onUpdateAbilities();

        // Отправляем сообщение игроку
        if (!isSilentMode()) {
            player.sendSystemMessage(Component.literal(getVanishDisabledMessage()));
        }

        // Логирование
        if (isDebugMode()) {
            LOGGER.info("Vanish DISABLED for player: {}", player.getScoreboardName());
        }
    }

    public boolean isVanished(Player player) {
        return vanishedPlayers.contains(player.getUUID());
    }

    public Set<UUID> getVanishedPlayers() {
        return Collections.unmodifiableSet(vanishedPlayers);
    }

    public List<String> getVanishedPlayerNames() {
        List<String> names = new ArrayList<>();
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null) {
            for (UUID playerId : vanishedPlayers) {
                ServerPlayer player = server.getPlayerList().getPlayer(playerId);
                if (player != null) {
                    names.add(player.getScoreboardName());
                } else {
                    names.add(playerId.toString() + " (offline)");
                }
            }
        }
        return names;
    }

    private void saveVanishState(ServerPlayer player) {
        if (!shouldPersistState()) return;

        UUID playerId = player.getUUID();
        boolean isVanished = vanishedPlayers.contains(playerId);

        // Сохраняем в NBT игрока
        CompoundTag playerData = player.getPersistentData();
        CompoundTag modData = playerData.getCompound("vanish_mod");
        modData.putBoolean("vanished", isVanished);
        playerData.put("vanish_mod", modData);

        // Сохраняем в JSON файл
        saveVanishData();

        if (isDebugMode()) {
            LOGGER.debug("Saved vanish state for {}: {}", player.getScoreboardName(), isVanished);
        }
    }

    private void loadVanishData() {
        if (!shouldPersistState() || !dataFile.exists()) return;

        try (FileReader reader = new FileReader(dataFile)) {
            Type type = new TypeToken<Map<String, Boolean>>(){}.getType();
            Map<String, Boolean> data = GSON.fromJson(reader, type);

            if (data != null) {
                vanishedPlayers.clear();
                for (Map.Entry<String, Boolean> entry : data.entrySet()) {
                    try {
                        UUID playerId = UUID.fromString(entry.getKey());
                        if (entry.getValue()) {
                            vanishedPlayers.add(playerId);
                        }
                    } catch (IllegalArgumentException e) {
                        LOGGER.warn("Invalid UUID in vanish data: {}", entry.getKey());
                    }
                }
            }

            LOGGER.info("Loaded vanish data for {} players", vanishedPlayers.size());
        } catch (IOException e) {
            LOGGER.error("Failed to load vanish data", e);
        }
    }

    private void saveVanishData() {
        if (!shouldPersistState()) return;

        Map<String, Boolean> saveData = new HashMap<>();
        for (UUID playerId : vanishedPlayers) {
            saveData.put(playerId.toString(), true);
        }

        try (FileWriter writer = new FileWriter(dataFile)) {
            GSON.toJson(saveData, writer);
        } catch (IOException e) {
            LOGGER.error("Failed to save vanish data", e);
        }
    }

    private void saveAllVanishData() {
        if (shouldPersistState()) {
            saveVanishData();
        }
    }

    // Вспомогательные методы для внешнего использования
    public void reload() {
        loadVanishData();
        LOGGER.info("Ghost Manager reloaded - {} vanished players", vanishedPlayers.size());
    }

    public int getVanishedCount() {
        return vanishedPlayers.size();
    }

    public boolean isVanishEnabled() {
        return isConfigEnabled();
    }

    // Внутренние классы для хранения данных
    private static class VanishData {
        boolean invisible;
        boolean silent;
        boolean collisions;
        boolean invulnerable;
        boolean nameVisible;
        Map<MobEffect, EffectData> activeEffects;
    }

    private static class EffectData {
        int duration;
        int amplifier;

        EffectData(int duration, int amplifier) {
            this.duration = duration;
            this.amplifier = amplifier;
        }
    }
}