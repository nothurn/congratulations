package com.horrortricks.fakeachievementtoast;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.RandomSource;

/** Every fake advancement one player has seen, and whether the black page is waiting for them. */
public final class FakeAchievementToastHistory {
   /** Step of a toast that does not belong to the series. */
   public static final int NO_STEP = 0;
   /** The oldest toasts outside the series are forgotten beyond this. */
   static final int MAX_LOOSE_ENTRIES = 42;
   /** So many new toasts have to come in before the page may turn up (again). */
   static final int TOASTS_BEFORE_PAGE = 3;

   private final List<Entry> entries = new ArrayList<>();
   private int sincePage = 0;
   private boolean pageWaiting = false;

   public List<Entry> entries() {
      return List.copyOf(entries);
   }

   public boolean isPageWaiting() {
      return pageWaiting;
   }

   public void add(FakeToast toast, int step, long time) {
      entries.add(new Entry(toast, step, time));
      sincePage++;
      if (step == NO_STEP && entries.stream().filter(e -> e.step() == NO_STEP).count() > MAX_LOOSE_ENTRIES) {
         for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).step() == NO_STEP) {
               entries.remove(i);
               break;
            }
         }
      }
   }

   /** Decides after a toast whether the page is there the next time the advancements are opened. */
   public boolean rollPage(RandomSource random, int chancePercent) {
      if (!pageWaiting && sincePage >= TOASTS_BEFORE_PAGE && random.nextInt(100) < chancePercent) {
         pageWaiting = true;
      }
      return pageWaiting;
   }

   public boolean putPage() {
      pageWaiting = !entries.isEmpty();
      return pageWaiting;
   }

   public void pageSeen() {
      pageWaiting = false;
      sincePage = 0;
   }

   void forgetSeries() {
      entries.removeIf(e -> e.step() != NO_STEP);
      pageWaiting &= !entries.isEmpty();
   }

   CompoundTag save(HolderLookup.Provider registries) {
      CompoundTag tag = new CompoundTag();
      ListTag list = new ListTag();
      for (Entry entry : entries) {
         CompoundTag e = new CompoundTag();
         e.putString("title", Component.Serializer.toJson(entry.toast().title(), registries));
         e.putString("description", Component.Serializer.toJson(entry.toast().description(), registries));
         e.putString("frame", entry.toast().frameType());
         e.putString("icon", entry.toast().iconId());
         e.putInt("step", entry.step());
         e.putLong("time", entry.time());
         list.add(e);
      }
      tag.put("entries", list);
      tag.putInt("sincePage", sincePage);
      tag.putBoolean("pageWaiting", pageWaiting);
      return tag;
   }

   static FakeAchievementToastHistory load(CompoundTag tag, HolderLookup.Provider registries) {
      FakeAchievementToastHistory history = new FakeAchievementToastHistory();
      ListTag list = tag.getList("entries", Tag.TAG_COMPOUND);
      for (int i = 0; i < list.size(); i++) {
         CompoundTag e = list.getCompound(i);
         try {
            Component title = Component.Serializer.fromJson(e.getString("title"), registries);
            Component description = Component.Serializer.fromJson(e.getString("description"), registries);
            if (title != null && description != null) {
               FakeToast toast = new FakeToast(title, description, e.getString("frame"), e.getString("icon"));
               history.entries.add(new Entry(toast, e.getInt("step"), e.getLong("time")));
            }
         } catch (RuntimeException ignored) {
            // one unreadable line is no reason to lose the rest
         }
      }
      history.sincePage = tag.getInt("sincePage");
      history.pageWaiting = tag.getBoolean("pageWaiting") && !history.entries.isEmpty();
      return history;
   }

   /** @param step 1 to 7 for the series, 8 for the last one, otherwise {@link #NO_STEP}
    *  @param time real time in milliseconds */
   public record Entry(FakeToast toast, int step, long time) {
      public static final StreamCodec<RegistryFriendlyByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
         FakeToast.STREAM_CODEC, Entry::toast, ByteBufCodecs.VAR_INT, Entry::step, ByteBufCodecs.VAR_LONG, Entry::time, Entry::new
      );
   }
}
