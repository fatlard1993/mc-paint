package justfatlard.mc_paint.game;

import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import justfatlard.mc_paint.EaselBlockEntity;
import justfatlard.mc_paint.Main;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.pvp_dimensions.api.GameRun;
import justfatlard.pvp_dimensions.api.Setting;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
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
