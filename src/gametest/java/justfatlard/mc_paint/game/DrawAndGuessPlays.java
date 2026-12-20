package justfatlard.mc_paint.game;

import com.mojang.authlib.GameProfile;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import justfatlard.mc_paint.CanvasSize;
import justfatlard.mc_paint.EaselBlockEntity;
import justfatlard.mc_paint.Main;
import justfatlard.mc_paint.Paint;
import justfatlard.pandorical.gametest.Pictures;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.pandorical.mixin.MannequinAccess;
import justfatlard.pvp_dimensions.api.GameRun;
import justfatlard.pvp_dimensions.api.Setting;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Draw and guess played through, a turn at a time, in the test world: the client's player, who has
 * Pandorical's screens, paints at the easel the game builds, and a stand-in player without them
 * guesses. Its arena is a stand-in too, so the turns run on the game's own hooks, seconds and saved
 * data without waiting on a whole arena to be made.
 */
public final class DrawAndGuessPlays implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, Main.MOD_ID, session -> {
			session.command("time set day");
			session.waitTicks(2);

			ask(session, server -> {
				// How a guess is judged, the parts the arena never shows
				check(Words.right("I think it's a CREEPER!", "creeper"), "an upper-case guess with the word in it was not right");
				check(Words.right("wolves", "wolf") && Words.right("torches?", "torch") && Words.right("berries", "berry"), "a plural was not right");
				check(Words.right("a crafting-table", "crafting table") && Words.right("craftingtable", "crafting table"), "spacing counted against a guess");
				check(!Words.right("creep", "creeper"), "part of the word was taken for it");
				check(Words.close("creeprr", "creeper") && Words.close("pikaxe", "pickaxe"), "a near miss was not close");
				check(!Words.close("dog", "creeper") && !Words.close("bad", "bed"), "a far miss, or one on a short word, was called close");
				for (String difficulty : Words.DIFFICULTIES) check(Words.of(difficulty).size() >= 40, difficulty + " has too few words");
				return null;
			});

			Run run = ask(session, server -> new Run(server.overworld(), session.player(), 60, 1));
			DrawAndGuess game = new DrawAndGuess();
			ServerPlayer painter = ask(session, server -> session.player());
			FakePlayer guesser = ask(session, server -> FakePlayer.get(server.overworld(), new GameProfile(UUID.randomUUID(), "Guesser")));
			run.players.add(guesser);

