package com.horrortricks.fakeachievementtoast;

import com.horrortricks.fakeachievementtoast.FakeAchievementToastData.PlayerRecord;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.level.LightLayer;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Seven personal toasts per player, 1/7 to 7/7, with at least a Minecraft day of play between them.
 * After the seventh comes a short silence and one last toast. Then it is over for this player in this world.
 */
final class FakeAchievementToastSeries {
   static final int STEPS = 7;
   private static final int THANK_YOU_STEP = STEPS + 1;
   private static final int CHECK_INTERVAL_TICKS = 20;
   /** No other toast within this time, so the series never drowns in a stack of toasts. */
   private static final int QUIET_TICKS = 1200;
   private static final int SETTLE_TICKS = 200;
   /** How long 7/7 may wait for a dark place with a light nearby before it comes anyway. */
   private static final int PATIENCE_TICKS = 24000;
   /** Without the effects the last toast follows as soon as 7/7 is off the screen. */
   private static final int PLAIN_THANK_YOU_TICKS = 120;

   private static final Map<UUID, Finale> FINALES = new HashMap<>();

   private FakeAchievementToastSeries() {
   }

   static void tick(ServerPlayer player, long now) {
      Finale finale = FINALES.get(player.getUUID());
      if (finale != null) {
         tickFinale(player, finale, now);
         return;
      }
      if (now % CHECK_INTERVAL_TICKS != 0L || !FakeAchievementToastConfig.isSeriesEnabled()) {
         return;
      }
      FakeAchievementToastData data = FakeAchievementToastData.get(player.getServer());
      PlayerRecord record = data.player(player.getUUID());
      if (record.thanked || !FakeAchievementToastNetworking.canShowToasts(player)) {
         return;
      }
      if (record.seriesCount >= STEPS) {
         // The player left before the last toast came.
         if (isCalm(player)) {
            startFinale(player, now);
         }
         return;
      }
      int played = playedTicks(player);
      // A plan beyond the longest delay no longer fits: the config changed or the statistics were deleted.
      if (record.nextSeries == PlayerRecord.NOT_PLANNED || (long) record.nextSeries - played > FakeAchievementToastConfig.longestSeriesDelay()) {
         plan(record, played, player);
         data.setDirty();
         return;
      }
      if (played < record.nextSeries || !isCalm(player)) {
         return;
      }
      boolean last = record.seriesCount == STEPS - 1;
      if (last && !isDarkWithLight(player) && (long) played - record.nextSeries < PATIENCE_TICKS) {
         return;
      }
      showNext(player, now);
   }

   /** Shows the next toast of the series. Returns its number, or 0 if there is none left or the player cannot see it. */
   static int showNext(ServerPlayer player, long now) {
      FakeAchievementToastData data = FakeAchievementToastData.get(player.getServer());
      PlayerRecord record = data.player(player.getUUID());
      if (record.seriesCount >= STEPS) {
         return 0;
      }
      int step = record.seriesCount + 1;
      if (!FakeAchievementToastPages.show(player, FakeAchievementToastFacts.forStep(player, step), step)) {
         return 0;
      }
      record.seriesCount = step;
      plan(record, playedTicks(player), player);
      data.setDirty();
      if (step == STEPS) {
         startFinale(player, now);
      }
      return step;
   }

   static boolean startFinale(ServerPlayer player, long now) {
      if (FINALES.containsKey(player.getUUID()) || !FakeAchievementToastNetworking.canShowToasts(player)) {
         return false;
      }
      boolean effects = FakeAchievementToastConfig.isFinaleEffectsEnabled()
         && FakeAchievementToastNetworking.hasChannel(player, FakeAchievementToastNetworking.FinalePayload.TYPE);
      if (effects) {
         PacketDistributor.sendToPlayer(player, new FakeAchievementToastNetworking.FinalePayload(FakeAchievementToastFacts.thankYou()));
      }
      FINALES.put(
         player.getUUID(),
         effects
            ? new Finale(now + FakeAchievementToastFinale.LAST_TOAST, now + FakeAchievementToastFinale.END, true)
            : new Finale(now + PLAIN_THANK_YOU_TICKS, now + PLAIN_THANK_YOU_TICKS, false)
      );
      return true;
   }

   private static void tickFinale(ServerPlayer player, Finale finale, long now) {
      FakeAchievementToastData data = FakeAchievementToastData.get(player.getServer());
      PlayerRecord record = data.player(player.getUUID());
      if (!finale.thanked && now >= finale.lastToastAt) {
         finale.thanked = true;
         if (finale.shownByClient) {
            FakeAchievementToastPages.remember(player, FakeAchievementToastFacts.thankYou(), THANK_YOU_STEP);
         } else {
            FakeAchievementToastPages.show(player, FakeAchievementToastFacts.thankYou(), THANK_YOU_STEP);
         }
         record.seriesCount = STEPS;
         record.thanked = true;
         data.setDirty();
      }
      if (now >= finale.endsAt) {
         FINALES.remove(player.getUUID());
      }
   }

   static void reset(ServerPlayer player) {
      FakeAchievementToastData data = FakeAchievementToastData.get(player.getServer());
      PlayerRecord record = data.player(player.getUUID());
      record.seriesCount = 0;
      record.thanked = false;
      record.nextSeries = PlayerRecord.NOT_PLANNED;
      record.history.forgetSeries();
      data.setDirty();
      forget(player.getUUID());
   }

   /** Nothing else may appear while the finale is running. */
   static boolean isFinaleRunning(UUID id) {
      return FINALES.containsKey(id);
   }

   static boolean isAnyFinaleRunning() {
      return !FINALES.isEmpty();
   }

   static void forget(UUID id) {
      FINALES.remove(id);
   }

   static void clear() {
      FINALES.clear();
   }

   static int playedTicks(ServerPlayer player) {
      return player.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME));
   }

   private static void plan(PlayerRecord record, int played, ServerPlayer player) {
      int delay = FakeAchievementToastConfig.rollSeriesDelay(player.getRandom());
      record.nextSeries = (int) Math.min((long) played + delay, Integer.MAX_VALUE);
   }

   private static boolean isCalm(ServerPlayer player) {
      return player.isAlive()
         && !player.isSleeping()
         && !player.isSpectator()
         && player.tickCount >= SETTLE_TICKS
         && (player.getLastHurtByMob() == null || player.tickCount - player.getLastHurtByMobTimestamp() > SETTLE_TICKS)
         && FakeAchievementToastPages.isQuietSince(player, FakeAchievementToastConfig.quietTicks(QUIET_TICKS));
   }

   /** The finale needs torchlight that can go out: dark sky, but a light close by. */
   private static boolean isDarkWithLight(ServerPlayer player) {
      ServerLevel level = player.serverLevel();
      BlockPos pos = player.blockPosition();
      boolean dark = level.isNight() || level.getBrightness(LightLayer.SKY, pos) <= 3;
      return dark && level.getBrightness(LightLayer.BLOCK, pos) >= 7;
   }

   private static final class Finale {
      private final long lastToastAt;
      private final long endsAt;
      private final boolean shownByClient;
      private boolean thanked = false;

      private Finale(long lastToastAt, long endsAt, boolean shownByClient) {
         this.lastToastAt = lastToastAt;
         this.endsAt = endsAt;
         this.shownByClient = shownByClient;
      }
   }
}
