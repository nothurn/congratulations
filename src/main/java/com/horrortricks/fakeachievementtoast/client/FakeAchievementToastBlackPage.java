package com.horrortricks.fakeachievementtoast.client;

import com.horrortricks.fakeachievementtoast.FakeAchievementToastConfig;
import com.horrortricks.fakeachievementtoast.FakeAchievementToastHistory;
import com.horrortricks.fakeachievementtoast.FakeAchievementToastMod;
import com.horrortricks.fakeachievementtoast.FakeAchievementToastNetworking;
import com.horrortricks.fakeachievementtoast.FakeToast;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.advancements.AdvancementTab;
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/**
 * The black tab in the advancement menu. It exists only inside the one open screen: the advancements the game knows are
 * never changed, and the next screen is a plain one again. If another mod brings its own menu, the page stays away.
 */
@EventBusSubscriber(modid = FakeAchievementToastMod.MOD_ID, value = Dist.CLIENT)
public final class FakeAchievementToastBlackPage {
   @Nullable
   private static final Field TABS = findTabs();

   /** For servers without the mod or with 1.1.x, which save nothing: what this client has shown since it joined. */
   private static FakeAchievementToastHistory ownHistory = new FakeAchievementToastHistory();
   @Nullable
   private static List<FakeAchievementToastHistory.Entry> waiting;
   private static WeakReference<AdvancementsScreen> openScreen = new WeakReference<>(null);
   private static List<FakeAchievementToastHistory.Entry> openEntries = List.of();

   private FakeAchievementToastBlackPage() {
   }

   static void waitForPage(List<FakeAchievementToastHistory.Entry> entries) {
      waiting = entries.isEmpty() ? null : entries;
   }

   static void rememberOnThisClient(FakeToast toast, RandomSource random) {
      ownHistory.add(toast, FakeAchievementToastHistory.NO_STEP, System.currentTimeMillis());
      if (FakeAchievementToastConfig.isBlackPageEnabled() && ownHistory.rollPage(random, FakeAchievementToastConfig.getBlackPageChance())) {
         waitForPage(ownHistory.entries());
      }
   }

   static void rememberUnlessServerDoes(FakeToast toast) {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.level != null && !isPageKeptByServer()) {
         rememberOnThisClient(toast, minecraft.level.random);
      }
   }

   @SubscribeEvent
   public static void onScreenInit(ScreenEvent.Init.Post event) {
      // Not instanceof: a menu that another mod has built on top of this one is left alone.
      if (event.getScreen().getClass() != AdvancementsScreen.class) {
         return;
      }
      AdvancementsScreen screen = (AdvancementsScreen) event.getScreen();
      if (openScreen.get() == screen) {
         addTo(screen, openEntries); // the same screen has only been laid out again
      } else if (waiting != null && FakeAchievementToastConfig.isBlackPageEnabled() && addTo(screen, waiting)) {
         openScreen = new WeakReference<>(screen);
         openEntries = waiting;
         waiting = null;
         ownHistory.pageSeen();
         if (isPageKeptByServer()) {
            PacketDistributor.sendToServer(new FakeAchievementToastNetworking.PageSeenPayload());
         }
      }
   }

   @SubscribeEvent
   public static void onLoggingOut(LoggingOut event) {
      waiting = null;
      ownHistory = new FakeAchievementToastHistory();
   }

   /** Returns false if there is no place for the page. It then waits for the next time. */
   static boolean addTo(AdvancementsScreen screen, List<FakeAchievementToastHistory.Entry> entries) {
      Map<AdvancementHolder, AdvancementTab> tabs = tabsOf(screen);
      // With no real tab there is nothing to hide between, and the game would not draw a single tab anyway.
      if (tabs == null || tabs.isEmpty()) {
         return false;
      }
      return FakeAchievementToastBlackTab.addTo(Minecraft.getInstance(), screen, tabs, entries);
   }

   private static boolean isPageKeptByServer() {
      ClientPacketListener connection = Minecraft.getInstance().getConnection();
      return connection != null && NetworkRegistry.hasChannel(connection, FakeAchievementToastNetworking.PageSeenPayload.TYPE.id());
   }

   @Nullable
   @SuppressWarnings("unchecked")
   static Map<AdvancementHolder, AdvancementTab> tabsOf(AdvancementsScreen screen) {
      try {
         return TABS == null ? null : (Map<AdvancementHolder, AdvancementTab>) TABS.get(screen);
      } catch (IllegalAccessException ignored) {
         return null;
      }
   }

   /** Without this field there is simply no page. */
   @Nullable
   private static Field findTabs() {
      try {
         return ObfuscationReflectionHelper.findField(AdvancementsScreen.class, "tabs");
      } catch (RuntimeException ignored) {
         return null;
      }
   }
}