			BlockPos easel = ask(session, server -> {
				game.begin(run);
				for (ServerPlayer player : run.players) game.joined(run, player);
				DrawAndGuess.State state = game.state(run);
				check(state.stage != null, "no stage was set");
				BlockPos foot = DrawAndGuess.easelAt(state.stage);
				check(run.level.getBlockEntity(foot) instanceof EaselBlockEntity e && e.hasCanvas() && e.isBlank() && e.colors().size() == 16,
					"the easel has no blank canvas and full palette");
				check(game.protects(run, foot.above(), guesser), "the easel can be broken");
				check(game.useBlock(run, guesser, foot, InteractionHand.MAIN_HAND) == InteractionResult.FAIL, "a guesser can work the easel between turns");
				for (int s = 0; s < DrawAndGuess.BREAK; s++) game.tick(run);
				check(state.phase == DrawAndGuess.Phase.PAINTING, "no turn began after the break: " + state.phase);
				check(painter.getUUID().equals(state.painter), "the player without Pandorical's screens was made the painter");
				check(Words.of("easy").contains(state.word), "the word is not from the easy list: " + state.word);
				check(game.useBlock(run, guesser, foot.above(), InteractionHand.MAIN_HAND) == InteractionResult.FAIL, "a guesser can work the easel");
				check(game.useBlock(run, painter, foot, InteractionHand.MAIN_HAND) == InteractionResult.PASS, "the painter cannot work the easel");
				// The painter's click goes on to the easel, which opens the painting screen
				painter.setItemInHand(InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
				run.level.getBlockState(foot).useWithoutItem(run.level, painter,
					new BlockHitResult(Vec3.atCenterOf(foot), Direction.SOUTH, foot, false));
				return foot;
			});
			session.waitTicks(10);
			check(session.context().computeOnClient(client -> client.gui.screen() != null), "the painter's click opened no painting screen");
			if (Pictures.wanted()) picture(session, game, run, easel);

			ask(session, server -> {
				DrawAndGuess.State state = game.state(run);
				String word = state.word;
				check(game.chat(run, painter, "it rhymes with " + word), "the painter said the word out loud");
				check(!game.chat(run, painter, "hello"), "the painter's ordinary chat was kept from the others");
				check(!game.chat(run, guesser, "zzzz qqqq"), "a wrong guess was kept from the others");
				String near = word.substring(0, word.length() - 1) + (word.endsWith("x") ? "q" : "x");
				if (Words.squash(word).length() > 3) check(game.chat(run, guesser, near), "a close guess was heard by everyone: " + near);
				check(state.scores.get(guesser.getUUID()) == 0, "a wrong guess scored");
				// A canvas signed away mid-turn is put back as it was
				EaselBlockEntity e = (EaselBlockEntity) run.level.getBlockEntity(easel);
				e.pixels()[0] = (byte) 18;
				game.tick(run);
				e.clearCanvas();
				game.tick(run);
				check(e.hasCanvas() && e.pixels()[0] == 18, "the canvas taken off mid-turn was not put back as painted");

				int left = state.left;
				check(game.chat(run, guesser, "Is it " + plural(word).toUpperCase() + "?"), "the right guess was heard by everyone");
				int points = state.scores.get(guesser.getUUID());
				check(points == 1 + (int) Math.ceil(3.0 * left / 60), "the guesser scored " + points + " with " + left + "s left");
				check(state.scores.get(painter.getUUID()) == 1, "the painter scored " + state.scores.get(painter.getUUID()));
				check(state.phase == DrawAndGuess.Phase.BREAK && state.painted.get(painter.getUUID()) == 1, "the turn did not end on the right guess");
				check(run.told.stream().anyMatch(line -> line.contains("guessed it")), "nobody was told the word was guessed: " + run.told);

				// A restart: a new game reads the run back from its saved data
				DrawAndGuess again = new DrawAndGuess();
				DrawAndGuess.State read = again.state(run);
				check(read.scores.equals(state.scores) && read.painted.equals(state.painted) && easel.equals(DrawAndGuess.easelAt(read.stage)),
					"the run read back from its data is not the one saved: " + read.scores + " " + read.painted);
				return null;
			});
			session.waitTicks(10);
			check(session.context().computeOnClient(client -> client.gui.screen() == null), "the painting screen stayed open after the turn");

			ask(session, server -> {
				// The only player who can paint has painted their one round: the game is over, and the guesser has the most points
				for (int s = 0; s < DrawAndGuess.BREAK; s++) game.tick(run);
				check(run.winner == guesser, "the guesser with the most points did not win: " + run.winner + " / " + run.ended);
				return null;
			});

			// Time running out on a turn: no points, the word said, and the turn passed on
			Run quiet = ask(session, server -> new Run(server.overworld(), session.player(), 30, 2));
			quiet.players.add(guesser);
			DrawAndGuess second = new DrawAndGuess();
			ask(session, server -> {
				second.begin(quiet);
				for (ServerPlayer player : quiet.players) second.joined(quiet, player);
				for (int s = 0; s < DrawAndGuess.BREAK; s++) second.tick(quiet);
				DrawAndGuess.State state = second.state(quiet);
				String word = state.word;
				for (int s = 0; s < 30 && state.phase == DrawAndGuess.Phase.PAINTING; s++) {
					if (s == 16 && word.replace(" ", "").length() >= 5) {
						check(second.status(quiet, guesser).contains(Words.blanks(word, java.util.Set.of(0))), "the first letter was not given away at half time: " + second.status(quiet, guesser));
						check(!second.status(quiet, painter).contains("_"), "the painter was shown blanks, not the word: " + second.status(quiet, painter));
					}
					second.tick(quiet);
				}
				check(state.phase == DrawAndGuess.Phase.BREAK, "the turn outlasted its time");
				check(quiet.told.stream().anyMatch(line -> line.contains("The word was " + word)), "the word was not said when time ran out");
				check(state.scores.values().stream().allMatch(points -> points == 0), "somebody scored with nobody guessing");
				for (int s = 0; s < DrawAndGuess.BREAK; s++) second.tick(quiet);
				check(state.phase == DrawAndGuess.Phase.PAINTING && !word.equals(state.word), "the second round's turn did not start with a new word");
				check(second.timeUp(quiet) == false && quiet.winner == null, "time running out crowned somebody with no points");
				second.end(quiet);
				EaselBlockEntity e = (EaselBlockEntity) quiet.level.getBlockEntity(DrawAndGuess.easelAt(state.stage));
				check(e != null && !e.hasCanvas() && e.colors().isEmpty(), "the easel kept its canvas or dye after the end, to drop on the ground");
				return null;
			});
		});
		System.out.println("[mc-paint test] PASSED DrawAndGuessPlays");
	}

	/**
	 * The docs page's picture: a turn half painted, from behind the guessers, with their guesses in
	 * chat. The word is set to creeper and the canvas filled in as far as a creeper's face, cell by
	 * cell as the screen would, since a painting clicked in by hand would take an afternoon of input.
	 * The painter and the guessers are mannequins, as the stand-in arena has no other players to
	 * show; the client's own player is the camera, and goes back beside the easel afterwards.
	 */
	private static void picture(Smoke.Session session, DrawAndGuess game, Run run, BlockPos easel) {
		ClientGameTestContext context = session.context();
		context.setScreen(() -> null);
		context.waitTicks(10);
		String[][] guessers = {{"Ash", "-1", "2"}, {"Bee", "1", "2"}, {"Kit", "0", "3"}, {"Moss", "-2", "3"}};
		BlockPos stage = ask(session, server -> {
			DrawAndGuess.State state = game.state(run);
			state.word = "creeper";
			if (run.level.getBlockEntity(easel) instanceof EaselBlockEntity e) e.loadCanvas(CanvasSize.TWO_BY_TWO, creeperHalfDone());
			return state.stage;
		});
		String figures = "draw_and_guess_picture";
		ask(session, server -> {
			// Each a default skin, picked by the game from the profile's id.
			figure(run.level, "Ruby", 7, stage.getX() + 2.5, stage.getY(), stage.getZ() - 0.5, 135F, figures);
			for (int i = 0; i < guessers.length; i++) {
				String[] guesser = guessers[i];
				figure(run.level, guesser[0], 11 + i * 5, stage.getX() + Integer.parseInt(guesser[1]) + 0.5, stage.getY(),
					stage.getZ() + Integer.parseInt(guesser[2]) + 0.5, 180F, figures);
			}
			return null;
		});
		GameType mode = ask(session, server -> {
			ServerPlayer player = session.player();
			GameType was = player.gameMode.getGameModeForPlayer();
			player.setGameMode(GameType.SPECTATOR);
			aim(player, new net.minecraft.world.phys.Vec3(stage.getX() + 2.5, stage.getY() + 1.6, stage.getZ() + 7.0),
				new net.minecraft.world.phys.Vec3(stage.getX() + 2.5, stage.getY() + 0.6, stage.getZ() - 1.0));
			return was;
		});
		// The test client starts with the HUD hidden; chat is the game's board, so it is shown.
		boolean hidden = context.computeOnClient(client -> client.gui.hud.isHidden());
		if (hidden) context.runOnClient(client -> client.gui.hud.toggle());
		// Chat narrowed to its lines, so it does not cover the stage.
		double width = context.computeOnClient(client -> client.options.chatWidth().get());
		context.runOnClient(client -> client.options.chatWidth().set(0.45));
		context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false));
		context.waitTicks(80);
		ask(session, server -> {
			ServerPlayer player = session.player();
			player.sendSystemMessage(Component.literal("Ruby is painting. Guess what it is in chat: "
				+ Words.blanks("creeper", java.util.Set.of()) + " (7 letters)"));
			for (String[] line : new String[][] {{"Ash", "a frog?"}, {"Moss", "cactus"}, {"Bee", "is it a zombie"}, {"Kit", "slime!"}}) {
				player.sendSystemMessage(Component.literal("<" + line[0] + "> " + line[1]));
			}
			return null;
		});
		context.waitTicks(10);
		Path shot = context.takeScreenshot(TestScreenshotOptions.of("draw_and_guess").withSize(Pictures.WIDTH, Pictures.HEIGHT).disableCounterPrefix());
		// Into the mod's screenshots/ as Pictures.shoot keeps its own, which would clear the chat first.
		Path folder = Path.of("").toAbsolutePath().getParent().getParent().getParent().resolve("screenshots");
		try {
			Files.createDirectories(folder);
			Files.copy(shot, folder.resolve("draw_and_guess.png"), StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			throw new AssertionError("could not keep the picture in " + folder, e);
		}
		context.runOnClient(client -> client.options.chatWidth().set(width));
		if (hidden) context.runOnClient(client -> client.gui.hud.toggle());
		session.command("kill @e[tag=" + figures + "]");
		ask(session, server -> {
			ServerPlayer player = session.player();
			player.setGameMode(mode);
			BlockPos spot = stage.offset(2, 0, -1);
			player.teleportTo(run.level, spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, java.util.Set.of(), 135F, 0F, true);
			return null;
		});
		context.waitTicks(5);
	}

	/** A mannequin standing in for a player, named over its head and turned to {@code yaw}. */
	private static void figure(ServerLevel level, String name, long id, double x, int y, double z, float yaw, String tag) {
		Mannequin figure = EntityTypes.MANNEQUIN.create(level, EntitySpawnReason.COMMAND);
		figure.snapTo(x, y, z, yaw, 0F);
		figure.setYHeadRot(yaw);
		figure.setYBodyRot(yaw);
		figure.setCustomName(Component.literal(name));
		figure.setCustomNameVisible(true);
		figure.setComponent(DataComponents.PROFILE, ResolvableProfile.createResolved(new GameProfile(new UUID(id * 7919L, id), name)));
		((MannequinAccess) figure).pandorical$setHideDescription(true);
		figure.addTag(tag);
		level.addFreshEntity(figure);
	}

	/** A creeper's face, the green done and the eyes in, the mouth begun and the bottom still bare. */
	private static byte[] creeperHalfDone() {
		CanvasSize size = CanvasSize.TWO_BY_TWO;
		int columns = size.columns();
		int rows = size.rows();
		byte[] cells = Paint.blank(size);
		byte lime = (byte) Paint.color(DyeColor.LIME);
		byte green = (byte) Paint.color(DyeColor.GREEN);
		byte black = (byte) Paint.color(DyeColor.BLACK);
		// The face on an eight by eight grid: eyes, then the mouth, as the mob's own.
		String[] face = {
			"........",
			"........",
			".XX..XX.",
			".XX..XX.",
			"...XX...",
			"..XXXX..",
			"..XXXX..",
			"..X..X..",
		};
		int cell = columns / 8;
		for (int row = 0; row < rows; row++) {
			for (int column = 0; column < columns; column++) {
				// Painted down to two thirds of the way, and a stroke or two below that.
				boolean reached = row < rows * 2 / 3 || (row < rows * 5 / 6 && column < columns / 3);
				if (!reached) continue;
				boolean mark = face[row / cell].charAt(column / cell) == 'X';
				cells[row * columns + column] = mark ? black : ((column * 7 + row * 13) % 5 == 0 ? green : lime);
			}
		}
		return cells;
	}

	/** The player stood at one place and looking at another, from eye height. */
	private static void aim(ServerPlayer player, net.minecraft.world.phys.Vec3 from, net.minecraft.world.phys.Vec3 at) {
		double dx = at.x - from.x;
		double dy = at.y - (from.y + player.getEyeHeight());
		double dz = at.z - from.z;
		float yaw = (float) -Math.toDegrees(Math.atan2(dx, dz));
		float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
		player.teleportTo(player.level(), from.x, from.y, from.z, java.util.Set.of(), yaw, pitch, true);
	}

	private static String plural(String word) {
		return word.endsWith("f") ? word.substring(0, word.length() - 1) + "ves" : word + "s";
	}

	/** An arena of one test world: a square of stone round the player, and what the game tells it written down. */
	private static final class Run implements GameRun {
		final ServerLevel level;
		final List<ServerPlayer> players = new ArrayList<>();
		final CompoundTag data = new CompoundTag();
		final List<String> told = new ArrayList<>();
		final BlockPos corner;
		final int turn;
		final int rounds;
		final String id = UUID.randomUUID().toString();
		@Nullable ServerPlayer winner;
		@Nullable String ended;

		Run(ServerLevel level, ServerPlayer player, int turn, int rounds) {
			this.level = level;
			this.turn = turn;
			this.rounds = rounds;
			this.corner = player.blockPosition().offset(-16, 0, 8 + (rounds - 1) * 40);
			players.add(player);
		}

		@Override public String id() { return id; }
		@Override public ServerLevel level() { return level; }
		@Override public List<ServerPlayer> players() { return List.copyOf(players); }
		@Override public boolean alone() { return false; }
		@Override public int firstLevel() { return 0; }
		@Override public BlockPos center() { return at(16, 0, 16); }
		@Override public BlockPos at(int east, int y, int south) { return corner.offset(east, y, south); }
		@Override public int width() { return 32; }
		@Override public int team(ServerPlayer player) { return -1; }
		@Override public int teams() { return 0; }
		@Override public String teamName(int team) { return "Team " + (team + 1); }
		@Override public BlockPos start(int team) { return center(); }
		@Override public int secondsLeft() { return -1; }
		@Override public void title(ServerPlayer player, String title, @Nullable String subtitle) {}
		@Override public void keep(net.minecraft.world.entity.Entity mob) {}
		@Override public void watch(net.minecraft.server.level.ServerPlayer player) {}
		@Override public @Nullable BlockPos placed(String name) { return null; }
		@Override public void release(String name) {}
		@Override public CompoundTag data() { return data; }
		@Override public void tell(String words) { told.add(words); }

		@Override
		public @Nullable BlockPos place(String name, int east, int south, int reach, int headroom, boolean guarded) {
			BlockPos middle = at(east, 0, south);
			for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-reach, -1, -reach), middle.offset(reach, headroom, reach))) {
				level.setBlockAndUpdate(pos, pos.getY() < middle.getY() ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
			}
			return middle;
		}

		@Override public boolean toggle(Setting.Toggle setting) { return setting.byDefault(); }
		@Override public int number(Setting.Number setting) { return Map.of(DrawAndGuess.TURN.key(), turn, DrawAndGuess.ROUNDS.key(), rounds).getOrDefault(setting.key(), setting.byDefault()); }
		@Override public String choice(Setting.Choice setting) { return setting.byDefault(); }
		@Override public void winPlayer(ServerPlayer player, String how) { winner = player; }
		@Override public void winTeam(int team, String how) { throw new AssertionError("a team won a game without teams"); }
		@Override public void winTogether(String how) { throw new AssertionError("everyone won together"); }
		@Override public void end(String why) { ended = why; }
		@Override public int solved(ServerPlayer player) { return 0; }
		@Override public void solve(ServerPlayer player, int level) {}
		@Override public Guide guide(String name, @Nullable String disguise, BlockPos at, float yaw, Consumer<ServerPlayer> clicked) {
			throw new AssertionError("draw and guess stood a guide");
		}
	}

	private static <T> T ask(Smoke.Session session, Function<MinecraftServer, T> question) {
		AtomicReference<T> answer = new AtomicReference<>();
		session.onServer(server -> answer.set(question.apply(server)));
		return answer.get();
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
