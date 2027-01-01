package com.finance.util;

import javafx.animation.Animation;
import javafx.animation.Interpolator;
import javafx.animation.TranslateTransition;
import javafx.scene.control.Label;
import javafx.scene.layout.Pane;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;

/** Footer with the developer's details: one line that moves from right to left and stops under the mouse. */
public class MarqueeFooter extends Pane {
    private static final String TEXT = "Md. Emran Hossain   •   Senior Software Engineer   •   "
            + "emranhos1@gmail.com   •   01670932273   •   emranhos1blog.wordpress.com";
    private static final double PIXELS_PER_SECOND = 45;

    private final Label line = new Label(TEXT);
    private final TranslateTransition move = new TranslateTransition();

    public MarqueeFooter() {
        getStyleClass().add("marquee-footer");
        line.getStyleClass().add("marquee-text");
        getChildren().add(line);
        setMinWidth(0);
        setPrefWidth(0); // the long line must not make the page wider

        Rectangle clip = new Rectangle();
        clip.widthProperty().bind(widthProperty());
        clip.heightProperty().bind(heightProperty());
        setClip(clip);

        move.setNode(line);
        move.setInterpolator(Interpolator.LINEAR);
        move.setCycleCount(Animation.INDEFINITE);
        widthProperty().addListener((o, a, b) -> restart());
        line.widthProperty().addListener((o, a, b) -> restart());
        sceneProperty().addListener((o, a, scene) -> { if (scene == null) move.stop(); else restart(); });
        setOnMouseEntered(e -> move.pause());
        setOnMouseExited(e -> move.play());
    }

    @Override
    protected void layoutChildren() {
        super.layoutChildren();
        line.relocate(0, (getHeight() - line.getHeight()) / 2);
    }

    private void restart() {
        move.stop();
        if (getScene() == null || getWidth() <= 0 || line.getWidth() <= 0) return;
        move.setFromX(getWidth());
        move.setToX(-line.getWidth());
        move.setDuration(Duration.seconds((getWidth() + line.getWidth()) / PIXELS_PER_SECOND));
        move.playFromStart();
    }
}
