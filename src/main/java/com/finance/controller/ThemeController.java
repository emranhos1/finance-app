package com.finance.controller;

import com.finance.theme.ThemeManager;
import com.finance.theme.ThemeManager.Theme;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.springframework.stereotype.Controller;

/** The Theme tab: one card per theme, a click applies it. */
@Controller
public class ThemeController {

    @FXML
    private FlowPane themeCardsPane;

    @FXML
    public void initialize() {
        showCards();
    }

    private void showCards() {
        themeCardsPane.getChildren().clear();
        Theme current = ThemeManager.getCurrent();
        for (Theme theme : Theme.values()) {
            themeCardsPane.getChildren().add(buildCard(theme, theme == current));
        }
    }

    private VBox buildCard(Theme theme, boolean selected) {
        Label name = new Label(theme.getDisplayName());
        name.getStyleClass().add("theme-card-name");
        Label desc = new Label(theme.getDescription());
        desc.getStyleClass().add("theme-card-desc");
        desc.setWrapText(true);
        Label state = new Label(selected ? "In use" : "Click to use");
        state.getStyleClass().add(selected ? "theme-card-check" : "theme-card-desc");

        VBox card = new VBox(8, preview(theme), name, desc, state);
        card.getStyleClass().add("theme-card");
        if (selected) card.getStyleClass().add("theme-card-selected");
        card.setPrefWidth(250);
        if (com.finance.util.MacPage.active()) {
            themeCardsPane.setHgap(14);
            themeCardsPane.setVgap(14);
            applyMacLook(card, theme, selected);
        }
        card.setOnMouseClicked(e -> {
            ThemeManager.setTheme(theme);
            showCards();
        });
        return card;
    }

    /** Mac theme (4.9, design Mac_Theme): three cards in a row, the picture as wide as the card. */
    private void applyMacLook(VBox card, Theme theme, boolean selected) {
        card.getChildren().set(0, widePreview(theme));
        card.setSpacing(12);
        javafx.beans.binding.DoubleBinding third = javafx.beans.binding.Bindings.createDoubleBinding(
                () -> Math.max(220, Math.floor((themeCardsPane.getWidth() - 2 * 14) / 3)), themeCardsPane.widthProperty());
        card.minWidthProperty().bind(third);
        card.prefWidthProperty().bind(third);
        card.maxWidthProperty().bind(third);
        if (!selected) card.getChildren().get(card.getChildren().size() - 1).getStyleClass().setAll("label", "theme-card-use");
    }

    private HBox widePreview(Theme theme) {
        Region sidebar = block(theme.getSidebarColor(), 36, 102);
        Region accent = block(theme.getAccentColor(), 56, 8);
        HBox tiles = new HBox(8);
        for (int i = 0; i < 2; i++) {
            Region tile = new Region();
            tile.setStyle("-fx-background-color: " + theme.getSurfaceColor()
                    + "; -fx-background-radius: 6; -fx-border-color: #dbeceb; -fx-border-radius: 6;");
            HBox.setHgrow(tile, javafx.scene.layout.Priority.ALWAYS);
            tiles.getChildren().add(tile);
        }
        VBox.setVgrow(tiles, javafx.scene.layout.Priority.ALWAYS);
        VBox page = new VBox(8, accent, tiles);
        page.setStyle("-fx-padding: 10; -fx-background-color: " + theme.getPageColor() + ";");
        HBox.setHgrow(page, javafx.scene.layout.Priority.ALWAYS);
        HBox box = new HBox(sidebar, page);
        box.setStyle("-fx-border-color: #0000001f;");
        box.setMinHeight(104);
        box.setMaxHeight(104);
        return box;
    }

    /** A small picture of the theme: sidebar strip, page with a card and an accent bar. */
    private HBox preview(Theme theme) {
        Region sidebar = block(theme.getSidebarColor(), 38, 112);
        sidebar.setStyle("-fx-background-color: " + theme.getSidebarColor() + ";");

        Region card = block(theme.getSurfaceColor(), 90, 38);
        Region accent = block(theme.getAccentColor(), 60, 10);
        Region card2 = block(theme.getSurfaceColor(), 90, 28);
        VBox pageContent = new VBox(8, accent, card, card2);
        pageContent.setAlignment(Pos.TOP_LEFT);
        pageContent.setStyle("-fx-padding: 10; -fx-background-color: " + theme.getPageColor() + ";");
        pageContent.setMinSize(180, 112);
        pageContent.setPrefSize(180, 112);
        pageContent.setMaxSize(180, 112);

        HBox box = new HBox(sidebar, pageContent);
        box.setStyle("-fx-border-color: #00000033;");
        box.setMinWidth(218);
        box.setMaxWidth(218);
        return box;
    }

    private Region block(String color, double width, double height) {
        Region r = new Region();
        r.setMinSize(width, height);
        r.setPrefSize(width, height);
        r.setMaxSize(width, height);
        r.setStyle("-fx-background-color: " + color + "; -fx-background-radius: 3;");
        return r;
    }
}
