package com.finance.controller;

import com.finance.FinanceApplication;
import com.finance.context.SessionContext;
import com.finance.entity.User;
import com.finance.service.UpdateService;
import com.finance.service.UserService;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.Window;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;

import java.io.IOException;
import java.util.Optional;

@Controller
@RequiredArgsConstructor
public class LoginController {
    private final UserService userService;
    private final SessionContext sessionContext;
    private final UpdateService updateService;

    @FXML
    private TextField usernameField;

    @FXML
    private PasswordField passwordField;

    @FXML private Button updateButton;
    @FXML private Label versionLabel;
    private UpdateService.ReleaseInfo availableUpdate;

    /** Update check runs in the background so a slow connection never delays login. */
    @FXML
    public void initialize() {
        String version = "Version " + updateService.getCurrentVersion();
        versionLabel.setText(version + "  ·  checking for updates...");
        addThemeMenu();
        if (com.finance.util.MacPage.active()) {
            com.finance.util.MacAuth.login((VBox) versionLabel.getParent());
        }
        Thread check = new Thread(() -> {
            UpdateService.CheckResult result = updateService.checkForUpdate();
            Platform.runLater(() -> {
                switch (result.getStatus()) {
                    case AVAILABLE:
                        versionLabel.setText(version + "  ·");
                        showUpdateButton(result.getRelease());
                        break;
                    case UP_TO_DATE:
                        versionLabel.setText(version + "  ·  ✓ Up to date");
                        break;
                    case FAILED:
                        versionLabel.setText(version + "  ·  update check failed (no internet?)");
                        break;
                    default:
                        versionLabel.setText(version);
                }
            });
        }, "update-check");
        check.setDaemon(true);
        check.start();
    }

    private javafx.animation.Timeline updateBlink;
    private static final javafx.css.PseudoClass BLINK = javafx.css.PseudoClass.getPseudoClass("blink");

    /** A blinking "Update now" sits beside the version at the bottom. */
    private void showUpdateButton(UpdateService.ReleaseInfo release) {
        availableUpdate = release;
        VBox card = (VBox) versionLabel.getParent();
        int at = card.getChildren().indexOf(versionLabel);
        HBox row = new HBox(8);
        row.setAlignment(javafx.geometry.Pos.CENTER);
        card.getChildren().set(at, row);
        row.getChildren().addAll(versionLabel, updateButton);
        updateButton.setVisible(true);
        updateButton.setManaged(true);

        // switches between two strong colours (.login-update-btn:blink in main.css)
        updateBlink = new javafx.animation.Timeline(
                new javafx.animation.KeyFrame(javafx.util.Duration.millis(600),
                        e -> updateButton.pseudoClassStateChanged(BLINK, false)),
                new javafx.animation.KeyFrame(javafx.util.Duration.millis(1200),
                        e -> updateButton.pseudoClassStateChanged(BLINK, true)));
        updateBlink.setCycleCount(javafx.animation.Animation.INDEFINITE);
        updateBlink.play();

        // the button is taller than the text line it joins
        row.applyCss();
        growWindow(Math.max(0, updateButton.prefHeight(-1) - versionLabel.prefHeight(-1)));
    }

    private void stopUpdateBlink() {
        if (updateBlink != null) updateBlink.stop();
    }

    private static final double THEME_BUTTON_Y = 8;
    private javafx.scene.control.MenuButton themeButton;

    /** A small button in the top-right corner of the login window: just the theme names, a pick applies it at once. */
    private void addThemeMenu() {
        // with a single theme there is nothing to choose
        if (com.finance.theme.ThemeManager.Theme.values().length < 2) return;
        if (!(versionLabel.getParent() instanceof VBox)) return;
        com.finance.theme.ThemeManager.Theme current = com.finance.theme.ThemeManager.getCurrent();
        themeButton = new javafx.scene.control.MenuButton(current.getDisplayName());
        themeButton.getStyleClass().add("login-theme-btn");
        themeButton.setFocusTraversable(false);
        ToggleGroup group = new ToggleGroup();
        for (com.finance.theme.ThemeManager.Theme theme : com.finance.theme.ThemeManager.Theme.values()) {
            javafx.scene.control.RadioMenuItem item = new javafx.scene.control.RadioMenuItem(theme.getDisplayName());
            item.setToggleGroup(group);
            item.setSelected(theme == current);
            item.setOnAction(e -> switchTheme(theme));
            themeButton.getItems().add(item);
        }
        VBox card = (VBox) versionLabel.getParent();
        // top-right corner of the window, floating: not managed, so it never pushes the login fields down
        themeButton.setManaged(false);
        Runnable place = () -> {
            themeButton.applyCss();
            double w = themeButton.prefWidth(-1);
            double h = themeButton.prefHeight(-1);
            themeButton.resize(w, h);
            themeButton.relocate(Math.max(0, card.getWidth() - w - 14), THEME_BUTTON_Y);
        };
        card.widthProperty().addListener((o, a, b) -> place.run());
        card.sceneProperty().addListener((o, a, b) -> javafx.application.Platform.runLater(place));
        card.getChildren().add(themeButton);
        javafx.application.Platform.runLater(place);
    }

    /** Saves the pick, restyles every window and rebuilds the login screen, whose layout differs per theme. */
    private void switchTheme(com.finance.theme.ThemeManager.Theme theme) {
        if (theme == com.finance.theme.ThemeManager.getCurrent()) return;
        // a Dashboard from an earlier session may still be registered: nothing to rebuild on the login screen
        com.finance.theme.ThemeManager.setOnThemeChanged(null);
        stopUpdateBlink();
        com.finance.theme.ThemeManager.setTheme(theme);
        try {
            FinanceApplication.showLoginScreen();
        } catch (Exception ex) {
            showAlert("Error", "Could not apply the theme: " + ex.getMessage());
        }
    }

