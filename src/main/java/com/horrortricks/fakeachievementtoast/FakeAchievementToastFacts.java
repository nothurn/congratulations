package com.horrortricks.fakeachievementtoast;

import java.util.Arrays;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.stats.StatsCounter;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The seven toasts of the series. Each one is closer to the player than the one before, and each one is true:
 * it only uses statistics and things the game already knows about them. Nothing is searched outside loaded chunks.
 */
final class FakeAchievementToastFacts {
   private static final int PET_RANGE = 32;
   private static final int MAX_NAME_LENGTH = 20;
   private static final int TICKS_PER_DAY = 24000;
   private static final int TICKS_PER_HOUR = 72000;

   private FakeAchievementToastFacts() {
   }

   static FakeToast forStep(ServerPlayer player, int step) {
      return switch (step) {
         case 1 -> steps(player);
         case 2 -> mostMined(player);
         case 3 -> sleep(player);
         case 4 -> belongings(player);
         case 5 -> petOrDeath(player);
         case 6 -> place(player);
         default -> toast("series.name", "challenge", Items.PLAYER_HEAD, Component.literal(player.getGameProfile().getName()));
      };
   }

   static FakeToast thankYou() {
      return toast("series.thank_you", "task", Items.WRITTEN_BOOK);
   }

   private static FakeToast steps(ServerPlayer player) {
      int jumps = custom(player, Stats.JUMP);
      if (jumps >= 10) {
         return toast("series.jumps", "task", Items.RABBIT_FOOT, jumps);
      }
      int blocks = (int) (((long) custom(player, Stats.WALK_ONE_CM) + custom(player, Stats.SPRINT_ONE_CM)) / 100L);
      return blocks >= 10
         ? toast("series.walked", "task", Items.LEATHER_BOOTS, blocks)
         : toast("series.first_steps", "task", Items.LEATHER_BOOTS);
   }

   private static FakeToast mostMined(ServerPlayer player) {
      StatsCounter stats = player.getStats();
      Block most = null;
      int count = 0;
      for (Block block : BuiltInRegistries.BLOCK) {
         int mined = stats.getValue(Stats.BLOCK_MINED, block);
         if (mined > count) {
            most = block;
            count = mined;
         }
      }
      if (most == null) {
         return toast("series.nothing_mined", "task", Items.GLASS);
      }
      ItemLike icon = most.asItem() == Items.AIR ? Items.IRON_PICKAXE : most;
      return toast("series.mined", "task", icon, count, most.getName());
   }

   private static FakeToast sleep(ServerPlayer player) {
      int slept = custom(player, Stats.SLEEP_IN_BED);
      if (slept > 0) {
         return slept == 1 ? toast("series.slept_once", "task", Items.RED_BED) : toast("series.slept", "task", Items.RED_BED, slept);
      }
      int awake = custom(player, Stats.TIME_SINCE_REST) / TICKS_PER_DAY;
      if (awake > 0) {
         return awake == 1 ? toast("series.awake_once", "task", Items.RED_BED) : toast("series.awake", "task", Items.RED_BED, awake);
      }
      return toast("series.not_tired", "task", Items.RED_BED);
   }

   private static FakeToast belongings(ServerPlayer player) {
      ItemStack named = findNamedItem(player);
      if (named != null) {
         return toast("series.named_item", "task", named.getItem(), Component.literal(shorten(named.getHoverName().getString())));
      }
      StatsCounter stats = player.getStats();
      Item favourite = null;
      int count = 0;
      for (Item item : BuiltInRegistries.ITEM) {
         int used = stats.getValue(Stats.ITEM_USED, item);
         if (used > count && item.components().has(DataComponents.TOOL)) {
            favourite = item;
            count = used;
         }
      }
      return favourite == null
         ? toast("series.empty_hands", "task", Items.STICK)
         : toast("series.tool", "task", favourite, favourite.getDescription(), count);
   }

