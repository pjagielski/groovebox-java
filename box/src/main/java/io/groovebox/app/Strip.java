package io.groovebox.app;

import io.groovebox.ui.Look;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import javafx.css.PseudoClass;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.DoubleConsumer;

/** An effect card played while held, optionally with a lock to keep its setting after release. */
final class Strip {
    static final double HEIGHT = 46;
    private static final double OFF = -1;
    private final String name;
    private List<String> zones;
    private final DoubleConsumer onChange;
    private final boolean lockable;
    private final VBox card;
    private final Label title;
    private final HBox header;
    private final Label state = new Label("OFF");
    private final ToggleButton lock = new ToggleButton("Lock");
    private final List<Button> buttons = new ArrayList<>();
    private final Slider slider;
    private final double neutral;
    private double active = OFF;
    private double chosen;
    private Node heldControl;
    private boolean updating;
    private boolean compact;

    static Strip zones(String name, List<String> zones, double width, DoubleConsumer onChange) {
        return new Strip(name, List.copyOf(zones), width, true, onChange);
    }

    static Strip momentaryZones(String name, List<String> zones, double width, DoubleConsumer onChange) {
        return new Strip(name, List.copyOf(zones), width, false, onChange);
    }

    static Strip continuous(String name, double width, DoubleConsumer onChange) {
        return new Strip(name, List.of(), width, true, onChange);
    }

