package com.artlyrics.config;

import com.artlyrics.holiday.HolidayFinder;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

/** User settings, stored as JSON in {@code config/artlyrics.json}. */
public final class ArtlyricsConfig {
	private static final Logger LOGGER = LoggerFactory.getLogger("Artlyrics");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public enum DisplayMode {
		/** Lines are written onto the sky around you at a fixed height; terrain can cover them. */
		SKYWRITING,
		/** Lines hover near the crosshair, trail your view and are drawn over everything. */
		HOVER;

		public String translationKey() {
			return "artlyrics.mode." + name().toLowerCase(Locale.ROOT);
		}
	}

	/** How skywriting looks in the sky (drawn by the GPU). */
	public enum SkyLook {
		/** Letters made of light that glow into the sky and twinkle. */
		STARLIGHT,
		/** Soft, puffy trails like an aeroplane's skywriting, curling in the wind. */
		SMOKE,
		/** Bright tubes of colored light. */
		NEON,
		/** Just the words, softened, with a faint light. */
		CLEAN,
		/** Burning letters: flames lick up from them and sparks drift off. */
		EMBER,
		/** Letters of ice with frosted rims and glinting crystals. */
		FROST,
		/** Flowing bands of northern light, with curtains rising from the words. */
		AURORA,
		/** A broken screen in the sky: split colors and jumping slices. */
		GLITCH;

		public String translationKey() {
			return "artlyrics.sky_look." + name().toLowerCase(Locale.ROOT);
		}
	}

	public enum Animation {
		/** Words softly fade in. */
		FADE,
		/** Letters float up into place one after another. */
		RISE,
		/** Each word opens up bright and settles into the palette. */
		BLOOM,
		/** Letters are typed out in time with the singing. */
		TYPEWRITER,
		/** The whole line shows faintly and color sweeps along it. */
		SWEEP,
		/** Only the word being sung, large and centered. */
		SPOTLIGHT;

		public String translationKey() {
			return "artlyrics.animation." + name().toLowerCase(Locale.ROOT);
		}
	}

	/** How a finished line leaves. */
	public enum ExitStyle {
		FLOAT, FADE, SHRINK;

		public String translationKey() {
			return "artlyrics.exit." + name().toLowerCase(Locale.ROOT);
		}
	}

	public enum TextEffect {
		/** A soft halo in the text's own color. */
		GLOW,
		SHADOW,
		/** A dark outline around every letter, like glowing signs. */
		OUTLINE,
		NONE;

		public String translationKey() {
			return "artlyrics.effect." + name().toLowerCase(Locale.ROOT);
		}
	}

	/** Fonts. Everything but {@link #MINECRAFT} and {@link #PIXEL} is a bundled, smooth TrueType font. */
	public enum TextFont {
		MINECRAFT(null),
		/** Minecraft's own Unifont-based "uniform" font. */
		PIXEL(null),
		SOFT("soft"),
		BOLD("bold"),
		SCRIPT("script"),
		FANCY("fancy"),
		HANDWRITTEN("handwritten"),
		DECO("deco"),
		BUBBLY("bubbly"),
		TYPEWRITER("typewriter"),
		ROUNDED("rounded"),
		BRUSH("brush"),
		RETRO("retro"),
		ARCADE("arcade"),
		POSTER("poster"),
		CLASSIC("classic"),
		ELEGANT("elegant"),
		NOTES("notes");

		/** Name of the bundled font files under {@code assets/artlyrics/font}, or null for Minecraft fonts. */
		public final String bundled;

		TextFont(String bundled) {
			this.bundled = bundled;
		}

		public String translationKey() {
			return "artlyrics.font." + name().toLowerCase(Locale.ROOT);
		}
	}

	/** How much work the sky shader does per pixel. */
	public enum SkyDetail {
		LOW, MEDIUM, HIGH,
		/** Follows the frame rate: less detail when the game runs slowly. */
		AUTO;

		public String translationKey() {
			return "artlyrics.sky_detail." + name().toLowerCase(Locale.ROOT);
		}
	}

