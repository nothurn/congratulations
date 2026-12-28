package com.horrortricks.fakeachievementtoast.client;

import com.horrortricks.fakeachievementtoast.FakeAchievementToastConfig;
import com.horrortricks.fakeachievementtoast.FakeAchievementToastEntries;
import com.horrortricks.fakeachievementtoast.FakeAchievementToastMod;
import com.horrortricks.fakeachievementtoast.FakeAchievementToastNetworking;
import com.horrortricks.fakeachievementtoast.FakeToast;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.Advancement.Builder;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementType;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.advancements.critereon.ImpossibleTrigger.TriggerInstance;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.AdvancementToast;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingIn;
import net.neoforged.neoforge.client.event.ClientTickEvent.Post;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

@EventBusSubscriber(modid = FakeAchievementToastMod.MOD_ID, value = Dist.CLIENT)
public final class FakeAchievementToastClientEvents {
   private static long tickCounter = 0L;
   private static long nextToastTick = -1L;
   private static int spawnedCount = 0;

   private FakeAchievementToastClientEvents() {
   }

   @EventBusSubscriber(modid = FakeAchievementToastMod.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
   public static final class ClientModBus {
      private ClientModBus() {
      }

      @SubscribeEvent
      public static void onClientSetup(FMLClientSetupEvent event) {
         FakeAchievementToastNetworking.setClientHandler(new FakeAchievementToastNetworking.ClientHandler() {
            @Override
            public void showToast(FakeToast toast) {
               displayToast(toast);
               FakeAchievementToastBlackPage.rememberUnlessServerDoes(toast);
            }

            @Override
            public void waitForPage(FakeAchievementToastNetworking.PagePayload page) {
               FakeAchievementToastBlackPage.waitForPage(page.entries());
            }

            @Override
            public void playFinale(FakeToast lastToast) {
               FakeAchievementToastFinaleEffects.start(lastToast);
            }
         });
      }
   }

   /**
    * Vanilla-server fallback ONLY: runs strictly when connected to a server that does NOT have the
    * fakeachievementtoast S2C channel installed. On NeoForge servers / Essential LAN with the mod installed,
    * FakeAchievementToastServerEvents is authoritative and drives all players in sync.
    */
   @SubscribeEvent
   public static void onClientTick(Post event) {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.player == null || minecraft.level == null) {
         return;
      }
      ClientPacketListener connection = minecraft.getConnection();
      if (connection == null || NetworkRegistry.hasChannel(connection, FakeAchievementToastNetworking.ShowFakeToastPayload.TYPE.id())) {
         return;
      }
      if (!FakeAchievementToastConfig.isEnabled()) {
         return;
      }
      tickCounter++;
      RandomSource random = minecraft.level.random;
      if (nextToastTick < 0L) {
         scheduleNextFallback(random);
      } else if (tickCounter >= nextToastTick) {
         boolean night = minecraft.level.isNight();
         boolean underground = !minecraft.level.canSeeSky(minecraft.player.blockPosition())
            && minecraft.level.getMaxLocalRawBrightness(minecraft.player.blockPosition()) <= 8;
         FakeAchievementToastEntries.ResolvedEntry entry = FakeAchievementToastEntries.selectForContext(random, night, underground, false, null);
         displayToast(entry.toast());
         FakeAchievementToastBlackPage.rememberOnThisClient(entry.toast(), random);
         scheduleNextFallback(random);
      }
   }

   @SubscribeEvent
   public static void onLoggingIn(LoggingIn event) {
      tickCounter = 0L;
      nextToastTick = -1L;
   }

   public static void displayToast(FakeToast toast) {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.getToasts() == null) {
         return;
      }
      AdvancementType type = resolveAdvancementType(toast.frameType());
      ItemStack icon = resolveIconStack(toast.iconId());
      ChatFormatting titleColor = type == AdvancementType.CHALLENGE ? ChatFormatting.DARK_PURPLE : ChatFormatting.DARK_RED;
      DisplayInfo display = new DisplayInfo(
         icon,
         Component.empty().withStyle(titleColor).append(toast.title()),
         toast.description(),
         Optional.empty(),
         type,
         true,
         false,
         false
      );
      Builder builder = Builder.advancement()
         .display(display)
         .addCriterion("impossible", CriteriaTriggers.IMPOSSIBLE.createCriterion(new TriggerInstance()));
      AdvancementHolder holder = builder.build(
         ResourceLocation.fromNamespaceAndPath(FakeAchievementToastMod.MOD_ID, "fake_toast_" + spawnedCount++)
      );
      minecraft.getToasts().addToast(new AdvancementToast(holder));
   }

   static AdvancementType resolveAdvancementType(String frameType) {
      if ("challenge".equalsIgnoreCase(frameType)) {
         return AdvancementType.CHALLENGE;
      }
      if ("goal".equalsIgnoreCase(frameType)) {
         return AdvancementType.GOAL;
      }
      return AdvancementType.TASK;
   }

   static ItemStack resolveIconStack(String iconId) {
      if (iconId != null && !iconId.isBlank()) {
         ResourceLocation loc = ResourceLocation.tryParse(iconId);
         if (loc != null) {
            Item item = BuiltInRegistries.ITEM.getOptional(loc).orElse(Items.AIR);
            if (item == Items.PLAYER_HEAD) {
               return ownHead();
            }
            if (item != Items.AIR) {
               return new ItemStack(item);
            }
         }
      }
      return new ItemStack(Items.SKELETON_SKULL);
   }

   /** The head of the player at this computer, with their own skin. */
   static ItemStack ownHead() {
      ItemStack head = new ItemStack(Items.PLAYER_HEAD);
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft != null && minecraft.player != null) {
         head.set(DataComponents.PROFILE, new ResolvableProfile(minecraft.player.getGameProfile()));
      }
      return head;
   }

   private static void scheduleNextFallback(RandomSource random) {
      int min = FakeAchievementToastConfig.getMinIntervalTicks();
      int max = FakeAchievementToastConfig.getMaxIntervalTicks();
      long range = (long) max - min + 1L;
      int delay = min + (int) Math.floorMod(random.nextLong(), range);
      nextToastTick = tickCounter + delay;
   }
}
