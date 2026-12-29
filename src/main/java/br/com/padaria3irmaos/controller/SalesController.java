package br.com.padaria3irmaos.controller;

import br.com.padaria3irmaos.App;
import br.com.padaria3irmaos.service.SaleService.*;
import br.com.padaria3irmaos.service.CancellationService.Destination;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import static br.com.padaria3irmaos.model.Values.*;
import static br.com.padaria3irmaos.model.DomainException.require;

public final class SalesController {
    @FXML private TableView<Summary> salesTable;
    @FXML private TextField query;
    @FXML private DatePicker from,to;
    @FXML private ComboBox<String> state;
    @FXML private Label detail,feedbackLabel;
    @FXML private Button items,request,reject,approve;
    private List<Summary> rows=List.of();

    @FXML private void initialize() {
        Ui.column(salesTable,"Venda",82,v->"#"+v.number());
        Ui.column(salesTable,"Data e hora",147,v->v.time().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")));
        Ui.column(salesTable,"Operador",137,Summary::operator);
        Ui.column(salesTable,"Pagamento",136,Summary::methods);
        Ui.column(salesTable,"Total",95,v->money(v.total()));
        Ui.column(salesTable,"Situação",161,Summary::state);
        state.getItems().setAll("Todas","Concluída","Cancelamento solicitado","Cancelada");
        state.getSelectionModel().selectFirst();
        state.valueProperty().addListener(o->filter());
        salesTable.getSelectionModel().selectedItemProperty().addListener(o->select());
        Ui.admin(reject,approve);
        select();reload();
    }
    private Summary selected() {return salesTable.getSelectionModel().getSelectedItem();}
    private void select() {
        var v=selected();
        items.setDisable(v==null);
        request.setDisable(v==null || v.requestId()!=null || !"CONCLUIDA".equals(v.status()));
        boolean waiting=v!=null && "SOLICITADO".equals(v.requestStatus());
        reject.setDisable(!waiting);approve.setDisable(!waiting);
        detail.setText(v==null?"Selecione uma venda para consultar os itens.":"Venda #"+v.number()+
                " · "+(v.customer()==null?"Consumidor não identificado":v.customer())+
                (v.reason()==null?"":" · Motivo: "+v.reason()));
    }
    @FXML private void clear() {
        query.clear();from.setValue(null);to.setValue(null);state.getSelectionModel().selectFirst();reload();
    }
    @FXML private void reload() {
        var start=from.getValue();var end=to.getValue();var search=query.getText();
        Ui.load(()->App.services().sales.history(App.token(),start,end,search),result->{
            rows=result;filter();
            feedbackLabel.setText(rows.size()==500?"Últimas 500 vendas. Refine o período.":"");
        });
    }
    private void filter() {
        salesTable.getItems().setAll(rows.stream().filter(v->state.getSelectionModel().getSelectedIndex()==0
                || v.state().equals(state.getValue())).toList());
        select();
    }
    @FXML private void showItems() {
        var sale=selected();
        Ui.load(()->App.services().sales.items(App.token(),sale.id()),lines->{
            TableView<Detail> table=new TableView<>();
            Ui.column(table,"Produto",176,Detail::product);
            Ui.column(table,"Qtd.",112,l->number(l.amount())+" "+l.unit());
            Ui.column(table,"Unitário",105,l->price(l.price()));
            Ui.column(table,"Subtotal",106,l->money(l.total()));
            table.getItems().setAll(lines);table.setPrefSize(Ui.dialogWidth(590)-40,Ui.dialogContentHeight(265));
            Dialog<ButtonType> dialog=new Dialog<>();
            dialog.initOwner(App.window());dialog.setTitle("Itens vendidos");
            dialog.setHeaderText("Venda #"+sale.number()+" · "+sale.methods()+" · "+money(sale.total()));
            dialog.getDialogPane().setContent(table);
            dialog.getDialogPane().getStylesheets().add(App.stylesheet());
            dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
            dialog.showAndWait();
        });
    }
    @FXML private void request() {
        var sale=selected();
        var reason=Ui.field("");
        new Ui.Form("Solicitar cancelamento · #"+sale.number(),"Solicitar")
                .hint("Pedido integral de "+money(sale.total())+". A venda continua válida até a aprovação do administrador.")
                .add("Motivo",reason).show(()->{
                    String detail=reason.getText();
                    return ()->App.services().cancellations.request(App.token(),sale.id(),detail);
                },()->{state.getSelectionModel().selectFirst();reload();});
    }
    @FXML private void reject() {
        var sale=selected();
        var reason=Ui.field("");
        new Ui.Form("Rejeitar solicitação · #"+sale.number(),"Rejeitar")
                .add("Motivo",reason).show(()->{
                    String detail=reason.getText();
                    return ()->App.services().cancellations.reject(App.token(),sale.requestId(),detail);
                },this::reload);
    }
    @FXML private void approve() {
        var sale=selected();
        Ui.load(()->App.services().sales.items(App.token(),sale.id()),lines->{
            var form=new Ui.Form("Cancelamento integral · #"+sale.number(),"Registrar estorno")
                    .hint("Valor: "+money(sale.total())+" · "+sale.methods()+". Exige caixa aberto. Apenas mercadoria apta pode voltar ao estoque.")
                    .hint("Motivo: "+sale.reason());
            Map<Long,ComboBox<Destination>> choices=new LinkedHashMap<>();
            for(var l:lines) {
                List<Destination> options=l.tracked()?List.of(Destination.values()):List.of(Destination.SEM_RETORNO,Destination.DESCARTE);
                var choice=Ui.combo(options,null);
                form.add(l.product()+" · "+number(l.amount())+" "+l.unit(),choice);
                choices.put(l.id(),choice);
            }
            var refunded=Ui.check("Devolução ao cliente confirmada",false);
            form.hint("O sistema registra a devolução, mas não envia dinheiro nem aciona a operadora.").add("Confirmação",refunded);
            form.show(()->{
                Map<Long,Destination> values=new HashMap<>();
                choices.forEach((id,box)->{
                    require(box.getValue()!=null,"Escolha a destinação de cada produto.");
                    values.put(id,box.getValue());
                });
                boolean accepted=refunded.isSelected();
                return ()->App.services().cancellations.complete(App.token(),sale.requestId(),values,accepted);
            },this::reload);
        });
    }
}