	/** How the song card looks. */
	public enum CardStyle {
		/** "Mini": a small pill with the cover and the line being sung, the current word highlighted. */
		PILL,
		/** "Compact": small cover, title, artist, progress and the lyric line. */
		COMPACT,
		/** "Expanded": a big player with a record and moving bars, and the lyrics before and after the line. */
		PLAYER,
		/** A cassette tape: the title on its label, reels that turn and wind the tape across as the song plays. */
		TAPE,
		/** An instant photo: the cover as the picture and the title and lyrics handwritten underneath. */
		POLAROID,
		/** A glowing neon sign in the song's colors, buzzing faintly. */
		NEON,
		/** A slim card with the song's waveform, lit up to where the song is and bouncing with the words. */
		WAVE;

		public String translationKey() {
			return "artlyrics.card_style." + name().toLowerCase(Locale.ROOT);
		}
	}

	/** Whether skywriting follows you when you turn away from it. */
	public enum SkyFollow {
		/** Lines stay where they were written. */
		OFF,
		/** Lines stay put while you look around near them and glide after you when you turn away. */
		SOFT,
		/** Lines always drift back in front of you. */
		ALWAYS;

		public String translationKey() {
			return "artlyrics.sky_follow." + name().toLowerCase(Locale.ROOT);
		}
	}

	/** Whose hits make the lyrics fall apart. */
	public enum HitFall {
		OFF, PLAYERS, ANYONE;

		public String translationKey() {
			return "artlyrics.hit_fall." + name().toLowerCase(Locale.ROOT);
		}
	}

	/** Designs of the armor display. */
	public enum ArmorHudStyle {
		/** A card with a bar and percentage for each piece. */
		CARD,
		/** A pill with the pieces side by side and a thin bar under each. */
		STRIP,
		/** Each piece in a ring that empties as it wears out. */
		RINGS,
		/** Just the items with what's left next to them. */
		MINIMAL;

		public String translationKey() {
			return "artlyrics.armor_style." + name().toLowerCase(Locale.ROOT);
		}
	}

	/** Color laid over the armor you wear. */
	public enum ArmorTint {
		NONE(0), SONG(0), AMETHYST(0xB98CFF), ROSE(0xFF8FB8), OCEAN(0x6FC3FF), MINT(0x7DFFC4), GOLD(0xFFD36B),
		EMBER(0xFF7A45), FROST(0xD8F3FF);

		public final int rgb;

		ArmorTint(int rgb) {
			this.rgb = rgb;
		}

		public String translationKey() {
			return "artlyrics.armor_tint." + name().toLowerCase(Locale.ROOT);
		}
	}

	/** When the FPS boost is on. */
	public enum Boost {
		OFF, FIGHTS, ALWAYS;

		public String translationKey() {
			return "artlyrics.boost." + name().toLowerCase(Locale.ROOT);
		}
	}

	/** Pieces of the HUD that can be placed with the layout editor (besides the song card and hover lyrics). */
	public enum Widget {
		ARMOR, STATS, KEYS, POTIONS;

		public String translationKey() {
			return "artlyrics.widget." + name().toLowerCase(Locale.ROOT);
		}
	}

	/** Where a HUD piece sits: x and y from 0 (left / top edge) to 1 (right / bottom edge), and its size. */
	public static final class Spot {
		public float x;
		public float y;
		public float scale = 1f;

		public Spot() {
		}

		public Spot(float x, float y) {
			this.x = x;
			this.y = y;
		}

		void sanitize(Spot fallback) {
			x = clamp(x, 0f, 1f, fallback.x);
			y = clamp(y, 0f, 1f, fallback.y);
			scale = clamp(scale, 0.5f, 2f, 1f);
		}
	}

	/** Which main menu the game opens with. */
	public enum MenuChoice {
		/** Ask every time the game starts. */
		ASK,
		/** The game's own main menu, as other mods (like Toad's Visuals) make it. */
		OTHER,
		/** Artlyrics' main menu: a live sky, what's playing and its lyrics. */
		ARTLYRICS;

		public String translationKey() {
			return "artlyrics.main_menu." + name().toLowerCase(Locale.ROOT);
		}
	}

