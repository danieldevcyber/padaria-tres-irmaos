package br.com.padaria3irmaos.controller;

import br.com.padaria3irmaos.model.Session;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.*;

public final class UsersController {
    @FXML private TableView<String[]> usersTable;
    @FXML private Label feedbackLabel;
    @FXML private void initialize() {
        if (!Session.isAdmin()) { feedbackLabel.setText("Acesso restrito ao administrador."); return; }
        TableColumn<String[],String> name = new TableColumn<>("Usuário"); name.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(d.getValue()[0])); name.setPrefWidth(250);
        TableColumn<String[],String> role = new TableColumn<>("Perfil"); role.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(d.getValue()[1])); role.setPrefWidth(180);
        TableColumn<String[],String> status = new TableColumn<>("Situação"); status.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(d.getValue()[2])); status.setPrefWidth(150);
        usersTable.getColumns().setAll(name, role, status);
        usersTable.setItems(FXCollections.observableArrayList(new String[]{"Administrador", "Administrador", "Ativo"}, new String[]{"Operador", "Operador", "Ativo"}, new String[]{"Caixa manhã", "Operador", "Inativo"}));
    }
    @FXML private void newUser() { feedbackLabel.setText("Cadastro de usuário demonstrativo."); }
}
