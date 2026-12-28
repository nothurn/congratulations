package com.horrortricks.fakeachievementtoast;

import com.horrortricks.fakeachievementtoast.FakeAchievementToastData.PlayerRecord;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.UUID;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundUpdateAdvancementsPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;

@GameTestHolder("fakeachievementtoast")
@PrefixGameTestTemplate(false)
public final class SeriesGameTests {
   /** Divisible by 20, the series only looks once a second. */
   private static final long NOW = 2_000_000L;

   private static TestPlayer join(GameTestHelper helper, String name) {
      return TestPlayer.join(helper.getLevel(), name).at(helper.absoluteVec(net.minecraft.world.phys.Vec3.atBottomCenterOf(new BlockPos(1, 1, 1))), 0.0F);
   }

   private static void check(GameTestHelper helper, boolean ok, String message) {
      if (!ok) {
         helper.fail(message);
      }
   }

   /** Lets the player play until the next toast of the series is due and a while beyond. */
   private static void playOn(TestPlayer who) {
      PlayerRecord record = who.record();
      who.played(record.nextSeries + 24000);
      FakeAchievementToastPages.forget(who.player.getUUID());
      FakeAchievementToastSeries.tick(who.player, NOW);
   }

   private static void playWholeSeries(TestPlayer who) {
      who.played(100);
      FakeAchievementToastSeries.tick(who.player, NOW);
      for (int i = 0; i < 7; i++) {
         playOn(who);
      }
   }

   @GameTest(template = "empty")
   public static void seriesCountsRealThingsUpToSeven(GameTestHelper helper) {
      TestPlayer who = join(helper, "Marlene");
      ServerPlayer player = who.player;
      who.stat(Stats.CUSTOM.get(Stats.JUMP), 1204);
      who.stat(Stats.BLOCK_MINED.get(Blocks.STONE), 77);
      who.stat(Stats.BLOCK_MINED.get(Blocks.DIRT), 912);
      who.stat(Stats.CUSTOM.get(Stats.SLEEP_IN_BED), 14);
      ItemStack sword = new ItemStack(Items.IRON_SWORD);
      sword.set(DataComponents.CUSTOM_NAME, Component.literal("Gerda"));
      player.getInventory().setItem(20, sword);
      Wolf wolf = helper.spawn(EntityType.WOLF, 1, 1, 1);
      wolf.setOwnerUUID(player.getUUID());
      wolf.setCustomName(Component.literal("Rex"));
      player.setRespawnPosition(Level.OVERWORLD, new BlockPos(-4123, 70, 977), 0.0F, true, false);

      who.played(100);
      FakeAchievementToastSeries.tick(player, NOW);
      check(helper, who.toasts().isEmpty(), "a toast came before a single day was played");
      int first = who.record().nextSeries;
      check(helper, first >= 100 + 24000 && first <= 100 + 48000, "first toast planned for " + first);
      who.played(first - 1);
      FakeAchievementToastSeries.tick(player, NOW);
      check(helper, who.toasts().isEmpty(), "a toast came one tick too early");

      String[] expected = {"1204", "912x Dirt", "14", "Gerda", "Rex", "x -4123, z 977", "Marlene"};
      for (int step = 1; step <= 7; step++) {
         playOn(who);
         FakeAchievementToastPages.forget(player.getUUID());
         FakeAchievementToastSeries.tick(player, NOW);
         check(helper, who.toasts().size() == step, "step " + step + ": " + who.toasts().size() + " toasts, expected one per interval");
         String title = who.lastToast().title().getString();
         check(helper, title.contains(expected[step - 1]) && title.endsWith(" " + step + "/7"), "step " + step + " says '" + title + "'");
      }
      wolf.discard();
      who.leave();
      helper.succeed();
   }

