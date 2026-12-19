package justfatlard.mc_paint.game;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import justfatlard.mc_paint.CanvasSize;
import justfatlard.mc_paint.EaselBlock;
import justfatlard.mc_paint.EaselBlockEntity;
import justfatlard.mc_paint.Main;
import justfatlard.mc_paint.Paint;
import justfatlard.mc_paint.PaintScreen;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.PixelCanvas;
import justfatlard.pvp_dimensions.api.ArenaGame;
import justfatlard.pvp_dimensions.api.GameRun;
import justfatlard.pvp_dimensions.api.Setting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import org.jspecify.annotations.Nullable;

/**
 * Draw and guess: players take turns at an easel on a small stage, each painting a word only they
 * were told while everyone else guesses it in chat. The first right guess scores for the guesser,
 * more the sooner it comes, and one point for the painter, and the turn passes on. Once everyone
 * has painted as many times as the arena says, the most points wins.
 *
 * <p>A game of PvP Dimensions, loaded only where that mod is, by its {@code pvp-dimensions-game}
 * entrypoint. A right guess is never heard by the others, and a close one is told only to the one
 * who said it, so the word is never put in chat while it is being painted. Only the painter may
 * touch the easel, and only a player with Pandorical's screens can paint, so anyone without them
 * guesses every turn.
 */
public final class DrawAndGuess implements ArenaGame {
	public static final String ID = Main.MOD_ID + ":draw_and_guess";

	static final Setting.Number TURN = new Setting.Number(Main.MOD_ID + ":turn_length", "Turn length",
		"How long the painter has to get the word guessed", 90, 30, 300, 15, "seconds");
	static final Setting.Number ROUNDS = new Setting.Number(Main.MOD_ID + ":rounds", "Rounds",
		"How many times each player paints", 2, 1, 10, 1, "");
	static final Setting.Choice WORDS = new Setting.Choice(Main.MOD_ID + ":words", "Words",
		"How hard the words to paint are", "easy", List.of(
			new Setting.Choice.Option("easy", "Easy: creeper, bed, pickaxe"),
			new Setting.Choice.Option("medium", "Medium: anvil, nether portal"),
			new Setting.Choice.Option("hard", "Hard: sniffer, respawn anchor")));

	/** Seconds between one turn and the next, with the last word still on the easel. */
	static final int BREAK = 5;
	/** The stage reaches this far every way from its middle. */
	private static final int REACH = 5;
	private static final int HEADROOM = 4;
	private static final CanvasSize CANVAS = CanvasSize.TWO_BY_TWO;
	private static final String KEY = Main.MOD_ID + ":draw_and_guess";

	enum Phase { WAITING, BREAK, PAINTING, OVER }

	/** A run's game, saved to its data on every change so a restart picks it up where it was. */
	static final class State {
		@Nullable BlockPos stage;
		Phase phase = Phase.BREAK;
		int left = BREAK;
		@Nullable UUID painter;
		String word = "";
		final List<UUID> order = new ArrayList<>();
		final Map<UUID, Integer> scores = new HashMap<>();
		final Map<UUID, Integer> painted = new HashMap<>();
		final List<String> used = new ArrayList<>();
		/** The canvas as it was a second ago, put back if the painter signs it away mid-turn. */
		byte @Nullable [] canvas;
		boolean toldWaiting;
		final Set<UUID> toldCannotPaint = new HashSet<>();
	}

	private final Map<String, State> states = new HashMap<>();

	@Override
	public String id() {
		return ID;
	}

	@Override
	public String name() {
		return "Draw and guess";
	}

	@Override
	public String icon() {
		return Main.EASEL_ID.toString();
	}

	@Override
	public String about() {
		return "Take turns painting a secret word on the easel. Everyone else guesses it in chat: the first right guess scores for the guesser and the painter";
	}

	@Override
	public List<Setting> settings() {
		return List.of(TURN, ROUNDS, WORDS);
	}

	// --- The run ---

	@Override
	public void begin(GameRun run) {
		State state = new State();
		states.put(run.id(), state);
		state.stage = run.place(Main.MOD_ID + ":stage", run.width() / 2, run.width() / 2, REACH, HEADROOM, true);
		if (state.stage == null) state.stage = run.center();
		build(run.level(), state.stage);
		save(run, state);
	}

