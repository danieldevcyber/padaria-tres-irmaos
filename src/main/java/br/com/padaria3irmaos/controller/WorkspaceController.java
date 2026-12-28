package br.com.padaria3irmaos.controller;

import br.com.padaria3irmaos.App;
import br.com.padaria3irmaos.model.Session;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.StackPane;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

public final class WorkspaceController {
    @FXML private StackPane contentHost;
    @FXML private Label userLabel;
    @FXML private Label roleLabel;
    @FXML private Button usersNav;
    @FXML private Button dashboardNav;
    @FXML private Button posNav, productsNav, stockNav, suppliersNav, salesNav, cashNav, reportsNav;
    private final Map<String, Button> navigation = new LinkedHashMap<>();
    private String currentRoute = "dashboard";

    @FXML private void initialize() {
        userLabel.setText(Session.userName());
        roleLabel.setText(Session.isAdmin() ? "ADMINISTRADOR" : "OPERADOR");
        usersNav.setVisible(Session.isAdmin());
        usersNav.setManaged(Session.isAdmin());
        reportsNav.setVisible(Session.isAdmin());
        reportsNav.setManaged(Session.isAdmin());
        navigation.put("dashboard", dashboardNav);
        navigation.put("pos", posNav);
        navigation.put("products", productsNav);
        navigation.put("stock", stockNav);
        navigation.put("suppliers", suppliersNav);
        navigation.put("sales", salesNav);
        navigation.put("cash", cashNav);
        navigation.put("reports", reportsNav);
        navigation.put("users", usersNav);
        contentHost.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (currentRoute.equals("pos") && event.isControlDown() && event.getCode() == KeyCode.F) {
                Node search = contentHost.lookup("#searchField");
                if (search != null) search.requestFocus();
                event.consume();
            }
        });
        open("dashboard");
    }

    @FXML private void showDashboard() { open("dashboard"); }
    @FXML private void showPos() { open("pos"); }
    @FXML private void showProducts() { open("products"); }
    @FXML private void showStock() { open("stock"); }
    @FXML private void showSuppliers() { open("suppliers"); }
    @FXML private void showSales() { open("sales"); }
    @FXML private void showCash() { open("cash"); }
    @FXML private void showReports() { open("reports"); }
    @FXML private void showUsers() { if (Session.isAdmin()) open("users"); }
    @FXML private void signOut() { try { App.showLogin(); } catch (IOException ignored) { } }

    private void open(String route) {
        currentRoute = route;
        String file = switch (route) {
            case "pos" -> "pos.fxml"; case "products" -> "products.fxml"; case "stock" -> "stock.fxml";
            case "suppliers" -> "suppliers.fxml"; case "sales" -> "sales.fxml"; case "cash" -> "cash.fxml";
            case "reports" -> "reports.fxml"; case "users" -> "users.fxml"; default -> "dashboard.fxml";
        };
        try {
            Node view = new FXMLLoader(App.class.getResource("/fxml/" + file)).load();
            contentHost.getChildren().setAll(view);
            if (route.equals("dashboard")) {
                Node posShortcut = view.lookup("#quickPos");
                Node stockShortcut = view.lookup("#quickStock");
                Node cashShortcut = view.lookup("#quickCash");
                if (posShortcut instanceof Button button) button.setOnAction(event -> open("pos"));
                if (stockShortcut instanceof Button button) button.setOnAction(event -> open("stock"));
                if (cashShortcut instanceof Button button) button.setOnAction(event -> open("cash"));
            }
            navigation.forEach((key, button) -> { if (button != null) button.getStyleClass().remove("nav-active"); });
            Button selected = navigation.get(route);
            if (selected != null && !selected.getStyleClass().contains("nav-active")) selected.getStyleClass().add("nav-active");
        } catch (IOException exception) {
            contentHost.getChildren().setAll(new Label("Não foi possível abrir esta tela."));
        }
    }
}
