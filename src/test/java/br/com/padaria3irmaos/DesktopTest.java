package br.com.padaria3irmaos;

import javafx.application.Platform;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.stage.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.*;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import static org.junit.jupiter.api.Assertions.*;

/** Exercita o FXML real em Windows, com dados descartáveis e sem automação de teclado do usuário. */
@EnabledOnOs(OS.WINDOWS)
@EnabledIfSystemProperty(named="padaria.uiTest",matches="true")
class DesktopTest {
    private App app;
    private Stage stage;
    private final Queue<Throwable> exceptions=new ConcurrentLinkedQueue<>();

    private <T> T fx(Callable<T> action) throws Exception {
        FutureTask<T> task=new FutureTask<>(action);
        Platform.runLater(task);
        return task.get(25,TimeUnit.SECONDS);
    }
    private <T extends Node> T find(String id,Class<T> type) {
        return type.cast(stage.getScene().lookup("#"+id));
    }
    private void await(String label,int seconds,BooleanSupplier ok) throws Exception {
        long stop=System.nanoTime()+TimeUnit.SECONDS.toNanos(seconds);
        while (System.nanoTime()<stop) {
            if (!exceptions.isEmpty()) throw new AssertionError(exceptions.peek());
            if(fx(ok::getAsBoolean))return;
            Thread.sleep(80);
        }
        fail("Tempo esgotado: "+label+" · "+fx(()->stage.getScene().getRoot().lookupAll(".label").stream()
                .map(n->((Label)n).getText()).filter(Objects::nonNull).limit(20).toList()));
    }
    private void ready(String id) throws Exception {
        await(id,15,()->{
            Parent root=stage.getScene().getRoot();
            root.applyCss();
            root.layout();
            return !root.isDisabled()&&stage.getScene().lookup("#"+id)!=null;
        });
    }
    private void resize(int width, int height) throws Exception {
        // O Windows pode enviar as dimensões da janela anterior no primeiro pulso da nova tela.
        await("janela " + width + " × " + height, 5, () -> {
            if (Math.abs(stage.getWidth() - width) > 1) stage.setWidth(width);
            if (Math.abs(stage.getHeight() - height) > 1) stage.setHeight(height);
            var scene = stage.getScene();
            if (Math.abs(scene.getWidth() - width) >= 40 || Math.abs(scene.getHeight() - height) >= 50) return false;
            scene.getRoot().applyCss();
            scene.getRoot().layout();
            return true;
        });
    }

    private void checkLayout(String firstId, String secondId, boolean stacked) throws Exception {
        await("layout de " + firstId + " e " + secondId, 5, () -> {
            var viewport = find("viewport", ScrollPane.class);
            var left = find(firstId, Node.class);
            var right = find(secondId, Node.class);
            var first = left.localToScene(left.getLayoutBounds());
            var second = right.localToScene(right.getLayoutBounds());
            boolean fits = viewport.getContent().getLayoutBounds().getWidth() <= viewport.getViewportBounds().getWidth() + 1;
            return fits && (stacked ? first.getMaxY() <= second.getMinY() : first.getMaxX() <= second.getMinX());
        });
    }

