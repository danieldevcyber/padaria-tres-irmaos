package br.com.padaria3irmaos.controller;

import br.com.padaria3irmaos.App;
import br.com.padaria3irmaos.service.CashService.Shift;
import javafx.fxml.FXML;
import javafx.scene.layout.GridPane;
import javafx.scene.control.*;
import java.util.List;
import static br.com.padaria3irmaos.model.Values.*;

public final class CashController {
    @FXML private Label initial,expected,electronic,owner,cash,pix,credit,supply,withdraw,state,feedbackLabel;
    @FXML private GridPane metrics;
    @FXML private Button open,close,movement;
    private Shift shift;
    @FXML private void initialize() {
        Ui.metrics(metrics);
        Ui.admin(movement);
        open.setDisable(true);close.setDisable(true);movement.setDisable(true);
        reload();
    }
    @FXML private void reload() {
        Ui.load(()->App.services().cash.current(App.token()),s->{
            shift=s;
            boolean active=s!=null;
            Ui.visible(open,!active);
            Ui.visible(close,active);
            open.setDisable(active);
            close.setDisable(!active);
            movement.setDisable(!active);
            state.setText(active?"Aberto":"Fechado");
            owner.setText(active?s.terminal()+" · "+s.operator():"Nenhum turno aberto");
            initial.setText(active?money(s.start()):"—");
            expected.setText(active?money(s.expected()):"—");
            electronic.setText(active?money(s.pix().add(s.credit())):"—");
            cash.setText(active?money(s.cash()):"—");
            pix.setText(active?money(s.pix()):"—");
            credit.setText(active?money(s.credit()):"—");
            supply.setText(active?money(s.supply()):"—");
            withdraw.setText(active?money(s.withdrawal()):"—");
        });
    }
    @FXML private void openCash() {
        var amount=Ui.field("0,00");
        new Ui.Form("Abrir caixa","Abrir").add("Troco inicial (R$)",amount).show(()->{
            var value=parse(amount.getText());
            return ()->App.services().cash.open(App.token(),value);
        },()->done("Caixa aberto. Você já pode vender."));
    }
    @FXML private void closeCash() {
        var amount=Ui.field("");
        var reason=Ui.field("");
        var previous=shift;
        new Ui.Form("Fechar caixa","Confirmar fechamento")
            .hint("Gaveta esperada: "+money(previous.expected())+". Justifique diferenças ou o fechamento de outro operador.")
            .add("Contado (R$)",amount).add("Justificativa",reason).show(()->{
                var value=parse(amount.getText());
                var detail=reason.getText();
                return ()->App.services().cash.close(App.token(),previous,value,detail);
            },()->done("Caixa fechado. Diferença: "+money(parse(amount.getText()).subtract(previous.expected()))));
    }
    @FXML private void movement() {
        var type=Ui.combo(List.of("Suprimento","Sangria"),"Suprimento");
        var amount=Ui.field("");
        var reason=Ui.field("");
        long id=shift.id();
        new Ui.Form("Movimentar dinheiro","Registrar").add("Tipo",type).add("Valor (R$)",amount)
                .add("Justificativa",reason).show(()->{
                    boolean add=type.getValue().equals("Suprimento");
                    var value=parse(amount.getText());
                    String detail=reason.getText();
                    return ()->App.services().cash.movement(App.token(),id,add,value,detail);
                },()->done("Movimentação registrada."));
    }
    private void done(String message) {feedbackLabel.setText(message);reload();}
}
