package com.horrortricks.fakeachievementtoast;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerRespawnEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

@EventBusSubscriber(modid = FakeAchievementToastMod.MOD_ID)
public final class FakeAchievementToastServerEvents {
   private static final int COMMAND_PERMISSION_LEVEL = 2;
   private static final long RECENT_DEATH_WINDOW_TICKS = 3600L;
   private static Long nextBroadcastGameTime = null;
   private static final Map<UUID, Long> NEXT_PLAYER_GAME_TIME = new ConcurrentHashMap<>();
   private static final Map<UUID, Long> LAST_RESPAWN_GAME_TIME = new ConcurrentHashMap<>();

   private FakeAchievementToastServerEvents() {
   }

   @SubscribeEvent
   public static void onLevelTick(LevelTickEvent.Post event) {
      if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) {
         return;
      }
      if (!FakeAchievementToastConfig.isEnabled() || !FakeAchievementToastHauntedBridge.isAutoTriggerAllowed()) {
         return;
      }
      MinecraftServer server = level.getServer();
      List<ServerPlayer> players = server.getPlayerList().getPlayers();
      if (players.isEmpty()) {
         return;
      }
      long now = level.getGameTime();
      RandomSource random = level.getRandom();

      for (ServerPlayer player : players) {
         FakeAchievementToastSeries.tick(player, now);
         FakeAchievementToastPredictions.tick(player, now);
      }

