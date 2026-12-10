package org.sky.service.ui;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import org.sky.service.billing.LicenseServer;
import org.sky.service.exception.DataAccessException;
import org.sky.service.exception.DuplicateSubscriptionException;
import org.sky.service.exception.InsufficientFundsException;
import org.sky.service.exception.InvalidEmailException;
import org.sky.service.exception.InvalidPromoCodeException;
import org.sky.service.exception.InvalidSubscriptionException;
import org.sky.service.exception.PromoCodeExpiredException;
import org.sky.service.exception.SubscriptionNotFoundException;
import org.sky.service.model.CloudSync;
import org.sky.service.model.CorporateSubscription;
import org.sky.service.model.PromoCode;
import org.sky.service.model.SoftwareLicense;
import org.sky.service.model.UserSubscription;

public class MainController {

    private static final double VIP_THRESHOLD = 5000.0;

    @FXML private TableView<SoftwareLicense> subscriptionsTable;
    @FXML private TableColumn<SoftwareLicense, Void> indexCol;
    @FXML private TableColumn<SoftwareLicense, String> emailCol;
    @FXML private TableColumn<SoftwareLicense, String> phoneCol;
    @FXML private TableColumn<SoftwareLicense, String> ownerCol;
    @FXML private TableColumn<SoftwareLicense, String> typeCol;
    @FXML private TableColumn<SoftwareLicense, String> planCol;
    @FXML private TableColumn<SoftwareLicense, Double> priceCol;
    @FXML private TableColumn<SoftwareLicense, String> optionsCol;
    @FXML private TableColumn<SoftwareLicense, String> statusCol;

    @FXML private TextField payEmailField;
    @FXML private TextField emailField;
    @FXML private TextField phoneField;
    @FXML private TextField ownerField;
    @FXML private ComboBox<String> typeCombo;
    @FXML private ComboBox<String> planCombo;
    @FXML private TextField priceField;
    @FXML private TextField licensesField;
    @FXML private TextField balanceField;
    @FXML private TextField promoField;

    @FXML private CheckBox cbGitSync;
    @FXML private CheckBox cbBackup;
    @FXML private CheckBox cbTeam;

    @FXML private Label totalClientsLabel;
    @FXML private Label totalRevenueLabel;
    @FXML private Label vipClientsLabel;

    private LicenseServer licenseServer;
    private final ObservableList<SoftwareLicense> tableData = FXCollections.observableArrayList();

    public void setLicenseServer(LicenseServer licenseServer) {
        this.licenseServer = licenseServer;
        refreshData();
    }

