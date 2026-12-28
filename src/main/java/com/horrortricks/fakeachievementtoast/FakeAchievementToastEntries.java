package com.horrortricks.fakeachievementtoast;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;

public final class FakeAchievementToastEntries {
   public enum Context {
      GENERAL,
      NIGHT,
      UNDERGROUND,
      POST_DEATH,
      PRESENCE
   }

   private static final Entry[] ENTRIES = new Entry[]{
      // Original 10 entries (enriched with fitting vanilla frames & icons)
      new Entry("new_feeling", "A New Feeling", "Something else moved when you did.", Context.GENERAL, "task", "minecraft:compass"),
      new Entry("recognized", "Recognized", "It already knew your name.", Context.GENERAL, "task", "minecraft:name_tag"),
      new Entry("uninvited_guest", "Uninvited Guest", "You weren't the only one who heard that.", Context.GENERAL, "goal", "minecraft:oak_door"),
      new Entry("borrowed_time", "Borrowed Time", "That wasn't the first time you died here.", Context.POST_DEATH, "goal", "minecraft:clock"),
      new Entry("familiar_face", "Familiar Face", "It's wearing something you lost.", Context.GENERAL, "task", "minecraft:skeleton_skull"),
      new Entry("still_watching", "Still Watching", "It hasn't blinked since you arrived.", Context.NIGHT, "task", "minecraft:ender_eye"),
      new Entry("quiet_company", "Quiet Company", "There were two sets of footprints.", Context.GENERAL, "task", "minecraft:leather_boots"),
      new Entry("almost_yours", "Almost Yours", "The name was spelled almost right.", Context.GENERAL, "task", "minecraft:writable_book"),
      new Entry("longer_than_you_think", "Longer Than You Think", "You've been here before. You just don't remember.", Context.GENERAL, "challenge", "minecraft:clock"),
      new Entry("not_alone_tonight", "Not Alone Tonight", "Someone counted your steps.", Context.NIGHT, "goal", "minecraft:lantern"),

      // 8A: 14 new contextual horror toasts (underground, night, post-death, presence)
      new Entry("too_deep", "Too Deep to Hear You", "No one on the surface knows where this tunnel ends.", Context.UNDERGROUND, "goal", "minecraft:soul_lantern"),
      new Entry("echoes", "Echoes in the Dark", "Your pickaxe stopped. The tapping didn't.", Context.UNDERGROUND, "task", "minecraft:iron_pickaxe"),
      new Entry("no_sky", "No Sky Above", "The stone remembers every torch you placed.", Context.UNDERGROUND, "task", "minecraft:torch"),
      new Entry("below_the_map", "Below the Map", "You dug past the part meant to stay sealed.", Context.UNDERGROUND, "challenge", "minecraft:echo_shard"),
      new Entry("door_unlocked", "Left the Door Unlocked", "You were sure you closed it before dark.", Context.NIGHT, "task", "minecraft:iron_door"),
      new Entry("window_check", "Window Check", "Something stood outside until you turned away.", Context.NIGHT, "goal", "minecraft:glass_pane"),
      new Entry("after_midnight", "After Midnight", "The torches aren't keeping everything out.", Context.NIGHT, "task", "minecraft:candle"),
      new Entry("shadows", "Shadows Don't Blink", "Count the silhouettes outside the light.", Context.NIGHT, "challenge", "minecraft:ender_eye"),
      new Entry("dont_look_back", "Don't Look Back", "Something stayed beside where you fell.", Context.POST_DEATH, "task", "minecraft:wither_skeleton_skull"),
      new Entry("second_chance", "Second Chance?", "It already knows where your bed is.", Context.POST_DEATH, "goal", "minecraft:red_bed"),
      new Entry("still_warm", "Still Warm", "You got back faster than expected.", Context.POST_DEATH, "task", "minecraft:bone"),
      new Entry("found_you", "{fake} Found You", "They were closer than the chat made it seem.", Context.PRESENCE, "challenge", "minecraft:ender_eye"),
      new Entry("online_together", "Online Together", "{fake} was here before you logged in.", Context.PRESENCE, "goal", "minecraft:compass"),
      new Entry("shared_world", "Shared World", "{fake} was already standing behind you.", Context.PRESENCE, "task", "minecraft:soul_lantern")
   };

   private FakeAchievementToastEntries() {
   }

   public static Entry[] entries() {
      return ENTRIES;
   }

   public static ResolvedEntry selectForContext(
      RandomSource random, boolean night, boolean underground, boolean recentDeath, @Nullable String activeFakeName
   ) {
      boolean hasFake = activeFakeName != null && !activeFakeName.isBlank();
      List<Entry> contextual = new ArrayList<>();
      List<Entry> general = new ArrayList<>();

      for (Entry e : ENTRIES) {
         if (e.context() == Context.GENERAL) {
            general.add(e);
         } else if (e.context() == Context.PRESENCE && hasFake) {
            contextual.add(e);
            contextual.add(e); // slightly higher weight when Haunted Core presence is active
         } else if (e.context() == Context.POST_DEATH && recentDeath) {
            contextual.add(e);
            contextual.add(e);
         } else if (e.context() == Context.UNDERGROUND && underground) {
            contextual.add(e);
         } else if (e.context() == Context.NIGHT && night) {
            contextual.add(e);
         }
      }

      Entry picked;
      if (!contextual.isEmpty() && random.nextDouble() < 0.72) {
         picked = contextual.get(random.nextInt(contextual.size()));
      } else {
         picked = general.get(random.nextInt(general.size()));
      }

      String title = picked.title();
      String desc = picked.description();
      if (hasFake) {
         title = title.replace("{fake}", activeFakeName);
         desc = desc.replace("{fake}", activeFakeName);
      } else {
         title = title.replace("{fake}", "Someone");
         desc = desc.replace("{fake}", "Someone");
      }
      Component name = hasFake ? Component.literal(activeFakeName) : FakeToast.text("someone");
      FakeToast toast = FakeToast.of(picked.key(), picked.frameType(), picked.iconId(), name);
      return new ResolvedEntry(title, desc, picked.frameType(), picked.iconId(), toast);
   }

   public record Entry(String key, String title, String description, Context context, String frameType, String iconId) {
   }

   public record ResolvedEntry(String title, String description, String frameType, String iconId, FakeToast toast) {
   }
}
