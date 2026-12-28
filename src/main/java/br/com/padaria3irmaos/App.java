package br.com.padaria3irmaos;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;
import javafx.stage.Screen;

import java.io.IOException;

public final class App extends Application {
    private static Stage stage;

    @Override
    public void start(Stage primaryStage) throws IOException {
        stage = primaryStage;
        showLogin();
        var bounds = Screen.getPrimary().getVisualBounds();
        stage.setMinWidth(Math.min(760, bounds.getWidth()));
        stage.setMinHeight(Math.min(540, bounds.getHeight()));
        stage.setWidth(Math.min(1280, bounds.getWidth() * 0.9));
        stage.setHeight(Math.min(800, bounds.getHeight() * 0.9));
        stage.setTitle("Padaria 3 Irmãos | Gestão comercial");
        stage.setIconified(true);
        stage.show();
    }

    public static void showLogin() throws IOException {
        showView("login");
    }

    public static void showWorkspace() throws IOException {
        showView("workspace");
    }

    private static void showView(String name) throws IOException {
        FXMLLoader loader = new FXMLLoader(App.class.getResource("/fxml/" + name + ".fxml"));
        if (stage.getScene() == null) {
            Scene scene = new Scene(loader.load());
            scene.getStylesheets().add(App.class.getResource("/css/theme.css").toExternalForm());
            stage.setScene(scene);
        } else {
            stage.getScene().setRoot(loader.load());
        }
    }

    public static void main(String[] args) { launch(args); }
}
