package com.horrortricks.fakeachievementtoast.client;

import com.horrortricks.fakeachievementtoast.FakeAchievementToastConfig;
import com.horrortricks.fakeachievementtoast.FakeAchievementToastFinale;
import com.horrortricks.fakeachievementtoast.FakeAchievementToastMod;
import com.horrortricks.fakeachievementtoast.FakeToast;
import com.mojang.blaze3d.platform.NativeImage;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.AbstractCandleBlock;
import net.minecraft.world.level.block.BaseTorchBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut;
import net.neoforged.neoforge.client.event.ClientTickEvent.Post;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/**
 * Plays the moment after 7/7 on this client: silence, torches that flicker and go out, the last toast.
 * Only the brightness of torchlight on the screen and the volume of the running game change.
 * No block changes, and the volume in the options stays as it is.
 */
@EventBusSubscriber(modid = FakeAchievementToastMod.MOD_ID, value = Dist.CLIENT)
public final class FakeAchievementToastFinaleEffects {
   /** Not zero: the sound engine skips sounds that start at zero, and loops would be missing afterwards. */
   private static final float SILENT = 0.0005F;
   private static final int TORCH_RANGE = 12;
   private static final int TORCH_RANGE_UP = 7;
   private static final int LOOK_AGAIN_TICKS = 20;
   private static final int MAX_SMOKE = 24;
   private static final double IN_VIEW = 0.45;
   /** Where the game's light table keeps full light, and what stands there on a normal day. */
   private static final int FULL_LIGHT = 15;
   private static final int FULL_LIGHT_COLOR = 0xFFFCFCFC;
   @Nullable
   private static final Field TORCHLIGHT = findLightField("blockLightRedFlicker");
   @Nullable
   private static final Field LIGHT_TABLE = findLightField("lightTexture");

   @Nullable
   private static FakeToast lastToast;
   private static int tick;
   private static boolean torchesInView;
   /** The full light of the world while the screen is drawn with its own, null otherwise. */
   @Nullable
   private static Integer worldLight;

   private FakeAchievementToastFinaleEffects() {
   }

   static void start(FakeToast toast) {
      stop();
      lastToast = toast;
      tick = 0;
      torchesInView = false;
   }

