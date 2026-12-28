package com.horrortricks.fakeachievementtoast;

import com.horrortricks.fakeachievementtoast.FakeAchievementToastData.PlayerRecord;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Ocelot;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Tool;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.phys.Vec3;

/**
 * A fake advancement for something that has not happened yet, but is only seconds away.
 * Rare, and only when the game already knows it is coming. When in doubt, nothing is shown.
 */
final class FakeAchievementToastPredictions {
   enum Kind {
      TOOL,
      RAIN,
      CREEPER;

      String id() {
         return name().toLowerCase(Locale.ROOT);
      }
   }

   private static final int QUIET_TICKS = 600;

   /** The tool has to be in steady use: so many blocks in a row, never longer than this apart. */
   private static final int STEADY_BLOCKS = 4;
   private static final int STEADY_TICKS = 40;
   private static final int LONGEST_BLOCK_TICKS = 100;
   private static final float TOOL_EARLIEST_TICKS = 80.0F;
   private static final float TOOL_LATEST_TICKS = 15.0F;

   private static final int RAIN_CHECK_TICKS = 20;
   private static final int RAIN_LATEST_TICKS = 40;
   private static final int RAIN_EARLIEST_TICKS = 80;

   private static final int CREEPER_CHECK_TICKS = 5;
   private static final double CREEPER_NEAREST = 4.5;
   private static final double CREEPER_FARTHEST = 11.0;
   /** A creeper stops and swells at three blocks. */
   private static final double CREEPER_ARRIVED = 3.0;
   private static final double CREEPER_ARRIVES_WITHIN_TICKS = 70.0;
   private static final double CREEPER_MIN_STEP = 0.25;
   private static final double CAT_RANGE = 10.0;
   /** Cosine of the angle to the view: behind means clearly out of sight, not at the edge of the screen. */
   private static final double BEHIND = -0.35;

   private static final Map<UUID, Mining> MINING = new HashMap<>();
   private static final Map<UUID, Approach> APPROACHES = new HashMap<>();

   private FakeAchievementToastPredictions() {
   }

   static void tick(ServerPlayer player, long now) {
      boolean rain = now % RAIN_CHECK_TICKS == 0L;
      boolean creeper = now % CREEPER_CHECK_TICKS == 0L;
      if (!rain && !creeper || !FakeAchievementToastConfig.isPredictionsEnabled()) {
         return;
      }
      if (rain && isReady(player, Kind.RAIN) && isRainAboutToFallOn(player)) {
         show(player, Kind.RAIN);
      }
      if (creeper) {
         if (!isReady(player, Kind.CREEPER)) {
            APPROACHES.remove(player.getUUID());
         } else if (isCreeperClosingIn(player)) {
            show(player, Kind.CREEPER);
         }
      }
   }

   /** Called for every block a player breaks, before the tool takes its damage. */
   static void onBlockBroken(ServerPlayer player, BlockPos pos, BlockState state, long now) {
      if (!FakeAchievementToastConfig.isPredictionsEnabled() || player.isFakePlayer()) {
         return;
      }
      ItemStack stack = player.getMainHandItem();
      Tool tool = stack.get(DataComponents.TOOL);
      if (tool == null
         || tool.damagePerBlock() <= 0
         || !stack.isDamageableItem()
         || player.hasInfiniteMaterials()
         || state.getDestroySpeed(player.serverLevel(), pos) == 0.0F) {
         return;
      }
      Mining mining = MINING.get(player.getUUID());
      if (mining == null || !mining.goesOnWith(stack, tool, now)) {
         MINING.put(player.getUUID(), new Mining(stack, now));
         return;
      }
      mining.count(stack, now);
      if (mining.isSteady(now) && isAboutToBreak(player, stack, tool, mining.pace(now)) && isReady(player, Kind.TOOL)) {
         show(player, Kind.TOOL);
      }
   }

