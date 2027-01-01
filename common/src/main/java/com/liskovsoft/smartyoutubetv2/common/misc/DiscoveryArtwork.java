package com.liskovsoft.smartyoutubetv2.common.misc;

/** Local artwork for region and ranking folders, in the TV card's 200 × 110 coordinates. */
public final class DiscoveryArtwork {
    private static final int[] OCEAN = {0xff102747, 0xff007f99};
    private static final int[] BERRY = {0xff401937, 0xffc13665};
    private static final int[] IRIS = {0xff211c50, 0xff6354c4};
    private static final int[] SUNSET = {0xff492336, 0xffc45632};
    private static final int[] FOREST = {0xff103039, 0xff008568};
    private static final int[] SKY = {0xff142954, 0xff2672cc};
    private static final int GOLD = 0xffffce68;
    private static final int MINT = 0xff86fff0;
    private static final int HALO = 0x20ffffff;
    private static final int WHITE = 0xffffffff;
    private static final int X = 156, Y = 55, RADIUS = 32;
    public static final int WIDTH = 200, HEIGHT = 110, INSET = 16, TITLE = 26;
    public static final int LABEL_WIDTH = X - RADIUS - INSET;

    public final String label;
    public final int startColor, endColor;
    private final boolean ranking;
    private final float dotX, dotY;

    public static DiscoveryArtwork forFolder(String id, String title, String group) {
        if (id == null || title == null) return null;
        boolean ranking = id.startsWith("discovery:rank:");
        if (!ranking && !id.startsWith("discovery:region:")) return null;
        return new DiscoveryArtwork(title, palette(group), ranking, id.hashCode());
    }

    private static int[] palette(String group) {
        if (group == null) return SKY;
        switch (group) {
            case "知識與科技":
            case "知識與生活排行": return OCEAN;
            case "創作與娛樂":
            case "創作與娛樂排行": return BERRY;
            case "番劇與影劇":
            case "全站與影劇排行": return IRIS;
            case "生活與興趣": return SUNSET;
            case "運動與戶外": return FOREST;
            default: return SKY;
        }
    }

    private DiscoveryArtwork(String title, int[] colors, boolean ranking, int seed) {
        label = title.replace("（AI）", "");
        startColor = colors[0];
        endColor = colors[1];
        this.ranking = ranking;
        // Keep the satellite above or below the title and away from the cropped edge.
        double angle = Math.toRadians((seed < 0 ? -1 : 1) * (36 + Math.abs(seed % 108)));
        dotX = X + 44 * (float) Math.cos(angle);
        dotY = Y + 44 * (float) Math.sin(angle);
    }

    public interface Shapes {
        void circle(int color, float x, float y, float radius, boolean outline);
        void roundRect(int color, float x, float y, float width, float height, float radius);
    }

    public void drawIcon(Shapes shapes) {
        shapes.circle(HALO, X, Y, RADIUS, false);
        shapes.circle(HALO, X, Y, 44, true);
        shapes.circle(HALO, X, Y, 56, true);
        if (ranking) {
            shapes.roundRect(WHITE, X - 16, Y, 8, 12, 2);
            shapes.roundRect(WHITE, X + 8, Y + 4, 8, 8, 2);
            shapes.roundRect(GOLD, X - 4, Y - 12, 8, 24, 2);
        } else {
            shapes.roundRect(WHITE, X - 14, Y - 14, 12, 12, 2);
            shapes.roundRect(WHITE, X - 14, Y + 2, 12, 12, 2);
            shapes.roundRect(WHITE, X + 2, Y + 2, 12, 12, 2);
            shapes.circle(MINT, X + 8, Y - 8, 6, false);
        }
        shapes.circle(ranking ? GOLD : MINT, dotX, dotY, 4, false);
    }
}
