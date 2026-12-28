package br.com.padaria3irmaos.controller;

import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import br.com.padaria3irmaos.model.Session;

public final class SuppliersController {
    @FXML private TableView<String[]> supplierTable;
    @FXML private Label feedbackLabel;
    @FXML private Button newSupplierButton, newEntryButton;
    @FXML private void initialize() {
        newSupplierButton.setVisible(Session.isAdmin()); newSupplierButton.setManaged(Session.isAdmin());
        newEntryButton.setVisible(Session.isAdmin()); newEntryButton.setManaged(Session.isAdmin());
        TableColumn<String[],String> name = new TableColumn<>("Fornecedor"); name.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(d.getValue()[0])); name.setPrefWidth(260);
        TableColumn<String[],String> category = new TableColumn<>("Categoria"); category.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(d.getValue()[1])); category.setPrefWidth(180);
        TableColumn<String[],String> contact = new TableColumn<>("Contato"); contact.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(d.getValue()[2])); contact.setPrefWidth(240);
        supplierTable.getColumns().setAll(name, category, contact);
        supplierTable.setItems(FXCollections.observableArrayList(new String[]{"Moinho Trigo Bom", "Farinha e grãos", "(63) 3000-1001"}, new String[]{"Laticínios Serra", "Leites e queijos", "(63) 3000-1002"}, new String[]{"Distribuidora Central", "Mercearia", "(63) 3000-1003"}));
    }
    @FXML private void newSupplier() { feedbackLabel.setText("Cadastro demonstrativo de fornecedor."); }
    @FXML private void newEntry() { feedbackLabel.setText("Entrada de mercadorias será registrada com dados simulados."); }
}
