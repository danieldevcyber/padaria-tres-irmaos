package br.com.padaria3irmaos.controller;

import br.com.padaria3irmaos.App;
import br.com.padaria3irmaos.service.ReportService.Report;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import java.time.*;
import java.util.*;

public final class ReportsController {
    @FXML private Label feedbackLabel;
    @FXML private ComboBox<Report> reportType;
    @FXML private DatePicker from,to;
    @FXML private TextField filter;
    @FXML private TableView<List<String>> table;
    private List<List<String>> rows=List.of();

    @FXML private void initialize() {
        var today=LocalDate.now(ZoneId.of("America/Sao_Paulo"));
        from.setValue(today.withDayOfMonth(1));
        to.setValue(today);
        reportType.getItems().setAll(Report.values());
        reportType.valueProperty().addListener(o->clear());
        from.valueProperty().addListener(o->clear());
        to.valueProperty().addListener(o->clear());
        filter.textProperty().addListener(o->filter());
        reportType.getSelectionModel().selectFirst();
    }
    private void clear() {
        var report=reportType.getValue();
        from.setDisable(!report.period());to.setDisable(!report.period());
        rows=List.of();
        table.getItems().clear();table.getColumns().clear();filter.clear();
        for(String header:report.headers()) {
            int index=table.getColumns().size();
            Ui.column(table,header,Math.max(125,header.length()*10),row->row.get(index));
        }
        table.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        table.setPlaceholder(new Label("Clique em Gerar prévia para consultar."));
        feedbackLabel.setText(report.period()?"Os horários seguem o fuso de São Paulo.":"Posição atual, independente do período.");
    }
    @FXML private void generate() {
        var report=reportType.getValue();var start=from.getValue();var end=to.getValue();
        Ui.load(()->App.services().reports.preview(App.token(),report,start,end),result->{
            rows=result;table.setPlaceholder(new Label("Nenhum dado para os filtros informados."));
            filter();
        });
    }
    private void filter() {
        String term=filter.getText().strip().toLowerCase(Locale.ROOT);
        table.getItems().setAll(rows.stream().filter(row->row.stream().anyMatch(v->v.toLowerCase(Locale.ROOT).contains(term))).toList());
        feedbackLabel.setText(table.getItems().size()+" de "+rows.size()+" linhas"+(rows.size()==1000?" · Limite de prévia. Refine o período.":""));
    }
}
