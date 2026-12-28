package com.horrortricks.fakeachievementtoast;

import com.horrortricks.fakeachievementtoast.FakeAchievementToastPredictions.Kind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("fakeachievementtoast")
@PrefixGameTestTemplate(false)
public final class PredictionGameTests {
   private static void check(GameTestHelper helper, boolean ok, String message) {
      if (!ok) {
         helper.fail(message);
      }
   }

   private static TestPlayer join(GameTestHelper helper, String name, BlockPos pos, float yaw) {
      TestPlayer who = TestPlayer.join(helper.getLevel(), name).at(helper.absoluteVec(Vec3.atBottomCenterOf(pos)), yaw);
      FakeAchievementToastPredictions.makeReady(who.player);
      return who;
   }

   private static ItemStack pickaxe(int usesLeft) {
      ItemStack stack = new ItemStack(Items.IRON_PICKAXE);
      stack.setDamageValue(stack.getMaxDamage() - usesLeft);
      return stack;
   }

   private static void mine(GameTestHelper helper, TestPlayer who, net.minecraft.world.level.block.Block block) {
      BlockPos pos = new BlockPos(1, 1, 1);
      helper.setBlock(pos, block);
      who.player.gameMode.destroyBlock(helper.absolutePos(pos));
   }

   private static long toastsNamed(TestPlayer who, String title) {
      return who.toasts().stream().filter(t -> t.title().getString().equals(title)).count();
   }

   /** Real blocks, real tool damage, real time: the toast has to come first and the tool has to break right after it. */
   @GameTest(template = "empty", timeoutTicks = 200)
   public static void toolBreaksRightAfterTheToast(GameTestHelper helper) {
      TestPlayer who = join(helper, "Hacke", new BlockPos(1, 1, 0), 0.0F);
      who.player.getInventory().setItem(0, pickaxe(8));
      who.player.getInventory().selected = 0;
      long[] times = {-1L, -1L};
      for (int i = 1; i <= 8; i++) {
         helper.runAtTickTime(i * 12L, () -> {
            mine(helper, who, Blocks.STONE);
            if (times[0] < 0 && toastsNamed(who, "It Broke in Your Hands") == 1) {
               times[0] = helper.getTick();
               check(helper, !who.player.getMainHandItem().isEmpty(), "the toast came when the tool was already gone");
               check(helper, who.lastToast().iconId().equals("minecraft:iron_pickaxe"), "the toast shows " + who.lastToast().iconId());
            }
            if (times[1] < 0 && who.player.getMainHandItem().isEmpty()) {
               times[1] = helper.getTick();
            }
         });
      }
      helper.runAtTickTime(100L, () -> {
         long early = times[1] - times[0];
         who.leave();
         check(helper, times[0] > 0, "no toast before the tool broke");
         check(helper, times[1] > 0 && early >= 15 && early <= 80, "the tool broke " + early + " ticks after the toast");
         check(helper, toastsNamed(who, "It Broke in Your Hands") == 1, "more than one toast");
         helper.succeed();
      });
   }