    @FXML
    public void initialize() {
        // 1. Настройка выпадающих списков
        typeCombo.setItems(FXCollections.observableArrayList("USER", "CORPORATE"));
        typeCombo.setValue("USER");
        planCombo.setItems(FXCollections.observableArrayList("Individual", "Business", "Enterprise"));
        planCombo.setValue("Business");

        // Поле количества лицензий активно только для корпоративной подписки
        typeCombo.valueProperty().addListener((obs, oldVal, newVal) -> {
            boolean isCorp = "CORPORATE".equals(newVal);
            licensesField.setDisable(!isCorp);
            if (!isCorp) {
                licensesField.setText("1");
            }
        });

        // При клике по строке таблицы автоматически подставляем Email в поле оплаты
        subscriptionsTable.getSelectionModel().selectedItemProperty().addListener((obs, oldSel, newSel) -> {
            if (newSel != null && newSel.getEmail() != null) {
                payEmailField.setText(newSel.getEmail());
            }
        });

        // 2. Настройка колонок TableView
        // Нумерация строк (1, 2, 3...)
        indexCol.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty ? null : String.valueOf(getIndex() + 1));
            }
        });

        emailCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getEmail()));
        phoneCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getPhone()));
        ownerCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getProductName()));
        typeCol.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue() instanceof CorporateSubscription ? "Корпоративная" : "Личная"));
        planCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getTier()));
        priceCol.setCellValueFactory(c -> new SimpleObjectProperty<>(c.getValue().calculateBillingPrice()));
        optionsCol.setCellValueFactory(c -> {
            List<CloudSync> opts = c.getValue().getAppliedOptions();
            String text = (opts == null || opts.isEmpty())
                    ? "—"
                    : opts.stream().map(CloudSync::getTitle).collect(Collectors.joining(", "));
            return new SimpleStringProperty(text);
        });

        // Колонка статуса оплаты с цветовой подсветкой
        statusCol.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().isPaid() ? "Оплачено" : "Не оплачено"
        ));
        statusCol.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String status, boolean empty) {
                super.updateItem(status, empty);
                if (empty || status == null) {
                    setText(null);
                    setStyle("");
                } else {
                    setText(status);
                    if ("Оплачено".equals(status)) {
                        setStyle("-fx-text-fill: #2e7d32; -fx-font-weight: bold;");
                    } else {
                        setStyle("-fx-text-fill: #c62828;");
                    }
                }
            }
        });

        subscriptionsTable.setItems(tableData);
    }

    @FXML
    private void handleRegister() {
        try {
            String email = emailField.getText().trim();
            String phone = phoneField.getText().trim();
            String owner = ownerField.getText().trim();
            String type = typeCombo.getValue();
            String plan = planCombo.getValue();
            double basePrice = Double.parseDouble(priceField.getText().trim());
            double balance = Double.parseDouble(balanceField.getText().trim());

            SoftwareLicense sub;
            if ("CORPORATE".equals(type)) {
                int licenses = Integer.parseInt(licensesField.getText().trim());
                sub = new CorporateSubscription(owner, basePrice, plan, licenses);
            } else {
                sub = new UserSubscription(owner, basePrice, plan);
            }

            if (cbGitSync.isSelected()) {
                sub.addOption(new CloudSync("Git Cloud Sync", 150.0));
            }
            if (cbBackup.isSelected()) {
                sub.addOption(new CloudSync("Auto Backup", 250.0));
            }
            if (cbTeam.isSelected()) {
                sub.addOption(new CloudSync("Team Workspace", 300.0));
            }

            String promoText = promoField.getText().trim();
            if (!promoText.isEmpty()) {
                PromoCode promo = PromoCode.builder()
                        .code(promoText)
                        .discountPercent(10)
                        .expirationDate(LocalDate.now().plusDays(30))
                        .build();
                sub.applyPromo(promo);
            }

            licenseServer.registerSubscription(email, phone, sub, balance);

            clearForm();
            refreshData();
            showAlert(Alert.AlertType.INFORMATION, "Успех",
                    "Подписка для " + email + " успешно зарегистрирована!");

        } catch (NumberFormatException e) {
            showAlert(Alert.AlertType.WARNING, "Ошибка ввода",
                    "Проверьте корректность числовых полей (стоимость, баланс, количество лицензий).");
        } catch (InvalidSubscriptionException | InvalidEmailException | InvalidPromoCodeException
                 | DuplicateSubscriptionException | PromoCodeExpiredException
                 | DataAccessException | IllegalArgumentException e) {
            showAlert(Alert.AlertType.ERROR, "Ошибка регистрации", e.getMessage());
        }
    }

    @FXML
    private void handlePay() {
        try {
            String email = payEmailField.getText().trim();
            if (email.isEmpty()) {
                showAlert(Alert.AlertType.WARNING, "Внимание",
                        "Выберите клиента в таблице или введите Email для оплаты.");
                return;
            }

            double paidAmount = licenseServer.processPaymentByEmail(email);
            refreshData();
            showAlert(Alert.AlertType.INFORMATION, "Оплата проведена",
                    String.format("Оплата для %s успешно выполнена.%nСписано: %.2f руб.%nEmail и SMS уведомления отправлены!",
                            email, paidAmount));

        } catch (SubscriptionNotFoundException | InsufficientFundsException
                 | PromoCodeExpiredException | DataAccessException e) {
            showAlert(Alert.AlertType.ERROR, "Ошибка оплаты", e.getMessage());
        }
    }

    private void refreshData() {
        if (licenseServer == null) {
            return;
        }
        try {
            tableData.setAll(licenseServer.getAllSubscriptions());
            totalClientsLabel.setText("Активных клиентов: " + licenseServer.getDatabaseSize());
            totalRevenueLabel.setText(String.format("Прогнозируемая выручка: %.2f руб.",
                    licenseServer.calculateTotalRevenue()));
            vipClientsLabel.setText(String.format("VIP-клиентов (> %.0f руб.): %d",
                    VIP_THRESHOLD, licenseServer.findVipClients(VIP_THRESHOLD).size()));
        } catch (DataAccessException e) {
            showAlert(Alert.AlertType.ERROR, "Ошибка БД", e.getMessage());
        }
    }

    private void clearForm() {
        emailField.clear();
        phoneField.clear();
        ownerField.clear();
        priceField.clear();
        promoField.clear();
        balanceField.setText("10000");
        licensesField.setText("1");
        cbGitSync.setSelected(false);
        cbBackup.setSelected(false);
        cbTeam.setSelected(false);
    }

    private void showAlert(Alert.AlertType type, String title, String message) {
        Alert alert = new Alert(type);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }
}