    private Strip(String name, List<String> zones, double width, boolean lockable, DoubleConsumer onChange) {
        this.name = name; this.zones = zones; this.onChange = onChange;
        this.lockable = lockable;
        neutral = name.equals("Filter") ? 0.5 : 0; chosen = neutral;
        String id = name.toLowerCase(Locale.ROOT).replace(' ', '-');
        title = new Label(name);
        title.setStyle("-fx-font-size: 12px; -fx-text-fill: " + Look.web(Look.INK) + ";");
        state.setStyle("-fx-font: 10px Consolas; -fx-text-fill: #66685e;");
        lock.setId("fx-lock-" + id); lock.setAccessibleText("Lock " + name);
        lock.getStyleClass().add("fx-lock");
        lock.setOnAction(event -> { if (lock.isSelected()) choose(chosen); else if (heldControl == null) choose(OFF); });
        header = new HBox(8, title, spacer(), state); header.setAlignment(Pos.CENTER_LEFT);
        if (lockable) header.getChildren().add(lock);
        card = new VBox(5, header); card.setPadding(new Insets(7, 11, 7, 11));
        card.setId("fx-" + id); card.getStyleClass().add("fx-card");
        card.setMinWidth(0); card.setPrefWidth(width); card.setMaxWidth(Double.MAX_VALUE);
        card.setMinHeight(72); card.setPrefHeight(72); card.setMaxHeight(72);
        HBox.setHgrow(card, Priority.ALWAYS);
        if (zones.isEmpty()) {
            slider = new Slider(0, 1, neutral); slider.setBlockIncrement(0.025);
            slider.setId("fx-slider-" + id); slider.setAccessibleText("Global " + name);
            slider.getStyleClass().add("fx-slider");
            if (name.equals("Filter")) slider.getStyleClass().add("fx-filter-slider");
            slider.setPrefHeight(18); slider.setMinHeight(18); slider.setMaxHeight(18);
            slider.valueProperty().addListener((obs, was, value) -> {
                if (updating) return;
                chosen = value.doubleValue();
                if (heldControl != null || lock.isSelected()) choose(chosen);
                paintSlider();
            });
            hold(slider, () -> choose(slider.getValue()));
            HBox guide = name.equals("Filter")
                    ? new HBox(caption("LOW PASS"), spacer(), caption("OFF"), spacer(), caption("HIGH PASS"))
                    : new HBox(caption("DRY"), spacer(), caption(name.equals("Dub") ? "FEEDBACK" : "VOWEL"));
            card.getChildren().addAll(slider, guide);
        } else {
            slider = null;
            HBox row = new HBox(4);
            for (int i = 0; i < zones.size(); i++) {
                int zone = i;
                Button button = new Button(zones.get(i));
                button.setId("fx-" + id + "-zone-" + i);
                button.setAccessibleText(name + " " + zones.get(i));
                button.getStyleClass().add("fx-zone");
                button.setMinWidth(0); button.setMaxWidth(Double.MAX_VALUE); HBox.setHgrow(button, Priority.ALWAYS);
                hold(button, () -> perform(zone));
                buttons.add(button); row.getChildren().add(button);
            }
            card.getChildren().add(row);
        }
        card.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
            if (lockable && event.getButton() == MouseButton.SECONDARY) {
                lock.setSelected(!lock.isSelected()); choose(lock.isSelected() ? chosen : OFF); event.consume();
            }
        });
        // The lock consumes the press, so its drag and release must not reach SliderSkin:
        // the skin has no drag origin for this gesture and would dereference null.
        card.addEventFilter(MouseEvent.MOUSE_DRAGGED, event -> {
            if (event.isSecondaryButtonDown() || event.getButton() == MouseButton.SECONDARY) event.consume();
        });
        card.addEventFilter(MouseEvent.MOUSE_RELEASED, event -> {
            if (event.getButton() == MouseButton.SECONDARY) event.consume();
        });
    }

    Node node() { return card; }

    void addHeaderControl(Node control) {
        header.getChildren().add(2, control);
    }

    /** Switches the choices shown on the same pads. The previous gesture belongs to the old choices. */
    void setZoneLabels(List<String> labels) {
        if (labels.size() != buttons.size()) {
            throw new IllegalArgumentException("Each pad needs a label");
        }
        release();
        zones = List.copyOf(labels);
        for (int i = 0; i < buttons.size(); i++) {
            Button button = buttons.get(i);
            button.setText(zones.get(i));
            button.setAccessibleText(name + " " + zones.get(i));
        }
    }

    /** A single compact row beside the XY pad, using the same gesture and lock behavior. */
    Node compact() {
        if (compact) return card;
        compact = true;
        Node control = card.getChildren().get(1);
        header.getChildren().clear(); card.getChildren().clear();
        if (slider != null) {
            Label direction = new Label("DRY ↔ VOWEL");
            direction.setMouseTransparent(true);
            direction.setStyle("-fx-font: 9px Consolas; -fx-text-fill: #a6c5b5;");
            control = new StackPane(control, direction);
        }
        title.setMinWidth(76); state.setMinWidth(40); lock.setMinWidth(30);
        if (control instanceof Region region) region.setMinWidth(0);
        HBox.setHgrow(control, Priority.ALWAYS);
        HBox line = new HBox(6, title, control, state); line.setAlignment(Pos.CENTER_LEFT);
        if (lockable) {
            line.getChildren().add(lock);
        } else {
            Region lockSpace = new Region();
            lockSpace.setMinWidth(lock.getMinWidth());
            line.getChildren().add(lockSpace);
        }
        card.getChildren().add(line); card.getStyleClass().add("fx-compact");
        card.setPadding(Insets.EMPTY);
        card.setMinHeight(28); card.setPrefHeight(28); card.setMaxHeight(28);
        return card;
    }

    /** Stop and Release FX clear locks as well as the held effects. */
    void release() { heldControl = null; lock.setSelected(false); chosen = neutral; choose(OFF); }

    void perform(int zone) {
        chosen = zone;
        if (active != zone) choose(zone);
    }

    private void hold(Node control, Runnable start) {
        control.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
            if (event.getButton() == MouseButton.PRIMARY) { heldControl = control; start.run(); }
        });
        control.addEventFilter(MouseEvent.MOUSE_RELEASED, event -> {
            if (event.getButton() == MouseButton.PRIMARY) endHold(control);
        });
        control.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER || control instanceof Slider
                    && List.of(KeyCode.LEFT, KeyCode.RIGHT, KeyCode.HOME, KeyCode.END).contains(event.getCode())) {
                heldControl = control; start.run();
            }
        });
        control.addEventFilter(KeyEvent.KEY_RELEASED, event -> endHold(control));
        control.focusedProperty().addListener((obs, was, focused) -> { if (!focused) endHold(control); });
    }

    private void endHold(Node control) {
        if (heldControl != control) return;
        heldControl = null;
        if (!lock.isSelected()) choose(OFF);
    }

    private void choose(double value) {
        if (active != value) { active = value; onChange.accept(value); }
        boolean sounding = value >= 0 && (!zones.isEmpty() || (name.equals("Filter") ? value != neutral : value > 0));
        state.setText(!sounding ? "OFF" : zones.isEmpty() ? Math.round(value * 100) + "%" : zones.get((int) value));
        card.pseudoClassStateChanged(PseudoClass.getPseudoClass("active"), sounding);
        for (int i = 0; i < buttons.size(); i++) buttons.get(i).pseudoClassStateChanged(PseudoClass.getPseudoClass("active"), value == i);
        if (slider != null) {
            updating = true;
            try { slider.setValue(value < 0 ? neutral : value); } finally { updating = false; }
            paintSlider();
        }
    }

    private void paintSlider() {
        Node track = slider.lookup(".track");
        if (track != null) {
            double percent = slider.getValue() * 100;
            String fill = compact ? "#335c49" : "#db5830", background = compact ? "#1a221e" : "#eeeeed";
            track.setStyle("-fx-background-color: linear-gradient(to right, " + fill + " 0%, " + fill + " " + percent
                    + "%, " + background + " " + percent + "%, " + background + " 100%);");
        }
    }

    private static Region spacer() { Region space = new Region(); HBox.setHgrow(space, Priority.ALWAYS); return space; }
    private static Label caption(String text) {
        Label label = new Label(text); label.setStyle("-fx-font: 9px Consolas; -fx-text-fill: #72746b;"); return label;
    }
}
