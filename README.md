# MC Paint

<a href="https://fatlard1993.github.io/ender-index/mod/github/fatlard1993/mc-paint"><img src="https://fatlard1993.github.io/ender-index/badge.svg" alt="Get it on ender index"></a>

Paint by hand: set up an easel, put dye on its palette, stretch a canvas across it, and paint. Sign what you made and it comes off the easel as a painting you can hang on any wall.

![A canvas standing painted on its easel: sky, sun, hills and water](screenshots/easel.jpg)

## Painting

1. **Craft an easel** and place it. It stands two blocks tall and turns to face you, to the nearest eighth of a turn, the way an armor stand does.
2. **Put dye on the palette**: right-click the easel with any dye. Each dye is enough paint for 128 cells, half a one-block canvas, and the palette holds up to three of each colour. Hold right-click to keep adding.
3. **Put a canvas on it**: right-click with a canvas and choose a size, wide by tall: 1 × 1, 2 × 1, 1 × 2, 2 × 2, 3 × 3, 4 × 2, 4 × 3 or 4 × 4 blocks. Every block of canvas is 16 × 16 cells, the resolution of the game's own textures.
4. **Paint**: right-click the easel with an empty hand. Pick a colour from the palette, pick a brush from 1 to 4 cells wide, and drag across the canvas. Right-click the canvas to pick up the colour under the pointer. One player paints at an easel at a time.

**Sign** asks for a title, then pops the canvas off the easel as a painting named for it. Right-click a wall with a signed painting to hang it, and put a signed painting on an easel holding a blank canvas to copy it.

## Recipes

- **Easel**: a stick over a wooden slab between two sticks, with two sticks for legs.
- **Canvas**: five paper in a plus, with a stick in each corner. One is also among the curios a wandering trader may bring, first in his list, for an emerald.

## Draw and guess

With [PvP Dimensions](https://github.com/fatlard1993/pvp-dimensions) installed, the easel has a party game. Players take turns painting a secret word on an easel on a small stage while everyone else guesses it in chat. The first right guess scores for the guesser and the painter, and after everyone has painted, the most points wins. An admin makes a preset of it under **From other mods**.

## Learn more

- [The palette, the canvas and signing](docs/the-palette.md): the painting screen, mixing colours, how paint drains, how a canvas stands on the easel, and Leave and Sign.
- [Hanging, breaking an easel, and copies](docs/hanging-and-copies.md): hanging a painting and taking it down, what Block Tip calls it, what comes back from a broken easel, and numbered copies.
- [Draw and guess](docs/draw-and-guess.md): a turn, how guesses are judged, scoring, and the game's settings.

## For server owners

### Pandorical

MC Paint runs server-side, with [Fabric API](https://modrinth.com/mod/fabric-api), and [Pandorical](https://github.com/fatlard1993/pandorical) is required: the server will not load this mod without it. Pandorical syncs the easel and items to connecting clients, and draws the canvas size and painting screens. [PvP Dimensions](https://github.com/fatlard1993/pvp-dimensions), where installed, plays Draw and guess.

Players need Pandorical on their own game as well: a server running it turns away a Java game without it. Putting a canvas on an easel, painting, and seeing a canvas stand there all go through it. Paintings on walls are maps in invisible item frames, which every client already knows how to draw.

### Mods that do the same job

Joy of Painting paints on canvases too. It is listed as a conflict in this mod's manifest, so the loader says so at startup.

### Development

Installing is in [DEVELOPMENT.md](DEVELOPMENT.md).

### License

MIT, see [LICENSE](LICENSE).
