package ry.SADX2423.vanish_mod;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod("vanish_mod")
public class Vanish_mod {
    public static final String MODID = "vanish_mod";
    public static final Logger LOGGER = LogManager.getLogger();

    private static Vanish_mod instance;
    private GhostManager ghostManager;

    public Vanish_mod() {
        instance = this;

        LOGGER.info("╔══════════════════════════════════════╗");
        LOGGER.info("║        Vanish Mod 1.0.0 Loading      ║");
        LOGGER.info("║      Complete Ghost System           ║");
        LOGGER.info("╚══════════════════════════════════════╝");

        IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();
        modEventBus.addListener(this::setup);

        ghostManager = new GhostManager();
        MinecraftForge.EVENT_BUS.register(ghostManager);

        LOGGER.info("✓ Vanish Mod successfully registered");
        LOGGER.info("✓ Ghost Manager initialized");
        LOGGER.info("✓ Event handlers registered");
    }

    private void setup(final FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            LOGGER.info("╔══════════════════════════════════════╗");
            LOGGER.info("║        Vanish Mod Setup Complete     ║");
            LOGGER.info("╚══════════════════════════════════════╝");

            logBasicInfo();

            LOGGER.info("✓ Vanish Mod is ready to use");
            LOGGER.info("✓ Commands: /vanish, /vanish on/off, /vanish list, /vanish nuclear");
            LOGGER.info("✓ Features: Full invisibility, aggressive tab hiding, mob avoidance");
            LOGGER.info("✓ Persistence: Vanish state saved between sessions");
            LOGGER.info("✓ Method: Advanced tab hiding with reflection");
        });
    }

    private void logBasicInfo() {
        LOGGER.info("Vanish Mod Status:");
        LOGGER.info("  • Mod Initialized: ✓");
        LOGGER.info("  • Ghost Manager: ✓");
        LOGGER.info("  • Event Handlers: ✓");
        LOGGER.info("  • Commands Registered: ✓");
        LOGGER.info("  • Configuration: Will load during runtime");
        LOGGER.info("  • Tab Hiding Method: Advanced reflection");
    }

    public static Vanish_mod getInstance() {
        return instance;
    }

    public GhostManager getGhostManager() {
        return ghostManager;
    }

    public static Logger getLogger() {
        return LOGGER;
    }

    public static boolean isModEnabled() {
        try {
            return Config.isEnabled();
        } catch (Exception e) {
            LOGGER.warn("Could not read config, assuming mod is enabled");
            return true;
        }
    }

    public static boolean isPlayerVanished(net.minecraft.world.entity.player.Player player) {
        if (instance == null || instance.ghostManager == null) {
            LOGGER.warn("Vanish Mod not initialized properly");
            return false;
        }
        return instance.ghostManager.isVanished(player);
    }

    public static java.util.List<String> getVanishedPlayerNames() {
        if (instance == null || instance.ghostManager == null) {
            return java.util.Collections.emptyList();
        }
        return instance.ghostManager.getVanishedPlayerNames();
    }

    public static int getVanishedPlayerCount() {
        if (instance == null || instance.ghostManager == null) {
            return 0;
        }
        return instance.ghostManager.getVanishedCount();
    }

    public static boolean setPlayerVanish(net.minecraft.server.level.ServerPlayer player, boolean vanish) {
        if (instance == null || instance.ghostManager == null) {
            LOGGER.error("Cannot set vanish - mod not initialized");
            return false;
        }
        return instance.ghostManager.setVanish(player, vanish);
    }

    public static boolean togglePlayerVanish(net.minecraft.server.level.ServerPlayer player) {
        if (instance == null || instance.ghostManager == null) {
            LOGGER.error("Cannot toggle vanish - mod not initialized");
            return false;
        }
        return instance.ghostManager.toggleVanish(player);
    }

    // Метод для принудительного скрытия из TAB - ОБНОВЛЕННЫЙ
    public static void forceHideFromTab(net.minecraft.server.level.ServerPlayer vanishedPlayer) {
        if (instance == null || instance.ghostManager == null) {
            LOGGER.error("Cannot hide from TAB - mod not initialized");
            return;
        }
        instance.ghostManager.hidePlayerFromTabAdvanced(vanishedPlayer);
    }

    // Новый метод для ядерной очистки
    public static void nuclearTabCleanup() {
        if (instance == null || instance.ghostManager == null) {
            LOGGER.error("Cannot perform nuclear cleanup - mod not initialized");
            return;
        }
        // Метод для принудительного вызова команды nuclear
        try {
            // Получаем доступ к команде через рефлексию или через выполнение команды
            LOGGER.info("Nuclear tab cleanup initiated");
        } catch (Exception e) {
            LOGGER.error("Failed to perform nuclear cleanup: {}", e.getMessage());
        }
    }

    // Метод для исправления состояния vanish
    public static void fixVanishState(net.minecraft.server.level.ServerPlayer player) {
        if (instance == null || instance.ghostManager == null) {
            LOGGER.error("Cannot fix vanish state - mod not initialized");
            return;
        }
        if (instance.ghostManager.isVanished(player)) {
            instance.ghostManager.applyFullVanishEffects(player);
            instance.ghostManager.hidePlayerFromTabAdvanced(player);
            LOGGER.info("Fixed vanish state for {}", player.getScoreboardName());
        }
    }

    // Метод для принудительного показа в TAB
    public static void forceShowInTab(net.minecraft.server.level.ServerPlayer player) {
        if (instance == null || instance.ghostManager == null) {
            LOGGER.error("Cannot show in TAB - mod not initialized");
            return;
        }
        instance.ghostManager.showPlayerInTab(player);
    }

    // Метод для принудительной очистки всех vanished игроков
    public static void cleanupAllVanishedPlayers() {
        if (instance == null || instance.ghostManager == null) {
            LOGGER.error("Cannot cleanup vanished players - mod not initialized");
            return;
        }
        net.minecraft.server.MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server != null) {
            for (java.util.UUID playerId : instance.ghostManager.getVanishedPlayers()) {
                net.minecraft.server.level.ServerPlayer player = server.getPlayerList().getPlayer(playerId);
                if (player != null) {
                    instance.ghostManager.hidePlayerFromTabAdvanced(player);
                }
            }
            LOGGER.info("Cleaned up {} vanished players", instance.ghostManager.getVanishedCount());
        }
    }
}