   /** Each of these could end differently, so none of them may be announced. */
   @GameTest(template = "empty")
   public static void toolThatMayLastIsNotAnnounced(GameTestHelper helper) {
      TestPlayer who = join(helper, "Vielleicht", new BlockPos(1, 1, 0), 0.0F);
      BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));

      check(helper, steady(who, pos, pickaxe(7), 12, 5, false) == 1, "control: a plain worn pickaxe in steady use");
      check(helper, steady(who, pos, enchanted(helper, pickaxe(7), Enchantments.MENDING, 1), 12, 5, false) == 0, "Mending can still save it");
      check(helper, steady(who, pos, pickaxe(60), 12, 5, false) == 0, "it still has 60 uses");
      check(helper, steady(who, pos, pickaxe(7), 101, 5, false) == 0, "the player takes long breaks");
      check(helper, steady(who, pos, pickaxe(30), 0, 5, false) == 0, "five blocks at once are not steady use");
      check(helper, steady(who, pos, pickaxe(7), 12, 5, true) == 0, "torches and grass do not wear a tool");
      ItemStack stick = new ItemStack(Items.STICK);
      check(helper, steady(who, pos, stick, 12, 5, false) == 0, "a stick cannot break");
      who.player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
      check(helper, steady(who, pos, pickaxe(7), 12, 5, false) == 0, "tools do not wear in creative mode");
      who.leave();
      helper.succeed();
   }

   private static ItemStack enchanted(GameTestHelper helper, ItemStack stack, ResourceKey<Enchantment> key, int level) {
      Holder<Enchantment> enchantment = helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key);
      stack.enchant(enchantment, level);
      return stack;
   }

   private static long steady(TestPlayer who, BlockPos pos, ItemStack stack, int pace, int blocks, boolean soft) {
      FakeAchievementToastPredictions.makeReady(who.player);
      FakeAchievementToastPredictions.forget(who.player.getUUID());
      who.forgetPackets();
      who.player.getInventory().selected = 0;
      who.player.getInventory().setItem(0, stack);
      for (int i = 0; i < blocks; i++) {
         FakeAchievementToastPredictions.onBlockBroken(
            who.player, pos, (soft ? Blocks.TORCH : Blocks.STONE).defaultBlockState(), 5_000_000L + (long) i * pace
         );
         if (stack.isDamageableItem() && !soft) {
            stack.setDamageValue(stack.getDamageValue() + 1);
         }
      }
      return who.toasts().size();
   }

   /** The rain has its own batch, because the weather belongs to all tests. */
   @GameTest(template = "empty", batch = "rain", skyAccess = true, timeoutTicks = 300)
   public static void rainStartsRightAfterTheToast(GameTestHelper helper) {
      watchTheRainCome(helper, 0, 140);
   }

   /** After "/weather clear 7s" the game lets it rain as soon as the time is up. */
   @GameTest(template = "empty", batch = "rainaftercommand", skyAccess = true, timeoutTicks = 300)
   public static void rainAfterTheWeatherCommandIsAnnouncedToo(GameTestHelper helper) {
      watchTheRainCome(helper, 140, 0);
   }

   private static void watchTheRainCome(GameTestHelper helper, int clearTime, int rainTime) {
      ServerLevel level = helper.getLevel();
      ServerLevelData weather = level.getServer().getWorldData().overworldData();
      TestPlayer outside = join(helper, "Draussen", new BlockPos(1, 1, 1), 0.0F);
      TestPlayer inside = join(helper, "Drinnen", new BlockPos(2, 0, 2), 0.0F);
      helper.setBlock(new BlockPos(2, 2, 2), Blocks.STONE);
      weather.setClearWeatherTime(clearTime);
      weather.setRaining(false);
      weather.setRainTime(rainTime);
      weather.setThunderTime(100_000);
      level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(true, level.getServer());
      long[] times = {-1L, -1L};
      helper.onEachTick(() -> {
         if (times[0] < 0 && toastsNamed(outside, "Caught in the Rain") == 1) {
            times[0] = helper.getTick();
         }
         if (times[1] < 0 && weather.isRaining()) {
            times[1] = helper.getTick();
         }
      });
      helper.runAtTickTime(180L, () -> {
         long inRoom = toastsNamed(inside, "Caught in the Rain");
         long all = toastsNamed(outside, "Caught in the Rain");
         level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, level.getServer());
         level.setWeatherParameters(20_000_000, 0, false, false);
         outside.leave();
         inside.leave();
         long early = times[1] - times[0];
         check(helper, times[0] > 0, "no toast before the rain");
         check(helper, times[1] > 0 && early >= 20 && early <= 81, "the rain started " + early + " ticks after the toast");
         check(helper, all == 1, "the rain was announced " + all + " times");
         check(helper, inRoom == 0, "a player under a roof will not get wet");
         helper.succeed();
      });
   }

   @GameTest(template = "empty", batch = "norain", skyAccess = true)
   public static void rainThatWillNotComeIsNotAnnounced(GameTestHelper helper) {
      ServerLevel level = helper.getLevel();
      ServerLevelData weather = level.getServer().getWorldData().overworldData();
      TestPlayer who = join(helper, "Trocken", new BlockPos(1, 1, 1), 0.0F);
      GameRules.BooleanValue cycle = level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE);
      cycle.set(true, level.getServer());
      weather.setClearWeatherTime(0);
      weather.setRainTime(60);
      check(helper, rainToast(who), "control: rain in three seconds");
      weather.setClearWeatherTime(5000);
      check(helper, !rainToast(who), "the weather is still fixed to clear");
      weather.setClearWeatherTime(0);
      weather.setRaining(true);
      check(helper, !rainToast(who), "the rain is about to end, not to start");
      weather.setRaining(false);
      weather.setRainTime(600);
      check(helper, !rainToast(who), "half a minute is not right before");
      weather.setRainTime(60);
      cycle.set(false, level.getServer());
      check(helper, !rainToast(who), "the weather clock stands still");
      weather.setRainTime(20_000_000);
      who.leave();
      helper.succeed();
   }

   private static boolean rainToast(TestPlayer who) {
      FakeAchievementToastPredictions.makeReady(who.player);
      who.forgetPackets();
      FakeAchievementToastPredictions.tick(who.player, 5_000_000L);
      return who.toasts().size() == 1;
   }

   /** A real creeper with its own will. The player looks away and does not move. */
   @GameTest(template = "yard", batch = "creeper", timeoutTicks = 300)
   public static void creeperArrivesRightAfterTheToast(GameTestHelper helper) {
      TestPlayer who = join(helper, "Ahnungslos", new BlockPos(3, 2, 2), 180.0F);
      Creeper creeper = helper.spawn(EntityType.CREEPER, new BlockPos(3, 2, 17));
      long[] times = {-1L, -1L};
      double[] distance = {0.0};
      helper.onEachTick(() -> {
         if (times[0] < 0 && toastsNamed(who, "Right Behind You") == 1) {
            times[0] = helper.getTick();
            distance[0] = creeper.distanceTo(who.player);
         }
         if (times[1] < 0 && creeper.distanceTo(who.player) <= 3.2F) {
            times[1] = helper.getTick();
            creeper.discard();
            helper.runAfterDelay(20L, () -> {
               long early = times[1] - times[0];
               who.leave();
               check(helper, times[0] > 0, "the creeper came without a toast");
               check(helper, distance[0] > 4.0 && early >= 10 && early <= 80, "announced at " + distance[0] + " blocks, there after " + early + " ticks");
               check(helper, toastsNamed(who, "Right Behind You") == 1, "announced more than once");
               helper.succeed();
            });
         }
      });
   }

   /** The same creeper, but the player sees it coming. */
   @GameTest(template = "yard", batch = "creeperseen", timeoutTicks = 300)
   public static void creeperInViewIsNotAnnounced(GameTestHelper helper) {
      TestPlayer who = join(helper, "Wachsam", new BlockPos(3, 2, 2), 0.0F);
      Creeper creeper = helper.spawn(EntityType.CREEPER, new BlockPos(3, 2, 17));
      boolean[] done = {false};
      helper.onEachTick(() -> {
         if (!done[0] && creeper.distanceTo(who.player) <= 3.2F) {
            done[0] = true;
            creeper.discard();
            int toasts = who.toasts().size();
            who.leave();
            check(helper, toasts == 0, "a creeper in plain sight was announced");
            helper.succeed();
         }
      });
   }

   /** It wants to come and it does come closer, but a glass wall is in the way. */
   @GameTest(template = "yard", batch = "creeperglass", timeoutTicks = 300)
   public static void creeperThatCannotArriveIsNotAnnounced(GameTestHelper helper) {
      TestPlayer who = join(helper, "Sicher", new BlockPos(3, 2, 2), 180.0F);
      for (int x = 0; x < 7; x++) {
         for (int y = 2; y < 6; y++) {
            helper.setBlock(new BlockPos(x, y, 6), Blocks.GLASS);
         }
      }
      Creeper creeper = helper.spawn(EntityType.CREEPER, new BlockPos(3, 2, 16));
      creeper.setTarget(who.player);
      double[] nearest = {100.0};
      helper.onEachTick(() -> nearest[0] = Math.min(nearest[0], creeper.distanceTo(who.player)));
      helper.runAtTickTime(200L, () -> {
         int toasts = who.toasts().size();
         creeper.discard();
         who.leave();
         check(helper, nearest[0] < 6.5, "the creeper never came near, only to " + nearest[0]);
         check(helper, toasts == 0, "a creeper behind glass was announced");
         helper.succeed();
      });
   }

   @GameTest(template = "empty")
   public static void predictionsAreRareAndCanBeSwitchedOff(GameTestHelper helper) {
      TestPlayer who = join(helper, "Seltenheit", new BlockPos(1, 1, 0), 0.0F);
      BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
      who.played(1000);
      check(helper, steady(who, pos, pickaxe(7), 12, 5, false) == 1, "control: the first one comes");
      int next = who.record().nextPrediction;
      check(helper, next >= 1000 + 24000 && next <= 1000 + 60000, "the next one is planned for " + next);
      check(helper, again(who, pos) == 0, "the next one comes right away");
      who.played(next);
      check(helper, again(who, pos) == 0, "the same kind twice in a row");
      who.record().lastPrediction = Kind.RAIN.id();
      check(helper, again(who, pos) == 1, "another kind has to come when the time is up");

      who.played(3_000_000);
      FakeAchievementToastConfig.PREDICTIONS.set(false);
      int off = again(who, pos);
      FakeAchievementToastConfig.PREDICTIONS.set(true);
      FakeAchievementToastConfig.ENABLED.set(false);
      int allOff = again(who, pos);
      FakeAchievementToastConfig.ENABLED.set(true);
      check(helper, off == 0 && allOff == 0, "the switches do not stop the predictions");
      check(helper, again(who, pos) == 1, "switched back on nothing comes");
      who.leave();
      helper.succeed();
   }

   /** With a toast every ten seconds there is never half a minute of silence, a prediction still has to find its gap. */
   @GameTest(template = "empty", batch = "shortintervalsprediction", timeoutTicks = 400)
   public static void shortIntervalsDoNotLockOutPredictions(GameTestHelper helper) {
      int min = FakeAchievementToastConfig.MIN_INTERVAL_TICKS.get();
      int max = FakeAchievementToastConfig.MAX_INTERVAL_TICKS.get();
      FakeAchievementToastConfig.MIN_INTERVAL_TICKS.set(200);
      FakeAchievementToastConfig.MAX_INTERVAL_TICKS.set(200);
      TestPlayer who = join(helper, "Hektik", new BlockPos(1, 1, 0), 0.0F);
      BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
      FakeAchievementToastPages.show(who.player, FakeToast.of("recognized", "task", "minecraft:name_tag"));
      int[] shown = new int[2];
      // The server holds its packets back until the end of a tick, so they are counted a little later.
      helper.runAtTickTime(40L, () -> wearOut(who, pos));
      helper.runAtTickTime(45L, () -> shown[0] = who.toasts().size());
      helper.runAtTickTime(150L, () -> wearOut(who, pos));
      helper.runAtTickTime(155L, () -> {
         shown[1] = who.toasts().size();
         FakeAchievementToastConfig.MIN_INTERVAL_TICKS.set(min);
         FakeAchievementToastConfig.MAX_INTERVAL_TICKS.set(max);
         who.leave();
         check(helper, shown[0] == 0, "the prediction came two seconds after another toast");
         check(helper, shown[1] == 1, "no prediction in the middle between two toasts");
         helper.succeed();
      });
   }

   /** Wears out another pickaxe without resetting the interval. */
   private static int again(TestPlayer who, BlockPos pos) {
      FakeAchievementToastPages.forget(who.player.getUUID());
      return wearOut(who, pos);
   }

   private static int wearOut(TestPlayer who, BlockPos pos) {
      FakeAchievementToastPredictions.forget(who.player.getUUID());
      who.forgetPackets();
      ItemStack stack = pickaxe(7);
      who.player.getInventory().setItem(0, stack);
      for (int i = 0; i < 5; i++) {
         FakeAchievementToastPredictions.onBlockBroken(who.player, pos, Blocks.STONE.defaultBlockState(), 5_000_000L + i * 12L);
         stack.setDamageValue(stack.getDamageValue() + 1);
      }
      return who.toasts().size();
   }
}
