package br.com.padaria3irmaos.controller;

import br.com.padaria3irmaos.App;
import br.com.padaria3irmaos.service.DemoAuthService;
import javafx.fxml.FXML;
import javafx.beans.binding.Bindings;
import javafx.scene.image.ImageView;
import javafx.scene.layout.VBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;

public final class LoginController {
    @FXML private VBox brand;
    @FXML private ImageView logo;
    @FXML private TextField usernameField;
    @FXML private PasswordField passwordField;
    @FXML private Label errorLabel;
    private final DemoAuthService authService = new DemoAuthService();

    @FXML private void initialize() {
        logo.fitWidthProperty().bind(Bindings.min(300, Bindings.min(
                brand.widthProperty().multiply(0.48), brand.heightProperty().multiply(0.4))));
    }

    @FXML private void signIn() {
        if (authService.signIn(usernameField.getText(), passwordField.getText())) {
            try { App.showWorkspace(); }
            catch (Exception exception) { errorLabel.setText("Não foi possível abrir o sistema. Tente novamente."); }
        } else {
            errorLabel.setText("Confira o usuário e a senha de demonstração.");
        }
    }
}
