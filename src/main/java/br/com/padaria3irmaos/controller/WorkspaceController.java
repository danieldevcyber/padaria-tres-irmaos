package br.com.padaria3irmaos.controller;

import br.com.padaria3irmaos.App;
import javafx.css.PseudoClass;
import javafx.beans.binding.Bindings;
import javafx.scene.image.ImageView;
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
    @FXML private ImageView logo;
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
        compactUser.setTooltip(new Tooltip(user.name()+" · Alterar minha senha"));
        userLabel.setTooltip(new Tooltip(user.name()));
        roleLabel.setText(user.role().name());
        logo.fitWidthProperty().bind(Bindings.min(146, Bindings.max(80, workspace.heightProperty().subtract(558))));
        var compact=workspace.widthProperty().lessThan(1020).or(workspace.heightProperty().lessThan(620));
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
        workspace.heightProperty().addListener(o -> updateDensity());
        contentHost.widthProperty().addListener(o -> updateDensity());
        updateDensity();
        contentHost.addEventFilter(KeyEvent.KEY_PRESSED,event->{
            if(controller instanceof PosController pos) pos.shortcut(event);
        });
        open("dashboard");
    }

    private void updateDensity() {
        double width = contentHost.getWidth(), height = workspace.getHeight();
        sidebar.pseudoClassStateChanged(PseudoClass.getPseudoClass("compact"), height < 760);
        contentHost.pseudoClassStateChanged(PseudoClass.getPseudoClass("narrow"), width < 930 || height < 600);
        contentHost.pseudoClassStateChanged(PseudoClass.getPseudoClass("wide"), width >= 1300 && height >= 800);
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
            App.setSection(routes.get(route).getText());
        } catch(IOException exception) {
            exception.printStackTrace();
            Ui.error("Não foi possível carregar a tela "+routes.get(route).getText()+".");
        }
    }
    @FXML private void signOut() { if(mayLeave())App.signOut(); }
    @FXML private void changePassword() {
        PasswordField old=new PasswordField(),next=new PasswordField(),repeat=new PasswordField();
        new Ui.Form("Alterar minha senha","Salvar senha")
                .hint("Use de 4 a 128 caracteres.")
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
