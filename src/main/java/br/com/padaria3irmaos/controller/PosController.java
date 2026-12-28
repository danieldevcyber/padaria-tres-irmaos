package br.com.padaria3irmaos.controller;

import br.com.padaria3irmaos.App;
import br.com.padaria3irmaos.model.*;
import br.com.padaria3irmaos.model.Checkout.*;
import br.com.padaria3irmaos.service.CashService.Shift;
import br.com.padaria3irmaos.service.PeopleService.Person;
import javafx.beans.binding.Bindings;
import javafx.collections.*;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.input.*;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static br.com.padaria3irmaos.model.Values.*;
import static br.com.padaria3irmaos.model.DomainException.require;

public final class PosController {
    @FXML private TextField searchField;
    @FXML private ListView<Item> resultsList;
    @FXML private TableView<Line> cartTable;
    @FXML private Label totalLabel,feedbackLabel,shiftLabel,cartTitle;
    @FXML private ComboBox<Method> payment;
    @FXML private Button addButton,removeButton,quantityButton,finishButton;
    private final ObservableList<Line> cart=FXCollections.observableArrayList();
    private List<Item> items=List.of();
    private Shift shift;
    private Person client;
    private UUID operation=UUID.randomUUID();
    private record Data(Shift shift,List<Item> items) {}

    @FXML private void initialize() {
        resultsList.setCellFactory(list->new ListCell<>(){
            @Override protected void updateItem(Item p,boolean empty) {
                super.updateItem(p,empty);
                setText(empty||p==null?null:p.name()+"  ·  "+price(p.price())+"/"+p.unit()+
                        (p.available()&&p.price()!=null&&(!p.tracked()||p.balance().signum()>0)?"":" · "+p.status()));
                setWrapText(true);
            }
        });
        cartTable.setItems(cart);
        Ui.column(cartTable,"Produto",172,l->l.product().name());
        Ui.column(cartTable,"Qtd.",85,l->number(l.amount())+" "+l.product().unit());
        Ui.column(cartTable,"Unitário",97,l->price(l.product().price()));
        Ui.column(cartTable,"Total",92,l->money(l.subtotal()));
        Ui.selected(cartTable,removeButton,quantityButton);
        addButton.disableProperty().bind(resultsList.getSelectionModel().selectedItemProperty().isNull());
        payment.getItems().setAll(Method.values());
        finishButton.disableProperty().bind(Bindings.isEmpty(cart).or(payment.valueProperty().isNull()));
        searchField.textProperty().addListener(o->filter());
        resultsList.setOnKeyPressed(e->{if(e.getCode()==KeyCode.ENTER)addSelected();});
        resultsList.setOnMouseClicked(e->{if(e.getButton()==MouseButton.PRIMARY&&e.getClickCount()==2)addSelected();});
        load(false);
    }
    void shortcut(KeyEvent event) {
        if(event.isControlDown() && event.getCode()==KeyCode.F) {searchField.requestFocus();searchField.selectAll();}
        else switch(event.getCode()) {
            case F2 -> quantityButton.fire();
            case F4 -> payment.show();
            case F8 -> removeButton.fire();
            case F12 -> finishButton.fire();
            default -> {return;}
        }
        event.consume();
    }
    boolean mayLeave() {
        return cart.isEmpty() || Ui.confirm("Descartar carrinho?","Os itens ainda não foram vendidos.");
    }
    @FXML private void refresh() { load(true); }
    private void load(boolean review) {
        Ui.load(()->new Data(App.services().cash.current(App.token()),App.services().catalog.list(App.token()).items()),data->{
            items=data.items.stream().filter(Item::active).toList();
            shift=data.shift;
            boolean own=shift!=null && shift.user()==App.account().id();
            shiftLabel.setText(own?shift.terminal()+" · Aberto":"Abra seu caixa para vender");
            resultsList.setDisable(!own);
            searchField.setDisable(!own);
            filter();
            if(review && !cart.isEmpty()) {
                var updated=new ArrayList<Line>();
                for(var line:cart) {
                    Item p=items.stream().filter(i->i.id()==line.product().id()).findFirst().orElse(null);
                    if(p==null || !p.available() || p.price()==null || !p.unit().equals(line.product().unit())) {
                        feedbackLabel.setText("Remova "+line.product().name()+" e atualize novamente.");
                        return;
                    }
                    updated.add(new Line(p,line.amount()));
                }
                cart.setAll(updated);
                feedbackLabel.setText("Confira os preços e as quantidades atualizados.");
            }
            if(!own)feedbackLabel.setText("Acesse Caixa para abrir o turno.");
            else if(items.isEmpty())feedbackLabel.setText("Cadastre produtos para iniciar uma venda.");
            else if(cart.isEmpty() && review)feedbackLabel.setText("Produtos atualizados.");
            totalLabel.setText(money(totalAmount()));
            if(own)searchField.requestFocus();
        });
    }
    private void filter() {
        resultsList.getItems().setAll(items.stream().filter(p->p.matches(searchField.getText())).toList());
        resultsList.getSelectionModel().selectFirst();
    }
    private BigDecimal totalAmount() {return cart.stream().map(Line::subtotal).reduce(BigDecimal.ZERO,BigDecimal::add);}
    private void changed() {
        totalLabel.setText(money(totalAmount()));
        searchField.clear();
        searchField.requestFocus();
    }
    @FXML private void addSelected() {
        Item p=resultsList.getSelectionModel().getSelectedItem();
        if (p==null || resultsList.isDisabled())return;
        if (!p.available()||p.price()==null) {feedbackLabel.setText(p.name()+": "+p.status());return;}
        if (!p.unit().equals("UN")) {quantityDialog(p,-1);return;}
        int index=-1;
        for(int i=0;i<cart.size();i++) if(cart.get(i).product().id()==p.id()) {index=i;break;}
        try {
            var amount=index<0?BigDecimal.ONE:cart.get(index).amount().add(BigDecimal.ONE);
            put(index,validated(p,index,amount));
        } catch(DomainException e) {feedbackLabel.setText(e.getMessage());}
    }
    private Line validated(Item p,int index,BigDecimal amount) {
        Line next=new Line(p,amount);
        BigDecimal sum=next.amount();
        for(int i=0;i<cart.size();i++)if(i!=index && cart.get(i).product().id()==p.id())sum=sum.add(cart.get(i).amount());
        require(!p.tracked() || p.balance().compareTo(sum)>=0,"Disponível: "+number(p.balance())+" "+p.unit()+".");
        require(next.subtotal().signum()>0,"O valor mínimo do item é R$ 0,01.");
        return next;
    }
    private void put(int index,Line line) {
        if(index<0)cart.add(line);else cart.set(index,line);
        feedbackLabel.setText(line.product().name()+" · "+number(line.amount())+" "+line.product().unit());
        changed();
    }
    @FXML private void editQuantity() {
        int i=cartTable.getSelectionModel().getSelectedIndex();
        if(i>=0)quantityDialog(cart.get(i).product(),i);
    }
    private void quantityDialog(Item p,int index) {
        var field=Ui.field(index<0?"":number(cart.get(index).amount()));
        var next=new AtomicReference<Line>();
        new Ui.Form(p.name(),index<0?"Adicionar":"Atualizar")
                .hint(price(p.price())+" por "+p.unit()+(p.tracked()?" · Saldo: "+number(p.balance()):""))
                .add("Quantidade ("+p.unit()+")",field).show(()->{
                    next.set(validated(p,index,parse(field.getText())));
                    return ()->{};
                },()->put(index,next.get()));
    }
    @FXML private void removeSelected() {
        int i=cartTable.getSelectionModel().getSelectedIndex();
        if(i<0)return;
        feedbackLabel.setText(cart.remove(i).product().name()+" removido.");
        changed();
    }
    @FXML private void customer() {
        if(client!=null) {
            if(Ui.confirm("Retirar cliente da venda?",client.name())) {client=null;cartTitle.setText("Venda atual");}
            return;
        }
        TextInputDialog query=new TextInputDialog();
        query.initOwner(App.window());
        query.setTitle("Identificar cliente");
        query.setHeaderText("Digite o nome (2 letras ou mais) ou CPF/CNPJ");
        query.showAndWait().ifPresent(term->{
            if(term.strip().length()<2){feedbackLabel.setText("Digite pelo menos dois caracteres.");return;}
            Ui.load(()->App.services().people.list(App.token(),false,term).stream().filter(Person::active).toList(),list->{
                if(list.isEmpty()){feedbackLabel.setText("Nenhum cliente ativo encontrado.");return;}
                ChoiceDialog<Person> dialog=new ChoiceDialog<>(list.getFirst(),list);
                dialog.initOwner(App.window());dialog.setTitle("Cliente");dialog.setHeaderText("Confirme o cliente desta venda");
                dialog.showAndWait().ifPresent(p->{client=p;cartTitle.setText(p.name());cartTitle.setTooltip(new Tooltip(p.name()));});
            });
        });
    }

