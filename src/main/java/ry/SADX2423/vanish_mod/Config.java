package ry.SADX2423.vanish_mod;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.apache.commons.lang3.tuple.Pair;

@Mod.EventBusSubscriber(modid = Vanish_mod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public class Config {

    public static final CommonConfig COMMON;
    public static final ForgeConfigSpec COMMON_SPEC;

    static {
        final Pair<CommonConfig, ForgeConfigSpec> specPair = new ForgeConfigSpec.Builder().configure(CommonConfig::new);
        COMMON_SPEC = specPair.getRight();
        COMMON = specPair.getLeft();
    }

    @SubscribeEvent
    public static void onLoad(final ModConfigEvent.Loading event) {
        Vanish_mod.LOGGER.info("Vanish Mod configuration loading...");
    }

    @SubscribeEvent
    public static void onReload(final ModConfigEvent.Reloading event) {
        Vanish_mod.LOGGER.info("Vanish Mod configuration reloaded");
    }

    public static class CommonConfig {
        // Основные настройки
        public final ForgeConfigSpec.BooleanValue enabled;
        public final ForgeConfigSpec.BooleanValue persistVanishState;
        public final ForgeConfigSpec.BooleanValue debugMode;

        // Настройки видимости
        public final ForgeConfigSpec.BooleanValue hideFromTabList;
        public final ForgeConfigSpec.BooleanValue hideFromMobs;
        public final ForgeConfigSpec.BooleanValue hideNametag;

        // Физика
        public final ForgeConfigSpec.BooleanValue disableCollisions;
        public final ForgeConfigSpec.BooleanValue invulnerable;

        // Звуки
        public final ForgeConfigSpec.BooleanValue silentMode;

        // Эффекты
        public final ForgeConfigSpec.BooleanValue removeEffects;

        // Сообщения
        public final ForgeConfigSpec.ConfigValue<String> vanishEnabledMessage;
        public final ForgeConfigSpec.ConfigValue<String> vanishDisabledMessage;
        public final ForgeConfigSpec.ConfigValue<String> vanishEnabledByAdminMessage;
        public final ForgeConfigSpec.ConfigValue<String> vanishDisabledByAdminMessage;
        public final ForgeConfigSpec.BooleanValue broadcastVanishState;

        // Права доступа
        public final ForgeConfigSpec.ConfigValue<String> vanishPermission;
        public final ForgeConfigSpec.ConfigValue<String> vanishOthersPermission;
        public final ForgeConfigSpec.IntValue defaultPermissionLevel;

        public CommonConfig(ForgeConfigSpec.Builder builder) {
            builder.comment("Vanish Mod Configuration")
                    .push("general");

            enabled = builder
                    .comment("Enable/disable the entire vanish mod")
                    .define("enabled", true);

            persistVanishState = builder
                    .comment("Save vanish state between sessions")
                    .define("persistVanishState", true);

            debugMode = builder
                    .comment("Enable debug logging")
                    .define("debugMode", false);

            builder.pop();

            builder.push("visibility");

            hideFromTabList = builder
                    .comment("Hide vanished players from TAB list")
                    .define("hideFromTabList", true);

            hideFromMobs = builder
                    .comment("Mobs will ignore vanished players")
                    .define("hideFromMobs", true);

            hideNametag = builder
                    .comment("Hide name tags above vanished players")
                    .define("hideNametag", true);

            builder.pop();

            builder.push("physics");

            disableCollisions = builder
                    .comment("Disable collisions for vanished players")
                    .define("disableCollisions", true);

            invulnerable = builder
                    .comment("Make vanished players invulnerable")
                    .define("invulnerable", true);

            builder.pop();

            builder.push("sounds");

            silentMode = builder
                    .comment("Silence all sounds from vanished players")
                    .define("silentMode", true);

            builder.pop();

            builder.push("effects");

            removeEffects = builder
                    .comment("Remove visible potion effects from vanished players")
                    .define("removeEffects", true);

            builder.pop();

            builder.push("messages");

            vanishEnabledMessage = builder
                    .comment("Message shown when player enables vanish")
                    .define("vanishEnabledMessage", "§aVanish mode enabled. You are now completely invisible.");

            vanishDisabledMessage = builder
                    .comment("Message shown when player disables vanish")
                    .define("vanishDisabledMessage", "§cVanish mode disabled. You are now visible.");

            vanishEnabledByAdminMessage = builder
                    .comment("Message shown when admin vanishes a player")
                    .define("vanishEnabledByAdminMessage", "§aYou have been vanished by an administrator.");

            vanishDisabledByAdminMessage = builder
                    .comment("Message shown when admin unvanishes a player")
                    .define("vanishDisabledByAdminMessage", "§cYou have been unvanished by an administrator.");

            broadcastVanishState = builder
                    .comment("Broadcast vanish state changes to admins")
                    .define("broadcastVanishState", false);

            builder.pop();

            builder.push("permissions");

            vanishPermission = builder
                    .comment("Permission node for using vanish command")
                    .define("vanishPermission", "vanish_mod.vanish");

            vanishOthersPermission = builder
                    .comment("Permission node for vanishing other players")
                    .define("vanishOthersPermission", "vanish_mod.vanish.others");

            defaultPermissionLevel = builder
                    .comment("Default permission level (0-4)")
                    .defineInRange("defaultPermissionLevel", 2, 0, 4);

            builder.pop();
        }

        // Геттеры
        public boolean isEnabled() { return enabled.get(); }
        public boolean shouldPersistVanishState() { return persistVanishState.get(); }
        public boolean isDebugMode() { return debugMode.get(); }
        public boolean shouldHideFromTabList() { return hideFromTabList.get(); }
        public boolean shouldHideFromMobs() { return hideFromMobs.get(); }
        public boolean shouldHideNametag() { return hideNametag.get(); }
        public boolean shouldDisableCollisions() { return disableCollisions.get(); }
        public boolean isInvulnerable() { return invulnerable.get(); }
        public boolean isSilentMode() { return silentMode.get(); }
        public boolean shouldRemoveEffects() { return removeEffects.get(); }
        public String getVanishEnabledMessage() { return vanishEnabledMessage.get(); }
        public String getVanishDisabledMessage() { return vanishDisabledMessage.get(); }
        public String getVanishEnabledByAdminMessage() { return vanishEnabledByAdminMessage.get(); }
        public String getVanishDisabledByAdminMessage() { return vanishDisabledByAdminMessage.get(); }
        public boolean shouldBroadcastVanishState() { return broadcastVanishState.get(); }
        public String getVanishPermission() { return vanishPermission.get(); }
        public String getVanishOthersPermission() { return vanishOthersPermission.get(); }
        public int getDefaultPermissionLevel() { return defaultPermissionLevel.get(); }
    }

    // Статические геттеры
    public static boolean isEnabled() { return COMMON.isEnabled(); }
    public static boolean shouldPersistVanishState() { return COMMON.shouldPersistVanishState(); }
    public static boolean isDebugMode() { return COMMON.isDebugMode(); }
    public static boolean shouldHideFromTabList() { return COMMON.shouldHideFromTabList(); }
    public static boolean shouldHideFromMobs() { return COMMON.shouldHideFromMobs(); }
    public static boolean shouldHideNametag() { return COMMON.shouldHideNametag(); }
    public static boolean shouldDisableCollisions() { return COMMON.shouldDisableCollisions(); }
    public static boolean isInvulnerable() { return COMMON.isInvulnerable(); }
    public static boolean isSilentMode() { return COMMON.isSilentMode(); }
    public static boolean shouldRemoveEffects() { return COMMON.shouldRemoveEffects(); }
    public static String getVanishEnabledMessage() { return COMMON.getVanishEnabledMessage(); }
    public static String getVanishDisabledMessage() { return COMMON.getVanishDisabledMessage(); }
    public static String getVanishEnabledByAdminMessage() { return COMMON.getVanishEnabledByAdminMessage(); }
    public static String getVanishDisabledByAdminMessage() { return COMMON.getVanishDisabledByAdminMessage(); }
    public static boolean shouldBroadcastVanishState() { return COMMON.shouldBroadcastVanishState(); }
    public static String getVanishPermission() { return COMMON.getVanishPermission(); }
    public static String getVanishOthersPermission() { return COMMON.getVanishOthersPermission(); }
    public static int getDefaultPermissionLevel() { return COMMON.getDefaultPermissionLevel(); }
}