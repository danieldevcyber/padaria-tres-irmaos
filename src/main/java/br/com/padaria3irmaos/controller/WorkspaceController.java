package br.com.padaria3irmaos.controller;

import br.com.padaria3irmaos.App;
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import java.io.IOException;
import java.util.*;
import static br.com.padaria3irmaos.model.DomainException.require;

public final class WorkspaceController {
    @FXML private BorderPane workspace;
    @FXML private VBox sidebar,navigation;
    @FXML private HBox topBar;
    @FXML private ScrollPane viewport;
    @FXML private MenuButton menu;
    @FXML private Button compactUser;
    @FXML private StackPane contentHost;
    @FXML private Label userLabel,roleLabel;
    private final Map<String,Button> routes=new LinkedHashMap<>();
    private Object controller;

    @FXML private void initialize() {
        var user=App.account();
        userLabel.setText(user.name());
        compactUser.setText(user.name()+" · Senha");
        roleLabel.setText(user.role().name());
        var compact=workspace.widthProperty().lessThan(1000).or(workspace.heightProperty().lessThan(680));
        sidebar.visibleProperty().bind(compact.not());
        sidebar.managedProperty().bind(sidebar.visibleProperty());
        topBar.visibleProperty().bind(compact);
        topBar.managedProperty().bind(compact);
        for (Node n:navigation.getChildren()) {
            if(!(n instanceof Button button)) continue;
            String route=(String)button.getUserData();
            if (!user.admin() && Set.of("suppliers","users","reports").contains(route)) {
                Ui.visible(button,false);
                continue;
            }
            routes.put(route,button);
            button.setOnAction(event->open(route));
            MenuItem item=new MenuItem(button.getText());
            item.setOnAction(event->open(route));
            menu.getItems().add(item);
        }
        contentHost.widthProperty().addListener((obs,old,width)->
                contentHost.pseudoClassStateChanged(PseudoClass.getPseudoClass("narrow"),width.doubleValue()<900));
        contentHost.addEventFilter(KeyEvent.KEY_PRESSED,event->{
            if(controller instanceof PosController pos) pos.shortcut(event);
        });
        open("dashboard");
    }

    private boolean mayLeave() {
        return !(controller instanceof PosController pos) || pos.mayLeave();
    }
    private void open(String route) {
        if(!routes.containsKey(route) || !mayLeave())return;
        try {
            FXMLLoader loader=new FXMLLoader(App.class.getResource("/fxml/"+route+".fxml"));
            Node view=loader.load();
            controller=loader.getController();
            contentHost.getChildren().setAll(view);
            viewport.setVvalue(0);viewport.setHvalue(0);
            if(controller instanceof DashboardController dashboard)dashboard.navigate(this::open);
            routes.forEach((key,button)->button.getStyleClass().remove("nav-active"));
            routes.get(route).getStyleClass().add("nav-active");
        } catch(IOException exception) {
            exception.printStackTrace();
            Ui.error("Não foi possível carregar a tela "+routes.get(route).getText()+".");
        }
    }
    @FXML private void signOut() { if(mayLeave())App.signOut(); }
    @FXML private void changePassword() {
        PasswordField old=new PasswordField(),next=new PasswordField(),repeat=new PasswordField();
        new Ui.Form("Alterar minha senha","Salvar senha")
                .hint("Use de 12 a 128 caracteres.")
                .add("Senha atual",old).add("Nova senha",next).add("Confirme",repeat)
                .show(()->{
                    String current=old.getText(),value=next.getText();
                    require(value.equals(repeat.getText()),"As senhas não coincidem.");
                    return ()->App.services().auth.changePassword(App.token(),current,value);
                },()->{
                    Alert alert=new Alert(Alert.AlertType.INFORMATION,"Senha alterada com sucesso.",ButtonType.OK);
                    alert.initOwner(App.window());alert.show();
                });
    }
}
