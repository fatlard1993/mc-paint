package justfatlard.mc_paint.game;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import justfatlard.mc_paint.Main;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

/**
 * The words to paint, one list a difficulty, kept as plain text in the jar at
 * {@code mc-paint/words/<difficulty>.txt}, a word or two to a line; and how a guess is held up
 * against one. A guess is right when the word, or its plural, is anywhere in it, whatever the case,
 * spacing or punctuation. It is close when it is within a letter or two of the word without
 * holding it, which is only said of words long enough for that to mean something.
 */
public final class Words {
	public static final List<String> DIFFICULTIES = List.of("easy", "medium", "hard");

	private static final Map<String, List<String>> LISTS = new ConcurrentHashMap<>();

	private Words() {}

	/** Every word of this difficulty, or of the easy list for one there is no list of. */
	public static List<String> of(String difficulty) {
		String name = DIFFICULTIES.contains(difficulty) ? difficulty : DIFFICULTIES.getFirst();
		return LISTS.computeIfAbsent(name, Words::read);
	}

	private static List<String> read(String name) {
		String file = "mc-paint/words/" + name + ".txt";
		List<String> words = new ArrayList<>();
		ModContainer mod = FabricLoader.getInstance().getModContainer(Main.MOD_ID).orElse(null);
		Path path = mod == null ? null : mod.findPath(file).orElse(null);
		if (path == null) throw new IllegalStateException(file + " is missing from the jar");
		try {
			for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
				String word = line.strip().toLowerCase(Locale.ROOT);
				if (!word.isEmpty() && !word.startsWith("#")) words.add(word);
			}
		} catch (IOException e) {
			throw new IllegalStateException("could not read " + file, e);
		}
		if (words.isEmpty()) throw new IllegalStateException(file + " has no words in it");
		return List.copyOf(words);
	}

	/** Letters and digits alone, lower case: "Crafting-Table!" and "crafting table" are one guess. */
	static String squash(String text) {
		StringBuilder squashed = new StringBuilder(text.length());
		text.toLowerCase(Locale.ROOT).codePoints().filter(Character::isLetterOrDigit).forEach(squashed::appendCodePoint);
		return squashed.toString();
	}

	/** The word and the ways its plural is spelt: creepers, torches, berries, wolves, knives. */
	static List<String> forms(String word) {
		String w = squash(word);
		List<String> forms = new ArrayList<>(List.of(w, w + "s", w + "es"));
		if (w.length() > 1 && w.endsWith("y") && "aeiou".indexOf(w.charAt(w.length() - 2)) < 0) forms.add(w.substring(0, w.length() - 1) + "ies");
		if (w.endsWith("f")) forms.add(w.substring(0, w.length() - 1) + "ves");
		if (w.endsWith("fe")) forms.add(w.substring(0, w.length() - 2) + "ves");
		return forms;
	}

	/** Whether the guess holds the word or its plural. */
	public static boolean right(String guess, String word) {
		String said = squash(guess);
		for (String form : forms(word)) if (!form.isEmpty() && said.contains(form)) return true;
		return false;
	}

	/** Whether the guess is not right but within a letter or two of the word somewhere in it. */
	public static boolean close(String guess, String word) {
		if (right(guess, word)) return false;
		String w = squash(word);
		int allowed = w.length() <= 3 ? 0 : w.length() <= 6 ? 1 : 2;
		return allowed > 0 && nearest(squash(guess), w) <= allowed;
	}

	/**
	 * The fewest letters changed, added or taken away to make the word out of any stretch of the
	 * guess: an edit distance whose start in the guess is free.
	 */
	static int nearest(String guess, String word) {
		int[] previous = new int[guess.length() + 1];
		int[] current = new int[guess.length() + 1];
		for (int i = 1; i <= word.length(); i++) {
			current[0] = i;
			for (int j = 1; j <= guess.length(); j++) {
				int swap = previous[j - 1] + (word.charAt(i - 1) == guess.charAt(j - 1) ? 0 : 1);
				current[j] = Math.min(swap, Math.min(previous[j], current[j - 1]) + 1);
			}
			int[] spare = previous;
			previous = current;
			current = spare;
		}
		int best = word.length();
		for (int end : previous) best = Math.min(best, end);
		return best;
	}

	/** The word as blanks, a letter shown for each index in {@code shown}: "_ _ e _ _ _ _". */
	public static String blanks(String word, java.util.Set<Integer> shown) {
		StringBuilder line = new StringBuilder();
		for (int i = 0; i < word.length(); i++) {
			char c = word.charAt(i);
			if (!line.isEmpty()) line.append(' ');
			if (c == ' ') line.append(' ');
			else line.append(shown.contains(i) || !Character.isLetterOrDigit(c) ? c : '_');
		}
		return line.toString();
	}
}
