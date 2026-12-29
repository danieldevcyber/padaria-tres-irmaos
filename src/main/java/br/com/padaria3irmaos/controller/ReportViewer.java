package br.com.padaria3irmaos.controller;

import br.com.padaria3irmaos.App;
import javafx.concurrent.Task;
import javafx.geometry.*;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.image.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import net.sf.jasperreports.engine.*;

import java.awt.image.BufferedImage;

/** Visualiza o JasperPrint sem abrir outro aplicativo nem gravar arquivos temporários. */
final class ReportViewer {
    private final JasperPrint document;
    private final ImageView image = new ImageView();
    private final Label status = new Label();
    private final Button previous = new Button("Anterior"), next = new Button("Próxima");
    private final ScrollPane scroll = new ScrollPane(image);
    private int page;
    private Task<Image> active;

    static void show(JasperPrint document, String title) {
        new ReportViewer(document,title);
    }

    private ReportViewer(JasperPrint document, String title) {
        this.document = document;
        var window = new Stage();
        window.initOwner(App.window());
        window.getIcons().setAll(App.window().getIcons());
        window.setTitle(title + " | Padaria 3 Irmãos");
        image.setId("reportPage");
        image.setPreserveRatio(true);
        image.setSmooth(true);
        var zoom = new CheckBox("Ampliar");
        zoom.selectedProperty().addListener(o -> resize(zoom.isSelected()));
        scroll.viewportBoundsProperty().addListener(o -> resize(zoom.isSelected()));
        previous.setOnAction(e -> display(page-1));
        next.setOnAction(e -> display(page+1));
        previous.getStyleClass().add("secondary-button");
        next.getStyleClass().add("secondary-button");
        var controls = new FlowPane(12, 6, previous, status, next, zoom);
        controls.setPadding(new Insets(10));
        controls.setAlignment(Pos.CENTER);
        var scene = new Scene(new BorderPane(scroll,controls,null,null,null),
                Math.min(1140, App.window().getWidth()*.94), Math.min(820, App.window().getHeight()*.90));
        scene.getStylesheets().add(App.stylesheet());
        window.setMinWidth(Math.min(376, App.window().getWidth()));
        window.setMinHeight(Math.min(300, App.window().getHeight()));
        window.setScene(scene);
        window.setOnHidden(e -> { if (active != null) active.cancel(); });
        window.show();
        display(0);
    }

    private void resize(boolean zoom) {
        image.setFitWidth(Math.max(1,scroll.getViewportBounds().getWidth() * (zoom ? 1.6 : 1)));
    }

    private void display(int index) {
        page = index;
        previous.setDisable(true);
        next.setDisable(true);
        status.setText("Carregando…");
        active = new Task<>() {
            @Override protected Image call() throws JRException {
                var rendered = (BufferedImage)JasperPrintManager.printPageToImage(document,index,2f);
                int w = rendered.getWidth(), h = rendered.getHeight();
                var result = new WritableImage(w,h);
                result.getPixelWriter().setPixels(0,0,w,h,PixelFormat.getIntArgbInstance(),
                        rendered.getRGB(0,0,w,h,null,0,w),0,w);
                return result;
            }
        };
        active.setOnSucceeded(e -> {
            image.setImage(active.getValue());
            scroll.setVvalue(0);
            int count = document.getPages().size();
            status.setText("Página " + (page+1) + " de " + count);
            previous.setDisable(page == 0);
            next.setDisable(page+1 == count);
        });
        active.setOnFailed(e -> status.setText("Falha ao exibir a página."));
        Thread.ofVirtual().name("padaria-pagina").start(active);
    }
}
