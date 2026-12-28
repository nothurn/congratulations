package com.horrortricks.fakeachievementtoast;

import java.util.List;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class FakeAchievementToastNetworking {
   /** What the client does with the payloads. A dedicated server never sets one. */
   public interface ClientHandler {
      void showToast(FakeToast toast);

      void waitForPage(PagePayload page);

      void playFinale(FakeToast lastToast);
   }

   @Nullable
   private static volatile ClientHandler clientHandler;

   private FakeAchievementToastNetworking() {
   }

   public static void setClientHandler(ClientHandler handler) {
      clientHandler = handler;
   }

   public static void onRegisterPayloadHandlers(RegisterPayloadHandlersEvent event) {
      PayloadRegistrar registrar = event.registrar("2").optional();
      registrar.playToClient(ShowFakeToastPayload.TYPE, ShowFakeToastPayload.STREAM_CODEC, FakeAchievementToastNetworking::handleShowFakeToast);

      // Since 1.2.0. Kept apart from version "2", so clients and servers with 1.1.x still understand each other.
      PayloadRegistrar added = event.registrar("1").optional();
      added.playToClient(ToastPayload.TYPE, ToastPayload.STREAM_CODEC, (payload, context) -> onClient(context, handler -> handler.showToast(payload.toast())));
      added.playToClient(PagePayload.TYPE, PagePayload.STREAM_CODEC, (payload, context) -> onClient(context, handler -> handler.waitForPage(payload)));
      added.playToClient(FinalePayload.TYPE, FinalePayload.STREAM_CODEC, (payload, context) -> onClient(context, handler -> handler.playFinale(payload.lastToast())));
      added.playToServer(PageSeenPayload.TYPE, PageSeenPayload.STREAM_CODEC, FakeAchievementToastNetworking::handlePageSeen);
   }

   private static void onClient(IPayloadContext context, Consumer<ClientHandler> action) {
      context.enqueueWork(() -> {
         ClientHandler handler = clientHandler;
         if (handler != null) {
            action.accept(handler);
         }
      });
   }

   private static void handleShowFakeToast(ShowFakeToastPayload payload, IPayloadContext context) {
      FakeToast toast = new FakeToast(
         Component.literal(payload.title()), Component.literal(payload.description()), payload.frameType(), payload.iconId()
      );
      onClient(context, handler -> handler.showToast(toast));
   }

   private static void handlePageSeen(PageSeenPayload payload, IPayloadContext context) {
      context.enqueueWork(() -> {
         if (context.player() instanceof ServerPlayer player) {
            FakeAchievementToastPages.onPageSeen(player);
         }
      });
   }

   /** Whether this player has the mod at all, in any version. */
   public static boolean canShowToasts(ServerPlayer player) {
      return hasChannel(player, ToastPayload.TYPE) || hasChannel(player, ShowFakeToastPayload.TYPE);
   }

   static boolean hasChannel(ServerPlayer player, CustomPacketPayload.Type<?> type) {
      return player != null && player.connection != null && player.connection.hasChannel(type);
   }

   /** Clients with 1.1.x get plain text, because they do not know the language keys. */
   public static boolean sendToPlayer(ServerPlayer player, FakeToast toast) {
      if (hasChannel(player, ToastPayload.TYPE)) {
         PacketDistributor.sendToPlayer(player, new ToastPayload(toast));
         return true;
      }
      if (hasChannel(player, ShowFakeToastPayload.TYPE)) {
         PacketDistributor.sendToPlayer(
            player, new ShowFakeToastPayload(toast.title().getString(), toast.description().getString(), toast.frameType(), toast.iconId())
         );
         return true;
      }
      return false;
   }

   public record ShowFakeToastPayload(String title, String description, String frameType, String iconId) implements CustomPacketPayload {
      public static final Type<ShowFakeToastPayload> TYPE = new Type<>(
         ResourceLocation.fromNamespaceAndPath(FakeAchievementToastMod.MOD_ID, "show_fake_toast")
      );
      public static final StreamCodec<RegistryFriendlyByteBuf, ShowFakeToastPayload> STREAM_CODEC = StreamCodec.composite(
         ByteBufCodecs.STRING_UTF8,
         ShowFakeToastPayload::title,
         ByteBufCodecs.STRING_UTF8,
         ShowFakeToastPayload::description,
         ByteBufCodecs.STRING_UTF8,
         ShowFakeToastPayload::frameType,
         ByteBufCodecs.STRING_UTF8,
         ShowFakeToastPayload::iconId,
         ShowFakeToastPayload::new
      );

      public ShowFakeToastPayload(String title, String description) {
         this(title, description, "task", "minecraft:skeleton_skull");
      }

      @Override
      public Type<ShowFakeToastPayload> type() {
         return TYPE;
      }
   }

   public record ToastPayload(FakeToast toast) implements CustomPacketPayload {
      public static final Type<ToastPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(FakeAchievementToastMod.MOD_ID, "toast"));
      public static final StreamCodec<RegistryFriendlyByteBuf, ToastPayload> STREAM_CODEC = FakeToast.STREAM_CODEC
         .map(ToastPayload::new, ToastPayload::toast);

      @Override
      public Type<ToastPayload> type() {
         return TYPE;
      }
   }

   /** Everything on the black page. It is shown the next time the advancements are opened. */
   public record PagePayload(List<FakeAchievementToastHistory.Entry> entries) implements CustomPacketPayload {
      public static final Type<PagePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(FakeAchievementToastMod.MOD_ID, "page"));
      public static final StreamCodec<RegistryFriendlyByteBuf, PagePayload> STREAM_CODEC = FakeAchievementToastHistory.Entry.STREAM_CODEC
         .apply(ByteBufCodecs.list())
         .map(PagePayload::new, PagePayload::entries);

      @Override
      public Type<PagePayload> type() {
         return TYPE;
      }
   }

   public record PageSeenPayload() implements CustomPacketPayload {
      public static final Type<PageSeenPayload> TYPE = new Type<>(
         ResourceLocation.fromNamespaceAndPath(FakeAchievementToastMod.MOD_ID, "page_seen")
      );
      public static final StreamCodec<RegistryFriendlyByteBuf, PageSeenPayload> STREAM_CODEC = StreamCodec.unit(new PageSeenPayload());

      @Override
      public Type<PageSeenPayload> type() {
         return TYPE;
      }
   }

   /** Silence and flickering torches, then the last toast. The client plays it on its own, so lag cannot pull it apart. */
   public record FinalePayload(FakeToast lastToast) implements CustomPacketPayload {
      public static final Type<FinalePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(FakeAchievementToastMod.MOD_ID, "finale"));
      public static final StreamCodec<RegistryFriendlyByteBuf, FinalePayload> STREAM_CODEC = FakeToast.STREAM_CODEC
         .map(FinalePayload::new, FinalePayload::lastToast);

      @Override
      public Type<FinalePayload> type() {
         return TYPE;
      }
   }
}