	/** What's behind Artlyrics' main menu. */
	public enum MenuBackground {
		/** Minecraft's spinning panorama (a resource pack's, when one brings its own). */
		PANORAMA,
		/** One of Artlyrics' live skies ({@link #menuSky}). */
		SKY,
		/** The playing song's cover, huge and blurred (the panorama while there's none). */
		COVER,
		/** Soft lights in the menu's colors, drifting. */
		COLORS;

		public String translationKey() {
			return "artlyrics.menu_background." + name().toLowerCase(Locale.ROOT);
		}
	}

	/** Where the main menu's logo and buttons sit. */
	public enum MenuLayout {
		/** In the middle, as Minecraft has them; the lyrics underneath. */
		CENTER,
		/** On the left, with the lyrics beside them on the right. */
		LEFT,
		/** On the right, with the lyrics on the left. */
		RIGHT;

		public String translationKey() {
			return "artlyrics.menu_layout." + name().toLowerCase(Locale.ROOT);
		}
	}

	/** How the main menu's buttons look. */
	public enum MenuButtons {
		/** Smoked glass with a fine edge, lit in the menu's color when pointed at. */
		GLASS,
		/** Minecraft's own stone buttons. */
		CLASSIC,
		/** Just the words, with a soft bar and a line under them when pointed at. */
		CLEAR;

		public String translationKey() {
			return "artlyrics.menu_buttons." + name().toLowerCase(Locale.ROOT);
		}
	}

	/** The badge under the Minecraft logo. */
	public enum MenuBadge {
		ARTLYRICS, JAVA, NONE;

		public String translationKey() {
			return "artlyrics.menu_badge." + name().toLowerCase(Locale.ROOT);
		}
	}

	/** The tilted yellow line by the logo. */
	public enum MenuSplash {
		/** About the song playing (Minecraft's own while nothing plays). */
		SONG,
		/** Always Minecraft's own. */
		MINECRAFT,
		OFF;

		public String translationKey() {
			return "artlyrics.menu_splash." + name().toLowerCase(Locale.ROOT);
		}
	}

	/** The main menu's color: the song's, or a fixed one. */
	public enum MenuColor {
		SONG(-1), AMETHYST(0xB08CFF), OCEAN(0x5EC8F2), MINT(0x6EEFC0), EMBER(0xFF9459), ROSE(0xFF7FB2), GOLD(0xFFD25E), SNOW(0xF0F0F0);

		/** The color (RGB), or -1 for the song's. */
		public final int rgb;

		MenuColor(int rgb) {
			this.rgb = rgb;
		}

		public String translationKey() {
			return "artlyrics.menu_color." + name().toLowerCase(Locale.ROOT);
		}
	}

	/** How big the main menu's lyrics are. */
	public enum MenuLyricSize {
		SMALL(0.8f), NORMAL(1f), LARGE(1.3f);

		public final float factor;

		MenuLyricSize(float factor) {
			this.factor = factor;
		}

		public String translationKey() {
			return "artlyrics.menu_lyric_size." + name().toLowerCase(Locale.ROOT);
		}
	}

	/** Where the song card sits. */
	public enum CardCorner {
		TOP_LEFT, TOP_CENTER, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT,
		/** Wherever it was dragged to in the layout editor ({@link #cardX}, {@link #cardY}). */
		CUSTOM;

		public String translationKey() {
			return "artlyrics.corner." + name().toLowerCase(Locale.ROOT);
		}
	}

	// --- Lyrics -------------------------------------------------------------------------------------------
	public boolean enabled = true;
	public DisplayMode displayMode = DisplayMode.SKYWRITING;
	public SkyLook skyLook = SkyLook.STARLIGHT;
	public Animation animation = Animation.FADE;
	/** Multiplies how fast animations play (0.5 = slow and dreamy, 2 = snappy). */
	public float animationSpeed = 1.0f;
	public ExitStyle exitStyle = ExitStyle.FLOAT;
	/** How long a line stays after its last word, in seconds (it always leaves when the next line starts). */
	public float lingerSeconds = 2.5f;
	/** Shifts lyrics in time; positive shows them earlier. */
	public int offsetMs = 0;
	/** Show each line complete as soon as it starts, instead of word by word. */
	public boolean wholeLine = false;
	/** Dots that count down to the next line after a long break in the singing. */
	public boolean countdown = true;
	/** Show the next line faintly under the current one. */
	public boolean nextLinePreview = false;
	/** How visible the next-line preview is. */
	public float previewOpacity = 0.4f;

