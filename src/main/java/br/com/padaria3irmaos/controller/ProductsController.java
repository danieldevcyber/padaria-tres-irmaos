package br.com.padaria3irmaos.controller;

import br.com.padaria3irmaos.App;
import br.com.padaria3irmaos.model.Item;
import br.com.padaria3irmaos.service.CatalogService.*;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import java.math.BigDecimal;
import java.util.*;
import static br.com.padaria3irmaos.model.Values.*;
import static br.com.padaria3irmaos.model.DomainException.require;

public final class ProductsController {
    @FXML private TableView<Item> productTable;
    @FXML private TextField searchField;
    @FXML private ComboBox<String> categoryFilter;
    @FXML private Button categories,newProductButton,edit,priceButton;
    @FXML private Label count,feedbackLabel;
    private Catalog catalog=new Catalog(List.of(),List.of());

    @FXML private void initialize() {
        Ui.admin(categories,newProductButton,edit,priceButton);
        Ui.selected(productTable,edit,priceButton);
        Ui.column(productTable,"Código",89,Item::code);
        Ui.column(productTable,"Produto",184,Item::name);
        Ui.column(productTable,"Categoria",122,Item::category);
        Ui.column(productTable,"Un.",65,Item::unit);
        Ui.column(productTable,"Preço",98,p->price(p.price()));
        Ui.column(productTable,"Saldo",83,p->number(p.balance()));
        Ui.column(productTable,"Situação",116,Item::status);
        searchField.textProperty().addListener(o->filter());
        categoryFilter.valueProperty().addListener(o->filter());
        reload();
    }
    @FXML private void reload() {
        Ui.load(()->App.services().catalog.list(App.token()),data->{
            catalog=data;
            var selected=categoryFilter.getValue();
            categoryFilter.getItems().setAll("Todas as categorias");
            categoryFilter.getItems().addAll(catalog.categories().stream().filter(Category::active).map(Category::name).toList());
            if(selected!=null && categoryFilter.getItems().contains(selected))categoryFilter.setValue(selected);
            else categoryFilter.getSelectionModel().selectFirst();
            filter();
        });
    }
    private void filter() {
        var category=categoryFilter.getValue();
        var rows=catalog.items().stream().filter(p->p.matches(searchField.getText())
                && (categoryFilter.getSelectionModel().getSelectedIndex()<=0 || p.category().equals(category))).toList();
        productTable.getItems().setAll(rows);
        count.setText("Catálogo · "+rows.size());
    }
    @FXML private void showCategories() {
        Category create=new Category(0,"＋ Nova categoria",true,0);
        var options=new ArrayList<>(catalog.categories());
        options.addFirst(create);
        var choice=Ui.combo(options,create);
        var name=Ui.field("");
        var active=Ui.check("Ativa",true);
        active.setDisable(true);
        choice.valueProperty().addListener((o,b,c)->{
            name.setText(c==create?"":c.name());active.setSelected(c.active());active.setDisable(c==create);
        });
        new Ui.Form("Categorias","Salvar").add("Cadastro",choice).add("Nome",name).add("Situação",active)
            .show(()->{
                var current=choice.getValue()==create?null:choice.getValue();
                String title=name.getText();boolean enabled=active.isSelected();
                return ()->App.services().catalog.category(App.token(),current,title,enabled);
            },()->done("Categoria salva."));
    }
    @FXML private void addProduct() { form(null); }
    @FXML private void editProduct() { form(productTable.getSelectionModel().getSelectedItem()); }
    private void form(Item item) {
        boolean create=item==null;
        var options=catalog.categories().stream().filter(Category::active).toList();
        if(options.isEmpty()){ Ui.error("Cadastre uma categoria ativa primeiro.");return; }
        var code=Ui.field(create?"":item.code());
        var barcode=Ui.field(create?"":item.barcode());
        var name=Ui.field(create?"":item.name());
        var group=Ui.combo(options,create?options.getFirst():options.stream()
                .filter(c->c.id()==item.categoryId()).findFirst().orElse(null));
        var unit=Ui.combo(List.of("UN","KG","L"),create?"UN":item.unit());
        var origin=Ui.combo(List.of("Produção própria","Revenda"),create||item.origin().equals("PRODUCAO")?"Produção própria":"Revenda");
        var tracked=Ui.check("Controlar estoque",create||item.tracked());
        tracked.setDisable(!create);
        var minimum=Ui.field(create?"0":number(item.minimum()));
        var initial=Ui.field("0");
        var price=Ui.field("");
        price.setPromptText("Opcional · sem preço não vende");
        var available=Ui.check("Disponível para venda",create||item.available());
        var active=Ui.check("Ativo",create||item.active());
        var f=new Ui.Form(create?"Novo produto":"Editar produto","Salvar")
                .add("Código interno",code).add("Código de barras",barcode).add("Nome",name)
                .add("Categoria",group).add("Unidade",unit).add("Origem",origin);
        if(create)f.add("Preço (R$)",price).add("Saldo inicial",initial);
        f.add("Estoque mínimo",minimum).add("Estoque",tracked).add("Venda",available).add("Situação",active);
        initial.disableProperty().bind(tracked.selectedProperty().not());
        minimum.disableProperty().bind(tracked.selectedProperty().not());
        f.show(()->{
            require(group.getValue()!=null,"Escolha a categoria.");
            Draft draft=new Draft(code.getText(),barcode.getText(),name.getText(),group.getValue().id(),unit.getValue(),
                    origin.getValue().equals("Revenda")?"REVENDA":"PRODUCAO",tracked.isSelected(),
                    tracked.isSelected()?parse(minimum.getText()):BigDecimal.ZERO,available.isSelected(),active.isSelected());
            var start=tracked.isSelected()?parse(initial.getText()):BigDecimal.ZERO;
            var amount=price.getText().isBlank()?null:parse(price.getText());
            return ()->App.services().catalog.save(App.token(),item,draft,amount,start);
        },()->done("Produto salvo."));
    }
    @FXML private void priceChange() {
        Item item=productTable.getSelectionModel().getSelectedItem();
        var amount=Ui.field("");
        var reason=Ui.field("");
        new Ui.Form("Alterar preço","Confirmar").hint(item.name()+" · Preço atual: "+price(item.price()))
                .add("Novo preço (R$)",amount).add("Motivo",reason).show(()->{
                    var next=parse(amount.getText());
                    String why=reason.getText();
                    return ()->App.services().catalog.changePrice(App.token(),item,next,why);
                },()->done("Preço atualizado. As vendas anteriores foram preservadas."));
    }
    private void done(String message) {feedbackLabel.setText(message);reload();}
}
