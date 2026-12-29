package br.com.padaria3irmaos;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.Parent;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.animation.PauseTransition;
import javafx.util.Duration;
import javafx.scene.text.Font;
import javafx.stage.Stage;
import javafx.stage.Screen;

import java.io.IOException;
import br.com.padaria3irmaos.model.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import javafx.application.Platform;

import javafx.stage.Window;

public final class App extends Application {
    private static Stage stage;
    private static final ExecutorService worker = Executors.newSingleThreadExecutor(Thread.ofPlatform().name("padaria-banco").factory());
    private static final PauseTransition idle=new PauseTransition(Duration.minutes(15));
    private static volatile Services services;
    private static volatile Account current;
    private static boolean stopping;
    private static int operations;

    public static Stage window() { return stage; }
    public static String stylesheet() { return App.class.getResource("/css/theme.css").toExternalForm(); }
    public static Services services() { return Objects.requireNonNull(services); }
    public static Account account() { return current; }
    public static UUID token() {
        if(current==null) throw new DomainException.Expired();
        return current.session();
    }

    public static boolean initializeDatabase() {
        try {
            if(services==null) services=Services.open();
            return services.auth.needsSetup();
        } catch(Exception e) {
            System.err.println("Falha ao abrir o banco: "+e.getClass().getSimpleName()+" - "+e.getMessage());
            if (e instanceof java.nio.channels.OverlappingFileLockException || e.getMessage()!=null && e.getMessage().contains("já está aberta"))
                throw new DomainException("A padaria já está aberta. Verifique a barra de tarefas.");
            throw new DomainException("Falha ao abrir o banco. Confira a conexão e o log de inicialização.",e);
        }
    }

    public static <T> void run(Supplier<T> work,Consumer<T> success,Consumer<String> failure) {
        if(stopping) return;
        var root=stage.getScene().getRoot();
        root.setDisable(true);
        stage.getScene().setCursor(javafx.scene.Cursor.WAIT);
        operations++;
        CompletableFuture.supplyAsync(work,worker).whenComplete((value,error)->Platform.runLater(()->{
            if(stopping) return;
            if(--operations==0) {
                root.setDisable(false);
                stage.getScene().setCursor(javafx.scene.Cursor.DEFAULT);
            }
            if(root!=stage.getScene().getRoot())return;
            if(error==null) {
                recordActivity();
                success.accept(value);
            } else {
                Throwable cause=error instanceof CompletionException?error.getCause():error;
                if(cause instanceof DomainException.Expired) {
                    current=null;
                    failure.accept(cause.getMessage());
                    returnToLogin();
                    return;
                }
                if(!(cause instanceof DomainException)) cause.printStackTrace();
                failure.accept(cause instanceof DomainException ? cause.getMessage() : "Falha ao processar a operação. Confira os dados.");
            }
        }));
    }

    public static void recordActivity() {
        if (current != null) idle.playFromStart();
    }

    public static void enter(Account account) {
        current=account;
        idle.playFromStart();
        try { showView("workspace"); }
        catch (IOException e) { e.printStackTrace(); signOut(); }
    }
    public static void signOut() {
        var previous=current;
        current=null;
        idle.stop();
        if(previous!=null)worker.execute(()->services.auth.logout(previous.session()));
        returnToLogin();
    }
    private static void returnToLogin() {
        idle.stop();
        for(Window w:List.copyOf(Window.getWindows())) {
            if(w!=stage && w instanceof Stage other && other.getOwner()==stage) w.hide();
        }
        try { showLogin(); } catch(IOException e) { throw new IllegalStateException(e); }
    }

    @Override public void stop() {
        stopping=true;
        idle.stop();
        worker.execute(()->{
            try {
                if(current!=null) services.auth.logout(current.session());
            } finally { closeServices(); }
        });
        worker.shutdown();
    }
    private static synchronized void closeServices() {
        if(services!=null) {
            try { services.close(); } catch(IOException e) { e.printStackTrace(); }
            services=null;
        }
    }

    static boolean awaitShutdown() throws InterruptedException {
        return worker.awaitTermination(100,TimeUnit.SECONDS);
    }

    @Override
    public void start(Stage primaryStage) throws IOException {
        stage = primaryStage;
        Runtime.getRuntime().addShutdownHook(new Thread(App::closeServices,"padaria-encerrar"));
        idle.setOnFinished(e->signOut());
        Font.loadFont(App.class.getResource("/fonts/LilitaOne-Regular.ttf").toExternalForm(), 12);
        showLogin();
        var bounds = Screen.getPrimary().getVisualBounds();
        stage.setMinWidth(Math.min(760, bounds.getWidth()));
        stage.setMinHeight(Math.min(540, bounds.getHeight()));
        stage.setWidth(Math.clamp(bounds.getWidth() * 0.92, stage.getMinWidth(), 1600));
        stage.setHeight(Math.clamp(bounds.getHeight() * 0.94, stage.getMinHeight(), 1050));
        stage.setTitle("Padaria 3 Irmãos | Gestão comercial");
        stage.setIconified(true);
        stage.show();
    }

    public static void showLogin() throws IOException {
        showView("login");
    }


    private static void showView(String name) throws IOException {
        FXMLLoader loader = new FXMLLoader(App.class.getResource("/fxml/" + name + ".fxml"));
        Parent root = loader.load();
        ImageView logo = (ImageView) loader.getNamespace().get("logo");
        if (logo != null) adaptLogo(logo);
        if (stage.getScene() == null) {
            Scene scene = new Scene(root);
            scene.getStylesheets().add(App.class.getResource("/css/theme.css").toExternalForm());
            stage.setScene(scene);
        } else {
            stage.getScene().setRoot(root);
        }
    }

    private static void adaptLogo(ImageView logo) {
        String source = logo.getImage().getUrl();
        int originalWidth = (int) logo.getImage().getWidth();
        // Reamostra a partir do PNG após o redimensionamento, nunca da miniatura anterior.
        PauseTransition resize = new PauseTransition(Duration.millis(120));
        resize.setOnFinished(event -> {
            if (logo.getScene() != stage.getScene()) return;
            int pixels = (int) Math.round(logo.getFitWidth() * stage.getRenderScaleX());
            pixels = Math.min(pixels, originalWidth);
            if (pixels > 0 && pixels != logo.getImage().getWidth()) {
                logo.setImage(new Image(source, pixels, 0, true, true));
            }
        });
        logo.fitWidthProperty().addListener((obs, old, width) -> resize.playFromStart());
        logo.sceneProperty().flatMap(Scene::windowProperty)
                .flatMap(window -> window.renderScaleXProperty())
                .addListener((obs, old, scale) -> resize.playFromStart());
        resize.play();
    }

    public static void main(String[] args) { launch(args); }
}
