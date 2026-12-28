package com.horrortricks.fakeachievementtoast;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Every fake advancement the server shows goes through here, so it can turn up on the black page later.
 * Real advancements and their progress are never touched.
 */
final class FakeAchievementToastPages {
   private static final Map<UUID, Long> LAST_TOAST_GAME_TIME = new ConcurrentHashMap<>();

   private FakeAchievementToastPages() {
   }

   static boolean show(ServerPlayer player, FakeToast toast) {
      return show(player, toast, FakeAchievementToastHistory.NO_STEP);
   }

   static boolean show(ServerPlayer player, FakeToast toast, int step) {
      boolean counted = step > FakeAchievementToastHistory.NO_STEP && step <= FakeAchievementToastSeries.STEPS;
      if (!FakeAchievementToastNetworking.sendToPlayer(player, counted ? toast.withCounter(step, FakeAchievementToastSeries.STEPS) : toast)) {
         return false;
      }
      remember(player, toast, step);
      return true;
   }

   /** Notes a toast the player has just seen and decides whether the page will be there the next time. */
   static void remember(ServerPlayer player, FakeToast toast, int step) {
      LAST_TOAST_GAME_TIME.put(player.getUUID(), gameTime(player));
      FakeAchievementToastData data = FakeAchievementToastData.get(player.getServer());
      FakeAchievementToastHistory history = data.player(player.getUUID()).history;
      history.add(toast, step, System.currentTimeMillis());
      data.setDirty();
      if (!canShowPage(player)) {
         return;
      }
      if (step > FakeAchievementToastSeries.STEPS) {
         history.putPage();
      }
      if (history.rollPage(player.getRandom(), FakeAchievementToastConfig.getBlackPageChance())) {
         sendPage(player, history);
      }
   }

   /** For the command: the page is there the next time, whatever the chance says. */
   static boolean putPage(ServerPlayer player) {
      FakeAchievementToastData data = FakeAchievementToastData.get(player.getServer());
      FakeAchievementToastHistory history = data.player(player.getUUID()).history;
      if (!canShowPage(player) || !history.putPage()) {
         return false;
      }
      data.setDirty();
      sendPage(player, history);
      return true;
   }

   /** A page that was waiting when the player left is still waiting when they come back. */
   static void onLogin(ServerPlayer player) {
      FakeAchievementToastHistory history = FakeAchievementToastData.get(player.getServer()).player(player.getUUID()).history;
      if (history.isPageWaiting() && canShowPage(player)) {
         sendPage(player, history);
      }
   }

   static void onPageSeen(ServerPlayer player) {
      FakeAchievementToastData data = FakeAchievementToastData.get(player.getServer());
      FakeAchievementToastHistory history = data.player(player.getUUID()).history;
      if (history.isPageWaiting()) {
         history.pageSeen();
         data.setDirty();
      }
   }

   static boolean isQuietSince(ServerPlayer player, long ticks) {
      Long last = LAST_TOAST_GAME_TIME.get(player.getUUID());
      return last == null || gameTime(player) - last >= ticks;
   }

   static void forget(UUID id) {
      LAST_TOAST_GAME_TIME.remove(id);
   }

   static void clear() {
      LAST_TOAST_GAME_TIME.clear();
   }

   private static boolean canShowPage(ServerPlayer player) {
      return FakeAchievementToastConfig.isBlackPageEnabled()
         && FakeAchievementToastNetworking.hasChannel(player, FakeAchievementToastNetworking.PagePayload.TYPE);
   }

   private static void sendPage(ServerPlayer player, FakeAchievementToastHistory history) {
      PacketDistributor.sendToPlayer(player, new FakeAchievementToastNetworking.PagePayload(history.entries()));
   }

   private static long gameTime(ServerPlayer player) {
      return player.getServer().overworld().getGameTime();
   }
}