   @GameTest(template = "empty")
   public static void finaleComesOnceAndThenItIsOver(GameTestHelper helper) {
      TestPlayer who = join(helper, "Finale");
      playWholeSeries(who);
      check(helper, who.payloads(FakeAchievementToastNetworking.FinalePayload.class).size() == 1, "7/7 did not start the finale");
      String last = who.payloads(FakeAchievementToastNetworking.FinalePayload.class).getFirst().lastToast().title().getString();
      check(helper, last.equals("Thank you."), "the last toast says '" + last + "'");
      check(helper, FakeAchievementToastSeries.isFinaleRunning(who.player.getUUID()), "the finale is not running");

      FakeAchievementToastSeries.tick(who.player, NOW + FakeAchievementToastFinale.LAST_TOAST - 1);
      check(helper, !who.record().thanked, "thanked before the last toast was on the screen");
      FakeAchievementToastSeries.tick(who.player, NOW + FakeAchievementToastFinale.LAST_TOAST);
      check(helper, who.record().thanked, "the last toast was not noted");
      check(helper, FakeAchievementToastSeries.isFinaleRunning(who.player.getUUID()), "the finale ended while the torches were still out");
      FakeAchievementToastSeries.tick(who.player, NOW + FakeAchievementToastFinale.END);
      check(helper, !FakeAchievementToastSeries.isFinaleRunning(who.player.getUUID()), "the finale never ends");

      List<FakeAchievementToastNetworking.PagePayload> pages = who.payloads(FakeAchievementToastNetworking.PagePayload.class);
      check(helper, !pages.isEmpty() && pages.getLast().entries().size() == 8, "after the finale the page has to hold all eight");
      int before = who.toasts().size();
      who.played(2_000_000);
      FakeAchievementToastPages.forget(who.player.getUUID());
      FakeAchievementToastSeries.tick(who.player, NOW + 40_000L);
      check(helper, who.toasts().size() == before && before == 7, "the series starts again on its own");
      who.leave();
      helper.succeed();
   }

   @GameTest(template = "empty")
   public static void seventhWaitsForTorchlightButNotForever(GameTestHelper helper) {
      TestPlayer who = join(helper, "Warten");
      who.played(100);
      FakeAchievementToastSeries.tick(who.player, NOW);
      for (int i = 0; i < 6; i++) {
         playOn(who);
      }
      int due = who.record().nextSeries;
      who.played(due);
      FakeAchievementToastPages.forget(who.player.getUUID());
      FakeAchievementToastSeries.tick(who.player, NOW);
      check(helper, who.record().seriesCount == 6, "7/7 came in broad daylight without waiting");
      who.played(due + 24000);
      FakeAchievementToastSeries.tick(who.player, NOW);
      check(helper, who.record().seriesCount == 7, "7/7 waits forever, for example on an island without torches");
      who.leave();
      helper.succeed();
   }

   @GameTest(template = "empty")
   public static void interruptedFinaleComesAfterTheNextLogin(GameTestHelper helper) {
      GameProfile profile = new GameProfile(UUID.randomUUID(), "Abbruch");
      TestPlayer who = TestPlayer.join(helper.getLevel(), profile, (net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<?>[]) null);
      playWholeSeries(who);
      who.leave();
      check(helper, !FakeAchievementToastSeries.isFinaleRunning(profile.getId()), "the finale goes on without a player");
      TestPlayer again = TestPlayer.join(helper.getLevel(), profile, (net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<?>[]) null);
      again.player.tickCount = 10;
      FakeAchievementToastSeries.tick(again.player, NOW);
      check(helper, again.payloads(FakeAchievementToastNetworking.FinalePayload.class).isEmpty(), "the finale starts while the world is still loading");
      again.player.tickCount = 1000;
      FakeAchievementToastSeries.tick(again.player, NOW);
      check(helper, again.payloads(FakeAchievementToastNetworking.FinalePayload.class).size() == 1, "the finale was lost");
      again.leave();
      helper.succeed();
   }

   @GameTest(template = "empty")
   public static void seriesIsPerPlayer(GameTestHelper helper) {
      TestPlayer first = join(helper, "Eins");
      TestPlayer second = join(helper, "Zwei");
      first.stat(Stats.CUSTOM.get(Stats.JUMP), 111);
      second.stat(Stats.CUSTOM.get(Stats.JUMP), 222);
      first.played(100);
      second.played(100);
      FakeAchievementToastSeries.tick(first.player, NOW);
      FakeAchievementToastSeries.tick(second.player, NOW);
      playOn(first);
      playOn(first);
      playOn(second);
      check(helper, first.record().seriesCount == 2 && second.record().seriesCount == 1, "the players share one counter");
      check(helper, first.toasts().size() == 2 && second.toasts().size() == 1, "a toast went to the wrong player");
      check(helper, second.lastToast().title().getString().contains("222"), "the second player got the numbers of the first");
      first.leave();
      second.leave();
      helper.succeed();
   }

