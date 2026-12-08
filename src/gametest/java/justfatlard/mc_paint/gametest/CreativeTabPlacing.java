package justfatlard.mc_paint.gametest;

import justfatlard.mc_paint.Main;
import justfatlard.pandorical.gametest.CreativePlacing;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Items;

/**
 * The easel and the canvas sit in Functional Blocks straight after the glow item frame, just before
 * vanilla's painting, not in a tab of their own.
 */
public final class CreativeTabPlacing implements FabricClientGameTest {
	private static final String MOD_ID = "mc-paint";

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> CreativePlacing.check(session, MOD_ID)
			.after(CreativeModeTabs.FUNCTIONAL_BLOCKS, Items.GLOW_ITEM_FRAME, Main.EASEL_ITEM, Main.CANVAS, Items.PAINTING)
			.verify());
		System.out.println("[mc-paint test] PASSED CreativeTabPlacing");
	}
}
