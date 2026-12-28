package com.horrortricks.fakeachievementtoast;

import net.minecraft.ChatFormatting;
import net.minecraft.locale.Language;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** One fake advancement. The texts are components, so every player reads them in their own language. */
public record FakeToast(Component title, Component description, String frameType, String iconId) {
   public static final StreamCodec<RegistryFriendlyByteBuf, FakeToast> STREAM_CODEC = StreamCodec.composite(
      ComponentSerialization.TRUSTED_STREAM_CODEC,
      FakeToast::title,
      ComponentSerialization.TRUSTED_STREAM_CODEC,
      FakeToast::description,
      ByteBufCodecs.STRING_UTF8,
      FakeToast::frameType,
      ByteBufCodecs.STRING_UTF8,
      FakeToast::iconId,
      FakeToast::new
   );

   /** A toast whose texts live in the language files. Both texts get the same arguments. */
   static FakeToast of(String name, String frameType, String iconId, Object... args) {
      return new FakeToast(text("toast." + name, args), text("toast." + name + ".description", args), frameType, iconId);
   }

   /** Never shows a raw key: the English or local text travels along as a fallback. */
   public static MutableComponent text(String name, Object... args) {
      String key = FakeAchievementToastMod.MOD_ID + "." + name;
      return Component.translatableWithFallback(key, Language.getInstance().getOrDefault(key), args);
   }

   FakeToast withCounter(int step, int steps) {
      Component counted = title.copy().append(Component.literal(" " + step + "/" + steps).withStyle(ChatFormatting.GRAY));
      return new FakeToast(counted, description, frameType, iconId);
   }
}
