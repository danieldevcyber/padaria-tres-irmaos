package br.com.padaria3irmaos.controller;

import br.com.padaria3irmaos.App;
import br.com.padaria3irmaos.model.Item;
import br.com.padaria3irmaos.service.CatalogService.Movement;
import javafx.fxml.FXML;
import javafx.scene.layout.GridPane;
import javafx.scene.control.*;
import java.util.List;
import static br.com.padaria3irmaos.model.Values.*;
import static br.com.padaria3irmaos.model.DomainException.require;

public final class StockController {
    @FXML private TableView<Item> stockTable;
    @FXML private GridPane metrics;
    @FXML private Button movementButton;
    @FXML private Label feedbackLabel,count,low;
    @FXML private TextField filter;
    @FXML private CheckBox onlyLow;
    private List<Item> items=List.of();
    @FXML private void initialize() {
        Ui.metrics(metrics);
        Ui.admin(movementButton);
        Ui.selected(stockTable,movementButton);
        Ui.column(stockTable,"Produto",210,Item::name);
        Ui.column(stockTable,"Categoria",132,Item::category);
        Ui.column(stockTable,"Un.",70,Item::unit);
        Ui.column(stockTable,"Saldo",100,p->number(p.balance()));
        Ui.column(stockTable,"Mínimo",100,p->number(p.minimum()));
        Ui.column(stockTable,"Situação",135,Item::status);
        filter.textProperty().addListener(o->filter());
        onlyLow.selectedProperty().addListener(o->filter());
        reload();
    }
    @FXML private void reload() {
        Ui.load(()->App.services().catalog.stock(App.token()),rows->{
            items=rows;
            count.setText(String.valueOf(items.size()));
            low.setText(String.valueOf(items.stream().filter(i->i.active()&&i.low()).count()));
            if(App.account().admin()&&feedbackLabel.getText().isEmpty())
                feedbackLabel.setText("Selecione o produto para movimentar. Consulte o histórico em Relatórios.");
            filter();
        });
    }
    private void filter() {
        stockTable.getItems().setAll(items.stream().filter(i->i.matches(filter.getText())&&
                (!onlyLow.isSelected() || i.active() && i.low())).toList());
    }
    @FXML private void registerMovement() {
        Item p=stockTable.getSelectionModel().getSelectedItem();
        var type=Ui.combo(List.of(Movement.values()),null);
        var qty=Ui.field("");
        var reason=Ui.field("");
        new Ui.Form("Movimentar estoque","Registrar")
                .hint(p.name()+" · Saldo atual: "+number(p.balance())+" "+p.unit()+". Informe a quantidade movimentada.")
                .add("Movimento",type).add("Quantidade",qty).add("Motivo",reason)
                .show(()->{
                    var action=type.getValue();
                    require(action!=null,"Escolha o tipo de movimento.");
                    var value=parse(qty.getText());
                    String detail=reason.getText();
                    return ()->App.services().catalog.move(App.token(),p.id(),action,value,detail);
                },()->{feedbackLabel.setText("Movimento registrado.");reload();});
    }
}
