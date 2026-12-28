package br.com.padaria3irmaos.service;

import br.com.padaria3irmaos.model.Product;
import br.com.padaria3irmaos.model.Sale;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import java.math.BigDecimal;

/** Fonte temporária de dados sintéticos para demonstrar os fluxos da interface. */
public final class DemoData {
    private DemoData() { }
    private static final ObservableList<Product> PRODUCTS = FXCollections.observableArrayList(
                new Product("P001", "Pão francês", "Pães", "kg", new BigDecimal("15.90"), 18, 8, "Ativo"),
                new Product("P002", "Pão de queijo", "Salgados", "un", new BigDecimal("2.50"), 42, 15, "Ativo"),
                new Product("P003", "Bolo de cenoura", "Bolos", "un", new BigDecimal("24.00"), 6, 3, "Ativo"),
                new Product("P004", "Café coado", "Bebidas", "un", new BigDecimal("5.00"), 30, 10, "Ativo"),
                new Product("P005", "Sonho de creme", "Doces", "un", new BigDecimal("6.50"), 9, 5, "Ativo"),
                new Product("P006", "Leite integral 1L", "Mercearia", "un", new BigDecimal("6.99"), 4, 8, "Reposição"));
    private static final ObservableList<String> CATEGORIES = FXCollections.observableArrayList("Pães", "Bolos", "Salgados", "Doces", "Bebidas", "Mercearia");
    public static ObservableList<Product> products() { return PRODUCTS; }
    public static ObservableList<String> categories() { return CATEGORIES; }
    public static ObservableList<Sale> sales() {
        return FXCollections.observableArrayList(
                new Sale("#1048", "10:42", "Marina Costa", "Pix", new BigDecimal("38.40"), "Concluída"),
                new Sale("#1047", "10:35", "Operador", "Dinheiro", new BigDecimal("21.00"), "Concluída"),
                new Sale("#1046", "10:19", "Marina Costa", "Cartão", new BigDecimal("52.90"), "Concluída"),
                new Sale("#1045", "09:58", "Paulo Alves", "Pix", new BigDecimal("17.50"), "Concluída"),
                new Sale("#1044", "09:41", "Marina Costa", "Dinheiro", new BigDecimal("29.80"), "Cancelada"));
    }
    public static String money(BigDecimal amount) { return "R$ " + amount.setScale(2).toString().replace('.', ','); }
}