    /** Resizes the fixed-size login window, never past the screen height. */
    private void growWindow(double extraHeight) {
        Scene scene = versionLabel.getScene();
        Window window = scene != null ? scene.getWindow() : null;
        if (window == null) return;
        double maxHeight = Screen.getPrimary().getVisualBounds().getHeight();
        window.setHeight(Math.min(window.getHeight() + extraHeight, maxHeight));
    }

    /** Downloads the installer, opens its wizard and closes the app. MySQL data is not touched. */
    @FXML
    public void handleUpdate() {
        if (availableUpdate == null) return;
        if (!com.finance.util.ReleaseNotesDialog.confirmUpdate(availableUpdate)) return;
        // the steps are shared with the Dashboard sidebar item (util/UpdateFlow)
        com.finance.util.UpdateFlow.start(updateButton.getScene().getWindow(), updateService, availableUpdate,
                () -> {
                    stopUpdateBlink();
                    updateButton.pseudoClassStateChanged(BLINK, false);
                    updateButton.setDisable(true);
                    updateButton.setText("Downloading...");
                },
                p -> {
                    // the percentage on the button is the progress; floor, so it never shows 100% early
                    updateButton.setText("Downloading... " + (int) Math.floor(p * 100) + "%");
                },
                () -> {
                    updateButton.setDisable(false);
                    updateButton.setText("Update now");
                    updateBlink.play();
                });
    }

    @FXML
    public void handleLogin() {
        String username = usernameField.getText().trim();
        String password = passwordField.getText();

        if (username.isEmpty() || password.isEmpty()) {
            showAlert("Validation Error", "Please enter username and password");
            return;
        }

        Optional<User> user = userService.authenticateUser(username, password);
        if (user.isPresent()) {
            sessionContext.login(user.get());
            stopUpdateBlink();
            try {
                FinanceApplication.showDashboard();
            } catch (Exception e) {
                showAlert("Error", "Failed to load dashboard");
            }
        } else {
            showAlert("Authentication Failed", "Invalid username or password, or account is inactive");
            passwordField.clear();
        }
    }

    @FXML
    public void handleRegister() {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource(com.finance.theme.ThemeManager.resolveFxml("/fxml/Register.fxml")));
            loader.setControllerFactory(FinanceApplication.getApplicationContext()::getBean);
            Parent root = loader.load();

            Stage registerStage = new Stage(javafx.stage.StageStyle.UNDECORATED);
            registerStage.setTitle("Register New Account");
            registerStage.setScene(new Scene(com.finance.util.WindowChrome.wrap(registerStage,
                    com.finance.util.UiFormat.scrollable(root), false), 400, 480 + com.finance.util.WindowChrome.BAR_HEIGHT));
            showFitted(registerStage, (javafx.scene.layout.Pane) root);
        } catch (IOException e) {
            showAlert("Error", "Failed to open registration window");
        }
    }

    @FXML
    public void handleForgotPassword() {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource(com.finance.theme.ThemeManager.resolveFxml("/fxml/ForgotPassword.fxml")));
            loader.setControllerFactory(FinanceApplication.getApplicationContext()::getBean);
            Parent root = loader.load();

            Stage forgotPasswordStage = new Stage(javafx.stage.StageStyle.UNDECORATED);
            forgotPasswordStage.setTitle("Reset Password");
            forgotPasswordStage.setScene(new Scene(com.finance.util.WindowChrome.wrap(forgotPasswordStage,
                    com.finance.util.UiFormat.scrollable(root), false), 400, 420 + com.finance.util.WindowChrome.BAR_HEIGHT));
            showFitted(forgotPasswordStage, (javafx.scene.layout.Pane) root);
        } catch (IOException e) {
            showAlert("Error", "Failed to open reset password window");
        }
    }

    /**
     * Shows a popup as high as its content, and fits it again when a part of the form appears, disappears or wraps
     * (Reset Password shows its second half only after "Find Account").
     */
    private void showFitted(Stage stage, javafx.scene.layout.Pane content) {
        stage.show();
        fitHeight(stage, content);
        stage.centerOnScreen();
        for (javafx.scene.Node child : content.getChildren()) {
            child.managedProperty().addListener((o, a, b) -> javafx.application.Platform.runLater(() -> fitHeight(stage, content)));
            child.layoutBoundsProperty().addListener((o, a, b) -> {
                if (a.getHeight() != b.getHeight()) javafx.application.Platform.runLater(() -> fitHeight(stage, content));
            });
        }
    }

    private void fitHeight(Stage stage, javafx.scene.layout.Pane content) {
        javafx.scene.layout.BorderPane window = (javafx.scene.layout.BorderPane) stage.getScene().getRoot();
        window.applyCss();
        window.layout();
        javafx.scene.layout.Region scroll = (javafx.scene.layout.Region) window.getCenter();
        javafx.scene.layout.Region bar = (javafx.scene.layout.Region) window.getTop();
        // everything around the content is measured (border, title bar, scroll pane padding), or a scroll bar shows
        javafx.geometry.Insets outer = window.getInsets();
        javafx.geometry.Insets inner = scroll.getInsets();
        double width = stage.getWidth() - outer.getLeft() - outer.getRight() - inner.getLeft() - inner.getRight();
        double height = Math.ceil(content.prefHeight(width) + bar.prefHeight(-1)
                + outer.getTop() + outer.getBottom() + inner.getTop() + inner.getBottom()) + 2; // 2: screen scaling rounding
        stage.setHeight(Math.min(height, javafx.stage.Screen.getPrimary().getVisualBounds().getHeight() * 0.95));
    }

    private void showAlert(String title, String message) {
        com.finance.util.AppDialogs.error(title, message);
    }
}