	@Override
	public void joined(GameRun run, ServerPlayer player) {
		State state = state(run);
		if (!state.order.contains(player.getUUID())) state.order.add(player.getUUID());
		state.scores.putIfAbsent(player.getUUID(), 0);
		save(run, state);
		if (state.stage == null) return;
		if (player.getUUID().equals(state.painter) && state.phase == Phase.PAINTING) toPainterSpot(run, state, player);
		else toAudience(run, state, player);
		if (!canPaint(player) && state.toldCannotPaint.add(player.getUUID())) {
			player.sendSystemMessage(Component.literal("Painting needs Pandorical on your client, so you guess every turn."));
		}
		ServerPlayer painter = painter(run, state);
		if (state.phase == Phase.PAINTING && painter != null && painter != player) {
			player.sendSystemMessage(Component.literal(painter.getName().getString() + " is painting. Guess what it is in chat."));
		}
	}

	@Override
	public void left(GameRun run, ServerPlayer player) {
		State state = states.get(run.id());
		if (state == null || state.phase != Phase.PAINTING || !player.getUUID().equals(state.painter)) return;
		run.tell(player.getName().getString() + " left, so that turn is over. The word was " + state.word + ".");
		endTurn(run, state, false);
	}

	@Override
	public void tick(GameRun run) {
		State state = state(run);
		if (state.stage == null) return;
		switch (state.phase) {
			case PAINTING -> painting(run, state);
			case BREAK -> {
				if (--state.left <= 0) next(run, state);
				else save(run, state);
			}
			case WAITING -> next(run, state);
			case OVER -> { }
		}
	}

	@Override
	public InteractionResult useBlock(GameRun run, ServerPlayer player, BlockPos pos, InteractionHand hand) {
		State state = state(run);
		if (state.stage == null || !onStage(state.stage, pos) || !run.level().getBlockState(pos).is(Main.EASEL)) return InteractionResult.PASS;
		if (state.phase == Phase.PAINTING && player.getUUID().equals(state.painter)) return InteractionResult.PASS;
		player.sendOverlayMessage(Component.literal(state.phase == Phase.PAINTING
			? "Only the painter may touch the easel. Guess in chat!" : "The easel is for whoever paints next"));
		return InteractionResult.FAIL;
	}

	@Override
	public boolean protects(GameRun run, BlockPos pos, @Nullable ServerPlayer breaker) {
		State state = state(run);
		return state.stage != null && onStage(state.stage, pos);
	}

	@Override
	public boolean chat(GameRun run, ServerPlayer player, String message) {
		State state = state(run);
		if (state.phase != Phase.PAINTING || state.word.isEmpty()) return false;
		boolean right = Words.right(message, state.word);
		boolean close = !right && Words.close(message, state.word);
		if (player.getUUID().equals(state.painter)) {
			if (!right && !close) return false;
			player.sendSystemMessage(Component.literal("No giving it away: paint it!"));
			return true;
		}
		if (right) {
			guessed(run, state, player);
			return true;
		}
		if (close) {
			player.sendSystemMessage(Component.literal("\"" + message.strip() + "\" is so close!"));
			return true;
		}
		return false;
	}

	@Override
	public @Nullable String status(GameRun run, ServerPlayer player) {
		State state = state(run);
		int points = state.scores.getOrDefault(player.getUUID(), 0);
		String score = points == 1 ? "1 point" : points + " points";
		return switch (state.phase) {
			case PAINTING -> player.getUUID().equals(state.painter)
				? "Paint " + state.word + ", " + state.left + "s left"
				: "Guess " + Words.blanks(state.word, hints(state, run.number(TURN))) + ", " + state.left + "s. " + score;
			case BREAK -> "Next turn in " + state.left + "s. " + score;
			case WAITING -> "Waiting for players. " + score;
			case OVER -> score;
		};
	}

	@Override
	public boolean timeUp(GameRun run) {
		State state = state(run);
		ServerPlayer best = best(run, state);
		state.phase = Phase.OVER;
		closeEasel(run, state);
		if (best == null) return false;
		run.winPlayer(best, "the most points: " + state.scores.get(best.getUUID()));
		return true;
	}

	@Override
	public void end(GameRun run) {
		State state = states.remove(run.id());
		if (state == null || state.stage == null) return;
		// Bare, so the stage being put back drops no dye or canvas on the ground
		if (run.level().getBlockEntity(easelAt(state.stage)) instanceof EaselBlockEntity easel) {
			PaintScreen.easelGone(run.level(), easelAt(state.stage));
			easel.spend(new int[PixelCanvas.MAX_PALETTE]);
			if (easel.hasCanvas()) easel.clearCanvas();
		}
	}

	// --- Turns ---

