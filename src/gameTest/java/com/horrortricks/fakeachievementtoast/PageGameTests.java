package com.horrortricks.fakeachievementtoast;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.toml.TomlFormat;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("fakeachievementtoast")
@PrefixGameTestTemplate(false)
public final class PageGameTests {
   private static void check(GameTestHelper helper, boolean ok, String message) {
      if (!ok) {
         helper.fail(message);
      }
   }

   private static void showOne(TestPlayer who) {
      FakeAchievementToastPages.show(who.player, FakeToast.of("recognized", "task", "minecraft:name_tag"));
   }

   private static int pages(TestPlayer who) {
      return who.payloads(FakeAchievementToastNetworking.PagePayload.class).size();
   }

   @GameTest(template = "empty")
   public static void pageComesAfterAFewToastsAndIsGoneOnceSeen(GameTestHelper helper) {
      FakeAchievementToastConfig.BLACK_PAGE_CHANCE.set(100);
      GameProfile profile = new GameProfile(UUID.randomUUID(), "Seite");
      TestPlayer who = TestPlayer.join(helper.getLevel(), profile, (CustomPacketPayload.Type<?>[]) null);
      try {
         showOne(who);
         showOne(who);
         check(helper, pages(who) == 0, "the page is there after two toasts");
         long before = System.currentTimeMillis();
         showOne(who);
         check(helper, pages(who) == 1, "no page after three toasts at 100 percent");
         List<FakeAchievementToastHistory.Entry> entries = who.payloads(FakeAchievementToastNetworking.PagePayload.class).getLast().entries();
         check(helper, entries.size() == 3 && Math.abs(entries.getLast().time() - before) < 5000L, "the page has the wrong entries or times");

         who.leave();
         TestPlayer again = TestPlayer.join(helper.getLevel(), profile, (CustomPacketPayload.Type<?>[]) null);
         check(helper, pages(again) == 1, "the waiting page is lost after joining again");
         FakeAchievementToastPages.onPageSeen(again.player);
         again.leave();
         TestPlayer third = TestPlayer.join(helper.getLevel(), profile, (CustomPacketPayload.Type<?>[]) null);
         check(helper, pages(third) == 0, "the page is still there although it was seen");
         showOne(third);
         showOne(third);
         check(helper, pages(third) == 0, "the page is back right after it was seen");
         showOne(third);
         check(helper, pages(third) == 1, "the page never comes back");
         third.leave();
      } finally {
         FakeAchievementToastConfig.BLACK_PAGE_CHANCE.set(20);
      }
      helper.succeed();
   }

   @GameTest(template = "empty")
   public static void pageIsRareAndCanBeSwitchedOff(GameTestHelper helper) {
      TestPlayer who = TestPlayer.join(helper.getLevel(), "Selten");
      try {
         FakeAchievementToastConfig.BLACK_PAGE_CHANCE.set(0);
         for (int i = 0; i < 30; i++) {
            showOne(who);
         }
         check(helper, pages(who) == 0, "0 percent still gives a page");
         FakeAchievementToastConfig.BLACK_PAGE_CHANCE.set(100);
         FakeAchievementToastConfig.BLACK_PAGE.set(false);
         showOne(who);
         check(helper, pages(who) == 0 && !FakeAchievementToastPages.putPage(who.player), "blackPage = false still gives a page");
         check(helper, who.record().history.entries().size() == 31, "without the page nothing is remembered");
      } finally {
         FakeAchievementToastConfig.BLACK_PAGE.set(true);
         FakeAchievementToastConfig.BLACK_PAGE_CHANCE.set(20);
      }
      who.leave();
      helper.succeed();
   }