   @GameTest(template = "empty")
   public static void seriesSwitchAndMainSwitchStopIt(GameTestHelper helper) {
      TestPlayer who = join(helper, "Schalter");
      who.played(100);
      FakeAchievementToastSeries.tick(who.player, NOW);
      FakeAchievementToastConfig.ADVANCEMENT_SERIES.set(false);
      playOn(who);
      int off = who.toasts().size();
      FakeAchievementToastConfig.ADVANCEMENT_SERIES.set(true);
      FakeAchievementToastConfig.ENABLED.set(false);
      playOn(who);
      int allOff = who.toasts().size();
      FakeAchievementToastConfig.ENABLED.set(true);
      playOn(who);
      int on = who.toasts().size();
      who.leave();
      check(helper, off == 0, "advancementSeries = false does not stop the series");
      check(helper, allOff == 0, "enabled = false does not stop the series");
      check(helper, on == 1, "switched back on the series does not go on");
      helper.succeed();
   }

   /** Real time and the real timer of the server: somebody who wants a toast every ten seconds still gets the series. */
   @GameTest(template = "empty", batch = "shortintervals", timeoutTicks = 1500)
   public static void shortIntervalsDoNotLockOutTheSeries(GameTestHelper helper) {
      int min = FakeAchievementToastConfig.MIN_INTERVAL_TICKS.get();
      int max = FakeAchievementToastConfig.MAX_INTERVAL_TICKS.get();
      FakeAchievementToastConfig.MIN_INTERVAL_TICKS.set(200);
      FakeAchievementToastConfig.MAX_INTERVAL_TICKS.set(200);
      TestPlayer who = join(helper, "Eilig");
      who.record().nextSeries = 1000;
      who.played(1000);
      var server = helper.getLevel().getServer();
      server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "fakeachievementtoast trigger");
      int[] early = new int[1];
      helper.runAtTickTime(20L, () -> early[0] = who.toasts().size());
      helper.runAtTickTime(1300L, () -> {
         FakeAchievementToastConfig.MIN_INTERVAL_TICKS.set(min);
         FakeAchievementToastConfig.MAX_INTERVAL_TICKS.set(max);
         server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "fakeachievementtoast trigger");
         int normal = who.toasts().size() - who.record().seriesCount;
         int series = who.record().seriesCount;
         who.leave();
         check(helper, early[0] == 1, "the series came right on top of another toast");
         check(helper, normal >= 6, "control: only " + normal + " normal toasts in 65 seconds");
         check(helper, series == 1, "the series showed " + series + " toasts although one was due the whole time");
         helper.succeed();
      });
   }

   @GameTest(template = "empty")
   public static void hauntedCoreDecidesHereToo(GameTestHelper helper) {
      TestPlayer who = join(helper, "Core");
      try {
         who.played(100);
         HauntedCoreStub.install(true, 2.0);
         FakeAchievementToastSeries.tick(who.player, NOW);
         int planned = who.record().nextSeries;
         check(helper, planned >= 100 + 12000 && planned <= 100 + 24000, "intensity 2.0 planned the toast for " + planned);
         HauntedCoreStub.install(false, 1.0);
         playOn(who);
         check(helper, who.toasts().isEmpty(), "the main switch of Haunted Core is ignored");
         HauntedCoreStub.install(true, 0.0);
         playOn(who);
         check(helper, who.toasts().isEmpty(), "intensity 0 is ignored");
         check(helper, !FakeAchievementToastConfig.isPredictionsEnabled() && !FakeAchievementToastConfig.isBlackPageEnabled(), "only the series listens to Haunted Core");
      } finally {
         HauntedCoreStub.remove();
         who.leave();
      }
      helper.succeed();
   }

   @GameTest(template = "empty")
   public static void progressSurvivesSavingAndLoading(GameTestHelper helper) {
      TestPlayer who = join(helper, "Speicher");
      who.stat(Stats.CUSTOM.get(Stats.JUMP), 4711);
      who.played(100);
      FakeAchievementToastSeries.tick(who.player, NOW);
      playOn(who);
      playOn(who);
      FakeAchievementToastPages.show(who.player, FakeToast.of("recognized", "task", "minecraft:name_tag"));
      PlayerRecord record = who.record();
      record.history.putPage();
      record.nextPrediction = 987654;
      record.lastPrediction = "rain";
      FakeAchievementToastData data = FakeAchievementToastData.get(helper.getLevel().getServer());
      check(helper, data.isDirty(), "progress is not marked for saving");

      CompoundTag saved = data.save(new CompoundTag(), helper.getLevel().registryAccess());
      PlayerRecord loaded = FakeAchievementToastData.load(saved, helper.getLevel().registryAccess()).player(who.player.getUUID());
      check(helper, loaded.seriesCount == 2 && !loaded.thanked, "counter after loading: " + loaded.seriesCount);
      check(helper, loaded.nextSeries == record.nextSeries, "the plan of the series was lost");
      // Otherwise the finale would come again after every start of the server.
      record.thanked = true;
      CompoundTag savedAtTheEnd = data.save(new CompoundTag(), helper.getLevel().registryAccess());
      record.thanked = false;
      check(helper, FakeAchievementToastData.load(savedAtTheEnd, helper.getLevel().registryAccess()).player(who.player.getUUID()).thanked, "the end of the series was forgotten");
      check(helper, loaded.nextPrediction == 987654 && loaded.lastPrediction.equals("rain"), "the plan of the predictions was lost");
      check(helper, loaded.history.isPageWaiting(), "the waiting page was lost");
      check(helper, loaded.history.entries().equals(record.history.entries()) && loaded.history.entries().size() == 3, "the shown toasts were lost or changed");
      // The way from the save file to the client must not turn 4711 into 4711.0.
      RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess(), ConnectionType.NEOFORGE);
      FakeAchievementToastNetworking.PagePayload.STREAM_CODEC.encode(buffer, new FakeAchievementToastNetworking.PagePayload(loaded.history.entries()));
      List<FakeAchievementToastHistory.Entry> arrived = FakeAchievementToastNetworking.PagePayload.STREAM_CODEC.decode(buffer).entries();
      buffer.release();
      check(helper, arrived.getFirst().toast().title().getString().equals("You Jumped 4711 Times"), "the page says '" + arrived.getFirst().toast().title().getString() + "'");
      who.leave();
      helper.succeed();
   }

   @GameTest(template = "empty")
   public static void clientsWithoutTheNewVersion(GameTestHelper helper) {
      TestPlayer old = TestPlayer.join(
         helper.getLevel(), new GameProfile(UUID.randomUUID(), "Alt"), FakeAchievementToastNetworking.ShowFakeToastPayload.TYPE
      );
      TestPlayer none = TestPlayer.join(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Ohne"));
      old.stat(Stats.CUSTOM.get(Stats.JUMP), 333);
      playWholeSeries(old);
      List<FakeAchievementToastNetworking.ShowFakeToastPayload> texts = old.payloads(FakeAchievementToastNetworking.ShowFakeToastPayload.class);
      check(helper, texts.size() == 7 && old.ownPayloads() == 7, "a 1.1 client got " + texts.size() + " toasts and " + old.ownPayloads() + " payloads");
      check(helper, texts.getFirst().title().equals("You Jumped 333 Times 1/7"), "a 1.1 client reads '" + texts.getFirst().title() + "'");
      check(helper, texts.stream().noneMatch(t -> (t.title() + t.description()).contains("fakeachievementtoast.")), "a 1.1 client sees a raw key");
      FakeAchievementToastSeries.tick(old.player, NOW + 120);
      texts = old.payloads(FakeAchievementToastNetworking.ShowFakeToastPayload.class);
      check(helper, texts.size() == 8 && texts.getLast().title().equals("Thank you."), "a 1.1 client never gets the last toast");

      none.played(100);
      FakeAchievementToastSeries.tick(none.player, NOW);
      none.played(500_000);
      FakeAchievementToastSeries.tick(none.player, NOW);
      check(helper, none.ownPayloads() == 0 && none.record().seriesCount == 0, "a player without the mod makes progress they cannot see");
      check(helper, FakeAchievementToastSeries.showNext(none.player, NOW) == 0, "the command counts for a player without the mod");
      old.leave();
      none.leave();
      helper.succeed();
   }

   @GameTest(template = "empty")
   public static void realAdvancementsStayUntouched(GameTestHelper helper) {
      TestPlayer who = join(helper, "Echt");
      who.player.getAdvancements().flushDirty(who.player);
      who.forgetPackets();
      List<String> before = progress(who.player);
      playWholeSeries(who);
      FakeAchievementToastSeries.tick(who.player, NOW + 400);
      FakeAchievementToastPredictions.showNow(who.player, FakeAchievementToastPredictions.Kind.RAIN);
      FakeAchievementToastPages.onPageSeen(who.player);
      who.player.getAdvancements().flushDirty(who.player);
      check(helper, who.toasts().size() == 8, "the test showed " + who.toasts().size() + " toasts");
      check(helper, before.size() > 100 && progress(who.player).equals(before), "progress of a real advancement has changed");
      check(helper, who.count(ClientboundUpdateAdvancementsPacket.class) == 0, "the client was sent real advancement data");
      check(
         helper,
         helper.getLevel().getServer().getAdvancements().getAllAdvancements().stream().noneMatch(a -> a.id().getNamespace().equals(FakeAchievementToastMod.MOD_ID)),
         "a fake advancement was registered as a real one"
      );
      who.leave();
      helper.succeed();
   }

   private static List<String> progress(ServerPlayer player) {
      return player.getServer().getAdvancements().getAllAdvancements().stream()
         .sorted(java.util.Comparator.comparing(AdvancementHolder::id))
         .map(holder -> holder.id() + " " + player.getAdvancements().getOrStartProgress(holder))
         .toList();
   }

   @GameTest(template = "empty")
   public static void factsAreTrueForANewPlayerInAnEmptyWorld(GameTestHelper helper) {
      TestPlayer who = join(helper, "Neu");
      for (int step = 1; step <= 7; step++) {
         FakeToast toast = FakeAchievementToastFacts.forStep(who.player, step);
         String text = toast.title().getString() + " | " + toast.description().getString();
         check(helper, !text.contains("%") && !text.contains("fakeachievementtoast.") && !text.contains(" 0 "), "step " + step + " says '" + text + "'");
      }
      String standing = FakeAchievementToastFacts.forStep(who.player, 6).title().getString();
      check(helper, standing.equals("x " + who.player.getBlockX() + ", z " + who.player.getBlockZ()), "standing at " + standing);
      // A bed that is gone is not where they will wake up.
      BlockPos gone = helper.absolutePos(new BlockPos(0, 1, 0));
      who.player.setRespawnPosition(Level.OVERWORLD, gone, 0.0F, false, false);
      check(helper, FakeAchievementToastFacts.forStep(who.player, 6).description().getString().contains("stood"), "a missing bed still counts");
      helper.setBlock(new BlockPos(0, 1, 0), Blocks.RED_BED);
      check(helper, FakeAchievementToastFacts.forStep(who.player, 6).description().getString().contains("wake up"), "the bed is not found");
      who.player.setReducedDebugInfo(true);
      check(helper, !FakeAchievementToastFacts.forStep(who.player, 6).title().getString().contains("x "), "coordinates are shown although the server hides them");
      who.leave();
      helper.succeed();
   }

   @GameTest(template = "empty")
   public static void nothingWhileFightingSleepingOrRightAfterAToast(GameTestHelper helper) {
      TestPlayer who = join(helper, "Ruhe");
      who.played(100);
      FakeAchievementToastSeries.tick(who.player, NOW);
      who.played(who.record().nextSeries);
      FakeAchievementToastPages.show(who.player, FakeToast.of("recognized", "task", "minecraft:name_tag"));
      FakeAchievementToastSeries.tick(who.player, NOW);
      check(helper, who.toasts().size() == 1, "two toasts at once");
      FakeAchievementToastPages.forget(who.player.getUUID());
      who.player.setLastHurtByMob(helper.spawn(EntityType.WOLF, 1, 1, 1));
      FakeAchievementToastSeries.tick(who.player, NOW);
      check(helper, who.toasts().size() == 1, "a toast in the middle of a fight");
      who.player.tickCount += 500;
      FakeAchievementToastSeries.tick(who.player, NOW);
      check(helper, who.toasts().size() == 2, "the toast never comes after the fight");
      who.leave();
      helper.succeed();
   }
}
