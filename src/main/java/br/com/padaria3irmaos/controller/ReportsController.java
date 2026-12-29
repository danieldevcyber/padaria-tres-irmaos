package br.com.padaria3irmaos.controller;

import br.com.padaria3irmaos.App;
import br.com.padaria3irmaos.model.DomainException;
import br.com.padaria3irmaos.service.ReportService;
import br.com.padaria3irmaos.service.ReportService.*;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;

import java.time.LocalDate;
import java.util.*;
import java.util.function.*;

public final class ReportsController {
    @FXML private VBox controls;
    @FXML private FlowPane filtersPane;
    @FXML private Label feedbackLabel;
    @FXML private ComboBox<Report> reportType;
    @FXML private DatePicker from,to;
    @FXML private TextField filter;
    @FXML private TableView<List<String>> table;
    @FXML private Button cancelButton;
    private final Map<Filter,Supplier<String>> fields = new EnumMap<>(Filter.class);
    private Preview preview;
    private Task<?> active;

    @FXML private void initialize() {
        reportType.getItems().setAll(Report.values());
        reportType.getSelectionModel().selectFirst();
        reportType.valueProperty().addListener(o -> configure());
        from.valueProperty().addListener(o -> clear());
        to.valueProperty().addListener(o -> clear());
        filter.textProperty().addListener(o -> search());
        controls.sceneProperty().addListener((o,old,scene) -> { if (scene == null) cancel(); });
        reset();
    }

    @FXML private void reset() {
        LocalDate today = LocalDate.now(ReportService.ZONE);
        from.setValue(today.withDayOfMonth(1));
        to.setValue(today);
        configure();
    }

    private void configure() {
        Report report = reportType.getValue();
        from.setDisable(!report.period());
        to.setDisable(!report.period());
        fields.clear();
        filtersPane.getChildren().clear();
        for (Filter key : report.filters()) {
            Control input;
            var options = report.choices(key);
            if (options.isEmpty()) {
                var text = new TextField();
                text.setPromptText(key == Filter.TOP ? "Sem limite" : "Todos");
                text.textProperty().addListener(o -> clear());
                text.setOnAction(e -> generate());
                fields.put(key,text::getText);
                input = text;
            } else {
                var combo = new ComboBox<String>();
                combo.getItems().add("Todos");
                combo.getItems().addAll(options);
                combo.getSelectionModel().selectFirst();
                combo.valueProperty().addListener(o -> clear());
                fields.put(key,() -> combo.getSelectionModel().getSelectedIndex() > 0 ? combo.getValue() : "");
                input = combo;
            }
            input.setId("filter" + key.name());
            input.setAccessibleText(key.toString());
            input.setPrefWidth(key == Filter.TYPE || key == Filter.STATUS ? 205 : 160);
            var label = new Label(key.toString());
            label.setLabelFor(input);
            label.getStyleClass().add("field-label");
            filtersPane.getChildren().add(new VBox(5,label,input));
        }
        table.getColumns().clear();
        for (String header : report.headers()) {
            int index = table.getColumns().size();
            Ui.column(table,header,Math.max(125,header.length()*10),row -> row.get(index));
        }
        table.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        clear();
    }

    private void clear() {
        preview = null;
        filter.clear();
        table.getItems().clear();
        table.setPlaceholder(new Label("Clique em Gerar prévia para consultar."));
        feedbackLabel.setText(reportType.getValue().period()
                ? "Datas inclusivas no horário de São Paulo. Os filtros acima também se aplicam ao PDF."
                : "Posição atual do estoque, independente do período.");
    }

    private Request request() {
        var values = new EnumMap<Filter,String>(Filter.class);
        fields.forEach((key,input) -> values.put(key,input.get()));
        return new Request(reportType.getValue(),from.getValue(),to.getValue(),values);
    }

    @FXML private void generate() {
        run("Consultando…", (service,session,query) -> service.preview(session,query), result -> {
            preview = result;
            table.setPlaceholder(new Label("Nenhum dado para os filtros informados."));
            search();
        });
    }

    private void search() {
        if (preview == null || active != null) return;
        String term = filter.getText().strip().toLowerCase(Locale.ROOT);
        table.getItems().setAll(preview.rows().stream()
                .filter(row -> row.stream().anyMatch(v -> v.toLowerCase(Locale.ROOT).contains(term))).toList());
        feedbackLabel.setText(term.isEmpty() ? preview.summary()
                : table.getItems().size() + " de " + preview.rows().size() + " na prévia. A busca local não altera o documento.");
    }

    @FXML private void view() {
        run("Preparando o documento…", ReportService::render, document -> {
            feedbackLabel.setText("Documento gerado com os filtros selecionados.");
            ReportViewer.show(document,reportType.getValue().toString());
        });
    }

    @FXML private void export() {
        var chooser = new FileChooser();
        chooser.setTitle("Salvar relatório em PDF");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Documento PDF","*.pdf"));
        chooser.setInitialFileName(reportType.getValue().template()+"-"+LocalDate.now(ReportService.ZONE)+".pdf");
        var file = chooser.showSaveDialog(App.window());
        if (file == null) return;
        run("Gerando o PDF completo…", (service,session,query) -> {
            service.export(session,query,file.toPath());
            return file.getName();
        }, name -> feedbackLabel.setText("PDF salvo em " + name));
    }

    @FunctionalInterface private interface Work<T> {
        T apply(ReportService service, UUID session, Request query);
    }

    // Consultas e preenchimento não ocupam a fila de trabalho do PDV.
    private <T> void run(String message, Work<T> work, Consumer<T> success) {
        if (active != null) return;
        final Request query;
        try { query = request(); }
        catch (DomainException e) { feedbackLabel.setText(e.getMessage()); return; }
        var session = App.token();
        var service = App.services().reports;
        var task = new Task<T>() {
            @Override protected T call() { return work.apply(service,session,query); }
        };
        active = task;
        controls.setDisable(true);
        filter.setDisable(true);
        Ui.visible(cancelButton,true);
        feedbackLabel.setText(message);
        task.setOnSucceeded(e -> {
            if (finish()) {
                App.recordActivity();
                success.accept(task.getValue());
            }
        });
        task.setOnCancelled(e -> {
            if (finish()) feedbackLabel.setText("Geração interrompida.");
        });
        task.setOnFailed(e -> {
            if (!finish()) return;
            var error = task.getException();
            if (error instanceof DomainException.Expired) App.signOut();
            else feedbackLabel.setText(error instanceof DomainException ? error.getMessage() : "Falha ao gerar o relatório.");
        });
        Thread.ofVirtual().name("padaria-relatorio").start(task);
    }

    @FXML private void cancel() {
        if (active != null) active.cancel();
    }

    private boolean finish() {
        active = null;
        controls.setDisable(false);
        filter.setDisable(false);
        Ui.visible(cancelButton,false);
        return controls.getScene() != null;
    }
}