	// --- Look -----------------------------------------------------------------------------------------------
	public TextFont font = TextFont.SOFT;
	public LyricStyle style = LyricStyle.AMETHYST;
	public int customFrom = LyricStyle.CUSTOM.from;
	public int customTo = LyricStyle.CUSTOM.to;
	public int customAccent = LyricStyle.CUSTOM.accent;
	public TextEffect textEffect = TextEffect.GLOW;
	public float glowStrength = 0.6f;
	public boolean bold = false;
	public boolean italic = false;
	public boolean uppercase = false;
	public float opacity = 1.0f;
	/** Text size multiplier. */
	public float size = 1.0f;
	/** Longest row before a line wraps, in font pixels. */
	public int lineWidth = 200;

	// --- Placement ----------------------------------------------------------------------------------------
	/** Degrees above the horizon for skywriting. */
	public float skyHeight = 18f;
	/** Blocks away for skywriting; 0 picks a distance from the render distance. */
	public int skyDistance = 0;
	/** Place consecutive lines at slightly different spots. */
	public boolean scatter = true;
	/** Degrees per second that skywriting rises while shown. */
	public float driftSpeed = 0.25f;
	public boolean arc = false;
	public float arcAmount = 0.5f;
	public float hoverDistance = 4.0f;
	/** Degrees above the crosshair for hover mode. */
	public float hoverRaise = 9f;
	/** Degrees to the right (negative: left) of the crosshair for hover lyrics. */
	public float hoverSide = 0f;
	/** How quickly hovering lines catch up with your view. */
	public float followSpeed = 7f;
	/** Skywriting glides after you when you turn away, so it doesn't end up behind you. */
	public SkyFollow skyFollow = SkyFollow.SOFT;
	/** Hitting someone knocks the letters of the line out of the sky. */
	public HitFall hitFall = HitFall.ANYONE;

	// --- Song card ----------------------------------------------------------------------------------------
	public boolean songCard = true;
	/** A pop-up with the cover and title when a new song starts. */
	public boolean songToast = true;
	/** A soft glow around the screen's edges in the song's colors that brightens with every sung word. */
	public boolean ambientGlow = false;
	public float ambientStrength = 0.6f;
	public CardCorner cardCorner = CardCorner.TOP_LEFT;
	public float cardScale = 1.0f;
	public float cardOpacity = 0.75f;
	public CardStyle cardStyle = CardStyle.COMPACT;
	/** With the custom position: where the card is, from 0 (left / top edge) to 1 (right / bottom edge). */
	public float cardX = 0.02f;
	public float cardY = 0.03f;
	/** Player style: a record slides out from behind the cover and spins while the song plays. */
	public boolean cardVinyl = true;
	/** Player style: bars that dance along with the sung words. */
	public boolean cardVisualizer = true;
	public boolean cardArtist = true;
	public boolean cardProgress = true;
	public boolean cardNextLine = true;
	/** Show the song's cover picture (from the player, the covers folder or online). */
	public boolean cardCover = true;
	/** A bigger cover tile. */
	public boolean cardBigCover = false;
	/** Play animated covers (GIFs); off shows their first frame. */
	public boolean coverAnimate = true;
	/** Look covers up online (iTunes search) when the player doesn't share one. */
	public boolean coverOnline = true;

	// --- Armor --------------------------------------------------------------------------------------------------
	/** Shows your armor and how worn it is. */
	public boolean armorHud = false;
	public ArmorHudStyle armorStyle = ArmorHudStyle.CARD;
	/** Also show the items in your hands. */
	public boolean armorHands = true;
	public Spot armorSpot = new Spot(0.995f, 0.93f);
	/** A color over the armor you wear (only you see it). */
	public ArmorTint armorTint = ArmorTint.NONE;
	/** Your armor lights up as if in full light. */
	public boolean armorGlow = false;
	/** Your armor shimmers like enchanted armor. */
	public boolean armorShimmer = false;
	/** Your armor pulses with the words of the song. */
	public boolean armorMusic = false;
	/** Apply the armor look to other players too (only on your screen). */
	public boolean armorEveryone = false;

