package com.horrortricks.fakeachievementtoast;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** Saved with the world: how far each player is in the series and what they have been shown. */
final class FakeAchievementToastData extends SavedData {
   private static final String NAME = "fakeachievementtoast";
   private final Map<UUID, PlayerRecord> players = new HashMap<>();

   static FakeAchievementToastData get(MinecraftServer server) {
      return server.overworld()
         .getDataStorage()
         .computeIfAbsent(new Factory<>(FakeAchievementToastData::new, FakeAchievementToastData::load), NAME);
   }

   PlayerRecord player(UUID id) {
      return players.computeIfAbsent(id, key -> new PlayerRecord());
   }

   @Override
   public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
      ListTag list = new ListTag();
      players.forEach((id, record) -> {
         CompoundTag p = new CompoundTag();
         p.putUUID("id", id);
         p.putInt("seriesCount", record.seriesCount);
         p.putBoolean("thanked", record.thanked);
         p.putInt("nextSeries", record.nextSeries);
         p.putInt("nextPrediction", record.nextPrediction);
         p.putString("lastPrediction", record.lastPrediction);
         p.put("history", record.history.save(registries));
         list.add(p);
      });
      tag.put("players", list);
      return tag;
   }

   static FakeAchievementToastData load(CompoundTag tag, HolderLookup.Provider registries) {
      FakeAchievementToastData data = new FakeAchievementToastData();
      ListTag list = tag.getList("players", Tag.TAG_COMPOUND);
      for (int i = 0; i < list.size(); i++) {
         CompoundTag p = list.getCompound(i);
         if (!p.hasUUID("id")) {
            continue;
         }
         PlayerRecord record = new PlayerRecord();
         record.seriesCount = p.getInt("seriesCount");
         record.thanked = p.getBoolean("thanked");
         record.nextSeries = p.getInt("nextSeries");
         record.nextPrediction = p.getInt("nextPrediction");
         record.lastPrediction = p.getString("lastPrediction");
         record.history = FakeAchievementToastHistory.load(p.getCompound("history"), registries);
         data.players.put(p.getUUID("id"), record);
      }
      return data;
   }

   static final class PlayerRecord {
      static final int NOT_PLANNED = -1;
      int seriesCount = 0;
      boolean thanked = false;
      /** Both in ticks this player has played, so time away from the world does not count. */
      int nextSeries = NOT_PLANNED;
      int nextPrediction = NOT_PLANNED;
      String lastPrediction = "";
      FakeAchievementToastHistory history = new FakeAchievementToastHistory();
   }
}
