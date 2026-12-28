package com.horrortricks.fakeachievementtoast;

import static org.junit.jupiter.api.Assertions.*;

import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.junit.jupiter.api.Test;

class FakeAchievementToastPayloadTest {
   @Test
   void showFakeToastPayloadCodecRoundTrips() {
      FakeAchievementToastNetworking.ShowFakeToastPayload original = new FakeAchievementToastNetworking.ShowFakeToastPayload(
         "You Were Never Alone",
         "Don't turn around."
      );
      RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY, ConnectionType.NEOFORGE);
      try {
         FakeAchievementToastNetworking.ShowFakeToastPayload.STREAM_CODEC.encode(buf, original);
         FakeAchievementToastNetworking.ShowFakeToastPayload decoded = FakeAchievementToastNetworking.ShowFakeToastPayload.STREAM_CODEC.decode(buf);
         assertEquals(original, decoded);
      } finally {
         buf.release();
      }
   }

   @Test
   void emptyStringsRoundTripCleanly() {
      FakeAchievementToastNetworking.ShowFakeToastPayload original = new FakeAchievementToastNetworking.ShowFakeToastPayload("", "");
      RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY, ConnectionType.NEOFORGE);
      try {
         FakeAchievementToastNetworking.ShowFakeToastPayload.STREAM_CODEC.encode(buf, original);
         FakeAchievementToastNetworking.ShowFakeToastPayload decoded = FakeAchievementToastNetworking.ShowFakeToastPayload.STREAM_CODEC.decode(buf);
         assertEquals(original, decoded);
      } finally {
         buf.release();
      }
   }

   @Test
   void framedIconPayloadRoundTripsAndContextResolvesFakeName() {
      FakeAchievementToastNetworking.ShowFakeToastPayload original = new FakeAchievementToastNetworking.ShowFakeToastPayload(
         "Ghost_01 Found You",
         "They were closer than the chat made it seem.",
         "challenge",
         "minecraft:ender_eye"
      );
      RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY, ConnectionType.NEOFORGE);
      try {
         FakeAchievementToastNetworking.ShowFakeToastPayload.STREAM_CODEC.encode(buf, original);
         FakeAchievementToastNetworking.ShowFakeToastPayload decoded = FakeAchievementToastNetworking.ShowFakeToastPayload.STREAM_CODEC.decode(buf);
         assertEquals(original, decoded);
      } finally {
         buf.release();
      }

      net.minecraft.util.RandomSource rng = net.minecraft.util.RandomSource.create(99L);
      boolean sawFake = false;
      for (int i = 0; i < 40; i++) {
         FakeAchievementToastEntries.ResolvedEntry e = FakeAchievementToastEntries.selectForContext(rng, true, false, false, "Null_404");
         assertFalse(e.title().contains("{fake}"));
         assertFalse(e.description().contains("{fake}"));
         if (e.title().contains("Null_404") || e.description().contains("Null_404")) {
            sawFake = true;
         }
      }
      assertTrue(sawFake, "Expected at least one presence-aware toast to resolve {fake} placeholder");
   }
}
