package com.horrortricks.fakeachievementtoast.client;

import static org.junit.jupiter.api.Assertions.*;

import com.horrortricks.fakeachievementtoast.FakeAchievementToastHistory;
import com.horrortricks.fakeachievementtoast.FakeToast;
import com.mojang.blaze3d.font.GlyphInfo;
import java.lang.reflect.Field;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.minecraft.SharedConstants;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementNode;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.advancements.AdvancementType;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.advancements.critereon.ImpossibleTrigger.TriggerInstance;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.advancements.AdvancementTab;
import net.minecraft.client.gui.screens.advancements.AdvancementWidget;
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen;
import net.minecraft.client.multiplayer.ClientAdvancements;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

/** The real advancement screen of the game, without a window: is the tab there, right, and gone the next time? */
class FakeAchievementToastBlackPageTest {
   private static Minecraft minecraft;

   @BeforeAll
   static void startWithoutAWindow() throws ReflectiveOperationException {
      LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of()); // the registries ask for it, no mod loader runs here
      SharedConstants.tryDetectVersion();
      Bootstrap.bootStrap();
      Field unsafe = Unsafe.class.getDeclaredField("theUnsafe");
      unsafe.setAccessible(true);
      minecraft = (Minecraft) ((Unsafe) unsafe.get(null)).allocateInstance(Minecraft.class);
      GlyphInfo.SpaceGlyphInfo six = () -> 6.0F;
      FontSet letters = new FontSet(null, ResourceLocation.withDefaultNamespace("test")) {
         @Override
         public GlyphInfo getGlyphInfo(int character, boolean filterFishyGlyphs) {
            return six;
         }
      };
      set(Minecraft.class, minecraft, "font", new Font(name -> letters, false));
   }

   private static void set(Class<?> owner, Object target, String name, Object value) throws ReflectiveOperationException {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      field.set(target, value);
   }

   private static ClientAdvancements realAdvancements(int tabs) {
      ClientAdvancements advancements = new ClientAdvancements(minecraft, null);
      List<AdvancementHolder> holders = new ArrayList<>();
      for (int i = 0; i < tabs; i++) {
         DisplayInfo display = new DisplayInfo(
            new ItemStack(Items.STONE), Component.literal("Real " + i), Component.literal("real"),
            Optional.empty(), AdvancementType.TASK, true, true, false
         );
         holders.add(
            Advancement.Builder.advancement()
               .display(display)
               .addCriterion("real", CriteriaTriggers.IMPOSSIBLE.createCriterion(new TriggerInstance()))
               .build(ResourceLocation.withDefaultNamespace("real_" + i))
         );
      }
      advancements.getTree().addAll(holders);
      return advancements;
   }

   private static AdvancementsScreen open(ClientAdvancements advancements) throws ReflectiveOperationException {
      AdvancementsScreen screen = new AdvancementsScreen(advancements);
      set(Screen.class, screen, "minecraft", minecraft);
      advancements.setListener(screen);
      return screen;
   }

   private static List<FakeAchievementToastHistory.Entry> entries(int series, boolean finished, int others) {
      List<FakeAchievementToastHistory.Entry> entries = new ArrayList<>();
      for (int step = 1; step <= series; step++) {
         entries.add(new FakeAchievementToastHistory.Entry(toast("Step " + step), step, 1_000_000L * step));
      }
      for (int i = 0; i < others; i++) {
         entries.add(new FakeAchievementToastHistory.Entry(toast("Other " + i), FakeAchievementToastHistory.NO_STEP, 50_000_000L + i));
      }
      if (finished) {
         entries.add(new FakeAchievementToastHistory.Entry(toast("Thank you."), 8, 99_000_000L));
      }
      return entries;
   }

   private static FakeToast toast(String title) {
      return new FakeToast(Component.literal(title), Component.literal("Because."), "task", "minecraft:clock");
   }

   private static List<AdvancementWidget> widgets(AdvancementTab tab) throws ReflectiveOperationException {
      return new ArrayList<>(((Map<AdvancementHolder, AdvancementWidget>) get(AdvancementTab.class, tab, "widgets")).values());
   }

   private static Object get(Class<?> owner, Object target, String name) throws ReflectiveOperationException {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      return field.get(target);
   }

   private static String text(AdvancementWidget widget) throws ReflectiveOperationException {
      return ((DisplayInfo) get(AdvancementWidget.class, widget, "display")).getTitle().getString();
   }

   private static boolean isDone(AdvancementWidget widget) throws ReflectiveOperationException {
      AdvancementProgress progress = (AdvancementProgress) get(AdvancementWidget.class, widget, "progress");
      return progress != null && progress.isDone();
   }

   @Test
   void tabShowsTheSeriesAndTheRest() throws ReflectiveOperationException {
      ClientAdvancements advancements = realAdvancements(3);
      AdvancementsScreen screen = open(advancements);
      assertTrue(FakeAchievementToastBlackTab.addTo(minecraft, screen, FakeAchievementToastBlackPage.tabsOf(screen), entries(4, false, 9)));

      List<AdvancementTab> tabs = new ArrayList<>(FakeAchievementToastBlackPage.tabsOf(screen).values());
      assertEquals(4, tabs.size());
      AdvancementTab black = tabs.getLast();
      assertInstanceOf(FakeAchievementToastBlackTab.class, black);
      assertEquals(3, black.getIndex());
      List<AdvancementWidget> widgets = widgets(black);
      assertEquals(1 + 7 + 9, widgets.size());
      assertEquals("Step 4", text(widgets.get(4)));
      String description = ((DisplayInfo) get(AdvancementWidget.class, widgets.get(4), "display")).getDescription().getString();
      assertTrue(description.startsWith("Because.\n4/7  ") && description.contains("1970"), description);
      assertTrue(isDone(widgets.get(4)));
      assertEquals("5/7", text(widgets.get(5)));
      assertFalse(isDone(widgets.get(5)), "a toast that has not been shown looks done");
      assertEquals(0, widgets.get(7).getY());
      assertEquals(7 * 28, widgets.get(7).getX());
      assertEquals(27, widgets.get(8).getY(), "the others start in the second row");
      assertEquals(2 * 27, widgets.get(15).getY(), "the eighth starts a new row");
      assertEquals(28, widgets.get(15).getX());
      for (AdvancementWidget widget : widgets) {
         assertTrue(widget.getX() + 28 <= AdvancementsScreen.WINDOW_INSIDE_WIDTH, "the page is wider than the window");
      }
   }

   @Test
   void realAdvancementsKnowNothingAndTheNextScreenIsPlain() throws ReflectiveOperationException {
      ClientAdvancements advancements = realAdvancements(3);
      AdvancementsScreen screen = open(advancements);
      FakeAchievementToastBlackTab.addTo(minecraft, screen, FakeAchievementToastBlackPage.tabsOf(screen), entries(7, true, 0));
      AdvancementTab black = new ArrayList<>(FakeAchievementToastBlackPage.tabsOf(screen).values()).getLast();
      assertEquals("Thank you.", black.getTitle().getString());
      advancements.setSelectedTab(black.getRootNode().holder(), true);
      assertSame(black, get(AdvancementsScreen.class, screen, "selectedTab"), "the tab cannot be opened");
      for (AdvancementNode node : advancements.getTree().nodes()) {
         assertEquals("minecraft", node.holder().id().getNamespace());
      }
      assertEquals(3, advancements.getTree().nodes().size());

      AdvancementsScreen next = open(advancements);
      assertEquals(3, FakeAchievementToastBlackPage.tabsOf(next).size());
      assertNull(get(AdvancementsScreen.class, next, "selectedTab"), "the game then picks its first tab");
   }

   @Test
   void noPlaceNoPage() throws ReflectiveOperationException {
      AdvancementsScreen empty = open(realAdvancements(0));
      assertFalse(FakeAchievementToastBlackPage.addTo(empty, entries(2, false, 0)), "a page without any real tab");
      assertTrue(FakeAchievementToastBlackPage.tabsOf(empty).isEmpty());
      AdvancementsScreen full = open(realAdvancements(26));
      assertFalse(FakeAchievementToastBlackTab.addTo(minecraft, full, FakeAchievementToastBlackPage.tabsOf(full), entries(2, false, 0)));
      assertEquals(26, FakeAchievementToastBlackPage.tabsOf(full).size(), "a tab nobody can reach was left behind");
   }

   @Test
   void timeIsWrittenTheLocalWay() {
      long christmas = 1798145220000L; // 2026-12-24 20:47 UTC
      ZoneId berlin = ZoneId.of("Europe/Berlin");
      assertEquals("24.12.2026, 21:47", FakeAchievementToastBlackTab.formatTime(christmas, Locale.GERMANY, berlin));
      assertEquals("Dec 24, 2026, 9:47 PM", FakeAchievementToastBlackTab.formatTime(christmas, Locale.US, berlin));
   }
}