   private static FakeToast petOrDeath(ServerPlayer player) {
      List<Animal> pets = player.serverLevel()
         .getEntitiesOfClass(
            Animal.class,
            player.getBoundingBox().inflate(PET_RANGE),
            animal -> animal.isAlive() && animal instanceof OwnableEntity pet && player.getUUID().equals(pet.getOwnerUUID())
         );
      for (Animal pet : pets) {
         if (pet.hasCustomName() && !pet.getCustomName().getString().isBlank()) {
            return toast("series.pet", "task", Items.BONE, Component.literal(shorten(pet.getCustomName().getString())));
         }
      }
      if (!pets.isEmpty()) {
         return toast("series.pet_unnamed", "task", Items.BONE);
      }
      int deaths = custom(player, Stats.DEATHS);
      if (deaths == 0) {
         return toast("series.never_died", "task", Items.TOTEM_OF_UNDYING);
      }
      return deaths == 1 ? toast("series.died_once", "task", Items.SKELETON_SKULL) : toast("series.died", "task", Items.SKELETON_SKULL, deaths);
   }

   private static FakeToast place(ServerPlayer player) {
      // Servers that hide coordinates keep them hidden here too.
      if (player.isReducedDebugInfo()) {
         int hours = custom(player, Stats.PLAY_TIME) / TICKS_PER_HOUR;
         return hours >= 2 ? toast("series.hours", "goal", Items.CLOCK, hours) : toast("series.still_here", "goal", Items.CLOCK);
      }
      BlockPos bed = player.getRespawnPosition();
      if (bed != null && isStillThere(player, bed)) {
         return at("series.bed", Items.COMPASS, bed);
      }
      return player.getLastDeathLocation()
         .map(grave -> at("series.grave", Items.RECOVERY_COMPASS, grave.pos()))
         .orElseGet(() -> at("series.standing", Items.COMPASS, player.blockPosition()));
   }

   /** A bed that is known to be gone does not count. One in an unloaded chunk does, it is not worth loading it. */
   private static boolean isStillThere(ServerPlayer player, BlockPos bed) {
      ServerLevel level = player.getServer().getLevel(player.getRespawnDimension());
      if (level == null) {
         return false;
      }
      if (player.isRespawnForced() || !level.isLoaded(bed)) {
         return true;
      }
      BlockState state = level.getBlockState(bed);
      return state.isBed(level, bed, player) || state.getBlock() instanceof RespawnAnchorBlock;
   }

   @Nullable
   private static ItemStack findNamedItem(ServerPlayer player) {
      if (hasOwnName(player.getMainHandItem())) {
         return player.getMainHandItem();
      }
      Inventory inventory = player.getInventory();
      for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
         if (hasOwnName(inventory.getItem(slot))) {
            return inventory.getItem(slot);
         }
      }
      return null;
   }

   private static boolean hasOwnName(ItemStack stack) {
      Component name = stack.get(DataComponents.CUSTOM_NAME);
      return name != null && !name.getString().isBlank();
   }

   private static String shorten(String name) {
      String trimmed = name.trim();
      return trimmed.length() <= MAX_NAME_LENGTH ? trimmed : trimmed.substring(0, MAX_NAME_LENGTH).trim() + "...";
   }

   private static int custom(ServerPlayer player, ResourceLocation stat) {
      return player.getStats().getValue(Stats.CUSTOM.get(stat));
   }

   private static FakeToast at(String name, ItemLike icon, BlockPos pos) {
      return toast(name, "goal", icon, pos.getX(), pos.getZ());
   }

   private static FakeToast toast(String name, String frameType, ItemLike icon, Object... args) {
      // Numbers travel as text. Saved and loaded again, 1204 would otherwise come back as 1204.0.
      Object[] texts = Arrays.stream(args).map(arg -> arg instanceof Number ? arg.toString() : arg).toArray();
      return FakeToast.of(name, frameType, BuiltInRegistries.ITEM.getKey(icon.asItem()).toString(), texts);
   }
}
