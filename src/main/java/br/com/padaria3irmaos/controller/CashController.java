package br.com.padaria3irmaos.controller;

import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Label;

public final class CashController {
    @FXML private Label stateLabel, feedbackLabel;
    private boolean open;
    @FXML private void openCash() { if (open) { feedbackLabel.setText("Este caixa de demonstração já está aberto."); return; } open = true; stateLabel.setText("Aberto"); stateLabel.getStyleClass().setAll("status-pill", "status-positive"); feedbackLabel.setText("Caixa aberto com valor inicial fictício de R$ 150,00."); }
    @FXML private void closeCash() { if (!open) { feedbackLabel.setText("Abra o caixa antes de fechar."); return; } Alert alert = new Alert(Alert.AlertType.CONFIRMATION, "Fechar o caixa de demonstração?", javafx.scene.control.ButtonType.CANCEL, javafx.scene.control.ButtonType.OK); alert.setHeaderText("Confirmar fechamento"); alert.showAndWait().filter(javafx.scene.control.ButtonType.OK::equals).ifPresent(b -> { open = false; stateLabel.setText("Fechado"); stateLabel.getStyleClass().setAll("status-pill", "status-muted"); feedbackLabel.setText("Fechamento simulado concluído. Diferença: R$ 0,00."); }); }
    @FXML private void movement() { feedbackLabel.setText("Suprimento e sangria são apenas informativos no protótipo."); }
}
