package io.groovebox.ui;

import javafx.scene.paint.Color;

/**
 * The groovebox's colours: a cream box, a green-on-black screen and amber pads. The box paints
 * with them and so do the scope and the engine diagram, wherever they are shown.
 */
public final class Look {
    public static final Color BODY = Color.web("#edeae2");
    public static final Color BODY_EDGE = Color.web("#c9c4b8");
    public static final Color ROOM = Color.web("#d9d5ca");
    public static final Color INK = Color.web("#2c2c2a");
    public static final Color QUIET_INK = Color.web("#888780");

    public static final Color SCREEN = Color.web("#1a221e");
    public static final Color SCREEN_ROW = Color.web("#202b26");
    public static final Color SCREEN_ROW_OTHER = Color.web("#1c2621");
    public static final Color SCREEN_TEXT = Color.web("#9fe1cb");
    public static final Color SCREEN_DIM = Color.web("#5f7a6e");
    public static final Color CELL_ON = Color.web("#5dcaa5");
    public static final Color CELL_SOFT = Color.web("#2f6b57");
    public static final Color CELL_OFF = Color.web("#222d28");
    public static final Color CELL_NOW = Color.web("#33493f");
    public static final Color PLAYHEAD = Color.web("#f0997b");

    public static final String PLAY = "#d85a30";
    public static final String PAD_HIT = "#fac775";
    public static final String PAD_STRONG = "#ef9f27";
    public static final String PAD_HELD = "#faeeda";
    public static final String PAD_EMPTY = "#f7f5ef";
    public static final String PAD_TEXT = "#633806";
    public static final String PAD_HELD_TEXT = "#ba7517";
    public static final String CHIP_ON = "#2c2c2a";
    public static final String CHIP_ON_TEXT = "#f1efe8";
    public static final String CHIP_OFF = "#d3d1c7";
    public static final String CHIP_OFF_TEXT = "#444441";

    private Look() {
    }

    public static String web(Color color) {
        return String.format("#%02x%02x%02x", Math.round(color.getRed() * 255),
                Math.round(color.getGreen() * 255), Math.round(color.getBlue() * 255));
    }
}
