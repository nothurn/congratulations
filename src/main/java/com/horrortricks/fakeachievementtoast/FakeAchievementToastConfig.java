package com.horrortricks.fakeachievementtoast;

import com.mojang.logging.LogUtils;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.BooleanValue;
import net.neoforged.neoforge.common.ModConfigSpec.Builder;
import net.neoforged.neoforge.common.ModConfigSpec.IntValue;

public final class FakeAchievementToastConfig {
   private static final Builder BUILDER = new Builder();

   public static final IntValue CONFIG_SCHEMA_VERSION = BUILDER.comment(
         "Internal config schema version for one-time safe default migrations (do not lower)."
      )
      .defineInRange("configSchemaVersion", 1, 1, 100);

   public static final BooleanValue ENABLED = BUILDER.comment("Master switch for the fake achievement toast effect.").define("enabled", true);

   public static final BooleanValue BROADCAST_TO_ALL = BUILDER.comment(
         new String[]{
            "If true, one shared server timer broadcasts the same fake achievement toast to every online player simultaneously.",
            "If false, each player has an independent server timer and receives their own toasts."
         }
      )
      .define("broadcastToAll", true);

   public static final IntValue MIN_INTERVAL_TICKS = BUILDER.comment(
         new String[]{"Minimum ticks (20 ticks/second) between fake achievement toasts.", "Default of 8400 is 7 minutes."}
      )
      .defineInRange("minIntervalTicks", 8400, 20, Integer.MAX_VALUE);

   public static final IntValue MAX_INTERVAL_TICKS = BUILDER.comment(
         new String[]{"Maximum ticks (20 ticks/second) between fake achievement toasts.", "Default of 18000 is 15 minutes."}
      )
      .defineInRange("maxIntervalTicks", 18000, 20, Integer.MAX_VALUE);

   public static final BooleanValue ADVANCEMENT_SERIES = BUILDER.comment(
         "Seven personal toasts per player, counted 1/7 to 7/7 over several days. Needs the mod on the server."
      )
      .define("advancementSeries", true);

   public static final IntValue SERIES_MIN_INTERVAL_TICKS = BUILDER.comment(
         new String[]{"Minimum played ticks between two toasts of the series.", "Default of 24000 is one Minecraft day (20 minutes)."}
      )
      .defineInRange("seriesMinIntervalTicks", 24000, 20, Integer.MAX_VALUE);

   public static final IntValue SERIES_MAX_INTERVAL_TICKS = BUILDER.comment(
         new String[]{"Maximum played ticks between two toasts of the series.", "Default of 48000 is two Minecraft days (40 minutes)."}
      )
      .defineInRange("seriesMaxIntervalTicks", 48000, 20, Integer.MAX_VALUE);

   public static final BooleanValue FINALE_EFFECTS = BUILDER.comment(
         new String[]{
            "After 7/7 all sound fades out and the torches in view flicker for a few seconds. Display only, no block changes.",
            "If false, only the last toast appears."
         }
      )
      .define("finaleEffects", true);

   public static final BooleanValue BLACK_PAGE = BUILDER.comment(
         new String[]{
            "Sometimes the advancement menu has a black tab with every fake advancement and its time.",
            "It is gone the next time the menu is opened."
         }
      )
      .define("blackPage", true);

   public static final IntValue BLACK_PAGE_CHANCE = BUILDER.comment(
         "Chance in percent after each toast that the black tab is there the next time. Always there once after the last toast of the series."
      )
      .defineInRange("blackPageChance", 20, 0, 100);

   public static final BooleanValue PREDICTIONS = BUILDER.comment(
         new String[]{
            "Rarely a toast is a few seconds early: the tool in use is about to break, rain is about to start,",
            "or a creeper is coming from behind. Needs the mod on the server."
         }
      )
      .define("predictions", true);

   public static final IntValue PREDICTION_MIN_INTERVAL_TICKS = BUILDER.comment(
         new String[]{"Minimum played ticks between two predictions.", "Default of 24000 is 20 minutes."}
      )
      .defineInRange("predictionMinIntervalTicks", 24000, 20, Integer.MAX_VALUE);

   public static final IntValue PREDICTION_MAX_INTERVAL_TICKS = BUILDER.comment(
         new String[]{"Maximum played ticks between two predictions.", "Default of 60000 is 50 minutes."}
      )
      .defineInRange("predictionMaxIntervalTicks", 60000, 20, Integer.MAX_VALUE);

   public static final ModConfigSpec SPEC = BUILDER.build();

   private FakeAchievementToastConfig() {
   }

