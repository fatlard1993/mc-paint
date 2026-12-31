package justfatlard.mc_paint.gametest;

import justfatlard.mc_paint.Main;
import justfatlard.pandorical.gametest.CreativePlacing;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Items;

/**
 * This mod loads, its mixins bind, and a world comes up with it installed.
 *
 * <p>The showcase used to be the only test here, and so the only thing that ever brought a world up
 * with this mod in it. It builds its scene only for a pictures run now, so this is what an
 * ordinary run reaches a world with. Anything worth watching this mod do with a player in hand
 * belongs in the body of {@link Smoke#run}.
 */
public final class SmokeTest implements FabricClientGameTest {
	private static final String MOD_ID = "mc-paint";

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "mc-paint", session -> {
			CreativePlacing.check(session, MOD_ID)
				.after(CreativeModeTabs.FUNCTIONAL_BLOCKS, Items.GLOW_ITEM_FRAME, Main.EASEL_ITEM, Main.CANVAS, Items.PAINTING)
				.verify();
		});
	}
}
