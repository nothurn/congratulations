package com.horrortricks.fakeachievementtoast;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig.Type;
import net.neoforged.fml.event.config.ModConfigEvent;
import org.slf4j.Logger;

@Mod("fakeachievementtoast")
public class FakeAchievementToastMod {
   public static final String MOD_ID = "fakeachievementtoast";
   private static final Logger LOGGER = LogUtils.getLogger();

   public FakeAchievementToastMod(IEventBus modEventBus, ModContainer modContainer) {
      modEventBus.addListener(FakeAchievementToastNetworking::onRegisterPayloadHandlers);
      modEventBus.addListener(FakeAchievementToastMod::onConfigLoad);
      modContainer.registerConfig(Type.COMMON, FakeAchievementToastConfig.SPEC);
      LOGGER.info("Fake Achievement Toast initialized.");
   }

   private static void onConfigLoad(ModConfigEvent.Loading event) {
      if (event.getConfig().getSpec() == FakeAchievementToastConfig.SPEC) {
         FakeAchievementToastConfig.migrateLegacyDefaultsIfNeeded();
      }
   }
}
