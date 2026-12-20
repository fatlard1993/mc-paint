# Draw and guess

With [PvP Dimensions](https://github.com/fatlard1993/pvp-dimensions) on the server, the easel has a party game: one player paints a secret word while everyone else guesses it in chat.

![A turn half done: Ruby stands beside the easel, where a creeper's face is painted down to its mouth with the bottom of the canvas still bare, while four guessers watch from the stage and try a frog, a cactus, a zombie and a slime in chat under the word's seven blanks](../screenshots/draw_and_guess.jpg)

An admin makes a preset of it under **From other mods** among the kinds of match, and players join it like any arena. It starts on a small stage with an easel facing the guessers, a blank canvas on it and every dye on its palette. Nobody needs to bring anything.

## A turn

The painter is told the word privately, on the screen and in chat, and stands beside the easel. Everyone else sees only blanks, one for each letter, on their line of the corner scoreboard. The painter right-clicks the easel with an empty hand and paints; the others watch the canvas fill in on the easel.

Guess by saying it in chat. Case, spaces and punctuation don't matter, a plural counts, and so does the word inside a longer guess: "is it a creeper?" is right for creeper. A right guess is never shown to the others, so it gives nothing away. A guess within a letter or two of the word is kept from the others too, and only the one who said it is told it was close. Any other guess is heard by everyone as usual.

The first right guess ends the turn: two to four points to the guesser, more the sooner it came, and one to the painter. If nobody gets it before the turn's time is up, nobody scores and the word is said. Halfway through a turn the guessers are shown the first letter, and with a quarter of the time left a letter from the middle too, for words of five letters or more.

The painter can't say the word or anything close to it in chat; they're told to paint it instead. Only the painter can touch the easel, and nobody can break the stage. A canvas signed away mid-turn is put straight back, as painted, so the others can still see it.

After a short break with the last picture still up, the next player paints.

## Who paints

Players take turns in the order they arrived. Painting needs Pandorical on the player's client; a player without it is told so and guesses every turn. The game waits while there are fewer than two players inside, or nobody who can paint.

## Winning

Once everyone who can paint has painted as many times as the **Rounds** setting says, the player with the most points wins. If the arena's time runs out first, the most points wins then. Nobody wins a tie, or a game where nobody scored.

## Settings

On the Game tab of the arena editor, with Draw and guess chosen:

| Setting | What it does | Default |
|---|---|---|
| Turn length | How long the painter has to get the word guessed, 30 to 300 seconds | 90 seconds |
| Rounds | How many times each player paints, 1 to 10 | 2 |
| Words | How hard the words are: easy (creeper, bed, pickaxe), medium (anvil, nether portal) or hard (sniffer, respawn anchor) | Easy |

The starting preset is a flat patch of cherry grove two chunks across, in adventure mode with no fighting and no mobs, for thirty minutes.

The word lists are plain text in the jar, at `mc-paint/words/easy.txt`, `medium.txt` and `hard.txt`, a word or two to a line. A word is not given twice in one game until the list runs out.