	// --- PvP ------------------------------------------------------------------------------------------------
	public Boost fpsBoost = Boost.OFF;
	/** What the boost turns down: Minecraft's particles, entity shadows and clouds, and Artlyrics' own effects. */
	public boolean boostParticles = true;
	public boolean boostShadows = true;
	public boolean boostClouds = true;
	public boolean boostArtlyrics = true;
	/** FPS, clicks per second and ping. */
	public boolean statsHud = false;
	public boolean statsFps = true;
	public boolean statsCps = true;
	public boolean statsPing = true;
	public Spot statsSpot = new Spot(0.99f, 0.01f);
	/** Movement keys and mouse buttons, lighting up as they're pressed. */
	public boolean keysHud = false;
	public Spot keysSpot = new Spot(0.01f, 0.42f);
	/** Active potion effects with the time they have left. */
	public boolean potionHud = false;
	public Spot potionSpot = new Spot(0.995f, 0.14f);
	/** How far the fire on screen is lowered when you burn (0 = Minecraft's, 1 = lowest). */
	public float fireLower = 0f;
	/** Size of the shield and totem in your hand. */
	public float shieldSize = 1f;
	/** Size of the totem that pops up when it saves you. */
	public float totemSize = 1f;
	/** In a fight the lyrics move out of the way and the sky dims. */
	public boolean fightMode = false;
	/** A fight lasts this long after the last hit given or taken. */
	public float fightSeconds = 6f;
	/** Minecraft settings to put back after a boost; set while the boost is on. */
	public BoostSaved boostSaved;

	/** Minecraft's own settings from before the FPS boost changed them. */
	public static final class BoostSaved {
		public String particles;
		public boolean shadows;
		public String clouds;
	}

	// --- Music ----------------------------------------------------------------------------------------------
	/** When several players are active, prefer the one whose name contains this ("" = any). */
	public String preferredPlayer = "spotify";
	/** Play / pause, previous and next in the menu (and their keys); with Spotify connected also like and playlists. */
	public boolean mediaControls = false;
	/** Client ID of the player's own Spotify app (from developer.spotify.com), for liking and playlists. */
	public String spotifyClientId = "";

	// --- Lyrics sources -------------------------------------------------------------------------------------
	/** Lyrics files in config/artlyrics/lyrics. */
	public boolean sourceFolder = true;
	public boolean sourceLrclib = true;
	public boolean sourceNetease = true;
	/** When a song only has lyrics without timestamps, spread them over the song instead of showing nothing. */
	public boolean estimateUnsynced = true;

	// --- Menu -------------------------------------------------------------------------------------------------
	/** Colors of this settings menu and the song card. */
	public enum MenuTheme {
		DARK, LIGHT, MIDNIGHT, GLASS, OCEAN, FOREST, SAKURA;

		public String translationKey() {
			return "artlyrics.menu_theme." + name().toLowerCase(Locale.ROOT);
		}
	}

	/** Color of the glow, outline or shadow around the lyrics. */
	public enum EffectColor {
		/** A lighter (glow) or darker (outline, shadow) version of each word's color. */
		AUTO, WHITE, BLACK, ACCENT;

		public String translationKey() {
			return "artlyrics.effect_color." + name().toLowerCase(Locale.ROOT);
		}
	}

	public MenuTheme menuTheme = MenuTheme.DARK;
	public EffectColor effectColor = EffectColor.AUTO;

