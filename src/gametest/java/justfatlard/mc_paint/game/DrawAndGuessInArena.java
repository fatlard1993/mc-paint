package justfatlard.mc_paint.game;

import java.util.List;
import justfatlard.mc_paint.EaselBlockEntity;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.pvp_dimensions.api.GameRun;
import justfatlard.pvp_dimensions.arena.Arena;
import justfatlard.pvp_dimensions.arena.Arenas;
import justfatlard.pvp_dimensions.arena.Games;
import justfatlard.pvp_dimensions.arena.Goals;
import justfatlard.pvp_dimensions.preset.Preset;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

/**
 * Draw and guess in a real arena, from the preset it ships: the stage put on the arena's own
 * ground with the easel ready and kept from breaking, a lone player in the audience told it waits
 * for more, and the easel left bare when the arena ends.
 */
public final class DrawAndGuessInArena implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.runOnServer(s -> {
				Preset preset = Games.kind(game());
				check(preset.activeGoal() == Preset.Goal.GAME && preset.game.equals(DrawAndGuess.ID), "a new preset is not played for draw and guess");
				preset.waitingRoom = false;
				Arenas.Pending pending = Arenas.start(s, connection.getServerPlayer(), "draw-and-guess-in-arena", preset,
					new Arenas.Start(Arenas.Invite.NOBODY, List.of(), false, true), complaint -> {
						throw new AssertionError("the arena would not start: " + complaint);
					});
				check(pending != null, "no arena");
			});
			server.waitFor(s -> {
				Arena arena = arena(s);
				return arena != null && arena.phase == Arena.Phase.LIVE && connection.getServerPlayer().level().dimension().equals(arena.dimension);
			}, 2400);
			// A round opens with a short break before it finds it has no one to play with.
			server.waitFor(s -> arena(s) != null && game().state(GameRun.of(connection.getServerPlayer())).phase == DrawAndGuess.Phase.WAITING,
				(DrawAndGuess.BREAK + 5) * 20);

			BlockPos easel = server.computeOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				ServerLevel level = (ServerLevel) player.level();
				Arena arena = arena(s);
				DrawAndGuess.State state = game().state(GameRun.of(player));
				check(state.stage != null && GameRun.of(player).placed(justfatlard.mc_paint.Main.MOD_ID + ":stage") != null,
					"the stage was not placed on the ground");
				BlockPos foot = DrawAndGuess.easelAt(state.stage);
				check(level.getBlockEntity(foot) instanceof EaselBlockEntity e && e.hasCanvas() && e.isBlank() && e.colors().size() == 16,
					"the easel in a real arena has no blank canvas and full palette");
				check(Goals.protectedBlock(arena, foot.above(), player), "the easel can be broken in a real arena");
				check(player.blockPosition().distManhattan(state.stage) <= 8,
					"the lone player is not in the audience: at " + player.blockPosition() + ", stage " + state.stage);
				for (var item : List.of(Items.STONE_SWORD, Items.BOW, Items.LEATHER_CHESTPLATE)) check(!player.getInventory().hasAnyMatching(stack -> stack.is(item)), "players arrive with " + item);
				String line = Goals.status(arena, player.getUUID());
				check(line != null && line.startsWith("Waiting for players."), "a lone player's line reads " + line);
				Arenas.end(s, arena, "the test is done");
				return foot;
			});
			server.waitFor(s -> arena(s) == null, 400);
		}
	}

	private static DrawAndGuess game() {
		return (DrawAndGuess) java.util.Objects.requireNonNull(Games.game(DrawAndGuess.ID), "draw and guess is not among the games: " + Games.games());
	}

	private static Arena arena(MinecraftServer server) {
		List<Arena> running = Arenas.running(server);
		return running.isEmpty() ? null : running.getFirst();
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
