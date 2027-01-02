package com.finance.util;

import com.finance.service.UpdateService;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.prefs.Preferences;

/** "What's new" of a release with the Update button under it; shown by the Login screen and the Dashboard sidebar. */
public final class ReleaseNotesDialog {
    /** English part, then Bangla part after this marker. */
    private static final String BANGLA_MARKER = "<!-- bn -->";
    private static final String NOTES_LANG_KEY = "releaseNotesLanguage";

    private ReleaseNotesDialog() {}

    /** @return true only when the user pressed Update */
    public static boolean confirmUpdate(UpdateService.ReleaseInfo release) {
        String body = release.getNotes() == null ? "" : release.getNotes();
        int marker = body.indexOf(BANGLA_MARKER);

        TextArea notes = new TextArea();
        notes.setEditable(false);
        notes.setWrapText(true);
        notes.setPrefSize(520, 360);
        VBox content = new VBox(10);

        if (marker < 0) {
            notes.setText(body.trim().isEmpty() ? "No release notes." : body.trim());
        } else {
            String english = body.substring(0, marker).trim();
            String bangla = body.substring(marker + BANGLA_MARKER.length()).trim();
            ToggleGroup group = new ToggleGroup();
            ToggleButton englishBtn = new ToggleButton("English");
            ToggleButton banglaBtn = new ToggleButton("বাংলা");
            englishBtn.setToggleGroup(group);
            banglaBtn.setToggleGroup(group);
            englishBtn.getStyleClass().add("notes-lang");
            banglaBtn.getStyleClass().add("notes-lang");
            BanglaFont.apply(banglaBtn); // the button is bold, which shows Bangla as empty boxes
            // the node the Login screen always used, so the language chosen before is kept
            Preferences prefs = Preferences.userRoot().node("com/finance/controller");
            group.selectedToggleProperty().addListener((obs, old, selected) -> {
                if (selected == null) { old.setSelected(true); return; } // keep one language always selected
                boolean bn = selected == banglaBtn;
                notes.setText(bn ? bangla : english);
                prefs.put(NOTES_LANG_KEY, bn ? "bn" : "en");
            });
            ("bn".equals(prefs.get(NOTES_LANG_KEY, "en")) ? banglaBtn : englishBtn).setSelected(true);
            content.getChildren().add(new HBox(6, englishBtn, banglaBtn));
        }

        Alert alert = new AppAlert(Alert.AlertType.INFORMATION);
        Button update = new Button("Update");
        update.getStyleClass().add("btn-primary");
        update.setDefaultButton(true);
        update.setMaxWidth(Double.MAX_VALUE);
        update.setOnAction(e -> alert.setResult(ButtonType.OK));
        Label info = new Label("The app will download the new version, then close and start the installer. "
                + "Your data is not touched.");
        info.setWrapText(true);
        info.setMaxWidth(520);
        content.getChildren().addAll(notes, info, update);

        alert.setTitle("What's new in " + release.getVersion());
        alert.setHeaderText(null);
        alert.setGraphic(null);
        DialogChrome.hideStandardButtons(alert);
        alert.getDialogPane().setContent(content);
        alert.getDialogPane().getStyleClass().add("notes-dialog");
        return alert.showAndWait().filter(b -> b == ButtonType.OK).isPresent();
    }
}
