package com.finance.util;

import com.finance.service.UserService;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;

/**
 * One account's security question and answer: with that account's password the answer is shown (the copy saved with
 * it, util/AnswerVault). show: a user's own account, both can be saved. reveal: Admin Panel, read only.
 */
public final class SecurityAnswerDialog {
    private SecurityAnswerDialog() {}

    public static void show(UserService userService, Long userId, String username) {
        TextField question = new TextField(userService.getSecurityQuestion(username));
        question.setPromptText("Security question");
        PasswordField password = new PasswordField();
        password.setPromptText("Password of " + username);
        HBox.setHgrow(password, Priority.ALWAYS);
        Button show = new Button();
        show.setGraphic(eyeIcon(show));
        show.setTooltip(new Tooltip("Show answer"));
        show.getStyleClass().add("btn-secondary");
        show.setDefaultButton(true);
        TextField answer = new TextField();
        answer.setPromptText("Answer");
        Button save = new Button("Save");
        save.getStyleClass().add("btn-primary");
        save.setMaxWidth(Double.MAX_VALUE);
        Label result = new Label();
        result.setWrapText(true);
        result.setPrefWidth(300);
        result.setMinHeight(Region.USE_PREF_SIZE); // or a long message is cut with "..."

        show.setOnAction(e -> {
            answer.clear();
            if (!userService.verifyPassword(userId, password.getText())) {
                showResult(result, "Wrong password.", false);
                return;
            }
            String saved = userService.revealSecurityAnswer(userId, password.getText());
            if (saved == null) {
                showResult(result, "No answer that can be shown yet. Type the answer and press Save once.", false);
                return;
            }
            answer.setText(saved);
            showResult(result, "This is the saved answer.", true);
        });
        save.setOnAction(e -> {
            if (!userService.verifyPassword(userId, password.getText())) {
                showResult(result, "Wrong password.", false);
                return;
            }
            try {
                userService.setSecurityQuestion(userId, question.getText(), answer.getText(), password.getText());
                showResult(result, "Saved.", true);
            } catch (Exception ex) {
                showResult(result, ex.getMessage(), false);
            }
        });

        VBox content = new VBox(10, question, new HBox(8, password, show), answer, save, result);
        content.setPrefWidth(300);

        AppDialog<Void> dialog = new AppDialog<>();
        dialog.setTitle("Security question");
        DialogChrome.hideStandardButtons(dialog);
        dialog.getDialogPane().setContent(content);
        dialog.setOnShown(e -> password.requestFocus());
        dialog.showAndWait();
    }

    /** Read only, for the Admin Panel: asks for that account's password, then shows the question and answer. */
    public static void reveal(UserService userService, Long userId, String username) {
        PasswordField password = new PasswordField();
        password.setPromptText("Password of " + username);
        password.getStyleClass().add("login-field");
        Button show = new Button("Show");
        show.getStyleClass().add("btn-primary");
        show.setMaxWidth(Double.MAX_VALUE);
        show.setDefaultButton(true);
        Label result = new Label();
        result.setWrapText(true);
        result.setPrefWidth(300);
        result.setMinHeight(Region.USE_PREF_SIZE);
        // takes no room until there is a message, or an empty strip shows under the button
        result.managedProperty().bind(result.textProperty().isNotEmpty());
        VBox content = new VBox(10, password, show, result);
        content.setPrefWidth(300);
        if (MacPage.active()) MacAuth.floatInPlace(password);

        show.setOnAction(e -> {
            if (!userService.verifyPassword(userId, password.getText())) {
                showResult(result, "Wrong password.", false);
                return;
            }
            String saved = userService.revealSecurityAnswer(userId, password.getText());
            content.getChildren().setAll(
                    infoLine("Question: " + userService.getSecurityQuestion(username)),
                    infoLine(saved != null ? "Answer: " + saved
                            : "This answer was saved in a way that cannot be shown. Set it again, then click the eye."));
            content.getScene().getWindow().sizeToScene();
        });

        AppDialog<Void> dialog = new AppDialog<>();
        dialog.setTitle("Security question");
        DialogChrome.hideStandardButtons(dialog);
        dialog.getDialogPane().setContent(content);
        dialog.setOnShown(e -> password.requestFocus());
        dialog.showAndWait();
    }

    private static Label infoLine(String text) {
        Label label = new Label(text);
        label.setWrapText(true);
        label.setPrefWidth(300);
        label.setMinHeight(Region.USE_PREF_SIZE);
        // see util/BanglaFont
        if (BanglaFont.hasBangla(text)) label.setStyle("-fx-font-family: \"Nirmala UI\";");
        return label;
    }

    /** Drawn in the button's text colour, so it stays visible when hover fills the button. */
    public static SVGPath eyeIcon(Button button) {
        SVGPath eye = new SVGPath();
        eye.setContent("M1,6 C4,0 14,0 17,6 C14,12 4,12 1,6 Z M9,3.5 A2.5,2.5 0 1 1 8.9,3.5 Z");
        eye.setFill(Color.TRANSPARENT);
        eye.setStrokeWidth(1.4);
        eye.strokeProperty().bind(button.textFillProperty());
        return eye;
    }

    private static void showResult(Label result, String text, boolean good) {
        result.setText(text);
        result.setStyle("-fx-font-weight: bold; -fx-text-fill: " + (good ? "-c-primary;" : "-c-negative;"));
        if (result.getScene() != null) result.getScene().getWindow().sizeToScene(); // room for a second line
    }
}