	/** A second of someone painting: the clock, the letters given away as it runs down, and the canvas kept. */
	private void painting(GameRun run, State state) {
		ServerPlayer painter = painter(run, state);
		if (painter == null) {
			run.tell("The painter is gone, so that turn is over. The word was " + state.word + ".");
			endTurn(run, state, false);
			return;
		}
		if (run.players().size() < 2) {
			run.tell("Nobody is left to guess. The word was " + state.word + ".");
			endTurn(run, state, false);
			return;
		}
		if (run.level().getBlockEntity(easelAt(state.stage)) instanceof EaselBlockEntity easel) {
			if (!easel.hasCanvas()) {
				easel.loadCanvas(CANVAS, state.canvas != null ? state.canvas : Paint.blank(CANVAS));
				painter.sendSystemMessage(Component.literal("Keep it on the easel till the turn is over, so they can see it."));
			} else {
				state.canvas = easel.pixels().clone();
			}
		}
		int turn = run.number(TURN);
		Set<Integer> before = hints(state, turn);
		state.left--;
		Set<Integer> after = hints(state, turn);
		if (after.size() > before.size()) {
			for (ServerPlayer player : run.players()) {
				if (player != painter) player.sendSystemMessage(Component.literal("A letter: " + Words.blanks(state.word, after)));
			}
		}
		painter.sendOverlayMessage(Component.literal("Paint: " + state.word + " (" + state.left + "s)"));
		if (state.left <= 0) {
			run.tell("Time's up! Nobody got it. The word was " + state.word + ".");
			endTurn(run, state, true);
			return;
		}
		save(run, state);
	}

	/** The next turn, or the end once every painter has had theirs, or a wait for enough players. */
	private void next(GameRun run, State state) {
		List<ServerPlayer> players = run.players();
		int rounds = run.number(ROUNDS);
		ServerPlayer painter = null;
		boolean anyCanPaint = false;
		int start = state.painter == null ? 0 : state.order.indexOf(state.painter) + 1;
		for (int i = 0; i < state.order.size() && painter == null; i++) {
			UUID id = state.order.get((start + i) % state.order.size());
			ServerPlayer player = players.stream().filter(p -> p.getUUID().equals(id)).findFirst().orElse(null);
			if (player == null || !canPaint(player)) continue;
			anyCanPaint = true;
			if (state.painted.getOrDefault(id, 0) < rounds) painter = player;
		}
		if (players.size() < 2 || !anyCanPaint) {
			if (state.phase != Phase.WAITING) {
				state.phase = Phase.WAITING;
				state.toldWaiting = false;
			}
			if (!state.toldWaiting) {
				state.toldWaiting = true;
				run.tell(players.size() < 2 ? "Waiting for one more player: one paints, the others guess."
					: "Waiting for a player who can paint: it needs Pandorical on their client.");
			}
			save(run, state);
			return;
		}
		if (painter == null) {
			finish(run, state);
			return;
		}
		startTurn(run, state, painter);
	}

