package br.com.padaria3irmaos.controller;

import br.com.padaria3irmaos.App;
import br.com.padaria3irmaos.model.Role;
import br.com.padaria3irmaos.service.AuthService.User;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import java.util.List;
import static br.com.padaria3irmaos.model.DomainException.require;

public final class UsersController {
    @FXML private TableView<User> usersTable;
    @FXML private Label feedbackLabel;
    @FXML private Button edit,reset;
    @FXML private void initialize() {
        Ui.column(usersTable,"Nome",210,User::name);
        Ui.column(usersTable,"Login",135,User::login);
        Ui.column(usersTable,"Perfil",164,u->u.role().name());
        Ui.column(usersTable,"Situação",130,u->u.active()?"Ativo":"Inativo");
        Ui.selected(usersTable,edit,reset);
        reload();
    }
    @FXML private void reload() {
        Ui.load(()->App.services().auth.users(App.token()),rows->usersTable.getItems().setAll(rows));
    }
    @FXML private void newUser() { password(null); }
    @FXML private void reset() { password(usersTable.getSelectionModel().getSelectedItem()); }
    private void password(User existing) {
        var name=Ui.field("");var login=Ui.field("");
        var role=Ui.combo(List.of(Role.values()),Role.OPERADOR);
        var pw=new PasswordField();var confirm=new PasswordField();
        var form=new Ui.Form(existing==null?"Novo usuário":"Redefinir senha de "+existing.name(),"Salvar");
        if(existing==null)form.add("Nome",name).add("Login",login).add("Perfil",role);
        form.hint("Use uma senha temporária de 12 a 128 caracteres. A troca será obrigatória ao entrar.")
            .add("Senha temporária",pw).add("Confirme",confirm)
            .show(()->{
                String password=pw.getText(),full=name.getText(),username=login.getText();
                Role selected=role.getValue();
                require(password.equals(confirm.getText()),"As senhas não coincidem.");
                return ()->{
                    if(existing==null)App.services().auth.createUser(App.token(),full,username,selected,password);
                    else App.services().auth.reset(App.token(),existing.id(),password);
                };
            },()->{feedbackLabel.setText("Senha temporária definida. Oriente o funcionário a trocá-la no primeiro acesso.");reload();});
    }
    @FXML private void edit() {
        User current=usersTable.getSelectionModel().getSelectedItem();
        var role=Ui.combo(List.of(Role.values()),current.role());
        var active=Ui.check("Ativo",current.active());
        new Ui.Form("Acesso · "+current.name(),"Salvar")
                .hint("A alteração encerra as sessões deste usuário.")
                .add("Perfil",role).add("Situação",active)
                .show(()->{
                    Role selected=role.getValue();boolean enabled=active.isSelected();
                    return ()->App.services().auth.editUser(App.token(),current,selected,enabled);
                },()->{feedbackLabel.setText("Perfil atualizado.");reload();});
    }
}
