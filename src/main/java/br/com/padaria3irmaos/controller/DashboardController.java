package br.com.padaria3irmaos.controller;

import br.com.padaria3irmaos.model.Session;
import br.com.padaria3irmaos.service.DemoData;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.cell.PropertyValueFactory;

public final class DashboardController {
    @FXML private Label greetingLabel;
    @FXML private TableView<?> salesTable;
    @FXML private TableColumn<?, ?> numberColumn, timeColumn, paymentColumn, totalColumn, statusColumn;
    @FXML private Node adminSummary;
    @FXML private void initialize() {
        greetingLabel.setText("Bom dia, " + Session.userName().split(" ")[0] + "!");
        adminSummary.setVisible(Session.isAdmin()); adminSummary.setManaged(Session.isAdmin());
        @SuppressWarnings("unchecked") TableView<br.com.padaria3irmaos.model.Sale> table = (TableView<br.com.padaria3irmaos.model.Sale>) salesTable;
        bind(numberColumn, "number"); bind(timeColumn, "time"); bind(paymentColumn, "payment"); bind(totalColumn, "total"); bind(statusColumn, "status");
        table.setItems(Session.isAdmin() ? DemoData.sales() : javafx.collections.FXCollections.observableArrayList(DemoData.sales().stream().filter(s -> s.operator().equals(Session.userName())).toList()));
    }
    @SuppressWarnings({"rawtypes", "unchecked"}) private void bind(TableColumn column, String property) { column.setCellValueFactory(new PropertyValueFactory<>(property)); }
}
