package br.com.padaria3irmaos.controller;

import br.com.padaria3irmaos.App;
import br.com.padaria3irmaos.model.DomainException;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Screen;
import java.util.*;
import java.util.function.*;

final class Ui {
    private static final Object ADAPTIVE_TABLE = new Object();
    private Ui() {}
    static void visible(Node n,boolean value) { n.setVisible(value); n.setManaged(value); }
    static void admin(Node... nodes) {
        for(Node node:nodes) visible(node,App.account().admin());
    }
    static <T> void load(Supplier<T> work, Consumer<T> success) {
        App.run(work,success,Ui::error);
    }
    static <T> void column(TableView<T> table,String name,double width,Function<T,String> value) {
        TableColumn<T,String> column=new TableColumn<>(name);
        column.setCellValueFactory(d->new ReadOnlyStringWrapper(value.apply(d.getValue())));
        column.setMinWidth(Math.min(width, Math.max(Math.ceil(width * .76), name.length() * 8 + 24)));
        column.setCellFactory(c -> new TableCell<>() {
            private final Tooltip fullText = new Tooltip();
            {
                fullText.setWrapText(true);
                fullText.setMaxWidth(360);
                fullText.textProperty().bind(textProperty());
                textTruncatedProperty().addListener((obs, old, clipped) -> setTooltip(clipped ? fullText : null));
            }
            @Override protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty ? null : item);
            }
        });
        column.setPrefWidth(width);
        column.setSortable(false);
        table.getColumns().add(column);
        if (table.getProperties().putIfAbsent(ADAPTIVE_TABLE, true) == null) {
            if (table.getPlaceholder() == null) table.setPlaceholder(new Label("Nenhum registro encontrado."));
            table.widthProperty().addListener(o -> fitColumns(table));
        }
        fitColumns(table);
    }

    // O JavaFX oculta a barra horizontal no modo restrito, mesmo quando as colunas não cabem.
    private static void fitColumns(TableView<?> table) {
        double minimum = table.getColumns().stream().mapToDouble(TableColumn::getMinWidth).sum();
        table.setColumnResizePolicy(table.getWidth() >= minimum + 20
                ? TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS : TableView.UNCONSTRAINED_RESIZE_POLICY);
    }

    static void metrics(GridPane grid) {
        var cards = grid.getChildren().stream().filter(Node::isManaged).toList();
        grid.widthProperty().addListener((obs, old, width) -> {
            int count = cards.size();
            int columns = width.doubleValue() >= count * 174 ? count : 2;
            if (grid.getColumnConstraints().size() == columns) return;
            grid.getColumnConstraints().clear();
            for (int i = 0; i < columns; i++) {
                ColumnConstraints column = new ColumnConstraints();
                column.setPercentWidth(100.0 / columns);
                grid.getColumnConstraints().add(column);
            }
            for (int i = 0; i < count; i++) {
                int span = i == count - 1 && count % columns == 1 ? columns : 1;
                GridPane.setConstraints(cards.get(i), i % columns, i / columns, span, 1);
            }
        });
    }

    static double dialogWidth(double preferred) {
        return Math.min(preferred, Math.min(App.window().getWidth() - 28, screenBounds().getWidth() - 40));
    }
    static double dialogContentHeight(double preferred) {
        return Math.min(preferred, Math.min(App.window().getHeight() - 184, screenBounds().getHeight() - 210));
    }
    private static javafx.geometry.Rectangle2D screenBounds() {
        var window = App.window();
        return Screen.getScreensForRectangle(window.getX(), window.getY(), window.getWidth(), window.getHeight())
                .stream().findFirst().orElse(Screen.getPrimary()).getVisualBounds();
    }

    static <T> void selected(TableView<T> table,Button... buttons) {
        for(Button button:buttons) button.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
    }
    static boolean confirm(String title,String message) {
        ButtonType ok=new ButtonType("Confirmar", ButtonBar.ButtonData.OK_DONE);
        Alert alert=new Alert(Alert.AlertType.CONFIRMATION,message,ButtonType.CANCEL,ok);
        alert.setTitle("Padaria 3 Irmãos");
        alert.setHeaderText(title);
        alert.initOwner(App.window());
        return alert.showAndWait().orElse(ButtonType.CANCEL)==ok;
    }
    static void error(String message) {
        Alert alert=new Alert(Alert.AlertType.WARNING,message,ButtonType.OK);
        alert.initOwner(App.window());
        alert.setTitle("Padaria 3 Irmãos");
        alert.setHeaderText("Confira a operação");
        alert.show();
    }
    static TextField field(String text) { return new TextField(text==null?"":text); }
    static CheckBox check(String text,boolean selected) {
        CheckBox c=new CheckBox(text); c.setSelected(selected); return c;
    }
    static <T> ComboBox<T> combo(Collection<T> items,T selected) {
        ComboBox<T> combo=new ComboBox<>();
        combo.getItems().setAll(items);
        combo.setValue(selected);
        combo.setPromptText("Selecione");
        combo.setMaxWidth(Double.MAX_VALUE);
        return combo;
    }

    /** O formulário permanece aberto se a validação ou a gravação falhar. */
    static final class Form {
        private final Dialog<ButtonType> dialog=new Dialog<>();
        private final GridPane grid=new GridPane();
        private final Label message=new Label();
        private final ButtonType submit;
        private int row;
        private boolean busy;
        Form(String title,String action) {
            dialog.initOwner(App.window());
            dialog.setTitle("Padaria 3 Irmãos");
            dialog.setHeaderText(title);
            submit=new ButtonType(action,ButtonBar.ButtonData.OK_DONE);
            DialogPane pane=dialog.getDialogPane();
            pane.getStylesheets().add(App.stylesheet());
            pane.getButtonTypes().setAll(ButtonType.CANCEL,submit);
            pane.lookupButton(submit).getStyleClass().add("primary-button");
            pane.lookupButton(ButtonType.CANCEL).getStyleClass().add("secondary-button");
            ((Button)pane.lookupButton(ButtonType.CANCEL)).setText("Cancelar");
            grid.setVgap(10);
            grid.setHgap(12);
            double width = dialogWidth(530);
            ColumnConstraints labels=new ColumnConstraints(width < 480 ? 115 : 138);
            ColumnConstraints fields=new ColumnConstraints(0,305,Double.MAX_VALUE);
            fields.setHgrow(Priority.ALWAYS);
            grid.getColumnConstraints().addAll(labels,fields);
            ScrollPane scroll=new ScrollPane(grid);
            scroll.setFitToWidth(true);
            scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
            scroll.setMaxHeight(dialogContentHeight(520));
            scroll.setMinHeight(0);
            grid.setMinWidth(0);
            scroll.getStyleClass().add("form-scroll");
            message.setWrapText(true);
            message.setMaxWidth(width - 46);
            message.getStyleClass().add("error-text");
            pane.setContent(new VBox(10,scroll,message));
            pane.setPrefWidth(width);
            dialog.setOnCloseRequest(e->{if(busy)e.consume();});
        }
        Form add(String title, Control control) {
            Label label=new Label(title);label.setWrapText(true);label.setLabelFor(control);
            label.getStyleClass().add("field-label");
            control.setMinWidth(0);
            control.setMaxWidth(Double.MAX_VALUE);
            grid.addRow(row++,label,control);
            return this;
        }
        Form hint(String text) {
            Label hint=new Label(text);hint.setWrapText(true);hint.setMaxWidth(Double.MAX_VALUE);
            hint.getStyleClass().add("helper-text");
            grid.add(hint,0,row++,2,1);
            return this;
        }
        void show(Supplier<Runnable> collect,Runnable done) {
            var pane=dialog.getDialogPane();
            pane.lookupButton(submit).addEventFilter(javafx.event.ActionEvent.ACTION,e->{
                e.consume();
                if(busy)return;
                try {
                    Runnable work=collect.get();
                    busy=true;
                    pane.setDisable(true);
                    message.setText("Salvando…");
                    App.run(()->{work.run();return true;},result->{
                        busy=false;dialog.setResult(submit);dialog.close();done.run();
                    },error->{
                        busy=false;pane.setDisable(false);message.setText(error);
                        if(App.account()==null) dialog.close();
                    });
                } catch(DomainException ex) { message.setText(ex.getMessage()); }
            });
            dialog.setOnShown(e->Platform.runLater(()->{
                if(!grid.getChildren().isEmpty())grid.getChildren().get(1).requestFocus();
            }));
            dialog.showAndWait();
        }
    }
}