   public static void migrateLegacyDefaultsIfNeeded() {
      if (!SPEC.isLoaded()) {
         return;
      }
      int schema = CONFIG_SCHEMA_VERSION.get();
      if (schema < 2) {
         // Only the untouched pair. If one of them was changed, the other one was kept on purpose.
         if (MIN_INTERVAL_TICKS.get() == 18000 && MAX_INTERVAL_TICKS.get() == 36000) {
            MIN_INTERVAL_TICKS.set(8400);
            MAX_INTERVAL_TICKS.set(18000);
         }
         CONFIG_SCHEMA_VERSION.set(2);
         try {
            SPEC.save();
         } catch (RuntimeException e) {
            // A write-protected file must not stop the game. The new values apply anyway.
            LogUtils.getLogger().warn("Could not save the updated defaults", e);
         }
      }
   }

   public static boolean isEnabled() {
      return SPEC.isLoaded() ? ENABLED.get() : true;
   }

   public static boolean isBroadcastToAll() {
      return SPEC.isLoaded() ? BROADCAST_TO_ALL.get() : true;
   }

   public static int getMinIntervalTicks() {
      return SPEC.isLoaded() ? MIN_INTERVAL_TICKS.get() : 8400;
   }

   public static int getMaxIntervalTicks() {
      int min = getMinIntervalTicks();
      int max = SPEC.isLoaded() ? MAX_INTERVAL_TICKS.get() : 18000;
      return Math.max(min, max);
   }

   public static boolean isSeriesEnabled() {
      return isAllowed(ADVANCEMENT_SERIES);
   }

   public static boolean isFinaleEffectsEnabled() {
      return isAllowed(FINALE_EFFECTS);
   }

   public static boolean isBlackPageEnabled() {
      return isAllowed(BLACK_PAGE);
   }

   public static int getBlackPageChance() {
      return SPEC.isLoaded() ? BLACK_PAGE_CHANCE.get() : 20;
   }

   public static boolean isPredictionsEnabled() {
      return isAllowed(PREDICTIONS);
   }

   /** The switch itself, the switch of the mod and, if installed, the main switch and intensity of Haunted Core. */
   private static boolean isAllowed(BooleanValue value) {
      return isEnabled() && (!SPEC.isLoaded() || value.get()) && FakeAchievementToastHauntedBridge.isAutoTriggerAllowed();
   }

   static int rollSeriesDelay(RandomSource random) {
      return SPEC.isLoaded() ? rollDelay(random, SERIES_MIN_INTERVAL_TICKS.get(), SERIES_MAX_INTERVAL_TICKS.get()) : 48000;
   }

   /** The longest delay {@link #rollSeriesDelay} can return at the moment. */
   static int longestSeriesDelay() {
      return SPEC.isLoaded()
         ? FakeAchievementToastHauntedBridge.scaleIntervalTicks(Math.max(SERIES_MIN_INTERVAL_TICKS.get(), SERIES_MAX_INTERVAL_TICKS.get()))
         : 48000;
   }

   static int longestPredictionDelay() {
      return SPEC.isLoaded()
         ? FakeAchievementToastHauntedBridge.scaleIntervalTicks(Math.max(PREDICTION_MIN_INTERVAL_TICKS.get(), PREDICTION_MAX_INTERVAL_TICKS.get()))
         : 60000;
   }

   static int rollPredictionDelay(RandomSource random) {
      return SPEC.isLoaded() ? rollDelay(random, PREDICTION_MIN_INTERVAL_TICKS.get(), PREDICTION_MAX_INTERVAL_TICKS.get()) : 60000;
   }

   /** The silence wanted before a special toast. With short intervals there never is that much, so half an interval has to do. */
   static int quietTicks(int wanted) {
      return Math.min(wanted, FakeAchievementToastHauntedBridge.scaleIntervalTicks(getMaxIntervalTicks()) / 2);
   }

   /** A random delay between the two values, scaled by Haunted Core. Integer.MAX_VALUE means paused. */
   static int rollDelay(RandomSource random, int from, int to) {
      int min = FakeAchievementToastHauntedBridge.scaleIntervalTicks(from);
      int max = FakeAchievementToastHauntedBridge.scaleIntervalTicks(to);
      if (min == Integer.MAX_VALUE || max == Integer.MAX_VALUE) {
         return Integer.MAX_VALUE;
      }
      int lo = Math.min(min, max);
      int hi = Math.max(min, max);
      long range = (long) hi - lo + 1L;
      return lo + (int) Math.floorMod(random.nextLong(), range);
   }
}
