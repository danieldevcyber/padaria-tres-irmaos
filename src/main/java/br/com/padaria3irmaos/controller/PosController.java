package br.com.padaria3irmaos.controller;

import br.com.padaria3irmaos.model.Product;
import br.com.padaria3irmaos.service.DemoData;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.*;

import java.math.BigDecimal;

public final class PosController {
    @FXML private TextField searchField;
    @FXML private ListView<Product> resultsList;
    @FXML private TableView<Product> cartTable;
    @FXML private Label totalLabel, feedbackLabel;
    private final ObservableList<Product> cart = FXCollections.observableArrayList();
    @FXML private void initialize() {
        resultsList.setItems(DemoData.products());
        resultsList.setCellFactory(list -> new ListCell<>() { @Override protected void updateItem(Product p, boolean empty) { super.updateItem(p, empty); setText(empty || p == null ? null : p.name()+"  ·  "+p.unit()+"  ·  "+DemoData.money(p.price())); } });
        cartTable.setItems(cart);
        TableColumn<Product,String> name = new TableColumn<>("Item"); name.setCellValueFactory(data -> new javafx.beans.property.SimpleStringProperty(data.getValue().name())); name.setPrefWidth(330);
        TableColumn<Product,String> qty = new TableColumn<>("Qtd."); qty.setCellValueFactory(data -> new javafx.beans.property.SimpleStringProperty("1 "+data.getValue().unit()));
        TableColumn<Product,String> price = new TableColumn<>("Unitário"); price.setCellValueFactory(data -> new javafx.beans.property.SimpleStringProperty(DemoData.money(data.getValue().price())));
        cartTable.getColumns().setAll(name, qty, price);
        searchField.textProperty().addListener((o, old, value) -> resultsList.getItems().setAll(DemoData.products().stream().filter(p -> p.name().toLowerCase().contains(value.toLowerCase())).toList()));
        resultsList.setOnMouseClicked(e -> { if (e.getClickCount() == 2) addSelected(); });
        refreshTotal();
    }
    @FXML private void addSelected() { Product product = resultsList.getSelectionModel().getSelectedItem(); if (product != null) { cart.add(product); refreshTotal(); feedbackLabel.setText(product.name()+" adicionado ao carrinho."); } }
    @FXML private void removeSelected() { Product selected = cartTable.getSelectionModel().getSelectedItem(); if (selected != null) { cart.remove(selected); refreshTotal(); } }
    @FXML private void finishSale() {
        if (cart.isEmpty()) { feedbackLabel.setText("Adicione ao menos um produto para continuar."); return; }
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, "Confirmar venda de demonstração?", ButtonType.CANCEL, ButtonType.OK);
        alert.setHeaderText("Finalizar venda"); alert.showAndWait().filter(ButtonType.OK::equals).ifPresent(button -> { cart.clear(); refreshTotal(); feedbackLabel.setText("Venda simulada concluída. Nenhum dado foi gravado."); });
    }
    private void refreshTotal() { BigDecimal total = cart.stream().map(Product::price).reduce(BigDecimal.ZERO, BigDecimal::add); totalLabel.setText(DemoData.money(total)); }
}
