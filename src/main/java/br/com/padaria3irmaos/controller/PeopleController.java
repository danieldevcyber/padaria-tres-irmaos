package br.com.padaria3irmaos.controller;

import br.com.padaria3irmaos.App;
import br.com.padaria3irmaos.model.*;
import br.com.padaria3irmaos.service.PeopleService.*;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import java.util.*;
import static br.com.padaria3irmaos.model.Values.*;
import static br.com.padaria3irmaos.model.DomainException.require;

public final class PeopleController {
    @FXML private TableView<Person> people;
    @FXML private TextField search;
    @FXML private Label feedbackLabel;
    @FXML private Button edit,receive;
    private boolean supplier;
    @FXML private void initialize() {
        supplier=receive!=null;
        Ui.admin(edit);
        Ui.selected(people,edit);
        if(supplier)Ui.selected(people,receive);
        Ui.column(people,"Código",80,p->String.valueOf(p.id()));
        Ui.column(people,supplier?"Razão social":"Nome",240,Person::name);
        if(App.account().admin()) {
            Ui.column(people,"Documento",150,Person::document);
            Ui.column(people,"Telefone",140,Person::phone);
            Ui.column(people,"Situação",102,p->p.active()?"Ativo":"Inativo");
        }
        reload();
    }
    @FXML private void reload() {
        String q=search.getText();
        Ui.load(()->App.services().people.list(App.token(),supplier,q),rows->{
            people.getItems().setAll(rows);
            feedbackLabel.setText(!App.account().admin()&&q.strip().length()<2?"Digite ao menos dois caracteres para consultar.":
                    rows.size()+" registro(s)."+(supplier?" Selecione o fornecedor para receber mercadorias.":""));
        });
    }
    @FXML private void create() { form(null); }
    @FXML private void edit() { form(people.getSelectionModel().getSelectedItem()); }
    private void form(Person current) {
        boolean fresh=current==null;
        var name=Ui.field(fresh?"":current.name());
        var document=Ui.field(fresh?"":current.document());
        document.setPromptText(supplier?"Obrigatório":"Opcional");
        var phone=Ui.field(fresh?"":current.phone());
        var email=Ui.field(fresh?"":current.email());
        var address=Ui.field(fresh?"":current.address());
        var active=Ui.check("Ativo",fresh||current.active());
        var f=new Ui.Form((fresh?"Cadastrar ":"Editar ")+(supplier?"fornecedor":"cliente"),"Salvar")
                .add(supplier?"Razão social":"Nome",name).add("CPF/CNPJ",document).add("Telefone",phone);
        if(App.account().admin()) f.add("E-mail",email).add("Endereço",address).add("Situação",active);
        f.show(()->{
            var p=new Person(fresh?0:current.id(),name.getText(),document.getText(),phone.getText(),
                    optional(email.getText()),optional(address.getText()),active.isSelected(),fresh?0:current.version());
            return ()->App.services().people.save(App.token(),supplier,p);
        },()->{search.setText(name.getText());reload();});
    }
    @FXML private void receive() {
        Person selected=people.getSelectionModel().getSelectedItem();
        if(!selected.active()){Ui.error("Selecione um fornecedor ativo.");return;}
        Ui.load(()->App.services().catalog.stock(App.token()).stream().filter(Item::active).toList(),products->{
            if(products.isEmpty()) {Ui.error("Cadastre um produto ativo com controle de estoque.");return;}
            receipt(selected,products);
        });
    }
    private void receipt(Person selected,List<Item> products) {
        var document=Ui.field("");
        var series=Ui.field("");
        var lines=new ArrayList<ReceiptLine>();
        var details=new ListView<String>();details.setPrefHeight(95);
        details.setPlaceholder(new Label("Adicione o primeiro produto."));
        var add=new Button("Incluir produto");
        var remove=new Button("Retirar selecionado");
        remove.disableProperty().bind(details.getSelectionModel().selectedItemProperty().isNull());
        var sum=new Label(money(java.math.BigDecimal.ZERO));
        Runnable calculate=()->sum.setText(money(lines.stream().map(l->total(l.qty(),l.cost()))
                .reduce(java.math.BigDecimal.ZERO,java.math.BigDecimal::add)));
        remove.setOnAction(e->{
            int index=details.getSelectionModel().getSelectedIndex();
            if(index>=0) { lines.remove(index); details.getItems().remove(index); calculate.run(); }
        });
        add.setOnAction(e->{
            var product=Ui.combo(products,null);
            var qty=Ui.field("");
            var cost=Ui.field("");
            var batch=Ui.field("");
            var expiry=new DatePicker();expiry.setEditable(false);
            new Ui.Form("Produto recebido","Incluir").add("Produto",product).add("Quantidade",qty)
                    .add("Custo unitário (R$)",cost).add("Lote",batch).add("Validade",expiry)
                    .show(()->{
                        Item p=product.getValue();
                        require(p!=null,"Escolha o produto.");
                        var amount=quantity(p.unit(),parse(qty.getText()),false);
                        var unit=decimal(parse(cost.getText()),4,true);
                        lines.add(new ReceiptLine(p.id(),amount,unit,batch.getText(),expiry.getValue()));
                        details.getItems().add(p.name()+" · "+number(amount)+" "+p.unit()+" · "+money(total(amount,unit)));
                        calculate.run();
                        return ()->{};
                    },()->{});
        });
        UUID op=UUID.randomUUID();
        new Ui.Form("Entrada de mercadorias","Confirmar entrada").hint(selected.name())
                .add("Nº documento",document).add("Série",series).add("Mercadorias",add).add("Itens",details)
                .add("Correção",remove).add("Total",sum)
                .show(()->{
                    String doc=document.getText(),serie=series.getText();
                    require(!lines.isEmpty(),"Inclua ao menos um produto.");
                    List<ReceiptLine> saved=List.copyOf(lines);
                    return ()->App.services().people.receive(App.token(),selected.id(),doc,serie,saved,op);
                },()->feedbackLabel.setText("Entrada confirmada. Estoque atualizado · "+sum.getText()));
    }
}
