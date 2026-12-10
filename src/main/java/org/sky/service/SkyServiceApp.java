package org.sky.service;

import java.net.URL;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;
import lombok.extern.slf4j.Slf4j;
import org.sky.service.billing.LicenseServer;
import org.sky.service.repository.SubscriptionRepository;
import org.sky.service.service.impl.EmailNotification;
import org.sky.service.service.impl.SmsNotification;
import org.sky.service.ui.MainController;

@Slf4j
public class SkyServiceApp extends Application {

    private static final String JDBC_URL = "jdbc:h2:./data/skyservice_db";
    private LicenseServer licenseServer;

    @Override
    public void init() {
        log.info("Инициализация JavaFX-приложения SkyServiceApp...");
        SubscriptionRepository repository = new SubscriptionRepository(JDBC_URL);
        repository.initDatabase();

        this.licenseServer = new LicenseServer(
                repository,
                new EmailNotification(),
                new SmsNotification()
        );

        // При первом запуске на пустой БД наполняем её тестовыми клиентами через Datafaker
        if (licenseServer.getDatabaseSize() == 0) {
            log.info("База данных пуста — генерируем 20 клиентов через Datafaker...");
            licenseServer.generateUsers(20);
        } else {
            log.info("Загружена существующая база данных ({} записей).", licenseServer.getDatabaseSize());
        }
    }

    @Override
    public void start(Stage primaryStage) throws Exception {
        URL fxmlUrl = getClass().getResource("/view/main_view.fxml");
        if (fxmlUrl == null) {
            throw new IllegalStateException("Не найден FXML-файл /view/main_view.fxml");
        }

        FXMLLoader loader = new FXMLLoader(fxmlUrl);
        Parent root = loader.load();

        MainController controller = loader.getController();
        controller.setLicenseServer(licenseServer);

        primaryStage.setTitle("SkyService — Управление подписками (JavaFX MVC)");
        primaryStage.setScene(new Scene(root));
        primaryStage.show();
    }

    @Override
    public void stop() {
        log.info("Приложение SkyServiceApp закрыто.");
    }

    public static void main(String[] args) {
        launch(args);
    }
}
