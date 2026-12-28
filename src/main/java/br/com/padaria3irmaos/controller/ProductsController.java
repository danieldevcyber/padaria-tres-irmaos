package br.com.padaria3irmaos.controller;

import br.com.padaria3irmaos.model.Product;
import br.com.padaria3irmaos.model.Session;
import br.com.padaria3irmaos.service.DemoData;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.GridPane;

import java.math.BigDecimal;

public final class ProductsController {

    @FXML
    private TableView<Product> productTable;

    @FXML
    private TextField searchField;

    @FXML
    private ComboBox<String> categoryFilter;

    @FXML
    private Button newProductButton;

    @FXML
    private Label feedbackLabel;

    @FXML
    private void initialize() {
        productTable.setItems(DemoData.products());

        bind("code", "Código");
        bind("name", "Produto");
        bind("category", "Categoria");
        bind("unit", "Unidade");
        bind("price", "Preço");
        bind("stock", "Saldo");
        bind("status", "Status");

        categoryFilter.getItems().setAll("Todas as categorias");
        categoryFilter.getItems().addAll(DemoData.categories());
        categoryFilter.setValue("Todas as categorias");

        boolean isAdmin = Session.isAdmin();
        newProductButton.setVisible(isAdmin);
        newProductButton.setManaged(isAdmin);

        FilteredList<Product> filteredProducts =
                new FilteredList<>(DemoData.products(), product -> true);

        searchField.textProperty().addListener(
                (observable, previousValue, currentValue) ->
                        applyFilter(filteredProducts)
        );

        categoryFilter.valueProperty().addListener(
                (observable, previousValue, currentValue) ->
                        applyFilter(filteredProducts)
        );

        productTable.setItems(filteredProducts);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void bind(String property, String title) {
        TableColumn column = new TableColumn(title);
        column.setCellValueFactory(new PropertyValueFactory<>(property));
        productTable.getColumns().add(column);
    }

    @FXML
    private void addProduct() {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Novo produto");
        dialog.setHeaderText(
                "Adicionar produto ao catálogo demonstrativo"
        );

        ButtonType saveButton =
                new ButtonType("Salvar", ButtonBar.ButtonData.OK_DONE);

        dialog.getDialogPane()
                .getButtonTypes()
                .addAll(saveButton, ButtonType.CANCEL);

        TextField nameField = new TextField();
        nameField.setPromptText("Ex.: Pão integral");

        ComboBox<String> categoryCombo = new ComboBox<>();
        categoryCombo.getItems().setAll(DemoData.categories());
        categoryCombo.setEditable(true);

        if (!DemoData.categories().isEmpty()) {
            categoryCombo.setValue(DemoData.categories().get(0));
        }

        ComboBox<String> unitCombo = new ComboBox<>();
        unitCombo.getItems().setAll("un", "kg");
        unitCombo.setValue("un");

        TextField priceField = new TextField();
        priceField.setPromptText("0,00");

        TextField stockField = new TextField("0");
        TextField minimumField = new TextField("0");

        GridPane form = new GridPane();
        form.setHgap(12);
        form.setVgap(10);
        form.setPadding(new Insets(8));

        form.addRow(0, new Label("Nome"), nameField);
        form.addRow(1, new Label("Categoria"), categoryCombo);
        form.addRow(2, new Label("Unidade"), unitCombo);
        form.addRow(3, new Label("Preço (R$)"), priceField);
        form.addRow(4, new Label("Saldo inicial"), stockField);
        form.addRow(5, new Label("Estoque mínimo"), minimumField);

        dialog.getDialogPane().setContent(form);

        dialog.showAndWait()
                .filter(saveButton::equals)
                .ifPresent(button -> saveProduct(
                        nameField,
                        categoryCombo,
                        unitCombo,
                        priceField,
                        stockField,
                        minimumField
                ));
    }

    private void saveProduct(
            TextField nameField,
            ComboBox<String> categoryCombo,
            ComboBox<String> unitCombo,
            TextField priceField,
            TextField stockField,
            TextField minimumField
    ) {
        try {
            String cleanPrice =
                    priceField.getText().trim().replace(',', '.');

            Product product = new Product(
                    "P" + String.format(
                            "%03d",
                            DemoData.products().size() + 1
                    ),
                    nameField.getText().trim(),
                    categoryCombo.getValue().trim(),
                    unitCombo.getValue(),
                    new BigDecimal(cleanPrice),
                    Integer.parseInt(stockField.getText().trim()),
                    Integer.parseInt(minimumField.getText().trim()),
                    "Ativo"
            );

            if (product.name().isBlank()
                    || product.category().isBlank()
                    || product.price().signum() < 0
                    || product.stock() < 0
                    || product.minimum() < 0) {
                throw new IllegalArgumentException();
            }

            DemoData.products().add(product);
            feedbackLabel.setText(
                    "Produto adicionado aos dados desta sessão."
            );

        } catch (RuntimeException exception) {
            new Alert(
                    Alert.AlertType.ERROR,
                    "Informe nome, categoria, preço e quantidades válidas.",
                    ButtonType.OK
            ).showAndWait();
        }
    }

    @FXML
    private void showCategories() {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Categorias");
        dialog.setHeaderText("Categorias de produtos");

        ButtonType addButton =
                new ButtonType("Adicionar", ButtonBar.ButtonData.OK_DONE);

        dialog.getDialogPane()
                .getButtonTypes()
                .addAll(addButton, ButtonType.CLOSE);

        ListView<String> categoryList =
                new ListView<>(DemoData.categories());
        categoryList.setPrefHeight(190);

        TextField nameField = new TextField();
        nameField.setPromptText("Nome da nova categoria");

        javafx.scene.layout.VBox content =
                new javafx.scene.layout.VBox(
                        10,
                        categoryList,
                        nameField
                );
        content.setPadding(new Insets(8));

        dialog.getDialogPane().setContent(content);

        dialog.showAndWait()
                .filter(addButton::equals)
                .ifPresent(button -> {
                    String categoryName = nameField.getText().trim();

                    boolean alreadyExists =
                            DemoData.categories()
                                    .stream()
                                    .anyMatch(existing ->
                                            existing.equalsIgnoreCase(
                                                    categoryName
                                            )
                                    );

                    if (categoryName.isBlank()) {
                        feedbackLabel.setText(
                                "Digite o nome da categoria."
                        );
                    } else if (alreadyExists) {
                        feedbackLabel.setText(
                                "Essa categoria já existe."
                        );
                    } else {
                        DemoData.categories().add(categoryName);
                        categoryFilter.getItems().add(categoryName);
                        feedbackLabel.setText(
                                "Categoria adicionada aos dados desta sessão."
                        );
                    }
                });
    }

    private void applyFilter(FilteredList<Product> filteredProducts) {
        String searchText = searchField.getText() == null
                ? ""
                : searchField.getText().trim().toLowerCase();

        String selectedCategory = categoryFilter.getValue();

        filteredProducts.setPredicate(product -> {
            boolean matchesSearch =
                    searchText.isBlank()
                            || (product.name()
                            + product.code()
                            + product.category())
                            .toLowerCase()
                            .contains(searchText);

            boolean matchesCategory =
                    selectedCategory == null
                            || selectedCategory.equals(
                            "Todas as categorias"
                    )
                            || product.category().equals(selectedCategory);

            return matchesSearch && matchesCategory;
        });
    }
}