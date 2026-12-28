package com.horrortricks.fakeachievementtoast;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.stats.Stat;
import net.minecraft.stats.Stats;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.NetworkChannel;
import net.neoforged.neoforge.network.registration.NetworkPayloadSetup;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** A player without a game behind it. Everything the server would send ends up in a list. */
final class TestPlayer {
   final ServerPlayer player;
   private final EmbeddedChannel channel;
   private final List<Object> received = new ArrayList<>();

   private TestPlayer(ServerPlayer player, EmbeddedChannel channel) {
      this.player = player;
      this.channel = channel;
   }

   static TestPlayer join(ServerLevel level, String name) {
      return join(level, new GameProfile(UUID.randomUUID(), name), (CustomPacketPayload.Type<?>[]) null);
   }

   /** @param channels what the client of this player understands, null for the current version of the mod */
   static TestPlayer join(ServerLevel level, GameProfile profile, CustomPacketPayload.Type<?>... channels) {
      CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
      ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
      Connection connection = new Connection(PacketFlow.SERVERBOUND);
      EmbeddedChannel channel = new EmbeddedChannel(connection);
      if (channels == null) {
         NetworkRegistry.configureMockConnection(connection);
      } else {
         ChannelAttributes.setConnectionType(connection, ConnectionType.NEOFORGE);
         Map<ResourceLocation, NetworkChannel> known = Arrays.stream(channels)
            .collect(Collectors.toMap(CustomPacketPayload.Type::id, type -> new NetworkChannel(type.id(), "2")));
         ChannelAttributes.setPayloadSetup(connection, new NetworkPayloadSetup(Map.of(ConnectionProtocol.PLAY, known)));
      }
      level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
      player.setGameMode(GameType.SURVIVAL);
      player.tickCount = 1000;
      return new TestPlayer(player, channel);
   }

   TestPlayer at(Vec3 pos, float yaw) {
      player.moveTo(pos.x, pos.y, pos.z, yaw, 0.0F);
      player.setYHeadRot(yaw);
      return this;
   }

   void leave() {
      player.getServer().getPlayerList().remove(player);
   }

   void stat(Stat<?> stat, int value) {
      player.getStats().setValue(player, stat, value);
   }

   void played(int ticks) {
      stat(Stats.CUSTOM.get(Stats.PLAY_TIME), ticks);
   }

   FakeAchievementToastData.PlayerRecord record() {
      return FakeAchievementToastData.get(player.getServer()).player(player.getUUID());
   }

   List<Object> packets() {
      for (Object message = channel.readOutbound(); message != null; message = channel.readOutbound()) {
         received.add(message);
      }
      return received;
   }

   <T extends CustomPacketPayload> List<T> payloads(Class<T> type) {
      List<T> found = new ArrayList<>();
      for (Object message : packets()) {
         if (message instanceof ClientboundCustomPayloadPacket packet && type.isInstance(packet.payload())) {
            found.add(type.cast(packet.payload()));
         }
      }
      return found;
   }

   List<FakeToast> toasts() {
      return payloads(FakeAchievementToastNetworking.ToastPayload.class).stream().map(FakeAchievementToastNetworking.ToastPayload::toast).toList();
   }

   FakeToast lastToast() {
      List<FakeToast> toasts = toasts();
      return toasts.isEmpty() ? null : toasts.getLast();
   }

   int ownPayloads() {
      return (int) packets().stream()
         .filter(m -> m instanceof ClientboundCustomPayloadPacket p && p.payload().type().id().getNamespace().equals(FakeAchievementToastMod.MOD_ID))
         .count();
   }

   int count(Class<? extends Packet<?>> type) {
      return (int) packets().stream().filter(type::isInstance).count();
   }

   void forgetPackets() {
      packets();
      received.clear();
   }
}
