package br.com.padaria3irmaos.controller;

import br.com.padaria3irmaos.App;
import br.com.padaria3irmaos.model.Account;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.beans.binding.Bindings;
import javafx.scene.image.ImageView;
import javafx.scene.layout.VBox;
import javafx.scene.control.Label;
import javafx.scene.control.Button;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;

public final class LoginController {
    @FXML private VBox brand;
    @FXML private ImageView logo;
    @FXML private TextField usernameField;
    @FXML private PasswordField passwordField;
    @FXML private TextField visiblePassword;
    @FXML private Button showPassword;
    @FXML private Label errorLabel;
    @FXML private Label title,subtitle,footer;
    @FXML private Button submit;
    @FXML private PasswordField confirmation;
    @FXML private VBox confirmBox;
    private boolean setup,ready;

    @FXML private void initialize() {
        visiblePassword.textProperty().bindBidirectional(passwordField.textProperty());
        passwordField.visibleProperty().bind(visiblePassword.visibleProperty().not());
        usernameField.textProperty().addListener(o -> errorLabel.setText(""));
        passwordField.textProperty().addListener(o -> errorLabel.setText(""));
        logo.fitWidthProperty().bind(Bindings.min(156, Bindings.min(
                brand.widthProperty().multiply(0.38), brand.heightProperty().multiply(0.3))));
        Platform.runLater(this::connect);
    }

    @FXML private void togglePassword() {
        boolean reveal = !visiblePassword.isVisible();
        TextField from = reveal ? passwordField : visiblePassword;
        TextField to = reveal ? visiblePassword : passwordField;
        int caret = from.getCaretPosition();
        visiblePassword.setVisible(reveal);
        showPassword.setText(reveal ? "Ocultar" : "Mostrar");
        showPassword.setAccessibleText(showPassword.getText() + " senha");
        to.requestFocus();
        to.positionCaret(caret);
    }

    private void connect() {
        submit.setText("Iniciando…");
        footer.setText("Preparando o banco. O primeiro acesso pode levar alguns minutos.");
        App.run(App::initializeDatabase,first->{
            ready=true;
            setup=first;
            title.setText(first?"Primeiro acesso":"Acesso ao sistema");
            subtitle.setText(first?"Crie uma senha para o administrador.":"Entre com sua conta para continuar.");
            Ui.visible(confirmBox,first);
            usernameField.setEditable(!first);
            usernameField.setText(first?"admin":"");
            submit.setText(first?"Criar administrador":"Entrar");
            footer.setText(first?"Escolha uma senha de 12 a 128 caracteres. Guarde-a em local seguro.":
                    (App.services().isLocal()?"Banco local":"Banco compartilhado")+"  ·  Padaria 3 Irmãos");
            (first?passwordField:usernameField).requestFocus();
        },error->{
            submit.setText("Tentar novamente");
            footer.setText("Verifique se outra janela já está aberta.");
            errorLabel.setText(error);
        });
    }
    @FXML private void signIn() {
        if(!ready) { connect();return; }
        String login=usernameField.getText(), password=passwordField.getText();
        if(setup && !password.equals(confirmation.getText())) {
            errorLabel.setText("As senhas não coincidem.");
            return;
        }
        boolean create=setup;
        App.run(()->{
            var auth=App.services().auth;
            if(create)auth.setup("Administrador",password);
            return auth.signIn(login,password);
        },account->{
            passwordField.clear();
            confirmation.clear();
            if(account.mustChangePassword()) firstPassword(account,password);
            else App.enter(account);
        },message->{
            if(create)connect();
            errorLabel.setText(message);
        });
    }
    private void firstPassword(Account account,String previous) {
        PasswordField next=new PasswordField(),check=new PasswordField();
        boolean[] saved={false};
        new Ui.Form("Substitua a senha temporária","Salvar senha")
                .hint("Use de 12 a 128 caracteres.")
                .add("Nova senha",next).add("Confirme",check).show(()->{
                    String value=next.getText();
                    br.com.padaria3irmaos.model.DomainException.require(value.equals(check.getText()),"As senhas não coincidem.");
                    return ()->App.services().auth.changePassword(account.session(),previous,value);
                },()->saved[0]=true);
        if(saved[0]) App.enter(new Account(account.session(),account.id(),account.terminal(),account.name(),account.role(),false));
        else App.run(()->{App.services().auth.logout(account.session());return true;},ok->{},errorLabel::setText);
    }
}
