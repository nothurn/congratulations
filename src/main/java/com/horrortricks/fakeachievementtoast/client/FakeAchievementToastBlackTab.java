package com.horrortricks.fakeachievementtoast.client;

import com.horrortricks.fakeachievementtoast.FakeAchievementToastHistory;
import com.horrortricks.fakeachievementtoast.FakeAchievementToastMod;
import com.horrortricks.fakeachievementtoast.FakeToast;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementNode;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.advancements.AdvancementType;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.advancements.critereon.ImpossibleTrigger.TriggerInstance;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.advancements.AdvancementTab;
import net.minecraft.client.gui.screens.advancements.AdvancementWidget;
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * A normal tab of the advancement menu, only black. On the left the player, next to them the seven of the series with
 * the ones still missing, below everything else in the order it came. Each one says when it was shown.
 */
final class FakeAchievementToastBlackTab extends AdvancementTab {
   static final int STEPS = 7;
   private static final int COLUMNS = 7;
   private static final ResourceLocation BLACK = ResourceLocation.withDefaultNamespace("textures/block/black_concrete.png");
   private static final float TAB_SHADE = 0.14F;
   private static final String CRITERION = "impossible";

   private boolean opened = false;

   private FakeAchievementToastBlackTab(Minecraft minecraft, AdvancementsScreen screen, AdvancementTab place, AdvancementNode root, DisplayInfo display) {
      super(minecraft, screen, place.getType(), place.getIndex(), place.getPage(), root, display);
   }

   /** The menu itself finds the place for the tab, so it also fits next to the tabs of other mods. */
   static boolean addTo(
      Minecraft minecraft, AdvancementsScreen screen, Map<AdvancementHolder, AdvancementTab> tabs, List<FakeAchievementToastHistory.Entry> entries
   ) {
      DisplayInfo display = describePlayer(minecraft, entries);
      AdvancementNode root = node("about_you", display, 0, 0, null);
      screen.onAddAdvancementRoot(root);
      AdvancementTab place = tabs.get(root.holder());
      if (place == null) {
         return false;
      }
      if (place.getPage() > 0 && place.getIndex() == 0) {
         tabs.remove(root.holder()); // it would be alone on a page the menu has no buttons for
         return false;
      }
      FakeAchievementToastBlackTab tab = new FakeAchievementToastBlackTab(minecraft, screen, place, root, display);
      tabs.put(root.holder(), tab);
      markDone(tab, root);
      tab.fill(minecraft, root, entries);
      return true;
   }

   private void fill(Minecraft minecraft, AdvancementNode root, List<FakeAchievementToastHistory.Entry> entries) {
      boolean seriesStarted = entries.stream().anyMatch(e -> isSeries(e.step()));
      if (seriesStarted) {
         AdvancementNode before = root;
         for (int step = 1; step <= STEPS; step++) {
            FakeAchievementToastHistory.Entry entry = findStep(entries, step);
            DisplayInfo display = entry != null
               ? describe(minecraft, entry)
               : display(ItemStack.EMPTY, Component.literal(step + "/" + STEPS), gray(FakeToast.text("page.not_yet")), AdvancementType.TASK);
            before = add("series_" + step, display, step, 0, before, entry != null);
         }
      }
      int firstRow = seriesStarted ? 1 : 0;
      int count = 0;
      AdvancementNode before = root;
      for (FakeAchievementToastHistory.Entry entry : entries) {
         if (entry.step() == FakeAchievementToastHistory.NO_STEP) {
            int column = count % COLUMNS;
            before = add("toast_" + count, describe(minecraft, entry), column + 1, firstRow + count / COLUMNS, column == 0 ? root : before, true);
            count++;
         }
      }
   }

   private AdvancementNode add(String name, DisplayInfo display, int column, int row, AdvancementNode parent, boolean done) {
      AdvancementNode node = node(name, display, column, row, parent);
      addAdvancement(node);
      if (done) {
         markDone(this, node);
      }
      return node;
   }

   @Override
   public void drawTab(GuiGraphics guiGraphics, int offsetX, int offsetY, boolean isSelected) {
      guiGraphics.setColor(TAB_SHADE, TAB_SHADE, TAB_SHADE, 1.0F);
      super.drawTab(guiGraphics, offsetX, offsetY, isSelected);
      guiGraphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
   }

