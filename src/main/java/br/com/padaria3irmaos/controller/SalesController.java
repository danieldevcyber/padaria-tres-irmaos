package br.com.padaria3irmaos.controller;

import br.com.padaria3irmaos.model.Sale;
import br.com.padaria3irmaos.model.Session;
import br.com.padaria3irmaos.service.DemoData;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;

public final class SalesController {
    @FXML private TableView<Sale> salesTable;
    @FXML private void initialize() {
        salesTable.setItems(Session.isAdmin() ? DemoData.sales() : javafx.collections.FXCollections.observableArrayList(DemoData.sales().stream().filter(s -> s.operator().equals(Session.userName())).toList())); bind("number", "Venda"); bind("time", "Horário"); bind("operator", "Operador"); bind("payment", "Pagamento"); bind("total", "Total"); bind("status", "Situação");
    }
    @SuppressWarnings({"rawtypes", "unchecked"}) private void bind(String property, String title) { TableColumn column = new TableColumn(title); column.setCellValueFactory(new PropertyValueFactory<>(property)); salesTable.getColumns().add(column); }
}
