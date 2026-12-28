package br.com.padaria3irmaos.controller;

import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.ComboBox;

public final class ReportsController {
    @FXML private Label feedbackLabel;
    @FXML private ComboBox<String> reportType;
    @FXML private void initialize() { reportType.getItems().setAll("Vendas por período", "Estoque atual e mínimo", "Movimentações e perdas", "Fechamento de caixa"); }
    @FXML private void generate() { feedbackLabel.setText("Prévia simulada pronta. A exportação JasperReports será integrada em fase posterior."); }
}