    @FXML private void finishSale() {
        if(shift==null || shift.user()!=App.account().id()) {feedbackLabel.setText("Abra seu caixa e atualize a tela.");return;}
        Method method=payment.getValue();
        if(method==null || cart.isEmpty())return;
        var amount=totalAmount();
        var form=new Ui.Form("Concluir venda · "+money(amount),"Registrar venda")
                .hint(method+" · "+(client==null?"Consumidor não identificado":client.name()));
        var received=Ui.field(number(amount));
        var change=new Label(money(BigDecimal.ZERO));
        var confirmed=Ui.check("Recebimento confirmado",false);
        if(method==Method.DINHEIRO) {
            received.textProperty().addListener((o,b,t)->{
                try {
                    var diff=parse(t).subtract(amount);
                    change.setText(diff.signum()<0?"Faltam "+money(diff.abs()):money(diff));
                } catch(DomainException e){change.setText("—");}
            });
            form.add("Recebido (R$)",received).add("Troco",change);
        } else form.hint("Confira o pagamento no banco ou na maquininha. O sistema não realiza a cobrança.").add("Confirmação",confirmed);
        var result=new AtomicReference<Result>();
        form.show(()->{
            var order=new Checkout(operation,shift.id(),cart,client==null?null:client.id(),method,
                    method==Method.DINHEIRO?parse(received.getText()):null,confirmed.isSelected());
            return ()->result.set(App.services().sales.checkout(App.token(),order));
        },()->{
            var sale=result.get();
            operation=UUID.randomUUID();
            cart.clear();payment.setValue(null);client=null;cartTitle.setText("Venda atual");cartTitle.setTooltip(null);
            changed();
            feedbackLabel.setText("Venda #"+sale.number()+" · "+money(sale.amount())+" · "+method+
                    (method==Method.DINHEIRO?" · Troco "+money(sale.change()):""));
            load(false);
        });
    }
}