	// --- Main menu --------------------------------------------------------------------------------------------
	public MenuChoice mainMenu = MenuChoice.ASK;
	/** The sky behind Artlyrics' main menu. */
	public com.artlyrics.sky.SkyTheme menuSky = com.artlyrics.sky.SkyTheme.VIOLET_CLOUDS;
	/** Music notes drifting up behind the menu. */
	public boolean menuNotes = true;
	/** Behind the main menu: the panorama, a live sky, the song's cover or soft colors. */
	public MenuBackground menuBackground = MenuBackground.PANORAMA;
	/** How much darker the background is drawn, 0 to 1. */
	public float menuDim = 0f;
	public MenuLayout menuLayout = MenuLayout.CENTER;
	public MenuButtons menuButtons = MenuButtons.GLASS;
	public MenuBadge menuBadge = MenuBadge.ARTLYRICS;
	public MenuSplash menuSplash = MenuSplash.SONG;
	public MenuColor menuColor = MenuColor.SONG;
	/** The song's lyrics on the menu. */
	public boolean menuLyrics = true;
	public MenuLyricSize menuLyricSize = MenuLyricSize.NORMAL;
	/** The next line, dimmed, under the one being sung. */
	public boolean menuNextLine = true;
	/** Specks of dust drifting through the light. */
	public boolean menuDust = true;
	/** The player's face and name in a corner. */
	public boolean menuProfile = true;
	/** The link to the other main menu in a corner. */
	public boolean menuSwitchLink = true;
	/** The time, in a corner. */
	public boolean menuClock = false;
	/** The Minecraft Realms button. */
	public boolean menuRealms = true;
	/** The fade up from black when the game has just started. */
	public boolean menuIntro = true;
	/** The lyrics in the game move with the bass and the beat. */
	public boolean beatLyrics = true;
	/** The main menu moves with the bass and the beat. */
	public boolean beatMenu = true;
	/** How much they move: 0.25 a little, 1 normal, 2 a lot. */
	public float beatStrength = 1f;
	/**
	 * Hear the computer's sound for the bass and the drums (only measured, never recorded or sent); when off, or
	 * where it can't be heard, the beat comes from the sung words.
	 */
	public boolean beatListen = true;
	/**
	 * The other main menus (mods and resource packs) there were when {@link #mainMenu} was last picked, so a new one
	 * brings the question back. Comma separated ids, e.g. {@code "mod:toadsvisuals,pack:file/Faithful.zip"}.
	 */
	public String menuSourcesSeen = "";

	// --- Sky ------------------------------------------------------------------------------------------------
	public com.artlyrics.sky.SkyTheme sky = com.artlyrics.sky.SkyTheme.NONE;
	/** Show the sky only at night (it fades in at dusk). */
	public boolean skyNightOnly = false;
	public float skyIntensity = 1.0f;
	/** How much detail the sky shader works out (more uses the graphics card harder). */
	public SkyDetail skyDetail = SkyDetail.AUTO;
	/** How fast the sky moves (0 = still). */
	public float skySpeed = 1.0f;
	public boolean skyStars = true;

	// --- Updates ------------------------------------------------------------------------------------------
	public enum UpdateMode {
		/** Download new versions by itself; they're used from the next start. */
		AUTOMATIC,
		/** Only say when there's a new version. */
		NOTIFY,
		OFF;

		public String translationKey() {
			return "artlyrics.updates." + name().toLowerCase(Locale.ROOT);
		}
	}

	public UpdateMode updates = UpdateMode.AUTOMATIC;
	/** GitHub repository ("owner/name") whose downloads folder has the mod's jars. */
	public String updateRepository = "artxylv-byte/lyrics-mod";
	/** Branches to look in; the newest version found in any of them is used. */
	public java.util.List<String> updateBranches = new java.util.ArrayList<>(
			java.util.List.of("main", "claude/minecraft-sky-lyric-mods-p1mjm2"));

	// --- Holidays -----------------------------------------------------------------------------------------
	public HolidayFinder.Mode holidays = HolidayFinder.Mode.SEASONS;
	/** Region code ("LV", "US", ...) or "auto" for the computer's region. */
	public String holidayRegion = "auto";
	/** Holiday colors for lyrics, the card and this menu. */
	public boolean holidayColors = true;
	/** Holiday decorations around the lyrics and on the card. */
	public boolean holidayDecorations = true;
	/** A holiday theme to try out now ("" = none). */
	public String holidayPreview = "";
	/** The holiday shown now; worked out by the mod, not saved. */
	public transient HolidayFinder.Active activeHoliday;