   @GameTest(template = "empty")
   public static void historyStaysSmallButKeepsTheSeries(GameTestHelper helper) {
      FakeAchievementToastHistory history = new FakeAchievementToastHistory();
      for (int step = 1; step <= 8; step++) {
         history.add(FakeToast.of("recognized", "task", "minecraft:name_tag"), step, step);
      }
      for (int i = 0; i < 100; i++) {
         history.add(FakeToast.of("recognized", "task", "minecraft:name_tag"), 0, 1000L + i);
      }
      List<FakeAchievementToastHistory.Entry> entries = history.entries();
      check(helper, entries.stream().filter(e -> e.step() > 0).count() == 8, "the series was forgotten");
      check(helper, entries.size() == 8 + 42 && entries.getLast().time() == 1099L, "kept " + entries.size() + ", newest " + entries.getLast().time());
      helper.succeed();
   }

   @GameTest(template = "empty")
   public static void commandsShowEverythingButOnlyToOperators(GameTestHelper helper) {
      MinecraftServer server = helper.getLevel().getServer();
      TestPlayer who = TestPlayer.join(helper.getLevel(), "Befehle");
      run(server, 1, "fakeachievementtoast series next Befehle");
      check(helper, who.toasts().isEmpty(), "a player without rights can use the command");
      run(server, 2, "fakeachievementtoast page Befehle");
      check(helper, pages(who) == 0, "an empty page was sent");
      run(server, 2, "fakeachievementtoast trigger Befehle");
      check(helper, who.toasts().size() == 1, "trigger shows nothing");
      for (int i = 0; i < 8; i++) {
         run(server, 2, "fakeachievementtoast series next Befehle");
      }
      check(helper, who.toasts().size() == 8 && who.lastToast().title().getString().equals("Befehle 7/7"), "series next ends with " + who.toasts().size());
      check(helper, who.payloads(FakeAchievementToastNetworking.FinalePayload.class).size() == 1, "no finale after the seventh");
      run(server, 2, "fakeachievementtoast page Befehle");
      check(helper, pages(who) >= 1, "page sends no page");
      for (String kind : new String[]{"tool", "rain", "creeper"}) {
         run(server, 2, "fakeachievementtoast predict " + kind + " Befehle");
      }
      check(helper, who.toasts().size() == 11, "predict shows nothing");
      run(server, 2, "fakeachievementtoast series reset Befehle");
      check(helper, who.record().seriesCount == 0 && !FakeAchievementToastSeries.isFinaleRunning(who.player.getUUID()), "reset does not reset");
      run(server, 2, "fakeachievementtoast series finale Befehle");
      check(helper, who.payloads(FakeAchievementToastNetworking.FinalePayload.class).size() == 2, "finale does nothing");
      who.leave();
      helper.succeed();
   }

   private static void run(MinecraftServer server, int permission, String command) {
      server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withPermission(permission).withSuppressedOutput(), command);
   }

   @GameTest(template = "empty")
   public static void oldConfigFilesKeepTheirValues(GameTestHelper helper) {
      CommentedConfig old = TomlFormat.instance()
         .createParser()
         .parse("configSchemaVersion = 2\nenabled = false\nbroadcastToAll = false\nminIntervalTicks = 1234\nmaxIntervalTicks = 5678\n");
      FakeAchievementToastConfig.SPEC.correct(old);
      check(helper, old.getInt("minIntervalTicks") == 1234 && old.getInt("maxIntervalTicks") == 5678, "own intervals were overwritten");
      check(helper, !old.<Boolean>get("enabled") && !old.<Boolean>get("broadcastToAll") && old.getInt("configSchemaVersion") == 2, "own switches were overwritten");
      for (String key : new String[]{"advancementSeries", "finaleEffects", "blackPage", "predictions"}) {
         check(helper, old.contains(key) && old.<Boolean>get(key), key + " is missing or off in an old file");
         check(helper, old.getComment(key) == null || !old.getComment(key).isBlank(), key + " has no comment");
      }
      check(helper, FakeAchievementToastConfig.SPEC.isCorrect(old), "the file is still not complete");
      helper.succeed();
   }
}
