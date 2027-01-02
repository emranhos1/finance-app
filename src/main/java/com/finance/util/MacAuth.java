package com.finance.util;

import javafx.animation.TranslateTransition;
import javafx.application.Platform;
import javafx.css.PseudoClass;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.util.ArrayList;

/**
 * Login, Register and Reset Password in the Mac theme. The FXML stays the one shared layout; this only rearranges it
 * (labels above the fields), as in the "Mac app" design. Styles: ".mac-auth" in mac.css.
 */
public final class MacAuth {
    /** Width of the Mac Login window. */
    public static final double LOGIN_WIDTH = 400;

    private static final double FLOAT_ROOM = 8;
    private static final PseudoClass ACTIVE = PseudoClass.getPseudoClass("active");

    private MacAuth() {}

    public static void login(VBox card) {
        card.getStyleClass().add("mac-auth");
        startUnfocused(card);
        for (Node row : new ArrayList<>(card.getChildren())) {
            // only the field rows are stacked; Login and Register stay side by side
            if (!(row instanceof HBox) || !(((HBox) row).getChildren().get(0) instanceof Label)) continue;
            VBox column = new VBox(4);
            column.getChildren().setAll(new ArrayList<>(((HBox) row).getChildren()));
            floatLabels(column);
            card.getChildren().set(card.getChildren().indexOf(row), column);
        }
    }

    public static void register(VBox form) {
        form(form);
        floatLabels(form);
    }

    public static void resetPassword(VBox form, TextField username, Button findAccount, VBox resetBox) {
        form(form);
        form.setSpacing(10);
        // the username takes the full row; Find Account goes to the bottom row, beside Cancel
        HBox row = (HBox) username.getParent();
        int at = form.getChildren().indexOf(row);
        row.getChildren().clear();
        form.getChildren().set(at, username);
        floatLabels(form); // only now is the username beside its label
        // once the account is found, Reset Password takes its place; editing the username brings it back
        HBox buttons = (HBox) form.getChildren().get(form.getChildren().size() - 1);
        findAccount.setPrefWidth(150);
        findAccount.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(findAccount, Priority.ALWAYS);
        findAccount.visibleProperty().bind(resetBox.visibleProperty().not());
        findAccount.managedProperty().bind(findAccount.visibleProperty());
        buttons.getChildren().add(0, findAccount);
        username.textProperty().addListener((o, a, b) -> {
            resetBox.setVisible(false);
            resetBox.setManaged(false);
        });
        resetBox.setSpacing(6);
        resetBox.getChildren().add(0, new Separator());
        floatLabels(resetBox);
    }

    /**
     * Turns each "label, field" pair into a floating label: the label rests inside the box as its placeholder, slides
     * onto its top-left border on focus, and comes back if the field is left empty. The box has no other hint text.
     */
    private static void floatLabels(Pane container) {
        for (int i = 0; i + 1 < container.getChildren().size(); i++) {
            Node first = container.getChildren().get(i);
            Node second = container.getChildren().get(i + 1);
            if (first instanceof Label && second instanceof TextInputControl) {
                // take both out first: moving a node into the new box removes it from here by itself
                container.getChildren().remove(i, i + 2);
                container.getChildren().add(i, floating((Label) first, (TextInputControl) second));
            }
        }
    }

    /** Gives one field already on a white card or popup the Login screen's floating label; its prompt is the label. */
    public static void floatInPlace(TextInputControl field) {
        Pane parent = (Pane) field.getParent();
        int at = parent.getChildren().indexOf(field);
        Label label = new Label(field.getPromptText());
        parent.getChildren().remove(at);
        StackPane box = floating(label, field);
        box.getStyleClass().add("on-white");
        HBox.setHgrow(box, HBox.getHgrow(field));
        parent.getChildren().add(at, box);
    }

    private static StackPane floating(Label label, TextInputControl field) {
        field.setPromptText("");
        field.setMaxWidth(Double.MAX_VALUE);
        label.getStyleClass().add("float-label");
        label.setMouseTransparent(true); // a click on the label goes into the field
        StackPane box = new StackPane(field, label);
        box.getStyleClass().add("float-box");
        box.setPadding(new Insets(FLOAT_ROOM, 0, 0, 0)); // room for the upper half of the label when it sits on the border
        StackPane.setAlignment(label, Pos.CENTER_LEFT);
        label.setTranslateX(5);
        TranslateTransition slide = new TranslateTransition(Duration.millis(150), label);
        Runnable update = () -> {
            boolean up = field.isFocused() || !field.getText().isEmpty();
            if (up == label.getStyleClass().contains("floated")) return;
            if (up) label.getStyleClass().add("floated");
            else label.getStyleClass().remove("floated");
            slide.stop();
            slide.setToX(5);
            slide.setToY(up ? -field.getHeight() / 2 : 0); // centred on the top border
            slide.play();
        };
        field.focusedProperty().addListener((o, a, focused) -> {
            label.pseudoClassStateChanged(ACTIVE, focused); // teal label while the cursor is in the field
            update.run();
        });
        field.textProperty().addListener((o, a, b) -> update.run());
        // a popup may focus the field before it is laid out (height 0): place the label again once the height is known
        field.heightProperty().addListener((o, a, height) -> {
            if (!label.getStyleClass().contains("floated")) return;
            slide.stop();
            label.setTranslateY(-height.doubleValue() / 2);
        });
        return box;
    }

    /** No field has the cursor when the window opens, so every label starts as a placeholder. */
    private static void startUnfocused(Pane root) {
        root.setFocusTraversable(false);
        root.sceneProperty().addListener((o, a, scene) -> {
            if (scene != null) Platform.runLater(() -> Platform.runLater(root::requestFocus));
        });
        if (root.getScene() != null) Platform.runLater(root::requestFocus);
    }

    private static void form(VBox form) {
        form.getStyleClass().add("mac-auth");
        form.setStyle("-fx-padding: 20 28 24 28;");
        startUnfocused(form);
    }
}