	private transient Path path;

	/** The palette in use, resolving {@link LyricStyle#CUSTOM} to the user's colors. */
	public Palette palette() {
		if (activeHoliday != null && holidayColors) {
			return activeHoliday.palette();
		}
		if (style == LyricStyle.CUSTOM) {
			return new Palette(customFrom & 0xFFFFFF, customTo & 0xFFFFFF, customAccent & 0xFFFFFF, false);
		}
		return style.palette();
	}

	/** Applies a look preset. */
	public void apply(Look look) {
		font = look.font;
		style = look.style;
		textEffect = look.effect;
		animation = look.animation;
		skyLook = look.skyLook;
		uppercase = look.uppercase;
		if (look.arc) {
			arc = true;
		}
	}

	public static ArtlyricsConfig load(Path path) {
		ArtlyricsConfig config = null;
		if (Files.exists(path)) {
			try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
				config = GSON.fromJson(reader, ArtlyricsConfig.class);
			} catch (IOException | JsonParseException e) {
				LOGGER.warn("[Artlyrics] Couldn't read {}, using defaults", path, e);
			}
		}
		if (config == null) {
			config = new ArtlyricsConfig();
		}
		config.path = path;
		config.sanitize();
		config.save();
		return config;
	}

	/** Puts every value back in range and replaces anything unknown (e.g. from older versions) with defaults. */
	public void sanitize() {
		ArtlyricsConfig d = new ArtlyricsConfig();
		if (displayMode == null) displayMode = d.displayMode;
		if (animation == null) animation = d.animation;
		if (exitStyle == null) exitStyle = d.exitStyle;
		if (font == null) font = d.font;
		if (style == null) style = d.style;
		if (textEffect == null) textEffect = d.textEffect;
		if (cardCorner == null) cardCorner = d.cardCorner;
		if (cardStyle == null) cardStyle = d.cardStyle;
		if (skyLook == null) skyLook = d.skyLook;
		if (preferredPlayer == null) preferredPlayer = d.preferredPlayer;
		if (spotifyClientId == null) spotifyClientId = "";
		if (holidays == null) holidays = d.holidays;
		if (updates == null) updates = d.updates;
		if (menuTheme == null) menuTheme = d.menuTheme;
		if (sky == null) sky = d.sky;
		if (skyDetail == null) skyDetail = d.skyDetail;
		skyIntensity = clamp(skyIntensity, 0.2f, 1f, d.skyIntensity);
		skySpeed = clamp(skySpeed, 0f, 2f, d.skySpeed);
		if (effectColor == null) effectColor = d.effectColor;
		if (updateRepository == null || !updateRepository.matches("[\\w.-]+/[\\w.-]+")) updateRepository = d.updateRepository;
		if (updateBranches == null || updateBranches.isEmpty()) updateBranches = d.updateBranches;
		updateBranches.removeIf(b -> b == null || b.isBlank());
		if (holidayRegion == null || holidayRegion.isBlank()) holidayRegion = d.holidayRegion;
		if (holidayPreview == null) holidayPreview = "";

		animationSpeed = clamp(animationSpeed, 0.5f, 2f, d.animationSpeed);
		lingerSeconds = clamp(lingerSeconds, 0.5f, 6f, d.lingerSeconds);
		offsetMs = Math.max(-5000, Math.min(5000, offsetMs));
		glowStrength = clamp(glowStrength, 0f, 1f, d.glowStrength);
		opacity = clamp(opacity, 0.2f, 1f, d.opacity);
		size = clamp(size, 0.5f, 2.5f, d.size);
		lineWidth = Math.max(100, Math.min(320, lineWidth));
		skyHeight = clamp(skyHeight, 5f, 60f, d.skyHeight);
		skyDistance = skyDistance <= 0 ? 0 : Math.max(16, Math.min(128, skyDistance));
		driftSpeed = clamp(driftSpeed, 0f, 1f, d.driftSpeed);
		arcAmount = clamp(arcAmount, 0f, 1f, d.arcAmount);
		hoverDistance = clamp(hoverDistance, 2f, 10f, d.hoverDistance);
		hoverRaise = clamp(hoverRaise, -30f, 35f, d.hoverRaise);
		hoverSide = clamp(hoverSide, -45f, 45f, d.hoverSide);
		cardX = clamp(cardX, 0f, 1f, d.cardX);
		cardY = clamp(cardY, 0f, 1f, d.cardY);
		followSpeed = clamp(followSpeed, 1f, 20f, d.followSpeed);
		if (skyFollow == null) skyFollow = d.skyFollow;
		if (hitFall == null) hitFall = d.hitFall;
		if (armorStyle == null) armorStyle = d.armorStyle;
		if (armorTint == null) armorTint = d.armorTint;
		if (fpsBoost == null) fpsBoost = d.fpsBoost;
		if (armorSpot == null) armorSpot = d.armorSpot;
		if (statsSpot == null) statsSpot = d.statsSpot;
		if (keysSpot == null) keysSpot = d.keysSpot;
		if (potionSpot == null) potionSpot = d.potionSpot;
		armorSpot.sanitize(d.armorSpot);
		statsSpot.sanitize(d.statsSpot);
		keysSpot.sanitize(d.keysSpot);
		potionSpot.sanitize(d.potionSpot);
		fireLower = clamp(fireLower, 0f, 1f, d.fireLower);
		shieldSize = clamp(shieldSize, 0.4f, 1f, d.shieldSize);
		totemSize = clamp(totemSize, 0.2f, 1f, d.totemSize);
		fightSeconds = clamp(fightSeconds, 2f, 20f, d.fightSeconds);
		ambientStrength = clamp(ambientStrength, 0.1f, 1f, d.ambientStrength);
		if (mainMenu == null) mainMenu = d.mainMenu;
		if (menuBackground == null) menuBackground = d.menuBackground;
		menuDim = clamp(menuDim, 0f, 0.9f, d.menuDim);
		beatStrength = clamp(beatStrength, 0.25f, 2f, d.beatStrength);
		if (menuLayout == null) menuLayout = d.menuLayout;
		if (menuButtons == null) menuButtons = d.menuButtons;
		if (menuBadge == null) menuBadge = d.menuBadge;
		if (menuSplash == null) menuSplash = d.menuSplash;
		if (menuColor == null) menuColor = d.menuColor;
		if (menuLyricSize == null) menuLyricSize = d.menuLyricSize;
		if (menuSourcesSeen == null) menuSourcesSeen = "";
		if (menuSky == null || menuSky == com.artlyrics.sky.SkyTheme.NONE) menuSky = d.menuSky;
		cardScale = clamp(cardScale, 0.6f, 1.6f, d.cardScale);
		cardOpacity = clamp(cardOpacity, 0.2f, 1f, d.cardOpacity);
		previewOpacity = clamp(previewOpacity, 0.15f, 0.8f, d.previewOpacity);
	}

	public void save() {
		if (path == null) {
			return;
		}
		sanitize();
		try {
			Files.createDirectories(path.getParent());
			Path tmp = path.resolveSibling(path.getFileName() + ".tmp");
			try (Writer writer = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
				GSON.toJson(this, writer);
			}
			try {
				Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
			}
		} catch (IOException e) {
			LOGGER.warn("[Artlyrics] Couldn't save {}", path, e);
		}
	}

	/** Where a HUD piece is placed. */
	public Spot spot(Widget widget) {
		return switch (widget) {
			case ARMOR -> armorSpot;
			case STATS -> statsSpot;
			case KEYS -> keysSpot;
			case POTIONS -> potionSpot;
		};
	}

	public boolean shows(Widget widget) {
		return switch (widget) {
			case ARMOR -> armorHud;
			case STATS -> statsHud;
			case KEYS -> keysHud;
			case POTIONS -> potionHud;
		};
	}

	private static float clamp(float v, float min, float max, float fallback) {
		if (!Float.isFinite(v)) {
			return fallback;
		}
		return Math.max(min, Math.min(max, v));
	}
}
