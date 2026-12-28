package br.com.padaria3irmaos.controller;

import br.com.padaria3irmaos.App;
import br.com.padaria3irmaos.service.SaleService.Summary;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.time.format.DateTimeFormatter;
import java.util.function.Consumer;
import static br.com.padaria3irmaos.model.Values.money;

public final class DashboardController {
    @FXML private Label welcome,scope,total,count,shift,low,tip;
    @FXML private Node adminSummary;
    @FXML private GridPane metrics;
    @FXML private TableView<Summary> salesTable;
    @FXML private Button quickPos,quickCash,quickStock;
    private int cards;
    @FXML private void initialize() {
        var user=App.account();
        cards=user.admin()?4:3;
        welcome.setText("Olá, "+user.name().split(" ")[0]+"!");
        scope.setText(user.admin()?"Hoje · vendas concluídas da loja":"Hoje · suas vendas concluídas");
        Ui.admin(adminSummary);
        arrange();
        metrics.widthProperty().addListener(o->arrange());
        Ui.column(salesTable,"Venda",74,s->"#"+s.number());
        Ui.column(salesTable,"Hora",74,s->s.time().format(DateTimeFormatter.ofPattern("HH:mm")));
        Ui.column(salesTable,"Pagamento",122,Summary::methods);
        Ui.column(salesTable,"Total",96,s->money(s.total()));
        Ui.column(salesTable,"Situação",122,Summary::state);
        salesTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        Platform.runLater(this::reload);
    }
    @FXML private void reload() {
        Ui.load(()->App.services().sales.panel(App.token()),p->{
            total.setText(money(p.today()));
            count.setText(String.valueOf(p.count()));
            low.setText(String.valueOf(p.lowStock()));
            shift.setText(p.open()?"Aberto":"Fechado");
            tip.setText(p.open()?"No PDV, use Ctrl + F para buscar um produto.":"Abra o caixa para começar a vender.");
            salesTable.getItems().setAll(p.recent());
        });
    }
    void navigate(Consumer<String> go) {
        quickPos.setOnAction(e->go.accept("pos"));
        quickCash.setOnAction(e->go.accept("cash"));
        quickStock.setOnAction(e->go.accept("stock"));
    }
    private void arrange() {
        int cols=cards==4 && metrics.getWidth()<800?2:cards;
        if(cols==metrics.getColumnConstraints().size())return;
        metrics.getColumnConstraints().clear();
        for(int i=0;i<cols;i++) {
            ColumnConstraints c=new ColumnConstraints();
            c.setPercentWidth(100.0/cols);
            metrics.getColumnConstraints().add(c);
        }
        for(int i=0;i<cards;i++)GridPane.setConstraints(metrics.getChildren().get(i),i%cols,i/cols);
    }
}