	private void startTurn(GameRun run, State state, ServerPlayer painter) {
		ServerPlayer last = painter(run, state);
		state.phase = Phase.PAINTING;
		state.painter = painter.getUUID();
		state.word = pick(run, state);
		state.left = run.number(TURN);
		state.canvas = null;
		state.toldWaiting = false;
		ready(run.level(), easelAt(state.stage));
		if (last != null && last != painter) toAudience(run, state, last);
		toPainterSpot(run, state, painter);
		painter.connection.send(new ClientboundSetTitlesAnimationPacket(5, 50, 10));
		painter.connection.send(new ClientboundSetTitleTextPacket(Component.literal("Paint: " + state.word)));
		painter.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal("Right-click the easel with an empty hand")));
		painter.sendSystemMessage(Component.literal("Your turn to paint. The word is " + state.word
			+ ". Right-click the easel with an empty hand, and don't write it in letters!"));
		run.tell(painter.getName().getString() + " is painting. Guess what it is in chat: "
			+ Words.blanks(state.word, Set.of()) + " (" + state.word.replace(" ", "").length() + " letters)");
		save(run, state);
	}

	private void guessed(GameRun run, State state, ServerPlayer guesser) {
		int turn = run.number(TURN);
		int points = 1 + (int) Math.ceil(3.0 * Math.max(0, state.left) / turn);
		state.scores.merge(guesser.getUUID(), points, Integer::sum);
		if (state.painter != null) state.scores.merge(state.painter, 1, Integer::sum);
		ServerPlayer painter = painter(run, state);
		run.tell(guesser.getName().getString() + " guessed it: " + state.word + "! " + points + " points to "
			+ guesser.getName().getString() + (painter == null ? "." : " and 1 to " + painter.getName().getString() + "."));
		for (ServerPlayer player : run.players()) {
			player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6F, 1.2F);
		}
		endTurn(run, state, true);
	}

	/** The turn is over: counted against its painter if it ran its course, and a short break before the next. */
	private void endTurn(GameRun run, State state, boolean counts) {
		if (counts && state.painter != null) state.painted.merge(state.painter, 1, Integer::sum);
		closeEasel(run, state);
		state.phase = Phase.BREAK;
		state.left = BREAK;
		state.word = "";
		save(run, state);
	}

	private void finish(GameRun run, State state) {
		state.phase = Phase.OVER;
		closeEasel(run, state);
		save(run, state);
		ServerPlayer best = best(run, state);
		if (best != null) {
			run.winPlayer(best, "the most points: " + state.scores.get(best.getUUID()));
			return;
		}
		List<String> tied = new ArrayList<>();
		int top = 0;
		for (ServerPlayer player : run.players()) top = Math.max(top, state.scores.getOrDefault(player.getUUID(), 0));
		for (ServerPlayer player : run.players()) {
			if (state.scores.getOrDefault(player.getUUID(), 0) == top) tied.add(player.getName().getString());
		}
		run.end(top == 0 ? "Nobody guessed a word, so nobody wins." : "A tie at " + top + " points: " + String.join(", ", tied) + ".");
	}

	/** The one player inside with the most points, or null where nobody scored or two share the top. */
	private static @Nullable ServerPlayer best(GameRun run, State state) {
		ServerPlayer best = null;
		int top = 0;
		boolean shared = false;
		for (ServerPlayer player : run.players()) {
			int points = state.scores.getOrDefault(player.getUUID(), 0);
			if (points > top) {
				best = player;
				top = points;
				shared = false;
			} else if (points == top && top > 0) {
				shared = true;
			}
		}
		return shared ? null : best;
	}

	/** A word not yet painted in this run, from the list the arena chose; the list starts over once it is used up. */
	private static String pick(GameRun run, State state) {
		List<String> words = Words.of(run.choice(WORDS));
		List<String> fresh = new ArrayList<>(words);
		fresh.removeAll(state.used);
		if (fresh.isEmpty()) {
			state.used.clear();
			fresh = new ArrayList<>(words);
		}
		String word = fresh.get(run.level().getRandom().nextInt(fresh.size()));
		state.used.add(word);
		return word;
	}

	/**
	 * The letters shown to the guessers by now: none for the first half of the turn, the first letter
	 * after that, and with a quarter left one from the middle too, for words long enough to spare them.
	 */
	static Set<Integer> hints(State state, int turn) {
		Set<Integer> shown = new HashSet<>();
		if (state.phase != Phase.PAINTING || state.word.replace(" ", "").length() < 5) return shown;
		if (state.left * 2 <= turn) shown.add(0);
		if (state.left * 4 <= turn) {
			int middle = state.word.length() / 2;
			while (middle < state.word.length() - 1 && state.word.charAt(middle) == ' ') middle++;
			shown.add(middle);
		}
		return shown;
	}

	// --- Players ---

	private static boolean canPaint(ServerPlayer player) {
		return PandoricalApi.hasCapability(player, "screens");
	}

	private static @Nullable ServerPlayer painter(GameRun run, State state) {
		if (state.painter == null) return null;
		for (ServerPlayer player : run.players()) if (player.getUUID().equals(state.painter)) return player;
		return null;
	}

	/** Beside the easel, turned to it, so the guessers see the canvas past them. */
	private static void toPainterSpot(GameRun run, State state, ServerPlayer player) {
		BlockPos spot = state.stage.offset(2, 0, -1);
		player.teleportTo(run.level(), spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, Set.of(), 135F, 0F, true);
	}

	/** In a row in front of the easel, facing it. */
	private static void toAudience(GameRun run, State state, ServerPlayer player) {
		int index = Math.max(0, state.order.indexOf(player.getUUID()));
		int east = (index % 7) - 3;
		int south = 2 + (index / 7) % 3;
		BlockPos spot = state.stage.offset(east, 0, south);
		player.teleportTo(run.level(), spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, Set.of(), 180F, 0F, true);
	}

	// --- The stage ---

	static BlockPos easelAt(BlockPos stage) {
		return stage.offset(0, 0, -3);
	}

	private static boolean onStage(BlockPos stage, BlockPos pos) {
		return Math.abs(pos.getX() - stage.getX()) <= REACH && Math.abs(pos.getZ() - stage.getZ()) <= REACH
			&& pos.getY() >= stage.getY() - 1 && pos.getY() <= stage.getY() + HEADROOM;
	}

	/** A floor of planks with a border, and the easel facing the guessers' side. */
	private static void build(ServerLevel level, BlockPos stage) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int x = -REACH; x <= REACH; x++) {
			for (int z = -REACH; z <= REACH; z++) {
				boolean edge = Math.abs(x) == REACH || Math.abs(z) == REACH;
				BlockState floor = (edge ? Blocks.DARK_OAK_PLANKS : Blocks.BIRCH_PLANKS).defaultBlockState();
				level.setBlock(pos.set(stage.getX() + x, stage.getY() - 1, stage.getZ() + z), floor, Block.UPDATE_ALL);
			}
		}
		BlockPos foot = easelAt(stage);
		BlockState lower = Main.EASEL.defaultBlockState().setValue(EaselBlock.FACING, Direction.SOUTH);
		level.setBlock(foot, lower, Block.UPDATE_ALL);
		level.setBlock(foot.above(), lower.setValue(EaselBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
		ready(level, foot);
	}

	/** A blank canvas and a full palette of every dye, with nobody left painting the last one. */
	private static void ready(ServerLevel level, BlockPos foot) {
		if (!(level.getBlockEntity(foot) instanceof EaselBlockEntity easel)) return;
		PaintScreen.easelGone(level, foot);
		if (easel.hasCanvas()) easel.clearCanvas();
		easel.spend(new int[PixelCanvas.MAX_PALETTE]);
		for (DyeColor dye : DyeColor.values()) {
			for (int i = 0; i < Paint.MAX_DYES; i++) easel.addDye(dye);
		}
		easel.loadCanvas(CANVAS, Paint.blank(CANVAS));
	}

	private static void closeEasel(GameRun run, State state) {
		if (state.stage != null) PaintScreen.easelGone(run.level(), easelAt(state.stage));
	}

	// --- Saved ---

	/** The run's state, read back from its saved data the first time it is asked for after a restart. */
	State state(GameRun run) {
		return states.computeIfAbsent(run.id(), id -> load(run.data().getCompoundOrEmpty(KEY)));
	}

	private static State load(CompoundTag tag) {
		State state = new State();
		if (tag.contains("stage")) state.stage = BlockPos.of(tag.getLongOr("stage", 0));
		try {
			state.phase = Phase.valueOf(tag.getStringOr("phase", Phase.BREAK.name()));
		} catch (IllegalArgumentException e) {
			state.phase = Phase.BREAK;
		}
		state.left = tag.getIntOr("left", BREAK);
		String painter = tag.getStringOr("painter", "");
		state.painter = painter.isEmpty() ? null : UUID.fromString(painter);
		state.word = tag.getStringOr("word", "");
		for (String id : tag.getStringOr("order", "").split(",")) if (!id.isEmpty()) state.order.add(UUID.fromString(id));
		CompoundTag scores = tag.getCompoundOrEmpty("scores");
		for (String id : scores.keySet()) state.scores.put(UUID.fromString(id), scores.getIntOr(id, 0));
		CompoundTag painted = tag.getCompoundOrEmpty("painted");
		for (String id : painted.keySet()) state.painted.put(UUID.fromString(id), painted.getIntOr(id, 0));
		state.used.addAll(Arrays.stream(tag.getStringOr("used", "").split("\n")).filter(word -> !word.isEmpty()).toList());
		// A turn cut short by a restart is played again from its start
		if (state.phase == Phase.PAINTING) {
			state.phase = Phase.BREAK;
			state.left = BREAK;
			state.word = "";
		}
		return state;
	}

	private static void save(GameRun run, State state) {
		CompoundTag tag = new CompoundTag();
		if (state.stage != null) tag.putLong("stage", state.stage.asLong());
		tag.putString("phase", state.phase.name());
		tag.putInt("left", state.left);
		tag.putString("painter", state.painter == null ? "" : state.painter.toString());
		tag.putString("word", state.word);
		tag.putString("order", String.join(",", state.order.stream().map(UUID::toString).toList()));
		CompoundTag scores = new CompoundTag();
		state.scores.forEach((id, points) -> scores.putInt(id.toString(), points));
		tag.put("scores", scores);
		CompoundTag painted = new CompoundTag();
		state.painted.forEach((id, turns) -> painted.putInt(id.toString(), turns));
		tag.put("painted", painted);
		tag.putString("used", String.join("\n", state.used));
		run.data().put(KEY, tag);
	}
}
