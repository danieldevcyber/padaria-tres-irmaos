package br.com.padaria3irmaos.controller;

import br.com.padaria3irmaos.model.Product;
import br.com.padaria3irmaos.model.Session;
import br.com.padaria3irmaos.service.DemoData;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;

public final class StockController {
    @FXML private TableView<Product> stockTable;
    @FXML private Button movementButton;
    @FXML private Label feedbackLabel;
    @FXML private void initialize() {
        stockTable.setItems(DemoData.products()); bind("name", "Produto"); bind("category", "Categoria"); bind("unit", "Unidade"); bind("stock", "Saldo atual"); bind("minimum", "Estoque mínimo"); bind("status", "Situação");
        movementButton.setVisible(Session.isAdmin()); movementButton.setManaged(Session.isAdmin());
    }
    @SuppressWarnings({"rawtypes", "unchecked"}) private void bind(String property, String title) { TableColumn column = new TableColumn(title); column.setCellValueFactory(new PropertyValueFactory<>(property)); stockTable.getColumns().add(column); }
    @FXML private void registerMovement() { feedbackLabel.setText("Entrada, perda e ajuste usam dados simulados nesta versão."); }
}