      if (FakeAchievementToastConfig.isBroadcastToAll()) {
         if (nextBroadcastGameTime == null) {
            scheduleNextBroadcast(now, random);
         } else if (now >= nextBroadcastGameTime && !FakeAchievementToastSeries.isAnyFinaleRunning()) {
            ServerPlayer ref = players.get(random.nextInt(players.size()));
            FakeAchievementToastEntries.ResolvedEntry entry = pickContextualEntry(ref, now, random);
            showToAll(server, entry.toast());
            scheduleNextBroadcast(now, random);
         }
      } else {
         for (ServerPlayer player : players) {
            UUID id = player.getUUID();
            Long next = NEXT_PLAYER_GAME_TIME.get(id);
            if (next == null) {
               scheduleNextPlayer(id, now, player.getRandom());
            } else if (now >= next && !FakeAchievementToastSeries.isFinaleRunning(id)) {
               FakeAchievementToastEntries.ResolvedEntry entry = pickContextualEntry(player, now, player.getRandom());
               FakeAchievementToastPages.show(player, entry.toast());
               scheduleNextPlayer(id, now, player.getRandom());
            }
         }
      }
   }

   @SubscribeEvent
   public static void onPlayerRespawn(PlayerRespawnEvent event) {
      if (!event.isEndConquered() && event.getEntity() instanceof ServerPlayer player && player.getServer() != null && player.getServer().overworld() != null) {
         LAST_RESPAWN_GAME_TIME.put(player.getUUID(), player.getServer().overworld().getGameTime());
      }
   }

   @SubscribeEvent
   public static void onPlayerLoggedIn(PlayerLoggedInEvent event) {
      if (event.getEntity() instanceof ServerPlayer player) {
         FakeAchievementToastPages.onLogin(player);
      }
   }

   @SubscribeEvent
   public static void onPlayerLoggedOut(PlayerLoggedOutEvent event) {
      UUID id = event.getEntity().getUUID();
      NEXT_PLAYER_GAME_TIME.remove(id);
      LAST_RESPAWN_GAME_TIME.remove(id);
      FakeAchievementToastSeries.forget(id);
      FakeAchievementToastPredictions.forget(id);
      FakeAchievementToastPages.forget(id);
   }

   /** Last, so a break that a protection mod has cancelled never gets here. */
   @SubscribeEvent(priority = EventPriority.LOWEST)
   public static void onBlockBreak(BlockEvent.BreakEvent event) {
      if (event.getPlayer() instanceof ServerPlayer player) {
         FakeAchievementToastPredictions.onBlockBroken(player, event.getPos(), event.getState(), player.getServer().overworld().getGameTime());
      }
   }

   @SubscribeEvent
   public static void onServerStopped(ServerStoppedEvent event) {
      nextBroadcastGameTime = null;
      NEXT_PLAYER_GAME_TIME.clear();
      LAST_RESPAWN_GAME_TIME.clear();
      FakeAchievementToastSeries.clear();
      FakeAchievementToastPredictions.clear();
      FakeAchievementToastPages.clear();
   }

   @SubscribeEvent
   public static void onRegisterCommands(RegisterCommandsEvent event) {
      register(event.getDispatcher());
   }

   private static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      dispatcher.register(
         Commands.literal("fakeachievementtoast")
            .requires(source -> source.hasPermission(COMMAND_PERMISSION_LEVEL))
            .then(
               Commands.literal("trigger")
                  .executes(ctx -> triggerDefault(ctx.getSource()))
                  .then(
                     Commands.argument("targets", EntityArgument.players())
                        .executes(ctx -> triggerTargets(ctx.getSource(), EntityArgument.getPlayers(ctx, "targets")))
                  )
            )
            .then(
               Commands.literal("series")
                  .then(forTargets("next", FakeAchievementToastServerEvents::seriesNext))
                  .then(forTargets("finale", FakeAchievementToastServerEvents::seriesFinale))
                  .then(forTargets("reset", FakeAchievementToastServerEvents::seriesReset))
            )
            .then(forTargets("page", FakeAchievementToastServerEvents::page))
            .then(
               Commands.literal("predict")
                  .then(forTargets("tool", player -> predict(player, FakeAchievementToastPredictions.Kind.TOOL)))
                  .then(forTargets("rain", player -> predict(player, FakeAchievementToastPredictions.Kind.RAIN)))
                  .then(forTargets("creeper", player -> predict(player, FakeAchievementToastPredictions.Kind.CREEPER)))
                  .then(forTargets("ready", FakeAchievementToastServerEvents::predictReady))
            )
      );
   }

   /** A subcommand that does the same for each target, or for the player who runs it, and reports one line per player. */
   private static LiteralArgumentBuilder<CommandSourceStack> forTargets(String name, Function<ServerPlayer, Result> action) {
      return Commands.literal(name)
         .executes(ctx -> run(ctx.getSource(), List.of(ctx.getSource().getPlayerOrException()), action))
         .then(
            Commands.argument("targets", EntityArgument.players())
               .executes(ctx -> run(ctx.getSource(), EntityArgument.getPlayers(ctx, "targets"), action))
         );
   }

   private static int run(CommandSourceStack source, Collection<ServerPlayer> targets, Function<ServerPlayer, Result> action) {
      int worked = 0;
      for (ServerPlayer target : targets) {
         Result result = FakeAchievementToastNetworking.canShowToasts(target)
            ? action.apply(target)
            : new Result(false, "does not have fakeachievementtoast installed.");
         Component line = Component.literal(target.getGameProfile().getName() + ": " + result.message());
         if (result.worked()) {
            source.sendSuccess(() -> line, true);
            worked++;
         } else {
            source.sendFailure(line);
         }
      }
      return worked;
   }

   private static Result seriesNext(ServerPlayer player) {
      int step = FakeAchievementToastSeries.showNext(player, player.getServer().overworld().getGameTime());
      return step == 0
         ? new Result(false, "the series is complete. Use '/fakeachievementtoast series reset' to start over.")
         : new Result(true, "toast " + step + "/" + FakeAchievementToastSeries.STEPS + " of the series.");
   }

   private static Result seriesFinale(ServerPlayer player) {
      return FakeAchievementToastSeries.startFinale(player, player.getServer().overworld().getGameTime())
         ? new Result(true, "the finale of the series has started.")
         : new Result(false, "the finale is already running.");
   }

   private static Result seriesReset(ServerPlayer player) {
      FakeAchievementToastSeries.reset(player);
      return new Result(true, "the series starts over.");
   }

   private static Result page(ServerPlayer player) {
      return FakeAchievementToastPages.putPage(player)
         ? new Result(true, "the black page is there the next time the advancements are opened.")
         : new Result(false, "there is nothing on the black page yet, or it is switched off.");
   }

   private static Result predict(ServerPlayer player, FakeAchievementToastPredictions.Kind kind) {
      return new Result(FakeAchievementToastPredictions.showNow(player, kind), "prediction '" + kind.id() + "' shown, without the event.");
   }

   private static Result predictReady(ServerPlayer player) {
      FakeAchievementToastPredictions.makeReady(player);
      return new Result(true, "the next real event will be predicted.");
   }

   private record Result(boolean worked, String message) {
   }

   private static int showToAll(MinecraftServer server, FakeToast toast) {
      int sent = 0;
      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         if (FakeAchievementToastPages.show(player, toast)) {
            sent++;
         }
      }
      return sent;
   }

   private static int triggerDefault(CommandSourceStack source) {
      MinecraftServer server = source.getServer();
      ServerLevel overworld = server.overworld();
      long now = overworld.getGameTime();
      RandomSource random = overworld.getRandom();
      List<ServerPlayer> allPlayers = server.getPlayerList().getPlayers();

      ServerPlayer executor;
      try {
         executor = source.getPlayerOrException();
      } catch (CommandSyntaxException e) {
         executor = null;
      }

      ServerPlayer contextPlayer = executor != null ? executor : (allPlayers.isEmpty() ? null : allPlayers.get(random.nextInt(allPlayers.size())));
      FakeAchievementToastEntries.ResolvedEntry entry = pickContextualEntry(contextPlayer, now, random);

      if (FakeAchievementToastConfig.isBroadcastToAll()) {
         int sent = showToAll(server, entry.toast());
         scheduleNextBroadcast(now, random);
         source.sendSuccess(
            () -> Component.literal("Sent fake achievement toast '" + entry.title() + "' (" + entry.frameType() + ") to " + sent + " player(s)."),
            true
         );
         return sent;
      }

      if (executor != null) {
         boolean ok = FakeAchievementToastPages.show(executor, entry.toast());
         scheduleNextPlayer(executor.getUUID(), now, random);
         if (!ok) {
            source.sendFailure(Component.literal("Target player does not have fakeachievementtoast installed."));
            return 0;
         }
         String executorName = executor.getGameProfile().getName();
         source.sendSuccess(
            () -> Component.literal("Sent fake achievement toast '" + entry.title() + "' (" + entry.frameType() + ") to " + executorName + "."),
            true
         );
         return 1;
      }

      int sent = showToAll(server, entry.toast());
      source.sendSuccess(
         () -> Component.literal("Sent fake achievement toast '" + entry.title() + "' (" + entry.frameType() + ") to " + sent + " player(s)."),
         true
      );
      return sent;
   }

   private static int triggerTargets(CommandSourceStack source, Collection<ServerPlayer> targets) {
      if (targets.isEmpty()) {
         source.sendFailure(Component.literal("No matching target players found."));
         return 0;
      }
      ServerLevel overworld = source.getServer().overworld();
      long now = overworld.getGameTime();
      RandomSource random = overworld.getRandom();
      ServerPlayer first = targets.iterator().next();
      FakeAchievementToastEntries.ResolvedEntry entry = pickContextualEntry(first, now, random);
      int sent = 0;
      for (ServerPlayer target : targets) {
         if (FakeAchievementToastPages.show(target, entry.toast())) {
            sent++;
         }
      }
      if (sent == 0) {
         source.sendFailure(Component.literal("None of the target players have fakeachievementtoast installed."));
         return 0;
      }
      int finalSent = sent;
      source.sendSuccess(
         () -> Component.literal("Sent fake achievement toast '" + entry.title() + "' (" + entry.frameType() + ") to " + finalSent + " player(s)."),
         true
      );
      return sent;
   }

   private static FakeAchievementToastEntries.ResolvedEntry pickContextualEntry(ServerPlayer player, long now, RandomSource random) {
      if (player == null) {
         return FakeAchievementToastEntries.selectForContext(random, false, false, false, null);
      }
      ServerLevel level = player.serverLevel();
      boolean night = level.isNight();
      boolean underground = !level.canSeeSky(player.blockPosition()) && level.getMaxLocalRawBrightness(player.blockPosition()) <= 8;
      Long lastRespawn = LAST_RESPAWN_GAME_TIME.get(player.getUUID());
      boolean recentDeath = lastRespawn != null && now - lastRespawn <= RECENT_DEATH_WINDOW_TICKS;
      String fakeName = FakeAchievementToastHauntedBridge.getActiveFakeName(player.getUUID());
      return FakeAchievementToastEntries.selectForContext(random, night, underground, recentDeath, fakeName);
   }

   private static void scheduleNextBroadcast(long now, RandomSource random) {
      int delay = rollDelay(random);
      nextBroadcastGameTime = delay == Integer.MAX_VALUE ? null : now + delay;
   }

   private static void scheduleNextPlayer(UUID id, long now, RandomSource random) {
      int delay = rollDelay(random);
      if (delay != Integer.MAX_VALUE) {
         NEXT_PLAYER_GAME_TIME.put(id, now + delay);
      }
   }

   private static int rollDelay(RandomSource random) {
      return FakeAchievementToastConfig.rollDelay(random, FakeAchievementToastConfig.getMinIntervalTicks(), FakeAchievementToastConfig.getMaxIntervalTicks());
   }
}