   private static boolean isAboutToBreak(ServerPlayer player, ItemStack stack, Tool tool, float ticksPerBlock) {
      // Mending could save it at any moment.
      if (EnchantmentHelper.has(stack, EnchantmentEffectComponents.REPAIR_WITH_XP)) {
         return false;
      }
      int left = stack.getMaxDamage() - stack.getDamageValue() - tool.damagePerBlock();
      if (left <= 0) {
         return false; // it breaks with this very block
      }
      int unbreaking = stack.getEnchantmentLevel(player.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.UNBREAKING));
      int blocks = (left + tool.damagePerBlock() - 1) / tool.damagePerBlock() * (unbreaking + 1);
      float ticks = blocks * ticksPerBlock;
      return ticks >= TOOL_LATEST_TICKS && ticks <= TOOL_EARLIEST_TICKS;
   }

   /** The weather clock of the world already says when it starts. It still has to be rain, and it has to hit the player. */
   private static boolean isRainAboutToFallOn(ServerPlayer player) {
      ServerLevel level = player.serverLevel();
      if (level.dimension() != Level.OVERWORLD || !level.dimensionType().hasSkyLight() || !level.getGameRules().getBoolean(GameRules.RULE_WEATHER_CYCLE)) {
         return false;
      }
      ServerLevelData weather = level.getServer().getWorldData().overworldData();
      // While the weather is fixed to clear its rain clock stands still. It rains as soon as that time is up.
      int ticks = weather.getClearWeatherTime() > 0 ? weather.getClearWeatherTime() : weather.getRainTime();
      if (weather.isRaining() || ticks <= RAIN_LATEST_TICKS || ticks > RAIN_EARLIEST_TICKS) {
         return false;
      }
      BlockPos pos = player.blockPosition();
      return level.canSeeSky(pos)
         && level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, pos).getY() <= pos.getY()
         && level.getBiome(pos).value().getPrecipitationAt(pos) == Biome.Precipitation.RAIN;
   }

   private static boolean isCreeperClosingIn(ServerPlayer player) {
      Creeper nearest = null;
      double distance = CREEPER_FARTHEST;
      for (Creeper creeper : player.serverLevel().getEntitiesOfClass(Creeper.class, player.getBoundingBox().inflate(CREEPER_FARTHEST))) {
         double d = creeper.distanceTo(player);
         if (d < distance && creeper.getTarget() == player && creeper.isAlive()) {
            nearest = creeper;
            distance = d;
         }
      }
      if (nearest == null) {
         APPROACHES.remove(player.getUUID());
         return false;
      }
      Approach before = APPROACHES.get(player.getUUID());
      double step = before != null && before.creeper.equals(nearest.getUUID()) ? before.distance - distance : 0.0;
      int steps = step >= CREEPER_MIN_STEP ? before.steps + 1 : 0;
      APPROACHES.put(player.getUUID(), new Approach(nearest.getUUID(), distance, steps));
      return steps >= 2
         && distance >= CREEPER_NEAREST
         && (distance - CREEPER_ARRIVED) / step * CREEPER_CHECK_TICKS <= CREEPER_ARRIVES_WITHIN_TICKS
         && isBehind(player, nearest)
         && isOnItsWay(nearest, player);
   }

   private static boolean isBehind(ServerPlayer player, Creeper creeper) {
      Vec3 look = player.getViewVector(1.0F).multiply(1.0, 0.0, 1.0);
      Vec3 there = creeper.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
      return look.lengthSqr() > 1.0E-4 && there.lengthSqr() > 1.0E-4 && look.normalize().dot(there.normalize()) <= BEHIND;
   }

   private static boolean isOnItsWay(Creeper creeper, ServerPlayer player) {
      Path path = creeper.getNavigation().getPath();
      return !creeper.isNoAi()
         && !creeper.isIgnited()
         && path != null
         && !path.isDone()
         && path.canReach()
         && creeper.hasLineOfSight(player)
         && creeper.level()
            .getEntitiesOfClass(Animal.class, creeper.getBoundingBox().inflate(CAT_RANGE), animal -> animal instanceof Cat || animal instanceof Ocelot)
            .isEmpty();
   }

   private static boolean isReady(ServerPlayer player, Kind kind) {
      if (!player.isAlive()
         || player.isSpectator()
         || kind == Kind.CREEPER && player.isCreative()
         || !FakeAchievementToastNetworking.canShowToasts(player)
         || FakeAchievementToastSeries.isFinaleRunning(player.getUUID())
         || !FakeAchievementToastPages.isQuietSince(player, FakeAchievementToastConfig.quietTicks(QUIET_TICKS))) {
         return false;
      }
      FakeAchievementToastData data = FakeAchievementToastData.get(player.getServer());
      PlayerRecord record = data.player(player.getUUID());
      int played = FakeAchievementToastSeries.playedTicks(player);
      int longest = FakeAchievementToastConfig.longestPredictionDelay();
      if (record.nextPrediction == PlayerRecord.NOT_PLANNED || (long) record.nextPrediction - played > longest) {
         plan(record, played, player);
         data.setDirty();
         return false;
      }
      // The same thing twice in a row needs twice the patience, otherwise it would nearly always be the creeper.
      long wait = kind.id().equals(record.lastPrediction) ? longest : 0L;
      return played >= record.nextPrediction + wait;
   }

   private static void show(ServerPlayer player, Kind kind) {
      if (!showNow(player, kind)) {
         return;
      }
      FakeAchievementToastData data = FakeAchievementToastData.get(player.getServer());
      PlayerRecord record = data.player(player.getUUID());
      record.lastPrediction = kind.id();
      plan(record, FakeAchievementToastSeries.playedTicks(player), player);
      data.setDirty();
   }

   static boolean showNow(ServerPlayer player, Kind kind) {
      Item icon = switch (kind) {
         case TOOL -> player.getMainHandItem().has(DataComponents.TOOL) ? player.getMainHandItem().getItem() : Items.IRON_PICKAXE;
         case RAIN -> Items.WATER_BUCKET;
         case CREEPER -> Items.GUNPOWDER;
      };
      return FakeAchievementToastPages.show(player, FakeToast.of("prediction." + kind.id(), "task", BuiltInRegistries.ITEM.getKey(icon).toString()));
   }

   /** For the command: the next real event is announced without waiting for the interval. */
   static void makeReady(ServerPlayer player) {
      FakeAchievementToastData data = FakeAchievementToastData.get(player.getServer());
      PlayerRecord record = data.player(player.getUUID());
      record.nextPrediction = FakeAchievementToastSeries.playedTicks(player);
      record.lastPrediction = "";
      data.setDirty();
      FakeAchievementToastPages.forget(player.getUUID());
   }

   private static void plan(PlayerRecord record, int played, ServerPlayer player) {
      record.nextPrediction = (int) Math.min((long) played + FakeAchievementToastConfig.rollPredictionDelay(player.getRandom()), Integer.MAX_VALUE);
   }

   static void forget(UUID id) {
      MINING.remove(id);
      APPROACHES.remove(id);
   }

   static void clear() {
      MINING.clear();
      APPROACHES.clear();
   }

   private record Approach(UUID creeper, double distance, int steps) {
   }

   /** How fast one tool is used up right now. */
   private static final class Mining {
      private final Item item;
      private final long firstBlock;
      private int damage;
      private int blocks = 1;
      private long lastBlock;
      private float recentPace;

      private Mining(ItemStack stack, long now) {
         item = stack.getItem();
         damage = stack.getDamageValue();
         firstBlock = now;
         lastBlock = now;
      }

      /** Same tool, no longer pause. The damage has to fit too, there may be two of the same kind in the bar. */
      private boolean goesOnWith(ItemStack stack, Tool tool, long now) {
         int added = stack.getDamageValue() - damage;
         return stack.is(item) && now - lastBlock <= LONGEST_BLOCK_TICKS && added >= 0 && added <= tool.damagePerBlock();
      }

      private void count(ItemStack stack, long now) {
         float ticks = Math.max(1L, now - lastBlock);
         recentPace = blocks == 1 ? ticks : (recentPace + ticks) / 2.0F;
         damage = stack.getDamageValue();
         lastBlock = now;
         blocks++;
      }

      /** A mod that breaks a whole vein at once is not steady use. */
      private boolean isSteady(long now) {
         return blocks >= STEADY_BLOCKS && now - firstBlock >= STEADY_TICKS;
      }

      /** Ticks per block, the slower of the last few blocks and the whole streak. */
      private float pace(long now) {
         return Math.max(recentPace, (float) (now - firstBlock) / (blocks - 1));
      }
   }
}