    private void visit(String route,String control) throws Exception {
        fx(()->{find(route+"Nav",Button.class).fire();return null;});
        ready(control);
        assertTrue(fx(()->find(control,Node.class).getScene()!=null));
    }
    private DialogPane modal() {
        return Window.getWindows().stream().filter(Window::isShowing).map(w->w.getScene().getRoot())
                .filter(DialogPane.class::isInstance).map(DialogPane.class::cast).findFirst().orElse(null);
    }
    private void submitDialog(String button,java.util.function.Consumer<DialogPane> fill) throws Exception {
        Platform.runLater(()->find(button,Button.class).fire());
        await(button,10,()->modal()!=null);
        fx(()->{
            DialogPane pane=modal();
            fill.accept(pane);
            var type=pane.getButtonTypes().stream().filter(t->t.getButtonData()==ButtonBar.ButtonData.OK_DONE).findFirst().orElseThrow();
            ((Button)pane.lookupButton(type)).fire();
            return null;
        });
        await(button+" confirmado",30,()->modal()==null&&!stage.getScene().getRoot().isDisabled());
    }
    @Test void registeredSale(@TempDir Path dir) throws Exception {
        System.setProperty("padaria.local.home",dir.resolve("caixa de teste").toString());
        Platform.startup(()->{
            Platform.setImplicitExit(false);
            Thread.currentThread().setUncaughtExceptionHandler((t,e)->{exceptions.add(e);e.printStackTrace();});
        });
        try {
            fx(()->{
                app=new App();stage=new Stage();app.start(stage);
                return null;
            });
            await("primeiro acesso",390,()->!stage.getScene().getRoot().isDisabled() &&
                    "Criar administrador".equals(find("submit",Button.class).getText()));
            fx(()->{
                assertTrue(stage.getIcons().stream().anyMatch(icon -> icon.getWidth() == 32));
                for (var icon : stage.getIcons()) {
                    assertFalse(icon.isError());
                    assertTrue(icon.getUrl().endsWith("/images/taskbar.png"));
                    assertEquals(icon.getWidth(), icon.getHeight());
                    assertEquals(0, icon.getPixelReader().getArgb(0, 0) >>> 24);
                    int center = (int) icon.getWidth() / 2;
                    assertTrue(icon.getPixelReader().getColor(center, center).getOpacity() > .95);
                }
                assertTrue(stage.getTitle().contains("Acesso"));
                var mark=find("logo",javafx.scene.image.ImageView.class);
                assertFalse(mark.getImage().isError());
                assertTrue(mark.getImage().getUrl().endsWith("brand-full.png"));
                assertEquals("Padaria 3 Irmãos",mark.getAccessibleText());
                assertNull(stage.getScene().lookup(".login-brand-title"));
                if (Boolean.getBoolean("javafx.enablePreview") && Platform.isSupported(javafx.application.ConditionalFeature.EXTENDED_WINDOW)) {
                    assertNotNull(stage.getScene().lookup(".window-bar"));
                    assertEquals("Acesso",((Label)stage.getScene().lookup(".window-section")).getText());
                }
                return null;
            });
            String secret=UUID.randomUUID().toString();
            fx(()->{
                stage.setIconified(false);
                stage.setWidth(480);stage.setHeight(720);
                stage.toFront();
                return null;
            });
            checkLayout("brand", "form", true);
            resize(760, 540);
            checkLayout("brand", "form", false);
            fx(()->{
                find("passwordField",PasswordField.class).setText(secret);
                find("showPassword",Button.class).fire();
                assertEquals(secret,find("visiblePassword",TextField.class).getText());
                find("showPassword",Button.class).fire();
                find("confirmation",PasswordField.class).setText(secret);
                find("submit",Button.class).fire();
                return null;
            });
            ready("menu");
            ready("quickPos");
            assertTrue(fx(() -> find("topBar", Node.class).isVisible()));
            assertFalse(fx(() -> find("sidebar", Node.class).isVisible()));
            assertTrue(fx(()->stage.getTitle().contains("Visão geral")));
            assertEquals(10,(int)fx(()->find("menu",MenuButton.class).getItems().size()));
            visit("products","productTable");
            assertTrue(fx(()->stage.getTitle().contains("Produtos")));
            submitDialog("newProductButton",pane->{
                var fields=pane.lookupAll(".text-field").stream().map(TextField.class::cast).toList();
                fields.get(0).setText("P001");
                fields.get(2).setText("Pão de queijo");
                fields.get(3).setText("2,50");
                fields.get(4).setText("3");
            });
            assertEquals(1,(int)fx(()->find("productTable",TableView.class).getItems().size()));
            visit("cash","open");
            submitDialog("open",pane->{});
            visit("pos","cartTable");
            fx(()->{
                find("resultsList",ListView.class).getSelectionModel().selectFirst();
                find("addButton",Button.class).fire();
                find("payment",ComboBox.class).getSelectionModel().selectFirst();
                return null;
            });
            resize(480, 720);
            checkLayout("resultsList", "cartTable", true);
            assertFalse(fx(() -> find("finishButton", Button.class).isTextTruncated()));
            resize(760, 540);
            checkLayout("resultsList", "cartTable", false);
            assertEquals(1, (int) fx(() -> find("cartTable", TableView.class).getItems().size()));
            assertNotNull(fx(() -> find("payment", ComboBox.class).getValue()));
            submitDialog("finishButton",pane->{});
            assertTrue(fx(()->find("feedbackLabel",Label.class).getText().startsWith("Venda #")));
            visit("sales","salesTable");
            assertEquals(1,(int)fx(()->find("salesTable",TableView.class).getItems().size()));
            visit("stock","stockTable");
            visit("customers","people");
            visit("suppliers","receive");
            visit("reports","reportType");
            resize(480, 420);
            await("aviso do relatório", 5, () -> !find("feedbackLabel", Label.class).isTextTruncated());
            resize(760, 540);
            fx(()->{find("previewButton",Button.class).fire();return null;});
            await("prévia das vendas",20,()->find("table",TableView.class).getItems().size()==1);
            fx(()->{find("viewButton",Button.class).fire();return null;});
            await("página do JasperReports",40,()->Window.getWindows().stream()
                    .map(w->w.getScene().lookup("#reportPage"))
                    .anyMatch(n->n instanceof javafx.scene.image.ImageView img && img.getImage()!=null));
            fx(()->{
                Window.getWindows().stream().filter(w->w.getScene().lookup("#reportPage")!=null)
                        .findFirst().orElseThrow().hide();
                return null;
            });
            visit("users","usersTable");
            fx(()->{stage.setMaximized(true);return null;});
            visit("dashboard","quickPos");
            await("indicadores",10,()->"1".equals(find("count",Label.class).getText()));
            assertTrue(exceptions.isEmpty());
        } finally {
            fx(()->{if(stage!=null)stage.hide();if(app!=null)app.stop();return null;});
            assertTrue(App.awaitShutdown());
            Platform.exit();
            System.clearProperty("padaria.local.home");
        }
    }
}