   @SubscribeEvent
   public static void onClientTick(Post event) {
      if (lastToast == null) {
         return;
      }
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.level == null || minecraft.player == null) {
         stop();
         return;
      }
      if (minecraft.isPaused()) {
         return;
      }
      tick++;
      if (FakeAchievementToastConfig.isFinaleEffectsEnabled()) {
         playSilence(minecraft);
         playTorches(minecraft, minecraft.level);
      }
      if (tick == FakeAchievementToastFinale.LAST_TOAST) {
         FakeAchievementToastClientEvents.displayToast(lastToast);
      }
      if (tick >= FakeAchievementToastFinale.END) {
         stop();
      }
   }

   @SubscribeEvent
   public static void onLoggingOut(LoggingOut event) {
      stop();
   }

   /** Letters and item icons on the screen use the light table too. They stay readable while the world goes dark. */
   @SubscribeEvent
   public static void onRenderGui(RenderGuiEvent.Pre event) {
      lightUpScreen();
   }

   /** With the HUD hidden (F1) an open menu is the first thing drawn after the world. */
   @SubscribeEvent
   public static void onRenderScreen(ScreenEvent.Render.Pre event) {
      lightUpScreen();
   }

   @SubscribeEvent
   public static void onRenderFrame(RenderFrameEvent.Pre event) {
      if (worldLight != null) {
         swapFullLight(worldLight);
         worldLight = null;
      }
   }

   private static void lightUpScreen() {
      if (lastToast != null && torchesInView && worldLight == null) {
         worldLight = swapFullLight(FULL_LIGHT_COLOR);
      }
   }

   /** Returns what was there before, null if nothing changed. */
   @Nullable
   private static Integer swapFullLight(int color) {
      if (LIGHT_TABLE == null) {
         return null;
      }
      try {
         DynamicTexture texture = (DynamicTexture) LIGHT_TABLE.get(Minecraft.getInstance().gameRenderer.lightTexture());
         NativeImage table = texture.getPixels();
         if (table == null || table.getPixelRGBA(FULL_LIGHT, FULL_LIGHT) == color) {
            return null;
         }
         int before = table.getPixelRGBA(FULL_LIGHT, FULL_LIGHT);
         table.setPixelRGBA(FULL_LIGHT, FULL_LIGHT, color);
         texture.upload();
         return before;
      } catch (IllegalAccessException ignored) {
         return null;
      }
   }

   private static void stop() {
      if (lastToast != null) {
         lastToast = null;
         Minecraft minecraft = Minecraft.getInstance();
         minecraft.getSoundManager().updateSourceVolume(SoundSource.MASTER, minecraft.options.getSoundSourceVolume(SoundSource.MASTER));
      }
   }

   private static void playSilence(Minecraft minecraft) {
      if (tick >= FakeAchievementToastFinale.SOUND_FADES) {
         float volume = Math.max(SILENT, FakeAchievementToastFinale.soundVolume(tick));
         minecraft.getSoundManager()
            .updateSourceVolume(SoundSource.MASTER, minecraft.options.getSoundSourceVolume(SoundSource.MASTER) * volume);
      }
   }

   private static void playTorches(Minecraft minecraft, ClientLevel level) {
      if (TORCHLIGHT == null || tick < FakeAchievementToastFinale.TORCHES_FLICKER || tick > FakeAchievementToastFinale.SOUND_RETURNS) {
         return;
      }
      boolean lookAgain = (tick - FakeAchievementToastFinale.TORCHES_FLICKER) % LOOK_AGAIN_TICKS == 0;
      if (!torchesInView && tick < FakeAchievementToastFinale.TORCHES_OUT && lookAgain) {
         torchesInView = !findTorchesInView(minecraft, level).isEmpty();
      }
      if (!torchesInView) {
         return;
      }
      float brightness = FakeAchievementToastFinale.torchBrightness(tick, minecraft.options.hideLightningFlash().get());
      try {
         // The game itself lets torchlight waver with this value, 0 is steady and -1.5 is no light at all.
         TORCHLIGHT.setFloat(minecraft.gameRenderer.lightTexture(), 1.5F * (brightness - 1.0F));
      } catch (IllegalAccessException ignored) {
         torchesInView = false;
      }
      if (tick == FakeAchievementToastFinale.TORCHES_OUT) {
         findTorchesInView(minecraft, level).forEach(pos -> addSmoke(level, pos));
      }
   }

   /** One look around the player, only in chunks the client has. Not every tick. */
   private static List<BlockPos> findTorchesInView(Minecraft minecraft, ClientLevel level) {
      List<BlockPos> torches = new ArrayList<>();
      Vec3 eyes = minecraft.player.getEyePosition();
      Vec3 look = minecraft.player.getViewVector(1.0F);
      BlockPos center = minecraft.player.blockPosition();
      for (BlockPos pos : BlockPos.betweenClosed(
         center.offset(-TORCH_RANGE, -TORCH_RANGE_UP, -TORCH_RANGE), center.offset(TORCH_RANGE, TORCH_RANGE_UP, TORCH_RANGE)
      )) {
         if (isTorch(level.getBlockState(pos)) && Vec3.atCenterOf(pos).subtract(eyes).normalize().dot(look) > IN_VIEW) {
            torches.add(pos.immutable());
            if (torches.size() >= MAX_SMOKE) {
               break;
            }
         }
      }
      return torches;
   }

   private static boolean isTorch(BlockState state) {
      Block block = state.getBlock();
      boolean flame = block instanceof BaseTorchBlock || block instanceof LanternBlock || block instanceof AbstractCandleBlock || block instanceof CampfireBlock;
      return flame && state.getLightEmission() > 0;
   }

   private static void addSmoke(ClientLevel level, BlockPos pos) {
      BlockState state = level.getBlockState(pos);
      double x = pos.getX() + 0.5;
      double y = pos.getY() + 0.7;
      double z = pos.getZ() + 0.5;
      if (state.getBlock() instanceof WallTorchBlock) {
         Direction wall = state.getValue(WallTorchBlock.FACING).getOpposite();
         x += 0.27 * wall.getStepX();
         y += 0.22;
         z += 0.27 * wall.getStepZ();
      }
      for (int i = 0; i < 3; i++) {
         level.addParticle(ParticleTypes.SMOKE, x, y, z, 0.0, 0.01 * i, 0.0);
      }
   }

   /** Without the field the torches simply stay on. */
   @Nullable
   private static Field findLightField(String name) {
      try {
         return ObfuscationReflectionHelper.findField(LightTexture.class, name);
      } catch (RuntimeException ignored) {
         return null;
      }
   }
}