   @Override
   public void drawContents(GuiGraphics guiGraphics, int x, int y) {
      if (!opened) {
         // The first draw centers a tab. A long page should start at the top, so that draw goes nowhere.
         opened = true;
         guiGraphics.enableScissor(0, 0, 0, 0);
         super.drawContents(guiGraphics, x, y);
         guiGraphics.disableScissor();
         scroll(0.0, Integer.MAX_VALUE);
      }
      super.drawContents(guiGraphics, x, y);
   }

   /** The player's own head. After the finale the page thanks them, before that it only says since when. */
   private static DisplayInfo describePlayer(Minecraft minecraft, List<FakeAchievementToastHistory.Entry> entries) {
      ItemStack head = FakeAchievementToastClientEvents.ownHead();
      for (FakeAchievementToastHistory.Entry entry : entries) {
         if (entry.step() > STEPS) {
            return display(head, entry.toast().title(), describeWithTime(minecraft, entry), AdvancementType.TASK);
         }
      }
      Component since = FakeToast.text("page.since", formatTime(entries.getFirst().time(), localeOf(minecraft), ZoneId.systemDefault()));
      return display(head, FakeToast.text("page.title"), gray(since), AdvancementType.TASK);
   }

   private static DisplayInfo describe(Minecraft minecraft, FakeAchievementToastHistory.Entry entry) {
      return display(
         FakeAchievementToastClientEvents.resolveIconStack(entry.toast().iconId()),
         entry.toast().title(),
         describeWithTime(minecraft, entry),
         FakeAchievementToastClientEvents.resolveAdvancementType(entry.toast().frameType())
      );
   }

   private static Component describeWithTime(Minecraft minecraft, FakeAchievementToastHistory.Entry entry) {
      String time = formatTime(entry.time(), localeOf(minecraft), ZoneId.systemDefault());
      if (isSeries(entry.step())) {
         time = entry.step() + "/" + STEPS + "  " + time;
      }
      return gray(entry.toast().description()).append(Component.literal("\n" + time).withStyle(ChatFormatting.DARK_GRAY));
   }

   private static MutableComponent gray(Component text) {
      return Component.empty().withStyle(ChatFormatting.GRAY).append(text);
   }

   /** Real time, the way the player's language writes it. */
   static String formatTime(long time, Locale locale, ZoneId zone) {
      return DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
         .withLocale(locale)
         .format(Instant.ofEpochMilli(time).atZone(zone))
         .replace('\u202F', ' ') // Java puts narrow spaces before AM and PM, the game font may not have them
         .replace('\u00A0', ' ');
   }

   private static Locale localeOf(Minecraft minecraft) {
      Locale locale = minecraft.getLanguageManager() == null ? null : minecraft.getLanguageManager().getJavaLocale();
      return locale == null ? Locale.US : locale;
   }

   private static DisplayInfo display(ItemStack icon, Component title, Component description, AdvancementType type) {
      return new DisplayInfo(icon, title, description, Optional.of(BLACK), type, false, false, false);
   }

   private static AdvancementNode node(String name, DisplayInfo display, int column, int row, @Nullable AdvancementNode parent) {
      display.setLocation(column, row);
      Advancement.Builder builder = Advancement.Builder.advancement()
         .display(display)
         .addCriterion(CRITERION, CriteriaTriggers.IMPOSSIBLE.createCriterion(new TriggerInstance()));
      if (parent != null) {
         builder.parent(parent.holder());
      }
      return new AdvancementNode(builder.build(ResourceLocation.fromNamespaceAndPath(FakeAchievementToastMod.MOD_ID, name)), parent);
   }

   private static void markDone(AdvancementTab tab, AdvancementNode node) {
      AdvancementWidget widget = tab.getWidget(node.holder());
      if (widget != null) {
         AdvancementProgress progress = new AdvancementProgress();
         progress.update(node.advancement().requirements());
         progress.grantProgress(CRITERION);
         widget.setProgress(progress);
      }
   }

   @Nullable
   private static FakeAchievementToastHistory.Entry findStep(List<FakeAchievementToastHistory.Entry> entries, int step) {
      for (FakeAchievementToastHistory.Entry entry : entries) {
         if (entry.step() == step) {
            return entry;
         }
      }
      return null;
   }

   private static boolean isSeries(int step) {
      return step >= 1 && step <= STEPS;
   }
}
